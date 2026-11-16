package org.foldercacher.engine;

import java.io.IOException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

import org.foldercacher.config.CacheConfig;
import org.foldercacher.config.FolderConfig;
import org.foldercacher.fs.EnumerationResult;
import org.foldercacher.fs.FileEntry;
import org.foldercacher.fs.FileEnumerator;
import org.foldercacher.fs.FileFailure;
import org.foldercacher.stream.FileStreamer;
import org.foldercacher.stream.StreamOutcome;

/**
 * A single caching run. Directories are processed in configuration order; each
 * directory is walked with its excluded sub-trees pruned, then streamed by a
 * fixed pool sized from {@link FolderConfig#GetEffectiveThreads()}.
 *
 * <p>The run never reads a file into memory: it opens an input stream, pulls the
 * requested prefix through a reusable buffer and closes it, leaving page
 * placement to the operating system. Cancellation is cooperative: the flag is
 * polled during enumeration, before each file and between buffer reads.</p>
 *
 * <p>A blocked device read cannot be interrupted reliably, so after
 * cancellation the run waits at most {@link #CancellationGraceNanos} for its
 * workers to finish and then reports the partial result. Files that were never
 * attempted are counted neither as completed nor as failed.</p>
 *
 * <p>Instances are created by {@link CacheEngine}; obtain the outcome through
 * {@link #GetCompletion()} or {@link #Await()}.</p>
 */
public final class CacheRun
{
	/**
	 * How long the run thread waits between termination checks.
	 */
	private static final long TerminationPollMillis = 200;

	/**
	 * Maximum wait for workers after cancellation, covering stuck reads.
	 */
	private static final long CancellationGraceNanos = TimeUnit.SECONDS.toNanos(5);

	/**
	 * Minimum queue depth; keeps submission from blocking on small directories.
	 */
	private static final int MinimumQueueCapacity = 64;

	/**
	 * Bounded queue depth per worker, providing backpressure during submission.
	 */
	private static final int QueueCapacityPerThread = 32;

	/**
	 * Directories to process, read once when the run starts.
	 */
	private final CacheConfig Config;

	/**
	 * Progress sink; never null because {@link CacheEngine} substitutes {@code None}.
	 */
	private final ICacheProgressListener Listener;

	/**
	 * Walker shared across directories; instances hold no per-run state.
	 */
	private final FileEnumerator Enumerator;

	/**
	 * Streamer shared across directories; its read buffer is thread-local.
	 */
	private final FileStreamer Streamer;

	/**
	 * Completed exactly once: with a summary, or exceptionally on a runner crash.
	 */
	private final CompletableFuture<CacheSummary> Completion = new CompletableFuture<>();

	/**
	 * Cancellation flag, polled cooperatively by the walk and the workers.
	 */
	private final AtomicBoolean Cancelled = new AtomicBoolean();

	/**
	 * Guards against starting the runner thread twice.
	 */
	private final AtomicBoolean Started = new AtomicBoolean();

	/**
	 * Serializes counter updates with progress snapshots so they stay consistent.
	 */
	private final Object ProgressLock = new Object();

	/**
	 * Produces unique worker names across pools and directories.
	 */
	private final AtomicInteger WorkerIndex = new AtomicInteger();

	/**
	 * Runner thread, created unstarted so {@link #Cancel()} can win the race.
	 */
	private final Thread Runner;

	/**
	 * Creates a run without starting it. {@link CacheEngine} starts it
	 * immediately; keeping the two steps apart lets a caller cancel the run
	 * before any work begins.
	 *
	 * @param Config     Directories to cache.
	 * @param Listener   Progress sink.
	 * @param Enumerator Directory walker.
	 * @param Streamer   File reader.
	 */
	CacheRun(CacheConfig Config, ICacheProgressListener Listener, FileEnumerator Enumerator, FileStreamer Streamer)
	{
		this.Config = Config;
		this.Listener = Listener;
		this.Enumerator = Enumerator;
		this.Streamer = Streamer;
		this.Runner = Thread.ofPlatform().name("cache-run").daemon(true).unstarted(this::Execute);
	}

	/**
	 * Starts the runner thread. Calling it more than once has no effect.
	 */
	void Start()
	{
		if (Started.compareAndSet(false, true))
		{
			Runner.start();
		}
	}

	/**
	 * Requests cancellation. Running streams stop between buffer reads and
	 * pending files are skipped; the future still completes normally with a
	 * summary whose {@link CacheSummary#Cancelled()} is true.
	 */
	public void Cancel()
	{
		Cancelled.set(true);
	}

	/**
	 * Tells whether cancellation was requested.
	 *
	 * @return True once {@link #Cancel()} has been called.
	 */
	public boolean IsCancelled()
	{
		return Cancelled.get();
	}

	/**
	 * Returns a future that completes when the run finishes. The returned
	 * instance is a copy, so callers cannot complete the engine's own future.
	 *
	 * @return Future holding the run summary, or completed exceptionally if an
	 * unexpected error escaped a worker.
	 */
	public CompletableFuture<CacheSummary> GetCompletion()
	{
		return Completion.copy();
	}

	/**
	 * Blocks until the run finishes.
	 *
	 * @return The run summary; cancelled runs still return normally.
	 * @throws java.util.concurrent.CompletionException If the runner failed with
	 *                                                  an unexpected error instead of producing a summary.
	 */
	public CacheSummary Await()
	{
		return Completion.join();
	}

	/**
	 * Returns the runner thread, mainly for diagnostics and tests.
	 *
	 * @return Thread executing the run.
	 */
	public Thread GetRunnerThread()
	{
		return Runner;
	}

	/**
	 * Drives the run: one directory at a time, stopping at the first cancelled
	 * directory.
	 */
	private void Execute()
	{
		long started = System.nanoTime();
		List<FolderResult> results = new ArrayList<>();
		boolean cancelled = false;

		try
		{
			for (FolderConfig folder : Config.GetFolders())
			{
				if (Cancelled.get())
				{
					cancelled = true;
					break;
				}

				FolderResult result = RunFolder(folder);
				results.add(result);
				Notify(() -> Listener.OnFolderCompleted(folder, result));

				if (result.Cancelled())
				{
					cancelled = true;
					break;
				}
			}
		}
		catch (RuntimeException | Error error)
		{
			Completion.completeExceptionally(error);
			return;
		}

		CacheSummary summary = new CacheSummary(results, cancelled, Duration.ofNanos(System.nanoTime() - started));
		Notify(() -> Listener.OnRunCompleted(summary));
		Completion.complete(summary);
	}

	/**
	 * Enumerates and streams one directory. The folder's settings are snapshotted
	 * before the walk so that edits from the settings UI cannot change the byte
	 * budget or pool size halfway through a run.
	 *
	 * @param Folder Directory to process.
	 * @return Its final counters.
	 */
	private FolderResult RunFolder(FolderConfig Folder)
	{
		long started = System.nanoTime();
		Notify(() -> Listener.OnFolderStarted(Folder));

		int cachePercent = Folder.GetCachePercent();
		int threads = Folder.GetEffectiveThreads();

		EnumerationResult enumeration = Enumerator.Enumerate(Folder, Cancelled::get);
		List<FileEntry> entries = enumeration.Files();
		int discovered = entries.size();
		int enumerationFailures = enumeration.Failures().size();

		long plannedTotal = 0;
		for (FileEntry entry : entries)
		{
			plannedTotal += FileStreamer.CalculateBytesToRead(entry.Size(), cachePercent);
		}

		// Effectively final so the submitted tasks can capture it.
		long planned = plannedTotal;

		EmitProgress(Folder, discovered, planned, 0, enumerationFailures, 0);

		for (FileFailure failure : enumeration.Failures())
		{
			Notify(() -> Listener.OnFileFailed(Folder, failure.File(), new IOException(failure.Message())));
		}

		if (enumeration.Cancelled() || Cancelled.get())
		{
			return new FolderResult(Folder, discovered, 0, enumerationFailures, 0, planned, true, Duration.ofNanos(System.nanoTime() - started), enumeration.Failures());
		}

		AtomicInteger completed = new AtomicInteger();
		AtomicInteger failed = new AtomicInteger();
		AtomicLong bytesRead = new AtomicLong();
		List<FileFailure> streamFailures = new ArrayList<>();

		ThreadPoolExecutor pool = CreatePool(threads);
		try
		{
			for (FileEntry entry : entries)
			{
				if (Cancelled.get())
				{
					break;
				}

				pool.execute(() -> StreamEntry(Folder, entry, cachePercent, discovered, planned, enumerationFailures, completed, failed, bytesRead, streamFailures));
			}
		}
		finally
		{
			pool.shutdown();
			if (Cancelled.get())
			{
				pool.shutdownNow();
			}
		}

		AwaitPool(pool);

		List<FileFailure> failures = new ArrayList<>(enumeration.Failures());
		int completedCount;
		long bytesReadCount;
		// The pool has drained (or the grace period expired), so this snapshot sees
		// every update the workers managed to publish; afterwards nothing mutates
		// the counters and the list is handed to the result unfenced.
		synchronized (ProgressLock)
		{
			failures.addAll(streamFailures);
			completedCount = completed.get();
			bytesReadCount = bytesRead.get();
		}

		return new FolderResult(Folder, discovered, completedCount, failures.size(), bytesReadCount, planned, Cancelled.get(), Duration.ofNanos(System.nanoTime() - started), failures);
	}

	/**
	 * Streams one file and updates the shared counters. Cancelled entries exit
	 * without touching the disk.
	 */
	private void StreamEntry(FolderConfig Folder, FileEntry Entry, int CachePercent, int Discovered, long Planned, int EnumerationFailures, AtomicInteger Completed, AtomicInteger Failed, AtomicLong BytesRead, List<FileFailure> Failures)
	{
		if (Cancelled.get())
		{
			return;
		}

		CacheProgress snapshot;

		try
		{
			StreamOutcome outcome = Streamer.Stream(Entry.File(), Entry.Size(), CachePercent, Cancelled::get);

			synchronized (ProgressLock)
			{
				BytesRead.addAndGet(outcome.BytesRead());
				if (outcome.Cancelled())
				{
					Cancelled.set(true);
				}
				else
				{
					Completed.incrementAndGet();
				}

				snapshot = new CacheProgress(Folder, Discovered, Completed.get(), EnumerationFailures + Failed.get(), BytesRead.get(), Planned);
			}
		}
		catch (IOException | RuntimeException error)
		{
			FileFailure failure = FileFailure.From(Entry.File(), error);

			synchronized (ProgressLock)
			{
				Failed.incrementAndGet();
				Failures.add(failure);
				snapshot = new CacheProgress(Folder, Discovered, Completed.get(), EnumerationFailures + Failed.get(), BytesRead.get(), Planned);
			}

			Notify(() -> Listener.OnFileFailed(Folder, Entry.File(), error));
		}

		CacheProgress finalSnapshot = snapshot;
		Notify(() -> Listener.OnProgress(finalSnapshot));
	}

	/**
	 * Creates the worker pool for one directory. The bounded queue plus
	 * {@link ThreadPoolExecutor.CallerRunsPolicy} apply backpressure to the run
	 * thread instead of materialising one task per file up front.
	 */
	private ThreadPoolExecutor CreatePool(int Threads)
	{
		int capacity = Math.max(MinimumQueueCapacity, Threads * QueueCapacityPerThread);
		ThreadFactory factory = runnable ->
		{
			String name = "cache-worker-" + WorkerIndex.getAndIncrement();
			return Thread.ofPlatform().name(name).daemon(true).unstarted(runnable);
		};

		return new ThreadPoolExecutor(Threads, Threads, 0L, TimeUnit.MILLISECONDS, new LinkedBlockingQueue<>(capacity), factory, new ThreadPoolExecutor.CallerRunsPolicy());
	}

	/**
	 * Waits for the pool to drain, escalating to {@code shutdownNow} on
	 * cancellation and abandoning the wait after the grace period so a stuck
	 * device read cannot block {@link #Await()} forever.
	 */
	private void AwaitPool(ThreadPoolExecutor Pool)
	{
		boolean cancellationIssued = false;
		long deadline = 0;

		while (!Pool.isTerminated())
		{
			if (Cancelled.get() && !cancellationIssued)
			{
				Pool.shutdownNow();
				cancellationIssued = true;
				deadline = System.nanoTime() + CancellationGraceNanos;
			}

			if (cancellationIssued && System.nanoTime() - deadline >= 0)
			{
				return;
			}

			try
			{
				if (Pool.awaitTermination(TerminationPollMillis, TimeUnit.MILLISECONDS))
				{
					return;
				}
			}
			catch (InterruptedException error)
			{
				Cancelled.set(true);
				Pool.shutdownNow();
				WaitAfterInterrupt(Pool);
				Thread.currentThread().interrupt();
				return;
			}
		}
	}

	/**
	 * Finishes the cancellation grace period even though the runner thread has
	 * already been interrupted.
	 */
	private static void WaitAfterInterrupt(ThreadPoolExecutor Pool)
	{
		long deadline = System.nanoTime() + CancellationGraceNanos;

		while (!Pool.isTerminated() && System.nanoTime() - deadline < 0)
		{
			try
			{
				if (Pool.awaitTermination(TerminationPollMillis, TimeUnit.MILLISECONDS))
				{
					return;
				}
			}
			catch (InterruptedException ignored)
			{
				// Keep waiting until the grace period expires.
			}
		}
	}

	/**
	 * Publishes a progress snapshot for a directory whose workers have not
	 * started yet, so listeners can draw a 0% bar with the planned byte budget.
	 */
	private void EmitProgress(FolderConfig Folder, int Discovered, long Planned, int Completed, int Failed, long BytesRead)
	{
		CacheProgress progress = new CacheProgress(Folder, Discovered, Completed, Failed, BytesRead, Planned);
		Notify(() -> Listener.OnProgress(progress));
	}

	/**
	 * Runs a listener callback, swallowing runtime exceptions so that a broken
	 * subscriber cannot abort the run.
	 */
	private void Notify(Runnable Callback)
	{
		try
		{
			Callback.run();
		}
		catch (RuntimeException ignored)
		{
			// Listener failures are non-fatal by contract (see ICacheProgressListener).
		}
	}
}

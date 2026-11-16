package org.foldercacher.engine;

import org.foldercacher.config.CacheConfig;
import org.foldercacher.fs.FileEnumerator;
import org.foldercacher.stream.FileStreamer;

/**
 * Public entry point of the caching backend. Starting a run is non-blocking:
 * the returned {@link CacheRun} owns a runner thread, reports progress through
 * an {@link ICacheProgressListener} and exposes a future for the final
 * {@link CacheSummary}.
 *
 * <p>Usage:</p>
 * <pre>
 * CacheEngine engine = new CacheEngine();
 * CacheSummary summary = engine.Run(store.Load(), listener);
 * </pre>
 *
 * <p>The engine performs no caching of its own; it only reads file prefixes so
 * the operating system can decide what to keep in its page cache.</p>
 */
public final class CacheEngine
{
	/**
	 * Directory walker handed to every run; stateless and safe to reuse.
	 */
	private final FileEnumerator Enumerator;

	/**
	 * File reader handed to every run; its buffer is per-thread, not per-run.
	 */
	private final FileStreamer Streamer;

	/**
	 * Creates an engine with the default directory walker and a 1 MiB buffered
	 * streamer.
	 */
	public CacheEngine()
	{
		this(new FileEnumerator(), new FileStreamer());
	}

	/**
	 * Creates an engine with custom collaborators, which tests use to shrink the
	 * read buffer.
	 *
	 * @param Enumerator Directory walker; must not be null.
	 * @param Streamer   File reader; must not be null.
	 */
	public CacheEngine(FileEnumerator Enumerator, FileStreamer Streamer)
	{
		if (Enumerator == null)
		{
			throw new IllegalArgumentException("Enumerator must not be null");
		}

		if (Streamer == null)
		{
			throw new IllegalArgumentException("Streamer must not be null");
		}

		this.Enumerator = Enumerator;
		this.Streamer = Streamer;
	}

	/**
	 * Starts a run without progress reporting.
	 *
	 * @param Config Directories to cache.
	 * @return Handle for the running job.
	 */
	public CacheRun Start(CacheConfig Config)
	{
		return Start(Config, ICacheProgressListener.None);
	}

	/**
	 * Starts a run.
	 *
	 * @param Config   Directories to cache; must not be null.
	 * @param Listener Progress sink; must not be null, use
	 *                 {@link ICacheProgressListener#None} for silence.
	 * @return Handle for the running job.
	 */
	public CacheRun Start(CacheConfig Config, ICacheProgressListener Listener)
	{
		if (Config == null)
		{
			throw new IllegalArgumentException("Config must not be null");
		}

		if (Listener == null)
		{
			throw new IllegalArgumentException("Listener must not be null");
		}

		CacheRun run = new CacheRun(Config, Listener, Enumerator, Streamer);
		run.Start();

		return run;
	}

	/**
	 * Runs to completion on the calling thread.
	 *
	 * @param Config   Directories to cache; must not be null.
	 * @param Listener Progress sink; must not be null.
	 * @return The run summary.
	 */
	public CacheSummary Run(CacheConfig Config, ICacheProgressListener Listener)
	{
		return Start(Config, Listener).Await();
	}
}

package org.foldercacher.engine;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import org.foldercacher.config.CacheConfig;
import org.foldercacher.config.FolderConfig;
import org.foldercacher.fs.FileEnumerator;
import org.foldercacher.stream.FileStreamer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class CacheEngineTest
{
	@TempDir
	Path Root;

	private Path Excluded;

	@BeforeEach
	void CreateTree() throws IOException
	{
		Excluded = Root.resolve("skip");
		Files.createDirectories(Excluded);
		Files.createDirectories(Root.resolve("sub"));

		Files.write(Root.resolve("a.bin"), new byte[100]);
		Files.write(Root.resolve("sub").resolve("b.bin"), new byte[200]);
		Files.write(Excluded.resolve("c.bin"), new byte[300]);
	}

	@Test
	void StreamsConfiguredShareAndSkipsExcludedTree()
	{
		CollectingListener listener = new CollectingListener();
		CacheSummary summary = Engine().Run(Config(50, 2), listener);

		assertFalse(summary.Cancelled());
		assertEquals(2, summary.GetFilesCompleted());
		assertEquals(150, summary.GetBytesRead());
		assertEquals(150, summary.GetBytesPlanned());
		assertEquals(0, summary.GetFilesFailed());
		assertEquals(1, summary.Folders().size());
		assertEquals(1, listener.Started.size());
		assertEquals(1, listener.Completed.size());
		assertEquals(1, listener.RunCompleted.size());
		assertFalse(listener.Progress.isEmpty());
	}

	@Test
	void ZeroPercentScansWithoutReading()
	{
		CacheSummary summary = Engine().Run(Config(0, 0), ICacheProgressListener.None);

		assertEquals(2, summary.GetFilesCompleted());
		assertEquals(0, summary.GetBytesRead());
	}

	@Test
	void CancellingBeforeStartYieldsCancelledSummary()
	{
		CacheRun run = new CacheRun(Config(100, 1), ICacheProgressListener.None, new FileEnumerator(), new FileStreamer(8));
		run.Cancel();
		run.Start();

		CacheSummary summary = run.Await();

		assertTrue(summary.Cancelled());
		assertEquals(0, summary.GetBytesRead());
		assertTrue(summary.Folders().isEmpty());
	}

	@Test
	void MissingDirectoryIsReportedNotThrown()
	{
		CacheConfig config = new CacheConfig();
		config.AddFolder(new FolderConfig(Root.resolve("missing").toString(), 100, 1, null));

		CacheSummary summary = Engine().Run(config, ICacheProgressListener.None);

		assertEquals(1, summary.GetFilesFailed());
		assertTrue(summary.Folders().get(0).HasFailures());
		assertFalse(summary.Cancelled());
	}

	@Test
	void ListenerExceptionsDoNotAbortTheRun()
	{
		ICacheProgressListener throwing = new ICacheProgressListener()
		{
			@Override
			public void OnProgress(CacheProgress Progress)
			{
				throw new IllegalStateException("listener bug");
			}
		};

		CacheSummary summary = Engine().Run(Config(100, 2), throwing);

		assertEquals(2, summary.GetFilesCompleted());
	}

	@Test
	void ZeroByteFilesCompleteWithoutReading()
	{
		try
		{
			Files.write(Root.resolve("empty.bin"), new byte[0]);
		}
		catch (IOException error)
		{
			fail(error);
		}

		CacheSummary summary = Engine().Run(Config(100, 1), ICacheProgressListener.None);

		assertEquals(3, summary.GetFilesCompleted());
		assertEquals(300, summary.GetBytesRead());
		assertFalse(summary.HasFailures());
	}

	@Test
	void EmptyConfigurationCompletesImmediately()
	{
		CacheSummary summary = Engine().Run(new CacheConfig(), ICacheProgressListener.None);

		assertTrue(summary.Folders().isEmpty());
		assertFalse(summary.Cancelled());
		assertEquals(0, summary.GetBytesRead());
	}

	@Test
	void RejectsNullArguments()
	{
		CacheEngine engine = Engine();

		assertThrows(IllegalArgumentException.class, () -> engine.Start(null));
		assertThrows(IllegalArgumentException.class, () -> engine.Start(new CacheConfig(), null));
	}

	private CacheEngine Engine()
	{
		return new CacheEngine(new FileEnumerator(), new FileStreamer(8));
	}

	private CacheConfig Config(int CachePercent, int Threads)
	{
		CacheConfig config = new CacheConfig();
		config.AddFolder(new FolderConfig(Root.toString(), CachePercent, Threads, List.of(Excluded.toString())));

		return config;
	}

	private static final class CollectingListener implements ICacheProgressListener
	{
		private final List<FolderConfig> Started = new CopyOnWriteArrayList<>();
		private final List<FolderResult> Completed = new CopyOnWriteArrayList<>();
		private final List<CacheProgress> Progress = new CopyOnWriteArrayList<>();
		private final List<CacheSummary> RunCompleted = new CopyOnWriteArrayList<>();

		@Override
		public void OnFolderStarted(FolderConfig Folder)
		{
			Started.add(Folder);
		}

		@Override
		public void OnProgress(CacheProgress Snapshot)
		{
			Progress.add(Snapshot);
		}

		@Override
		public void OnFolderCompleted(FolderConfig Folder, FolderResult Result)
		{
			Completed.add(Result);
		}

		@Override
		public void OnRunCompleted(CacheSummary Summary)
		{
			RunCompleted.add(Summary);
		}
	}
}

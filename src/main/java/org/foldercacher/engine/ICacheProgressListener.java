package org.foldercacher.engine;

import java.nio.file.Path;

import org.foldercacher.config.FolderConfig;

/**
 * Receives progress and failures while a run is in flight. All methods are
 * optional so the UI can subscribe only to what it renders.
 *
 * <p>Callbacks are invoked from the run thread and from worker threads; an
 * implementation that touches JavaFX must marshal to the application thread
 * itself. A callback that throws a runtime exception is ignored so a rendering
 * bug cannot abort a cache run.</p>
 */
public interface ICacheProgressListener
{
	/**
	 * No-op listener for callers that want to run without reporting progress.
	 */
	ICacheProgressListener None = new ICacheProgressListener()
	{
	};

	/**
	 * Called once per directory before its walk starts.
	 *
	 * @param Folder Directory that is about to be scanned.
	 */
	default void OnFolderStarted(FolderConfig Folder)
	{
	}

	/**
	 * Called after the directory walk and after every streamed file.
	 *
	 * @param Progress Immutable snapshot of the directory's counters.
	 */
	default void OnProgress(CacheProgress Progress)
	{
	}

	/**
	 * Called when one file could not be opened, sized or read.
	 *
	 * @param Folder Directory the file belongs to.
	 * @param File   File that failed.
	 * @param Error  Reason reported by the streamer.
	 */
	default void OnFileFailed(FolderConfig Folder, Path File, Exception Error)
	{
	}

	/**
	 * Called once per directory after its workers finish.
	 *
	 * @param Folder Directory that finished.
	 * @param Result Its final counters and failure list.
	 */
	default void OnFolderCompleted(FolderConfig Folder, FolderResult Result)
	{
	}

	/**
	 * Called once when the whole run finishes, including cancelled runs.
	 *
	 * @param Summary Aggregate outcome across all directories.
	 */
	default void OnRunCompleted(CacheSummary Summary)
	{
	}
}

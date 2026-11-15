package org.foldercacher.engine;

import java.time.Duration;
import java.util.List;

/**
 * Outcome of a whole caching run across every configured directory.
 *
 * @param Folders   Per-directory results, in configuration order.
 * @param Cancelled True when the run stopped before all directories finished.
 * @param Elapsed   Wall-clock time spent on the run.
 */
public record CacheSummary(List<FolderResult> Folders, boolean Cancelled, Duration Elapsed)
{
	/**
	 * Takes an immutable snapshot of the per-directory results.
	 */
	public CacheSummary
	{
		Folders = Folders == null ? List.of() : List.copyOf(Folders);
	}

	/**
	 * Sums the bytes read across all directories.
	 *
	 * @return Total bytes pulled from disk.
	 */
	public long GetBytesRead()
	{
		long total = 0;
		for (FolderResult folder : Folders)
		{
			total += folder.BytesRead();
		}

		return total;
	}

	/**
	 * Sums the bytes the run intended to read across all directories.
	 *
	 * @return Total planned bytes.
	 */
	public long GetBytesPlanned()
	{
		long total = 0;
		for (FolderResult folder : Folders)
		{
			total += folder.BytesPlanned();
		}

		return total;
	}

	/**
	 * Sums the successfully streamed files across all directories.
	 *
	 * @return Number of completed files.
	 */
	public int GetFilesCompleted()
	{
		int total = 0;
		for (FolderResult folder : Folders)
		{
			total += folder.FilesCompleted();
		}

		return total;
	}

	/**
	 * Sums the failures across all directories.
	 *
	 * @return Number of failed files and directories.
	 */
	public int GetFilesFailed()
	{
		int total = 0;
		for (FolderResult folder : Folders)
		{
			total += folder.FilesFailed();
		}

		return total;
	}

	/**
	 * Tells whether the run had any failure.
	 *
	 * @return True when at least one path failed.
	 */
	public boolean HasFailures()
	{
		return GetFilesFailed() > 0;
	}
}

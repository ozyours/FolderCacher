package org.foldercacher.engine;

import java.time.Duration;
import java.util.List;

import org.foldercacher.config.FolderConfig;
import org.foldercacher.fs.FileFailure;

/**
 * Outcome of caching one configured directory.
 *
 * <p>On a cancelled run, files that were never attempted are counted neither as
 * completed nor as failed; {@code FilesDiscovered} remains the full count found
 * by the walk.</p>
 *
 * @param Folder          Directory this result belongs to.
 * @param FilesDiscovered Files found by the directory walk.
 * @param FilesCompleted  Files streamed successfully.
 * @param FilesFailed     Stream failures plus enumeration failures.
 * @param BytesRead       Bytes actually pulled from disk.
 * @param BytesPlanned    Bytes the run intended to read.
 * @param Cancelled       True when the directory stopped because the run was cancelled.
 * @param Elapsed         Wall-clock time spent on this directory.
 * @param Failures        Individual failures, suitable for a log or details view.
 */
public record FolderResult(FolderConfig Folder, int FilesDiscovered, int FilesCompleted, int FilesFailed,
                           long BytesRead, long BytesPlanned, boolean Cancelled, Duration Elapsed,
                           List<FileFailure> Failures)
{
	/**
	 * Takes an immutable snapshot of the failure list.
	 */
	public FolderResult
	{
		Failures = Failures == null ? List.of() : List.copyOf(Failures);
	}

	/**
	 * Tells whether anything went wrong while processing this directory.
	 *
	 * @return True when at least one file or directory failed.
	 */
	public boolean HasFailures()
	{
		return !Failures.isEmpty();
	}
}

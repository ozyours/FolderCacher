package org.foldercacher.engine;

import java.util.List;

import org.foldercacher.config.FolderConfig;

/**
 * Immutable progress snapshot for one configured directory. The engine emits a
 * fresh instance after every streamed file, so listeners can render progress
 * without sharing mutable counters.
 *
 * @param Folder          Directory this snapshot belongs to.
 * @param FilesDiscovered Number of files found by the directory walk.
 * @param FilesCompleted  Files streamed successfully so far.
 * @param FilesFailed     Files or directories that failed so far.
 * @param BytesRead       Bytes pulled from disk so far.
 * @param BytesPlanned    Total bytes the run intends to read for this directory.
 */
public record CacheProgress(FolderConfig Folder, int FilesDiscovered, int FilesCompleted, int FilesFailed,
                            long BytesRead, long BytesPlanned)
{
	/**
	 * Returns overall completion as a fraction.
	 *
	 * @return Value in the range 0..1, based on bytes when a byte budget exists
	 * and on file counts otherwise.
	 */
	public double GetFraction()
	{
		double fraction;

		if (BytesPlanned > 0)
		{
			fraction = (double) BytesRead / BytesPlanned;
		}
		else if (FilesDiscovered > 0)
		{
			fraction = (double) FilesCompleted / FilesDiscovered;
		}
		else
		{
			fraction = 1.0;
		}

		return Math.clamp(fraction, 0.0, 1.0);
	}

	/**
	 * Returns overall completion as a percentage.
	 *
	 * @return Value in the range 0..100.
	 */
	public double GetPercentComplete()
	{
		return GetFraction() * 100.0;
	}
}

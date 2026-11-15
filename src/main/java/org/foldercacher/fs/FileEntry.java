package org.foldercacher.fs;

import java.nio.file.Path;

/**
 * One regular file discovered by {@link FileEnumerator}. The size is captured
 * during the directory walk so the engine can compute the byte budget without a
 * second stat call per file.
 *
 * @param File Absolute path of the discovered file.
 * @param Size File size in bytes at discovery time.
 */
public record FileEntry(Path File, long Size)
{
	/**
	 * Validates the entry.
	 *
	 * @throws IllegalArgumentException If the path is null or the size is negative.
	 */
	public FileEntry
	{
		if (File == null)
		{
			throw new IllegalArgumentException("File must not be null");
		}

		if (Size < 0)
		{
			throw new IllegalArgumentException("Size must not be negative but was " + Size);
		}
	}
}

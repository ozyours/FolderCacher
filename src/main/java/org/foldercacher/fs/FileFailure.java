package org.foldercacher.fs;

import java.nio.file.Path;

/**
 * A file or directory that could not be processed, together with a message
 * suitable for a log or the run summary. Failures are collected instead of
 * aborting a run, because a single locked file should not stop the remaining
 * files from being warmed.
 *
 * @param File    Path that failed.
 * @param Message Description of the problem.
 */
public record FileFailure(Path File, String Message)
{
	/**
	 * Creates a failure from any exception.
	 *
	 * @param File  Path that failed.
	 * @param Error Exception raised while enumerating or streaming it.
	 * @return Failure holding the exception's class and message.
	 */
	public static FileFailure From(Path File, Exception Error)
	{
		String message = Error.getMessage();
		if (message == null || message.isBlank())
		{
			message = Error.getClass().getSimpleName();
		}

		return new FileFailure(File, message);
	}
}

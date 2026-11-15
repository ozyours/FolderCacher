package org.foldercacher.config;

/**
 * Raised when the on-disk configuration cannot be read, parsed, validated or
 * written. It is unchecked so that callers (settings UI, startup code) can
 * surface the message without threading checked exceptions through every layer.
 */
public class ConfigException extends RuntimeException
{
	/**
	 * Creates an exception with a human-readable description of the failure.
	 *
	 * @param Message Description of what went wrong and, where possible, which
	 *                file or entry caused it.
	 */
	public ConfigException(String Message)
	{
		super(Message);
	}

	/**
	 * Creates an exception that keeps the underlying cause for logging.
	 *
	 * @param Message Description of what went wrong.
	 * @param Cause   The original failure (typically an {@code IOException} or
	 *                a JSON parse error).
	 */
	public ConfigException(String Message, Throwable Cause)
	{
		super(Message, Cause);
	}
}

package org.foldercacher.stream;

/**
 * Result of streaming one file.
 *
 * @param BytesRead Number of bytes actually pulled from the file.
 * @param Cancelled True when streaming stopped early because the run was cancelled.
 */
public record StreamOutcome(long BytesRead, boolean Cancelled)
{
}

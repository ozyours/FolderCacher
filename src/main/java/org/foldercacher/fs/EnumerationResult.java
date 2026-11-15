package org.foldercacher.fs;

import java.util.List;

/**
 * Outcome of one directory walk.
 *
 * @param Files      Regular files discovered, in traversal order.
 * @param Failures   Directories and files that could not be visited.
 * @param Cancelled  True when the walk stopped early because the run was cancelled.
 */
public record EnumerationResult(List<FileEntry> Files, List<FileFailure> Failures, boolean Cancelled)
{
	/**
	 * Takes immutable snapshots of both lists.
	 */
	public EnumerationResult
	{
		Files = Files == null ? List.of() : List.copyOf(Files);
		Failures = Failures == null ? List.of() : List.copyOf(Failures);
	}
}

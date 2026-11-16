package org.foldercacher.fs;

import java.io.IOException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;

import org.foldercacher.config.FolderConfig;

/**
 * Walks a configured directory and collects the regular files that are not
 * inside an excluded sub-directory. Excluded directories are pruned in
 * {@code preVisitDirectory}, so their contents are never listed.
 *
 * <p>Symbolic links are not followed (the default {@code walkFileTree}
 * behaviour), which avoids cycles and keeps the walk inside the configured
 * tree. Visit failures are recorded and the walk continues.</p>
 */
public final class FileEnumerator
{
	/**
	 * Enumerates the directory described by a folder configuration.
	 *
	 * @param Config    Folder entry supplying the base directory and excludes.
	 * @param Cancelled Polled during the walk; returning true stops it early.
	 * @return Discovered files, visit failures and whether the walk was cancelled.
	 */
	public EnumerationResult Enumerate(FolderConfig Config, BooleanSupplier Cancelled)
	{
		if (Config == null)
		{
			throw new IllegalArgumentException("Config must not be null");
		}

		if (Cancelled == null)
		{
			throw new IllegalArgumentException("Cancelled must not be null");
		}

		Path root;
		try
		{
			root = Config.GetDirPath();
		}
		catch (IllegalStateException error)
		{
			return new EnumerationResult(List.of(), List.of(new FileFailure(Path.of("."), "Folder config has no directory")), false);
		}

		List<Path> excludes = new ArrayList<>();
		for (String exclude : Config.GetExcludeDir())
		{
			excludes.add(Path.of(exclude));
		}

		return Enumerate(root, excludes, Cancelled);
	}

	/**
	 * Enumerates a directory without a folder configuration. Useful for the
	 * settings UI's directory preview. Relative inputs are resolved against the
	 * working directory and normalized so they compare correctly with walked
	 * paths.
	 *
	 * @param Dir        Directory to walk.
	 * @param ExcludeDir Sub-directories to skip; may be null or empty.
	 * @param Cancelled  Polled during the walk; returning true stops it early.
	 * @return Discovered files, visit failures and whether the walk was cancelled.
	 */
	public EnumerationResult Enumerate(Path Dir, List<Path> ExcludeDir, BooleanSupplier Cancelled)
	{
		if (Dir == null)
		{
			throw new IllegalArgumentException("Dir must not be null");
		}

		if (Cancelled == null)
		{
			throw new IllegalArgumentException("Cancelled must not be null");
		}

		Path root = Dir.toAbsolutePath().normalize();
		List<Path> excludes = new ArrayList<>();
		if (ExcludeDir != null)
		{
			for (Path exclude : ExcludeDir)
			{
				if (exclude != null)
				{
					excludes.add(exclude.toAbsolutePath().normalize());
				}
			}
		}

		Visitor visitor = new Visitor(root, excludes, Cancelled);

		if (Cancelled.getAsBoolean())
		{
			return new EnumerationResult(List.of(), List.of(), true);
		}

		if (!Files.isDirectory(root))
		{
			visitor.Failures.add(new FileFailure(root, "Directory does not exist or is not a directory"));
			return visitor.ToResult(false);
		}

		try
		{
			Files.walkFileTree(root, visitor);
		}
		catch (IOException error)
		{
			visitor.Failures.add(FileFailure.From(root, error));
		}

		return visitor.ToResult(visitor.Cancelled);
	}

	/**
	 * File visitor that prunes excluded directories and accumulates results.
	 * Implemented as a named class because the counters must be shared across
	 * the visitor callbacks.
	 */
	private static final class Visitor extends SimpleFileVisitor<Path>
	{
		/**
		 * Regular files accepted by the walk.
		 */
		private final List<FileEntry> Files = new ArrayList<>();

		/**
		 * Directories and files that could not be visited.
		 */
		private final List<FileFailure> Failures = new ArrayList<>();

		/**
		 * Normalized excluded directories.
		 */
		private final List<Path> Excludes;

		/**
		 * Run-level cancellation flag.
		 */
		private final BooleanSupplier CancelledSupplier;

		/**
		 * Root of the current walk, never pruned by its own exclude list.
		 */
		private final Path Root;

		/**
		 * Set when the walk stopped because the run was cancelled.
		 */
		private boolean Cancelled;

		private Visitor(Path Root, List<Path> Excludes, BooleanSupplier CancelledSupplier)
		{
			this.Root = Root;
			this.Excludes = Excludes;
			this.CancelledSupplier = CancelledSupplier;
		}

		@Override
		public FileVisitResult preVisitDirectory(Path Dir, BasicFileAttributes Attributes)
		{
			if (CancelledSupplier.getAsBoolean())
			{
				Cancelled = true;
				return FileVisitResult.TERMINATE;
			}

			if (!Dir.equals(Root) && IsExcluded(Dir))
			{
				return FileVisitResult.SKIP_SUBTREE;
			}

			return FileVisitResult.CONTINUE;
		}

		@Override
		public FileVisitResult visitFile(Path File, BasicFileAttributes Attributes)
		{
			if (CancelledSupplier.getAsBoolean())
			{
				Cancelled = true;
				return FileVisitResult.TERMINATE;
			}

			if (Attributes.isRegularFile())
			{
				Files.add(new FileEntry(File, Attributes.size()));
			}

			return FileVisitResult.CONTINUE;
		}

		@Override
		public FileVisitResult visitFileFailed(Path File, IOException Error)
		{
			// Keep walking: a single locked or vanishing file must not cost the
			// remaining files their chance to be warmed.
			Failures.add(FileFailure.From(File, Error));
			return FileVisitResult.CONTINUE;
		}

		/**
		 * Tests whether a directory equals or sits below an excluded directory.
		 * Matching is purely syntactic on normalized paths, mirroring the config
		 * layer, so an exclude that is not an ancestor of the walk root simply
		 * never matches.
		 */
		private boolean IsExcluded(Path Dir)
		{
			for (Path exclude : Excludes)
			{
				if (Dir.equals(exclude) || Dir.startsWith(exclude))
				{
					return true;
				}
			}

			return false;
		}

		/**
		 * Packs the accumulated lists into an immutable result.
		 *
		 * @param Cancelled Whether the walk stopped early.
		 * @return Snapshot of the discovered files and failures.
		 */
		private EnumerationResult ToResult(boolean Cancelled)
		{
			return new EnumerationResult(Files, Failures, Cancelled);
		}
	}
}

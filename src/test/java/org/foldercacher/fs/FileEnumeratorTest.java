package org.foldercacher.fs;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.foldercacher.config.FolderConfig;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class FileEnumeratorTest
{
	@TempDir
	Path Root;

	private Path Excluded;
	private Path NestedExcluded;

	@BeforeEach
	void CreateTree() throws IOException
	{
		Excluded = Root.resolve("excluded");
		NestedExcluded = Excluded.resolve("nested");
		Files.createDirectories(NestedExcluded);
		Files.createDirectories(Root.resolve("included").resolve("deeper"));

		Files.write(Root.resolve("a.bin"), new byte[10]);
		Files.write(Root.resolve("included").resolve("b.bin"), new byte[20]);
		Files.write(Root.resolve("included").resolve("deeper").resolve("c.bin"), new byte[30]);
		Files.write(Excluded.resolve("d.bin"), new byte[40]);
		Files.write(NestedExcluded.resolve("e.bin"), new byte[50]);
	}

	@Test
	void SkipsExcludedSubtree()
	{
		FolderConfig config = new FolderConfig(Root.toString(), 100, 1, List.of(Excluded.toString()));
		EnumerationResult result = new FileEnumerator().Enumerate(config, () -> false);

		List<String> names = result.Files().stream().map(entry -> entry.File().getFileName().toString()).toList();

		assertEquals(List.of("a.bin", "b.bin", "c.bin"), names);
		assertTrue(result.Failures().isEmpty());
		assertFalse(result.Cancelled());
	}

	@Test
	void CapturesFileSizes()
	{
		FolderConfig config = new FolderConfig(Root.toString(), 100, 1, List.of(Excluded.toString()));
		EnumerationResult result = new FileEnumerator().Enumerate(config, () -> false);

		assertTrue(result.Files().stream().allMatch(entry -> entry.Size() == 10 || entry.Size() == 20 || entry.Size() == 30));
	}

	@Test
	void ExcludingNestedDirectoryOnlyRemovesThatBranch()
	{
		FolderConfig config = new FolderConfig(Root.toString(), 100, 1, List.of(NestedExcluded.toString()));
		EnumerationResult result = new FileEnumerator().Enumerate(config, () -> false);

		List<String> names = result.Files().stream().map(entry -> entry.File().getFileName().toString()).toList();

		assertTrue(names.contains("d.bin"));
		assertFalse(names.contains("e.bin"));
	}

	@Test
	void MissingDirectoryIsReportedAsFailure()
	{
		Path missing = Root.resolve("does-not-exist");
		FolderConfig config = new FolderConfig(missing.toString(), 100, 1, null);

		EnumerationResult result = new FileEnumerator().Enumerate(config, () -> false);

		assertTrue(result.Files().isEmpty());
		assertEquals(1, result.Failures().size());
		assertEquals(missing, result.Failures().get(0).File());
	}

	@Test
	void CancellationStopsTheWalk()
	{
		FolderConfig config = new FolderConfig(Root.toString(), 100, 1, null);

		EnumerationResult result = new FileEnumerator().Enumerate(config, () -> true);

		assertTrue(result.Cancelled());
		assertTrue(result.Files().isEmpty());
	}
}

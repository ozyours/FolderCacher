package org.foldercacher.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ConfigStoreTest
{
	@TempDir
	Path Temp;

	@Test
	void SaveAndLoadRoundTrip() throws IOException
	{
		Path file = Temp.resolve("nested").resolve("config.json");
		ConfigStore store = new ConfigStore(file);
		CacheConfig config = new CacheConfig();
		config.AddFolder(new FolderConfig(Temp.toString(), 40, 2, List.of(Temp.resolve("skip").toString())));

		store.Save(config);
		CacheConfig loaded = store.Load();

		assertTrue(Files.exists(file));
		try (var entries = Files.list(file.getParent()))
		{
			assertFalse(entries.anyMatch(path -> path.getFileName().toString().endsWith(".tmp")));
		}
		assertEquals(1, loaded.GetFolders().size());
		assertEquals(40, loaded.GetFolders().get(0).GetCachePercent());
		assertEquals(List.of(Temp.resolve("skip").normalize().toString()), loaded.GetFolders().get(0).GetExcludeDir());
	}

	@Test
	void MissingFileYieldsEmptyConfiguration()
	{
		ConfigStore store = new ConfigStore(Temp.resolve("absent.json"));

		assertTrue(store.Load().IsEmpty());
	}

	@Test
	void BlankFileYieldsEmptyConfiguration() throws IOException
	{
		Path file = Temp.resolve("blank.json");
		Files.writeString(file, "   \n");
		ConfigStore store = new ConfigStore(file);

		assertTrue(store.Load().IsEmpty());
	}

	@Test
	void MalformedJsonIsReported() throws IOException
	{
		Path file = Temp.resolve("broken.json");
		Files.writeString(file, "[{\"Dir\": \"x\"");
		ConfigStore store = new ConfigStore(file);

		ConfigException error = assertThrows(ConfigException.class, store::Load);
		assertTrue(error.getMessage().contains(file.toString()));
	}

	@Test
	void JsonObjectInsteadOfArrayIsReported() throws IOException
	{
		Path file = Temp.resolve("object.json");
		Files.writeString(file, "{\"Dir\": \"x\"}");
		ConfigStore store = new ConfigStore(file);

		assertThrows(ConfigException.class, store::Load);
	}

	@Test
	void GetConfigFileReturnsBoundPath()
	{
		Path file = Temp.resolve("config.json");

		assertEquals(file, new ConfigStore(file).GetConfigFile());
	}

	@Test
	void DefaultConfigFileSitsInApplicationDataDirectory()
	{
		Path file = AppPaths.GetConfigFile();

		assertTrue(file.isAbsolute());
		assertEquals("config.json", file.getFileName().toString());
		assertEquals(AppPaths.GetConfigDirectory(), file.getParent());
	}
}

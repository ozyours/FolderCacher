package org.foldercacher.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;

import org.json.JSONArray;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class CacheConfigTest
{
	@TempDir
	Path Temp;

	@Test
	void SerializesOneObjectPerFolder()
	{
		CacheConfig config = new CacheConfig();
		config.AddFolder(new FolderConfig(Temp.toString(), 50, 8, null));
		config.AddFolder(new FolderConfig(Temp.resolve("second").toString(), 100, 0, null));

		JSONArray json = config.ToJson();

		assertEquals(2, json.length());
		assertTrue(json.get(0) instanceof org.json.JSONObject);
		assertEquals(Temp.resolve("second").normalize().toString(), json.getJSONObject(1).getString(FolderConfig.KeyDir));
	}

	@Test
	void NullOrEmptyJsonYieldsEmptyConfiguration()
	{
		assertTrue(CacheConfig.FromJson(null).IsEmpty());
		assertTrue(CacheConfig.FromJson(new JSONArray()).IsEmpty());
	}

	@Test
	void RoundTripPreservesOrder()
	{
		CacheConfig config = new CacheConfig();
		config.AddFolder(new FolderConfig(Temp.toString(), 25, 2, null));
		config.AddFolder(new FolderConfig(Temp.resolve("b").toString(), 75, 4, null));

		CacheConfig parsed = CacheConfig.FromJson(config.ToJson());

		assertEquals(2, parsed.GetFolders().size());
		assertEquals(25, parsed.GetFolders().get(0).GetCachePercent());
		assertEquals(75, parsed.GetFolders().get(1).GetCachePercent());
	}

	@Test
	void RejectsNonObjectEntryWithIndex()
	{
		JSONArray json = new JSONArray().put("not-an-object");

		ConfigException error = assertThrows(ConfigException.class, () -> CacheConfig.FromJson(json));

		assertTrue(error.getMessage().contains("index 0"));
	}

	@Test
	void RejectsInvalidEntryWithIndex()
	{
		JSONArray json = new JSONArray().put(new org.json.JSONObject().put(FolderConfig.KeyDir, "relative"));

		ConfigException error = assertThrows(ConfigException.class, () -> CacheConfig.FromJson(json));

		assertTrue(error.getMessage().contains("index 0"));
	}

	@Test
	void RemoveFolderUpdatesConfiguration()
	{
		FolderConfig folder = new FolderConfig(Temp.toString(), 100, 1, null);
		CacheConfig config = new CacheConfig();
		config.AddFolder(folder);

		assertTrue(config.RemoveFolder(folder));
		assertFalse(config.RemoveFolder(folder));
		assertTrue(config.IsEmpty());
	}
}

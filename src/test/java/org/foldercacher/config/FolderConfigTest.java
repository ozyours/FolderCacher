package org.foldercacher.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.List;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class FolderConfigTest
{
	@TempDir
	Path Temp;

	@Test
	void JsonRoundTripPreservesFields()
	{
		Path base = Temp.resolve("base");
		Path excluded = base.resolve("excluded");
		FolderConfig original = new FolderConfig(base.toString(), 50, 8, List.of(excluded.toString()));

		JSONObject json = original.ToJson();
		assertEquals(base.normalize().toString(), json.getString(FolderConfig.KeyDir));
		assertEquals(50, json.getInt(FolderConfig.KeyCachePercent));
		assertEquals(8, json.getInt(FolderConfig.KeyThreads));
		assertEquals(1, json.getJSONArray(FolderConfig.KeyExcludeDir).length());

		FolderConfig parsed = FolderConfig.FromJson(json);
		assertEquals(original.GetDir(), parsed.GetDir());
		assertEquals(50, parsed.GetCachePercent());
		assertEquals(8, parsed.GetThreads());
		assertEquals(List.of(excluded.normalize().toString()), parsed.GetExcludeDir());
	}

	@Test
	void MissingOptionalFieldsUseDefaults()
	{
		JSONObject json = new JSONObject().put(FolderConfig.KeyDir, Temp.toString());

		FolderConfig parsed = FolderConfig.FromJson(json);

		assertEquals(FolderConfig.DefaultCachePercent, parsed.GetCachePercent());
		assertEquals(FolderConfig.DefaultThreads, parsed.GetThreads());
		assertTrue(parsed.GetExcludeDir().isEmpty());
	}

	@Test
	void ThreadsZeroResolvesToProcessorCount()
	{
		FolderConfig config = new FolderConfig(Temp.toString(), 100, 0, null);

		assertEquals(Math.max(1, Runtime.getRuntime().availableProcessors()), config.GetEffectiveThreads());
		assertEquals(6, new FolderConfig(Temp.toString(), 100, 6, null).GetEffectiveThreads());
	}

	@Test
	void RejectsRelativeAndBlankDirectories()
	{
		FolderConfig config = new FolderConfig();

		assertThrows(IllegalArgumentException.class, () -> config.SetDir("relative\\path"));
		assertThrows(IllegalArgumentException.class, () -> config.SetDir("  "));
		assertThrows(IllegalStateException.class, config::GetDirPath);
	}

	@Test
	void RejectsOutOfRangeCachePercent()
	{
		FolderConfig config = new FolderConfig(Temp.toString(), 100, 1, null);

		assertThrows(IllegalArgumentException.class, () -> config.SetCachePercent(-1));
		assertThrows(IllegalArgumentException.class, () -> config.SetCachePercent(101));
	}

	@Test
	void RejectsOutOfRangeThreads()
	{
		FolderConfig config = new FolderConfig(Temp.toString(), 100, 1, null);

		assertThrows(IllegalArgumentException.class, () -> config.SetThreads(-1));
		assertThrows(IllegalArgumentException.class, () -> config.SetThreads(FolderConfig.MaxThreads + 1));

		config.SetThreads(FolderConfig.MaxThreads);
		assertEquals(FolderConfig.MaxThreads, config.GetThreads());
	}

	@Test
	void ExcludeDirectoriesAreNormalizedAndDeduplicated()
	{
		FolderConfig config = new FolderConfig(Temp.toString(), 100, 1, null);
		String excluded = Temp.resolve("excluded").toString();

		config.AddExcludeDir(excluded);
		config.AddExcludeDir(excluded);
		config.AddExcludeDir(Temp.resolve("other").toString());

		assertEquals(2, config.GetExcludeDir().size());

		config.RemoveExcludeDir(excluded);
		assertEquals(1, config.GetExcludeDir().size());
	}

	@Test
	void FromJsonRejectsMissingDirectory()
	{
		assertThrows(ConfigException.class, () -> FolderConfig.FromJson(new JSONObject()));
	}

	@Test
	void FromJsonRejectsInvalidValues()
	{
		JSONObject json = new JSONObject()
			.put(FolderConfig.KeyDir, Temp.toString())
			.put(FolderConfig.KeyCachePercent, 150);

		assertThrows(ConfigException.class, () -> FolderConfig.FromJson(json));
	}

	@Test
	void FromJsonRejectsWrongTypesInsteadOfCoercing()
	{
		JSONObject json = new JSONObject()
			.put(FolderConfig.KeyDir, Temp.toString())
			.put(FolderConfig.KeyCachePercent, "fifty");

		assertThrows(ConfigException.class, () -> FolderConfig.FromJson(json));
	}

	@Test
	void ToJsonRequiresADirectory()
	{
		assertThrows(IllegalStateException.class, () -> new FolderConfig().ToJson());
	}

	@Test
	void EmptyExcludeArrayIsAccepted()
	{
		JSONObject json = new JSONObject()
			.put(FolderConfig.KeyDir, Temp.toString())
			.put(FolderConfig.KeyExcludeDir, new JSONArray());

		FolderConfig parsed = FolderConfig.FromJson(json);

		assertTrue(parsed.GetExcludeDir().isEmpty());
	}
}

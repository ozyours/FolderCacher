package org.foldercacher.config;

import java.util.ArrayList;
import java.util.List;

import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Root configuration document: a JSON array of {@link FolderConfig} entries,
 * matching the on-disk schema exactly. A missing or empty array is valid and
 * means "nothing configured yet".
 */
public final class CacheConfig
{
	/**
	 * Configured directories, in the order they are cached.
	 */
	private final List<FolderConfig> Folders = new ArrayList<>();

	/**
	 * Creates an empty configuration.
	 */
	public CacheConfig()
	{
	}

	/**
	 * Returns the configured directories.
	 *
	 * @return Unmodifiable snapshot preserving insertion order.
	 */
	public List<FolderConfig> GetFolders()
	{
		return List.copyOf(Folders);
	}

	/**
	 * Appends a directory entry.
	 *
	 * @param Folder Entry to add; must not be null.
	 */
	public void AddFolder(FolderConfig Folder)
	{
		if (Folder == null)
		{
			throw new IllegalArgumentException("Folder must not be null");
		}

		Folders.add(Folder);
	}

	/**
	 * Removes a directory entry. Entries are compared by identity, matching
	 * {@link java.util.List#remove(Object)} semantics; hold on to the instance
	 * that was added.
	 *
	 * @param Folder Entry to remove.
	 * @return True when the entry was present.
	 */
	public boolean RemoveFolder(FolderConfig Folder)
	{
		return Folders.remove(Folder);
	}

	/**
	 * Tells whether any directory is configured.
	 *
	 * @return True when the configuration holds no entries.
	 */
	public boolean IsEmpty()
	{
		return Folders.isEmpty();
	}

	/**
	 * Serializes the configuration into its on-disk JSON array.
	 *
	 * @return A new JSON array with one object per directory.
	 */
	public JSONArray ToJson()
	{
		JSONArray json = new JSONArray();
		for (FolderConfig folder : Folders)
		{
			json.put(folder.ToJson());
		}

		return json;
	}

	/**
	 * Parses a configuration document.
	 *
	 * @param Json Root JSON array; null is treated as an empty document.
	 * @return Parsed configuration preserving entry order.
	 * @throws ConfigException If an entry is not an object or holds invalid values.
	 */
	public static CacheConfig FromJson(JSONArray Json)
	{
		CacheConfig config = new CacheConfig();
		if (Json == null)
		{
			return config;
		}

		for (int index = 0; index < Json.length(); index++)
		{
			Object entry = Json.opt(index);
			if (!(entry instanceof JSONObject object))
			{
				throw new ConfigException("Configuration entry at index " + index + " must be a JSON object");
			}

			try
			{
				config.AddFolder(FolderConfig.FromJson(object));
			}
			catch (ConfigException error)
			{
				throw new ConfigException("Configuration entry at index " + index + " is invalid: " + error.getMessage(), error);
			}
		}

		return config;
	}
}

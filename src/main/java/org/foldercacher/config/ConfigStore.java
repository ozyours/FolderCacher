package org.foldercacher.config;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;

import org.json.JSONArray;
import org.json.JSONException;

/**
 * Loads and saves {@link CacheConfig} in the user's application-data directory.
 * Loading a missing or empty file yields an empty configuration; a malformed
 * file raises {@link ConfigException} instead of silently discarding settings.
 * Saving writes a uniquely named temporary sibling and moves it into place, so
 * concurrent saves cannot interleave their contents and a failed write leaves
 * the previous {@code config.json} untouched.
 */
public final class ConfigStore
{
	/**
	 * Suffix appended to the target file while writing the replacement.
	 */
	private static final String TempSuffix = ".tmp";

	/**
	 * File that this store reads and writes.
	 */
	private final Path ConfigFile;

	/**
	 * Creates a store bound to {@link AppPaths#GetConfigFile()}.
	 */
	public ConfigStore()
	{
		this(AppPaths.GetConfigFile());
	}

	/**
	 * Creates a store bound to an explicit file, which keeps tests and
	 * portable installs away from the real user directory.
	 *
	 * @param ConfigFile Path of the JSON file to read and write; must not be null.
	 */
	public ConfigStore(Path ConfigFile)
	{
		if (ConfigFile == null)
		{
			throw new IllegalArgumentException("ConfigFile must not be null");
		}

		this.ConfigFile = ConfigFile;
	}

	/**
	 * Returns the file this store reads and writes.
	 *
	 * @return Absolute or relative path as supplied to the constructor.
	 */
	public Path GetConfigFile()
	{
		return ConfigFile;
	}

	/**
	 * Reads the configuration from disk.
	 *
	 * @return Parsed configuration, or an empty one when the file is absent or blank.
	 * @throws ConfigException If the file cannot be read or does not hold a valid document.
	 */
	public CacheConfig Load()
	{
		if (Files.notExists(ConfigFile))
		{
			return new CacheConfig();
		}

		String text;
		try
		{
			// Configuration files are small; reading them whole is intentional and
			// unrelated to the streaming rules used for cached media.
			text = Files.readString(ConfigFile, StandardCharsets.UTF_8);
		}
		catch (IOException error)
		{
			throw new ConfigException("Cannot read configuration file \"" + ConfigFile + "\": " + error.getMessage(), error);
		}

		if (text.isBlank())
		{
			return new CacheConfig();
		}

		JSONArray json;
		try
		{
			json = new JSONArray(text);
		}
		catch (JSONException error)
		{
			throw new ConfigException("Configuration file \"" + ConfigFile + "\" is not a valid JSON array: " + error.getMessage(), error);
		}

		try
		{
			return CacheConfig.FromJson(json);
		}
		catch (ConfigException error)
		{
			throw new ConfigException("Configuration file \"" + ConfigFile + "\" is invalid: " + error.getMessage(), error);
		}
	}

	/**
	 * Writes the configuration to disk, creating parent directories as needed.
	 *
	 * @param Config Configuration to persist; must not be null.
	 * @throws ConfigException If the file cannot be written.
	 */
	public void Save(CacheConfig Config)
	{
		if (Config == null)
		{
			throw new IllegalArgumentException("Config must not be null");
		}

		Path target = ConfigFile.toAbsolutePath().normalize();
		Path parent = target.getParent();
		String text = Config.ToJson().toString(2) + System.lineSeparator();
		Path temp = null;

		try
		{
			if (parent != null)
			{
				Files.createDirectories(parent);
			}

			temp = Files.createTempFile(parent, ConfigFile.getFileName().toString(), TempSuffix);
			Files.writeString(temp, text, StandardCharsets.UTF_8, StandardOpenOption.TRUNCATE_EXISTING, StandardOpenOption.WRITE);

			try
			{
				Files.move(temp, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
			}
			catch (AtomicMoveNotSupportedException ignored)
			{
				Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING);
			}

			temp = null;
		}
		catch (IOException error)
		{
			throw new ConfigException("Cannot write configuration file \"" + ConfigFile + "\": " + error.getMessage(), error);
		}
		finally
		{
			if (temp != null)
			{
				try
				{
					Files.deleteIfExists(temp);
				}
				catch (IOException ignored)
				{
					// Best-effort cleanup; the ConfigException above is the real failure.
				}
			}
		}
	}
}

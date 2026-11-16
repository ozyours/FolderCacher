package org.foldercacher.config;

import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

import org.json.JSONArray;
import org.json.JSONObject;

/**
 * One cached directory together with its streaming settings. Serialized form
 * matches the on-disk schema exactly:
 *
 * <pre>
 * {
 *   "Dir": "C:\\Data",
 *   "CachePercent": 50,
 *   "Threads": 8,
 *   "ExcludeDir": ["C:\\Data\\Temp"]
 * }
 * </pre>
 *
 * <p>Paths are stored as normalized absolute strings. Relative paths are
 * rejected: the configuration is authored by the settings UI, which resolves
 * everything against an absolute base directory first.</p>
 */
public final class FolderConfig
{
	/**
	 * JSON key for the base directory.
	 */
	public static final String KeyDir = "Dir";

	/**
	 * JSON key for the percentage of each file that gets streamed.
	 */
	public static final String KeyCachePercent = "CachePercent";

	/**
	 * JSON key for the worker thread count.
	 */
	public static final String KeyThreads = "Threads";

	/**
	 * JSON key for the list of excluded sub-directories.
	 */
	public static final String KeyExcludeDir = "ExcludeDir";

	/**
	 * Percentage used when the key is absent: stream whole files.
	 */
	public static final int DefaultCachePercent = 100;

	/**
	 * Thread count used when the key is absent: let the engine pick.
	 */
	public static final int DefaultThreads = 0;

	/**
	 * Smallest accepted thread count (0 means "use the CPU count").
	 */
	public static final int MinThreads = 0;

	/**
	 * Largest accepted thread count; bounds the worker pool and queue math.
	 */
	public static final int MaxThreads = 512;

	/**
	 * Base directory whose files should be warmed into the OS cache.
	 */
	private String Dir;

	/**
	 * Percentage of every file to read, in the range 0..100.
	 */
	private int CachePercent = DefaultCachePercent;

	/**
	 * Requested worker count; 0 delegates to the available processor count.
	 */
	private int Threads = DefaultThreads;

	/**
	 * Absolute paths of sub-directories that must not be enumerated.
	 */
	private final List<String> ExcludeDir = new ArrayList<>();

	/**
	 * Creates an empty entry. Present so the settings UI can build an entry
	 * field by field before assigning it a directory.
	 */
	public FolderConfig()
	{
	}

	/**
	 * Creates a fully configured entry.
	 *
	 * @param Dir          Absolute base directory.
	 * @param CachePercent Percentage of each file to read (0..100).
	 * @param Threads      Worker count, or 0 for the available processor count.
	 * @param ExcludeDir   Absolute sub-directories to skip; may be empty or null.
	 * @throws IllegalArgumentException If any value fails validation.
	 */
	public FolderConfig(String Dir, int CachePercent, int Threads, Collection<String> ExcludeDir)
	{
		SetDir(Dir);
		SetCachePercent(CachePercent);
		SetThreads(Threads);

		if (ExcludeDir != null)
		{
			for (String path : ExcludeDir)
			{
				AddExcludeDir(path);
			}
		}
	}

	/**
	 * Returns the normalized absolute base directory.
	 *
	 * @return The configured directory, or {@code null} for an empty entry.
	 */
	public String GetDir()
	{
		return Dir;
	}

	/**
	 * Sets the base directory.
	 *
	 * @param Dir Absolute path to the directory to warm.
	 * @throws IllegalArgumentException If the path is blank, relative or invalid.
	 */
	public void SetDir(String Dir)
	{
		this.Dir = NormalizePath(Dir, KeyDir);
	}

	/**
	 * Returns the base directory as a {@link Path}.
	 *
	 * @return Parsed base directory.
	 * @throws IllegalStateException If no directory has been set yet.
	 */
	public Path GetDirPath()
	{
		if (Dir == null)
		{
			throw new IllegalStateException("Folder config has no directory");
		}

		return Path.of(Dir);
	}

	/**
	 * Returns the percentage of each file that is streamed.
	 *
	 * @return Value in the range 0..100.
	 */
	public int GetCachePercent()
	{
		return CachePercent;
	}

	/**
	 * Sets how much of each file is streamed. 0 scans without reading, 100 reads
	 * the entire file.
	 *
	 * @param CachePercent Percentage in the range 0..100.
	 * @throws IllegalArgumentException If the value is outside 0..100.
	 */
	public void SetCachePercent(int CachePercent)
	{
		if (CachePercent < 0 || CachePercent > 100)
		{
			throw new IllegalArgumentException(KeyCachePercent + " must be between 0 and 100 but was " + CachePercent);
		}

		this.CachePercent = CachePercent;
	}

	/**
	 * Returns the requested worker count.
	 *
	 * @return Configured count, where 0 means "use the CPU count".
	 */
	public int GetThreads()
	{
		return Threads;
	}

	/**
	 * Sets the worker count. 0 means "use {@link Runtime#availableProcessors()}".
	 *
	 * @param Threads Worker count in the range 0..{@link #MaxThreads}.
	 * @throws IllegalArgumentException If the value is negative or above {@link #MaxThreads}.
	 */
	public void SetThreads(int Threads)
	{
		if (Threads < MinThreads || Threads > MaxThreads)
		{
			throw new IllegalArgumentException(KeyThreads + " must be between " + MinThreads + " and " + MaxThreads + " but was " + Threads);
		}

		this.Threads = Threads;
	}

	/**
	 * Resolves the worker count that the engine should actually create.
	 *
	 * @return {@link #GetThreads()} when positive, otherwise the available
	 * processor count clamped to at least 1.
	 */
	public int GetEffectiveThreads()
	{
		if (Threads > 0)
		{
			return Threads;
		}

		return Math.max(1, Runtime.getRuntime().availableProcessors());
	}

	/**
	 * Returns the excluded sub-directories.
	 *
	 * @return Unmodifiable snapshot of normalized absolute paths.
	 */
	public List<String> GetExcludeDir()
	{
		return List.copyOf(ExcludeDir);
	}

	/**
	 * Replaces the excluded sub-directories.
	 *
	 * @param ExcludeDir Absolute paths to skip; null clears the list.
	 * @throws IllegalArgumentException If any path is blank, relative or invalid.
	 */
	public void SetExcludeDir(Collection<String> ExcludeDir)
	{
		this.ExcludeDir.clear();

		if (ExcludeDir != null)
		{
			for (String path : ExcludeDir)
			{
				AddExcludeDir(path);
			}
		}
	}

	/**
	 * Adds one excluded sub-directory. Duplicates are ignored.
	 *
	 * @param Dir Absolute path of the directory to skip.
	 * @throws IllegalArgumentException If the path is blank, relative or invalid.
	 */
	public void AddExcludeDir(String Dir)
	{
		String normalized = NormalizePath(Dir, KeyExcludeDir);
		if (!this.ExcludeDir.contains(normalized))
		{
			this.ExcludeDir.add(normalized);
		}
	}

	/**
	 * Removes one excluded sub-directory.
	 *
	 * @param Dir Path to remove; compared after normalization.
	 */
	public void RemoveExcludeDir(String Dir)
	{
		String normalized = NormalizePath(Dir, KeyExcludeDir);
		this.ExcludeDir.remove(normalized);
	}

	/**
	 * Serializes this entry into the on-disk JSON shape.
	 *
	 * @return A new JSON object holding this entry's fields.
	 * @throws IllegalStateException If no directory has been set, because the
	 *                               schema requires an absolute {@code Dir}.
	 */
	public JSONObject ToJson()
	{
		if (Dir == null)
		{
			throw new IllegalStateException("Cannot serialize a folder entry without a directory");
		}

		JSONObject json = new JSONObject();
		json.put(KeyDir, Dir);
		json.put(KeyCachePercent, CachePercent);
		json.put(KeyThreads, Threads);
		json.put(KeyExcludeDir, new JSONArray(ExcludeDir));

		return json;
	}

	/**
	 * Parses one entry, applying defaults for absent optional fields. Present
	 * fields must have the declared JSON type: a string such as
	 * {@code "CachePercent": "50"} is rejected instead of being coerced.
	 *
	 * @param Json JSON object describing a cached directory.
	 * @return The parsed entry.
	 * @throws ConfigException If the object is null or a field is invalid.
	 */
	public static FolderConfig FromJson(JSONObject Json)
	{
		if (Json == null)
		{
			throw new ConfigException("Folder entry must be a JSON object");
		}

		FolderConfig folder = new FolderConfig();

		try
		{
			folder.SetDir(Json.getString(KeyDir));
			folder.SetCachePercent(Json.has(KeyCachePercent) ? Json.getInt(KeyCachePercent) : DefaultCachePercent);
			folder.SetThreads(Json.has(KeyThreads) ? Json.getInt(KeyThreads) : DefaultThreads);

			if (Json.has(KeyExcludeDir))
			{
				JSONArray excludes = Json.getJSONArray(KeyExcludeDir);
				for (int index = 0; index < excludes.length(); index++)
				{
					folder.AddExcludeDir(excludes.getString(index));
				}
			}
		}
		catch (ConfigException error)
		{
			throw error;
		}
		catch (RuntimeException error)
		{
			throw new ConfigException("Invalid folder entry \"" + Json.optString(KeyDir, "") + "\": " + error.getMessage(), error);
		}

		return folder;
	}

	/**
	 * Normalizes a path and rejects values the engine cannot use later.
	 *
	 * @param Value Path text from the UI or from JSON.
	 * @param Field JSON key, used in error messages.
	 * @return Normalized absolute path text.
	 * @throws IllegalArgumentException If the value is blank, relative or invalid.
	 */
	private static String NormalizePath(String Value, String Field)
	{
		if (Value == null || Value.isBlank())
		{
			throw new IllegalArgumentException(Field + " must not be blank");
		}

		try
		{
			Path path = Path.of(Value);
			if (!path.isAbsolute())
			{
				throw new IllegalArgumentException(Field + " must be an absolute path but was \"" + Value + "\"");
			}

			return path.normalize().toString();
		}
		catch (InvalidPathException error)
		{
			throw new IllegalArgumentException(Field + " is not a valid path: \"" + Value + "\"", error);
		}
	}

	@Override
	public String toString()
	{
		return "FolderConfig{Dir=" + Dir + ", CachePercent=" + CachePercent + ", Threads=" + Threads + ", ExcludeDir=" + ExcludeDir + "}";
	}
}

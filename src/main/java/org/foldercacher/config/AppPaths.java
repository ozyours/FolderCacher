package org.foldercacher.config;

import java.nio.file.Path;
import java.util.Locale;

/**
 * Resolves where FolderCacher keeps its persistent state. The configuration
 * lives in the per-user application data directory so that installed copies do
 * not need write access next to the executable:
 * <ul>
 * <li>Windows: {@code %LOCALAPPDATA%\FolderCacher\config.json} (falls back to
 * {@code %APPDATA%} and then {@code %USERPROFILE%\AppData\Local});</li>
 * <li>macOS: {@code ~/Library/Application Support/FolderCacher/config.json};</li>
 * <li>other platforms: {@code $XDG_CONFIG_HOME/foldercacher/config.json} or
 * {@code ~/.config/foldercacher/config.json}.</li>
 * </ul>
 * The methods only compute paths; they never create or touch the filesystem.
 */
public final class AppPaths
{
	/**
	 * Directory name used under the platform's application-data root.
	 */
	private static final String AppName = "FolderCacher";

	/**
	 * File name of the JSON configuration inside {@link #AppName}.
	 */
	private static final String ConfigFileName = "config.json";

	/**
	 * Prevents instantiation: the type is a namespace for static path helpers.
	 */
	private AppPaths()
	{
	}

	/**
	 * Returns the directory that holds FolderCacher's user-specific files.
	 * The directory may not exist yet.
	 *
	 * @return Absolute path of the per-user application-data directory.
	 * @throws IllegalStateException If the platform exposes no usable home directory.
	 */
	public static Path GetConfigDirectory()
	{
		String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);

		if (os.contains("win"))
		{
			String localAppData = System.getenv("LOCALAPPDATA");
			if (localAppData != null && !localAppData.isBlank())
			{
				return Path.of(localAppData, AppName);
			}

			String appData = System.getenv("APPDATA");
			if (appData != null && !appData.isBlank())
			{
				return Path.of(appData, AppName);
			}

			return Path.of(GetUserHome(), "AppData", "Local", AppName);
		}

		if (os.contains("mac") || os.contains("darwin"))
		{
			return Path.of(GetUserHome(), "Library", "Application Support", AppName);
		}

		String xdgConfigHome = System.getenv("XDG_CONFIG_HOME");
		if (xdgConfigHome != null && !xdgConfigHome.isBlank())
		{
			return Path.of(xdgConfigHome, "foldercacher");
		}

		return Path.of(GetUserHome(), ".config", "foldercacher");
	}

	/**
	 * Returns the full path of {@code config.json} inside
	 * {@link #GetConfigDirectory()}.
	 *
	 * @return Absolute path of the configuration file (it may not exist yet).
	 */
	public static Path GetConfigFile()
	{
		return GetConfigDirectory().resolve(ConfigFileName);
	}

	/**
	 * Reads {@code user.home}, which is absent in some sandboxed launchers.
	 */
	private static String GetUserHome()
	{
		String home = System.getProperty("user.home");
		if (home == null || home.isBlank())
		{
			throw new IllegalStateException("Cannot resolve the user home directory (user.home is not set)");
		}

		return home;
	}
}

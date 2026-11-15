package org.foldercacher.ui;

import javafx.application.Application;

/**
 * Process entry point for the desktop app. It exists separately from
 * {@link FolderCacherApp} because launching an {@link Application} subclass
 * directly from the classpath makes the JDK complain that the JavaFX runtime is
 * missing; going through a plain class avoids that check.
 */
public final class AppLauncher
{
	private AppLauncher()
	{
	}

	/**
	 * Launches the JavaFX application.
	 *
	 * @param Args Command-line arguments forwarded to JavaFX.
	 */
	public static void main(String[] Args)
	{
		Application.launch(FolderCacherApp.class, Args);
	}
}

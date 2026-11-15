package org.foldercacher;

import org.foldercacher.ui.AppLauncher;

/**
 * Default entry point of the desktop application; delegates to the JavaFX
 * launcher so the app can also be started with {@code java -cp ... org.foldercacher.Main}.
 */
public class Main
{
	/**
	 * Starts the GUI.
	 *
	 * @param Args Command-line arguments forwarded to JavaFX.
	 */
	public static void main(String[] Args)
	{
		AppLauncher.main(Args);
	}
}

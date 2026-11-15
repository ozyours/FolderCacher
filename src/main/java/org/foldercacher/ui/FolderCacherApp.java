package org.foldercacher.ui;

import com.atlasui.Theme.ThemeManager;

import org.foldercacher.config.CacheConfig;
import org.foldercacher.config.ConfigStore;

import javafx.application.Application;
import javafx.scene.Scene;
import javafx.stage.Stage;

/**
 * JavaFX application shell: loads the persisted configuration, builds the main
 * view, registers the scene with AtlasUI's {@link ThemeManager} so the palette
 * is applied, and cancels any active run when the window closes.
 */
public final class FolderCacherApp extends Application
{
	/**
	 * Builds the scene and shows the window. Loading runs on the FX thread
	 * because the file is small and read once; a failure still opens the window
	 * with an empty configuration so the user can repair the file from the UI.
	 *
	 * @param PrimaryStage Stage created by the JavaFX runtime.
	 */
	@Override
	public void start(Stage PrimaryStage)
	{
		ConfigStore store = new ConfigStore();
		CacheConfig config;
		String loadError = null;

		try
		{
			config = store.Load();
		}
		catch (RuntimeException error)
		{
			// Covers both ConfigException and environment failures such as an
			// unusable application-data directory; the window must still open.
			config = new CacheConfig();
			loadError = error.getMessage();
		}

		MainView view = new MainView(store, config, loadError);
		Scene scene = new Scene(view, 1080, 720);

		ThemeManager.Instance.RegisterScene(scene);

		PrimaryStage.setTitle("FolderCacher");
		PrimaryStage.setScene(scene);
		PrimaryStage.setMinWidth(900);
		PrimaryStage.setMinHeight(600);
		// Closing is vetoable: CanClose() flushes pending editor text and prompts
		// for unsaved or invalid settings, and only an accepted close tears the
		// view down (cancelling a run in flight).
		PrimaryStage.setOnCloseRequest(event ->
		{
			if (!view.CanClose())
			{
				event.consume();
				return;
			}

			view.Shutdown();
		});
		PrimaryStage.show();
	}
}

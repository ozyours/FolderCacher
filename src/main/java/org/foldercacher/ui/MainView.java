package org.foldercacher.ui;

import com.atlasui.Theme.ColorPalette;
import com.atlasui.Theme.IThemeChangeEvent;
import com.atlasui.Theme.ThemeManager;
import com.atlasui.Theme.Themes.DarkTheme;
import com.atlasui.Theme.Themes.LightTheme;
import com.atlasui.Type.EButtonVariant;
import com.atlasui.Type.ETextVariant;
import com.atlasui.Type.ThemeColor;
import com.atlasui.UI.Components.AButton;
import com.atlasui.UI.Components.AComboBox;
import com.atlasui.UI.Components.AListView;
import com.atlasui.UI.Components.ASplitPane;
import com.atlasui.UI.Components.AText;
import org.foldercacher.config.CacheConfig;
import org.foldercacher.config.ConfigException;
import org.foldercacher.config.ConfigStore;
import org.foldercacher.config.FolderConfig;
import org.foldercacher.engine.CacheEngine;
import org.foldercacher.engine.CacheProgress;
import org.foldercacher.engine.CacheRun;
import org.foldercacher.engine.CacheSummary;
import org.foldercacher.engine.FolderResult;
import org.foldercacher.engine.ICacheProgressListener;
import org.foldercacher.fs.FileFailure;
import javafx.application.Platform;
import javafx.beans.binding.Bindings;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Alert;
import javafx.scene.control.ButtonType;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.stage.DirectoryChooser;
import javafx.stage.Window;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Main window content: directory list on the left, editor on the right and run
 * controls with progress along the bottom. It owns the configuration, saves it
 * through {@link ConfigStore}, and bridges {@link CacheEngine} callbacks onto
 * the FX thread. Saving always persists the whole configuration, but a run
 * caches only the entry highlighted in the list. Every callback is tagged with
 * a run generation so late events from a cancelled run cannot overwrite a
 * newer run's state.
 */
public final class MainView extends BorderPane implements IThemeChangeEvent
{
	/**
	 * Minimum gap between progress repaints, so huge directories do not flood the FX queue.
	 */
	private static final long ProgressThrottleNanos = 100_000_000L;

	/**
	 * Minimum gap between failure repaints, so thousands of failures do not flood the queue.
	 */
	private static final long FailureThrottleNanos = 250_000_000L;

	/**
	 * Cached palettes; switching themes never allocates a new palette.
	 */
	private static final LightTheme LightPalette = new LightTheme();
	private static final DarkTheme DarkPalette = new DarkTheme();

	/**
	 * Persistence for the configuration shown here.
	 */
	private final ConfigStore Store;

	/**
	 * Mutable configuration shared with the list and editor.
	 */
	private final CacheConfig Config;

	/**
	 * Backend used to start caching runs.
	 */
	private final CacheEngine Engine = new CacheEngine();

	/**
	 * Entries shown in the list; the same instances live in {@link #Config}.
	 */
	private final ObservableList<FolderConfig> Folders = FXCollections.observableArrayList();

	/**
	 * List of configured entries; the highlighted row is the one a run caches.
	 */
	private final AListView<FolderConfig> FolderList = new AListView<>(Folders);
	/**
	 * Settings form for the selected entry; it reports changes via {@link #OnEditorChanged}.
	 */
	private final FolderEditor Editor = new FolderEditor(this::OnEditorChanged);
	private final AButton AddButton = new AButton("Add folder…");
	private final AButton RemoveButton = new AButton("Remove", EButtonVariant.DANGER);
	private final AButton SaveButton = new AButton("Save settings");
	private final AButton StartButton = new AButton("Start caching", EButtonVariant.CONFIRM);
	private final AButton CancelButton = new AButton("Cancel", EButtonVariant.DANGER);
	private final AComboBox<String> ThemeChoice = new AComboBox<>(FXCollections.observableArrayList("Light", "Dark"));
	private final ProgressBarView Progress = new ProgressBarView();
	private final AText StatusText = new AText("Ready.", ETextVariant.MUTED);
	private final AText ErrorText = new AText("", ETextVariant.ERROR);
	private final VBox LeftPanel = new VBox(10);
	private final VBox RightPanel = new VBox(10);

	/**
	 * Timestamp of the last accepted progress snapshot, in {@link System#nanoTime()} units.
	 */
	private final AtomicLong LastProgressNanos = new AtomicLong();

	/**
	 * Timestamp of the last accepted failure message, in {@link System#nanoTime()} units.
	 */
	private final AtomicLong LastFailureNanos = new AtomicLong();

	/**
	 * True when the previous config file could not be parsed, so saving would destroy it.
	 */
	private boolean LoadFailed;

	/**
	 * True when the in-memory configuration differs from the saved file.
	 */
	private boolean Dirty;

	/**
	 * Increments per run so late callbacks from older runs can be ignored.
	 */
	private long RunGeneration;

	/**
	 * Non-null while a caching run is in flight.
	 */
	private CacheRun ActiveRun;

	/**
	 * True between a cancel request and the run's final summary. While set, the
	 * folder-start and progress callbacks leave the status line alone so
	 * "Cancelling…" is not overwritten by a straggling snapshot.
	 */
	private boolean Cancelling;

	/**
	 * Builds the view and loads the given configuration into the widgets.
	 *
	 * @param Store        Persistence bound to the real config file.
	 * @param Config       Parsed configuration, possibly empty after a load error.
	 * @param StartupError Message to display when loading failed, or null.
	 */
	public MainView(ConfigStore Store, CacheConfig Config, String StartupError)
	{
		this.Store = Store;
		this.Config = Config;
		this.LoadFailed = StartupError != null;

		Folders.addAll(Config.GetFolders());

		setPadding(new Insets(16));
		setTop(BuildHeader());
		setCenter(BuildBody());
		setBottom(BuildFooter());

		FolderList.setCellFactory(list -> new FolderListCell());
		FolderList.getSelectionModel().selectedItemProperty().addListener((observable, oldValue, newValue) -> ShowFolder(newValue));

		if (!Folders.isEmpty())
		{
			FolderList.getSelectionModel().selectFirst();
		}

		ThemeManager.Instance.AddIThemeChangeEvent(this);
		ApplyPalette(ThemeManager.Instance.GetPalette());

		if (StartupError != null)
		{
			ShowError(StartupError);
			SetStatus("Could not load the previous settings; add a folder to start over.");
		}
		else
		{
			SetStatus("Loaded " + Formats.Plural(Folders.size(), "folder") + " from " + Store.GetConfigFile() + ".");
		}
	}

	/**
	 * Commits pending edits and asks the user to discard unsaved changes, if any.
	 *
	 * @return True when the window may close.
	 */
	public boolean CanClose()
	{
		// Typed-but-not-yet-committed text only reaches the model here; without
		// this the close prompt would miss it entirely.
		Editor.Commit();

		if (!Dirty && Editor.IsValid())
		{
			return true;
		}

		Alert alert = new Alert(Alert.AlertType.CONFIRMATION);
		alert.setTitle("Unsaved changes");
		alert.setHeaderText(Editor.IsValid() ? "Discard unsaved settings?" : "Discard invalid settings?");
		alert.setContentText(Editor.IsValid() ? "Your directory changes have not been saved." : "Some fields hold invalid values that will not be saved.");
		ThemeManager.Instance.ApplyThemeToDialog(alert);

		Window owner = GetWindow();
		if (owner != null)
		{
			alert.initOwner(owner);
		}

		Optional<ButtonType> result = alert.showAndWait();
		return result.isPresent() && result.get() == ButtonType.OK;
	}

	/**
	 * Cancels any in-flight run; called when the window closes. The generation is
	 * bumped first, so callbacks already queued for the FX thread find themselves
	 * stale and cannot touch widgets that are being torn down.
	 */
	public void Shutdown()
	{
		RunGeneration++;

		if (ActiveRun != null)
		{
			ActiveRun.Cancel();
		}

		ThemeManager.Instance.RemoveIThemeChangeEvent(this);
	}

	/**
	 * Header: title, subtitle and palette switch.
	 */
	private Node BuildHeader()
	{
		AText title = new AText("FolderCacher", ETextVariant.TITLE);
		AText subtitle = new AText("Reads file prefixes so the operating system keeps them in its cache.", ETextVariant.MUTED);

		Region spacer = new Region();
		HBox.setHgrow(spacer, Priority.ALWAYS);

		ThemeChoice.setValue("Light");
		ThemeChoice.valueProperty().addListener((observable, oldValue, newValue) -> ApplyTheme(newValue));

		HBox header = new HBox(12, new VBox(2, title, subtitle), spacer, new AText("Theme", ETextVariant.MUTED), ThemeChoice);
		header.setAlignment(Pos.CENTER_LEFT);
		header.setPadding(new Insets(0, 0, 14, 0));

		return header;
	}

	/**
	 * Split body: directory list and settings editor.
	 */
	private Node BuildBody()
	{
		AText listTitle = new AText("Directories", ETextVariant.BOLD);

		AddButton.setOnAction(event -> AddFolder());
		RemoveButton.setOnAction(event -> RemoveFolder());
		RemoveButton.setDisable(true);

		FolderList.setPrefHeight(360);
		VBox.setVgrow(FolderList, Priority.ALWAYS);

		LeftPanel.setPadding(new Insets(12));
		LeftPanel.getChildren().addAll(listTitle, FolderList, new HBox(8, AddButton, RemoveButton));

		AText settingsTitle = new AText("Directory settings", ETextVariant.BOLD);
		VBox.setVgrow(Editor, Priority.ALWAYS);
		RightPanel.setPadding(new Insets(12));
		RightPanel.getChildren().addAll(settingsTitle, Editor);

		ASplitPane split = new ASplitPane(LeftPanel, RightPanel);
		split.setDividerPositions(0.36);

		return split;
	}

	/**
	 * Footer: errors, progress, status and run controls.
	 *
	 * <p>Start begins disabled: it needs a selected row and no active run, both
	 * of which only {@link #ShowFolder} and {@link #SetRunning} can supply.
	 */
	private Node BuildFooter()
	{
		SaveButton.setOnAction(event -> SaveSettings(false));
		StartButton.setOnAction(event -> StartRun());
		CancelButton.setOnAction(event -> CancelRun());
		CancelButton.setDisable(true);
		StartButton.setDisable(true);

		ErrorText.wrappingWidthProperty().bind(Bindings.max(widthProperty().subtract(48), 100.0));
		StatusText.wrappingWidthProperty().bind(Bindings.max(widthProperty().subtract(48), 100.0));

		HBox actions = new HBox(8, SaveButton, StartButton, CancelButton);
		actions.setAlignment(Pos.CENTER_LEFT);

		VBox footer = new VBox(8, ErrorText, Progress, StatusText, actions);
		footer.setPadding(new Insets(14, 0, 0, 0));

		return footer;
	}

	/**
	 * Adds a folder through the native directory chooser.
	 */
	private void AddFolder()
	{
		if (ActiveRun != null)
		{
			return;
		}

		DirectoryChooser chooser = new DirectoryChooser();
		chooser.setTitle("Choose a folder to cache");

		Path initial = InitialDirectory();
		if (initial != null)
		{
			chooser.setInitialDirectory(initial.toFile());
		}

		File chosen = chooser.showDialog(GetWindow());
		if (chosen == null)
		{
			return;
		}

		Path dir = chosen.toPath().toAbsolutePath().normalize();

		for (FolderConfig existing : Folders)
		{
			if (SamePath(existing.GetDir(), dir))
			{
				FolderList.getSelectionModel().select(existing);
				SetStatus("Already configured: " + dir + ".");
				return;
			}
		}

		try
		{
			FolderConfig folder = new FolderConfig(dir.toString(), 100, 0, List.of());
			Config.AddFolder(folder);
			Folders.add(folder);
			FolderList.getSelectionModel().select(folder);
			Dirty = true;
			ClearError();
			SetStatus("Added " + folder.GetDir() + ". Save settings to persist it.");
		}
		catch (IllegalArgumentException error)
		{
			ShowError(error.getMessage());
		}
	}

	/**
	 * Removes the selected folder.
	 */
	private void RemoveFolder()
	{
		FolderConfig selected = FolderList.getSelectionModel().getSelectedItem();
		if (ActiveRun != null || selected == null)
		{
			return;
		}

		Config.RemoveFolder(selected);
		Folders.remove(selected);
		Dirty = true;
		ClearError();
		SetStatus("Removed " + selected.GetDir() + ". Save settings to persist it.");
	}

	/**
	 * Shows the selected entry in the editor and re-evaluates the row-dependent
	 * controls: with nothing selected, Remove and Start stay disabled so neither
	 * can act on a stale or missing entry.
	 */
	private void ShowFolder(FolderConfig Folder)
	{
		// Commit against the entry that is still bound, so text typed into a field
		// that never lost focus is not applied to (or dropped by) the new selection.
		Editor.Commit();
		Editor.SetFolder(Folder);
		RemoveButton.setDisable(Folder == null || ActiveRun != null);
		StartButton.setDisable(Folder == null || ActiveRun != null);
	}

	/**
	 * Refreshes the list after the editor changed a model value.
	 */
	private void OnEditorChanged(FolderConfig Folder)
	{
		FolderList.refresh();
		Dirty = true;
		SetStatus("Unsaved changes to " + Folder.GetDir() + ".");
	}

	/**
	 * Commits pending editor text and persists the configuration.
	 *
	 * <p>When the startup load failed, the file is re-read first: a still-unreadable
	 * file is reported and left untouched rather than overwritten, because that
	 * would destroy the user's only copy of the settings.
	 *
	 * @param Quiet Suppress the success status line, e.g. when starting a run.
	 * @return True when the file was written.
	 */
	private boolean SaveSettings(boolean Quiet)
	{
		Editor.Commit();

		if (!Editor.IsValid())
		{
			ShowError("Fix the highlighted settings before saving.");
			return false;
		}

		if (LoadFailed)
		{
			try
			{
				Store.Load();
				LoadFailed = false;
			}
			catch (ConfigException error)
			{
				ShowError("The existing configuration file could not be read. Repair or move " + Store.GetConfigFile() + " before saving.");
				return false;
			}
		}

		try
		{
			Store.Save(Config);
			Dirty = false;
			ClearError();

			if (!Quiet)
			{
				SetStatus("Saved settings to " + Store.GetConfigFile() + ".");
			}

			return true;
		}
		catch (ConfigException error)
		{
			ShowError(error.getMessage());
			return false;
		}
	}

	/**
	 * Saves the current entries and starts a caching run for the highlighted
	 * directory only.
	 *
	 * <p>The run works on a deep copy of that one entry, so editing the form
	 * mid-run cannot change its settings. A run needs a highlighted row and a
	 * valid form; without either it reports the reason and stays idle. Starting
	 * increments {@link #RunGeneration}, which makes every callback from a
	 * previous run a no-op. If the settings cannot be saved because the config
	 * file is unreadable, the run still starts — refusing to cache would be
	 * worse than not persisting — and the footer says so.
	 */
	private void StartRun()
	{
		if (ActiveRun != null)
		{
			return;
		}

		FolderConfig selected = FolderList.getSelectionModel().getSelectedItem();
		if (selected == null)
		{
			ShowError("Select a directory to cache.");
			return;
		}

		Editor.Commit();
		if (!Editor.IsValid())
		{
			ShowError("Fix the highlighted settings before starting.");
			return;
		}

		boolean saved = SaveSettings(true);
		if (!saved && !LoadFailed)
		{
			return;
		}

		ClearError();
		Cancelling = false;

		long now = System.nanoTime();
		LastProgressNanos.set(now - ProgressThrottleNanos);
		LastFailureNanos.set(now - FailureThrottleNanos);

		Progress.SetFraction(0);
		SetRunning(true);
		SetStatus(saved ? "Starting " + selected.GetDir() + "…" : "Running without saving: repair the configuration file to persist settings.");

		RunGeneration++;
		long generation = RunGeneration;

		try
		{
			CacheRun run = Engine.Start(CreateRunConfig(selected), new UiListener(generation));
			ActiveRun = run;
			run.GetCompletion().whenComplete((summary, error) ->
			{
				if (error != null)
				{
					Post(() ->
					{
						if (generation == RunGeneration)
						{
							AbortRun(error);
						}
					});
				}
			});
		}
		catch (RuntimeException error)
		{
			SetRunning(false);
			ShowError(error.getMessage() == null ? error.getClass().getSimpleName() : error.getMessage());
			SetStatus("Could not start the caching run.");
		}
	}

	/**
	 * Requests cancellation of the active run. Cancellation is cooperative, so the
	 * run winds down asynchronously; {@link #Cancelling} holds the UI in the
	 * cancelling state until the summary arrives and restores the controls.
	 */
	private void CancelRun()
	{
		if (ActiveRun == null)
		{
			return;
		}

		ActiveRun.Cancel();
		Cancelling = true;
		SetStatus("Cancelling…");
	}

	/**
	 * Builds a one-entry snapshot so edits during the run cannot change its
	 * settings.
	 *
	 * @param Folder Entry the run will cache.
	 * @return A configuration holding only that directory.
	 */
	private CacheConfig CreateRunConfig(FolderConfig Folder)
	{
		CacheConfig run = new CacheConfig();
		run.AddFolder(new FolderConfig(Folder.GetDir(), Folder.GetCachePercent(), Folder.GetThreads(), Folder.GetExcludeDir()));

		return run;
	}

	/**
	 * Toggles every control that must stay still while a run is active. Edits
	 * cannot reach a running pool (it works on a snapshot), so disabling is about
	 * not letting the visible settings drift away from what the run is doing.
	 * Start and Remove also need a selection, so they stay disabled while the
	 * list has no row.
	 */
	private void SetRunning(boolean Running)
	{
		FolderConfig selected = FolderList.getSelectionModel().getSelectedItem();

		AddButton.setDisable(Running);
		RemoveButton.setDisable(Running || selected == null);
		SaveButton.setDisable(Running);
		StartButton.setDisable(Running || selected == null);
		CancelButton.setDisable(!Running);
		FolderList.setDisable(Running);
		Editor.SetEnabled(!Running);
	}

	/**
	 * Switches the AtlasUI palette.
	 */
	private void ApplyTheme(String Theme)
	{
		ThemeManager.Instance.SetActivePalette("Dark".equals(Theme) ? DarkPalette : LightPalette);
	}

	/**
	 * Applies the palette-driven backgrounds owned by this view.
	 */
	@Override
	public void Event(ColorPalette Palette)
	{
		ApplyPalette(Palette);
	}

	/**
	 * Sets the window and panel backgrounds from the palette.
	 */
	private void ApplyPalette(ColorPalette Palette)
	{
		Map<String, ThemeColor> lookup = Palette.GetColorLookup();
		String window = Palette.GetBackground2Color().GetHex(lookup);
		String panel = Palette.GetBackgroundColor().GetHex(lookup);

		setStyle("-fx-background-color: " + window + ";");
		LeftPanel.setStyle("-fx-background-color: " + panel + "; -fx-background-radius: 8;");
		RightPanel.setStyle("-fx-background-color: " + panel + "; -fx-background-radius: 8;");
	}

	/**
	 * Marks the run as finished and restores the controls. The bar is only forced
	 * to full on a clean finish; a cancelled run keeps the fraction it reached so
	 * the stop point stays visible.
	 */
	private void FinishRun(CacheSummary Summary)
	{
		ActiveRun = null;
		Cancelling = false;
		SetRunning(false);

		if (!Summary.Cancelled())
		{
			Progress.SetFraction(1.0);
		}

		StringBuilder status = new StringBuilder(Summary.Cancelled() ? "Cancelled" : "Finished");
		status.append(": ").append(Summary.GetFilesCompleted()).append(" files, ").append(Formats.Bytes(Summary.GetBytesRead())).append(" read");

		if (Summary.GetFilesFailed() > 0)
		{
			status.append(", ").append(Summary.GetFilesFailed()).append(" failed");
		}

		status.append(" in ").append(Formats.Duration(Summary.Elapsed())).append(".");

		// The start-time warning is overwritten by the first progress snapshot, so
		// restate it here when the run could not persist its settings.
		if (Dirty)
		{
			status.append(" Settings are not saved.");
		}

		SetStatus(status.toString());
		ShowFirstFailure(Summary);
	}

	/**
	 * Handles a run that crashed before reporting a summary.
	 */
	private void AbortRun(Throwable Error)
	{
		ActiveRun = null;
		Cancelling = false;
		SetRunning(false);

		Throwable cause = Error.getCause() == null ? Error : Error.getCause();
		String message = cause.getMessage() == null ? cause.getClass().getSimpleName() : cause.getMessage();

		ShowError("The caching run failed: " + message);
		SetStatus("Caching run failed.");
	}

	/**
	 * Surfaces the first failure of the run, if any.
	 */
	private void ShowFirstFailure(CacheSummary Summary)
	{
		for (FolderResult folder : Summary.Folders())
		{
			for (FileFailure failure : folder.Failures())
			{
				ShowError(failure.File() + ": " + failure.Message());
				return;
			}
		}

		ClearError();
	}

	/**
	 * Replaces the footer status line.
	 */
	private void SetStatus(String Message)
	{
		StatusText.setText(Message == null ? "" : Message);
	}

	/**
	 * Shows a footer error line.
	 */
	private void ShowError(String Message)
	{
		ErrorText.setText(Message == null ? "" : Message);
	}

	/**
	 * Clears the footer error line.
	 */
	private void ClearError()
	{
		ErrorText.setText("");
	}

	/**
	 * Returns the first configured directory that still exists, for chooser anchoring.
	 */
	private Path InitialDirectory()
	{
		for (FolderConfig folder : Folders)
		{
			Path dir;
			try
			{
				dir = folder.GetDirPath();
			}
			catch (RuntimeException error)
			{
				continue;
			}

			if (Files.isDirectory(dir))
			{
				return dir;
			}
		}

		return null;
	}

	/**
	 * Returns the owning window, or null before the stage is attached.
	 */
	private Window GetWindow()
	{
		return getScene() == null ? null : getScene().getWindow();
	}

	/**
	 * Compares two directory texts through the platform's path semantics.
	 */
	private static boolean SamePath(String Text, Path Other)
	{
		try
		{
			return Path.of(Text).equals(Other);
		}
		catch (RuntimeException error)
		{
			return false;
		}
	}

	/**
	 * Marshalled engine callbacks; one instance per run generation.
	 */
	private final class UiListener implements ICacheProgressListener
	{
		/**
		 * Run generation that owns this listener.
		 */
		private final long Generation;

		private UiListener(long Generation)
		{
			this.Generation = Generation;
		}

		/**
		 * Shows the directory that is being scanned.
		 */
		@Override
		public void OnFolderStarted(FolderConfig Folder)
		{
			PostIfCurrent(() ->
			{
				Progress.SetFraction(0);

				if (!Cancelling)
				{
					SetStatus("Scanning " + Folder.GetDir() + "…");
				}
			});
		}

		/**
		 * Throttles progress snapshots before touching the FX thread.
		 */
		@Override
		public void OnProgress(CacheProgress Current)
		{
			long now = System.nanoTime();
			long last = LastProgressNanos.get();

			if (now - last < ProgressThrottleNanos)
			{
				return;
			}

			if (!LastProgressNanos.compareAndSet(last, now))
			{
				return;
			}

			CacheProgress snapshot = Current;
			PostIfCurrent(() ->
			{
				Progress.SetFraction(snapshot.GetFraction());

				if (Cancelling)
				{
					return;
				}

				SetStatus(Formats.Plural(snapshot.FilesDiscovered(), "file") + " · " + Formats.Bytes(snapshot.BytesRead()) + " of " + Formats.Bytes(snapshot.BytesPlanned()) + " · " + String.format(Locale.ROOT, "%.0f%%", snapshot.GetPercentComplete()) + (snapshot.FilesFailed() > 0 ? " · " + snapshot.FilesFailed() + " failed" : ""));
			});
		}

		/**
		 * Keeps the latest failure visible without flooding the FX queue.
		 */
		@Override
		public void OnFileFailed(FolderConfig Folder, Path File, Exception Error)
		{
			long now = System.nanoTime();
			long last = LastFailureNanos.get();

			if (now - last < FailureThrottleNanos)
			{
				return;
			}

			if (!LastFailureNanos.compareAndSet(last, now))
			{
				return;
			}

			String message = Error.getMessage() == null ? Error.getClass().getSimpleName() : Error.getMessage();
			PostIfCurrent(() -> ShowError(File + ": " + message));
		}

		/**
		 * Marks the directory complete in the bar unless it was cancelled.
		 */
		@Override
		public void OnFolderCompleted(FolderConfig Folder, FolderResult Result)
		{
			PostIfCurrent(() ->
			{
				if (!Result.Cancelled())
				{
					Progress.SetFraction(1.0);
				}
			});
		}

		/**
		 * Restores the controls and reports the summary.
		 */
		@Override
		public void OnRunCompleted(CacheSummary Summary)
		{
			PostIfCurrent(() -> FinishRun(Summary));
		}

		/**
		 * Posts a callback only while this run generation is still current.
		 */
		private void PostIfCurrent(Runnable Action)
		{
			Post(() ->
			{
				if (Generation == RunGeneration)
				{
					Action.run();
				}
			});
		}
	}

	/**
	 * Runs a UI task on the FX thread, tolerating a toolkit that already exited.
	 */
	private static void Post(Runnable Action)
	{
		try
		{
			Platform.runLater(Action);
		}
		catch (IllegalStateException ignored)
		{
			// The toolkit shut down between the engine callback and this post.
		}
	}
}

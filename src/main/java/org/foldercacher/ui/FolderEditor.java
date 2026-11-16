package org.foldercacher.ui;

import com.atlasui.Type.ETextVariant;
import com.atlasui.UI.Components.AButton;
import com.atlasui.UI.Components.AListView;
import com.atlasui.UI.Components.AText;
import com.atlasui.UI.Components.ATextField;
import org.foldercacher.config.FolderConfig;
import javafx.beans.binding.Bindings;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.geometry.Pos;
import javafx.scene.control.ListCell;
import javafx.scene.layout.ColumnConstraints;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.stage.DirectoryChooser;
import javafx.stage.Window;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.function.Consumer;

/**
 * Form that edits one {@link FolderConfig} in place: base directory, cache
 * percentage, thread count and excluded sub-folders. Text fields are committed
 * on Enter or when they lose focus, so typing does not spray validation errors;
 * {@link #Commit()} lets the caller flush pending text before saving, starting a
 * run or switching rows.
 *
 * <p>Each commit validates the three fields together against a throw-away
 * {@link FolderConfig}, so a rejected percentage never leaves a half-applied
 * directory in the model. Rejected input keeps the previous values and marks the
 * form invalid via {@link #IsValid()}. The owner is notified only when a commit
 * or exclude change actually altered the entry, so a bare focus change does not
 * mark the settings dirty. Excludes outside the base directory that an existing
 * entry already carries are displayed as-is rather than pruned — they are inert
 * in the engine, and dropping user data on load is worse than leaving it inert.
 */
public final class FolderEditor extends GridPane
{
	/**
	 * Receives a callback whenever the model was changed by the form.
	 */
	private final Consumer<FolderConfig> OnChanged;

	/**
	 * Base directory text.
	 */
	private final ATextField DirField = new ATextField();

	/**
	 * Percentage of each file to stream (0..100).
	 */
	private final ATextField PercentField = new ATextField();

	/**
	 * Worker count (0 = all processors).
	 */
	private final ATextField ThreadsField = new ATextField();

	/**
	 * Excluded sub-folders of the current entry.
	 */
	private final AListView<String> ExcludeList = new AListView<>();

	/**
	 * Backing list for {@link #ExcludeList}.
	 */
	private final ObservableList<String> Excludes = FXCollections.observableArrayList();

	private final AButton BrowseDirButton = new AButton("Browse…");
	private final AButton AddExcludeButton = new AButton("Add excluded folder…");
	private final AButton RemoveExcludeButton = new AButton("Remove");

	/**
	 * Inline validation message.
	 */
	private final AText ErrorText = new AText("", ETextVariant.ERROR);

	/**
	 * Entry under edit, or null when nothing is selected.
	 */
	private FolderConfig Current;

	/**
	 * True while fields are being populated, to suppress commit handlers.
	 */
	private boolean Loading;

	/**
	 * False while a caching run owns the model.
	 */
	private boolean Interactive = true;

	/**
	 * True when the last {@link #Commit()} rejected one of the fields.
	 */
	private boolean Invalid;

	/**
	 * Builds the form.
	 *
	 * @param OnChanged Callback invoked after the model changes.
	 */
	public FolderEditor(Consumer<FolderConfig> OnChanged)
	{
		this.OnChanged = OnChanged;

		setHgap(14);
		setVgap(10);
		setMaxWidth(Double.MAX_VALUE);

		ColumnConstraints labels = new ColumnConstraints();
		labels.setMinWidth(130);
		labels.setPrefWidth(130);

		ColumnConstraints fields = new ColumnConstraints();
		fields.setHgrow(Priority.ALWAYS);
		fields.setFillWidth(true);

		getColumnConstraints().addAll(labels, fields);

		int row = 0;

		add(new AText("Directory", ETextVariant.BOLD), 0, row);
		HBox dirRow = new HBox(8, DirField, BrowseDirButton);
		HBox.setHgrow(DirField, Priority.ALWAYS);
		DirField.setPromptText("Absolute path of the folder to cache");
		add(dirRow, 1, row++);

		add(new AText("Cache percent", ETextVariant.BOLD), 0, row);
		PercentField.setMaxWidth(90);
		PercentField.setPromptText("0-100");
		HBox percentRow = new HBox(8, PercentField, new AText("%", ETextVariant.BODY), new AText("of every file is read; the OS decides what to cache", ETextVariant.MUTED));
		percentRow.setAlignment(Pos.CENTER_LEFT);
		add(percentRow, 1, row++);

		add(new AText("Threads", ETextVariant.BOLD), 0, row);
		ThreadsField.setMaxWidth(90);
		ThreadsField.setPromptText("0");
		HBox threadsRow = new HBox(8, ThreadsField, new AText("0 uses every CPU core", ETextVariant.MUTED));
		threadsRow.setAlignment(Pos.CENTER_LEFT);
		add(threadsRow, 1, row++);

		add(new AText("Excluded folders", ETextVariant.BOLD), 0, row);
		ExcludeList.setItems(Excludes);
		ExcludeList.setPrefHeight(140);
		ExcludeList.setCellFactory(list -> new ListCell<>()
		{
			private final AText Label = new AText("", ETextVariant.MONO_MUTED);

			@Override
			protected void updateItem(String Item, boolean Empty)
			{
				super.updateItem(Item, Empty);

				if (Empty || Item == null)
				{
					setGraphic(null);
					return;
				}

				Label.setText(Item);
				setGraphic(Label);
			}
		});

		VBox excludeBox = new VBox(6, ExcludeList, new HBox(8, AddExcludeButton, RemoveExcludeButton));
		VBox.setVgrow(ExcludeList, Priority.ALWAYS);
		GridPane.setVgrow(excludeBox, Priority.ALWAYS);
		add(excludeBox, 1, row++);

		add(ErrorText, 1, row);
		ErrorText.wrappingWidthProperty().bind(Bindings.max(widthProperty().subtract(180), 100.0));

		InstallCommitHandlers(DirField);
		InstallCommitHandlers(PercentField);
		InstallCommitHandlers(ThreadsField);

		BrowseDirButton.setOnAction(event -> BrowseDirectory());
		AddExcludeButton.setOnAction(event -> AddExclude());
		RemoveExcludeButton.setOnAction(event -> RemoveExclude());
		RemoveExcludeButton.setDisable(true);

		ExcludeList.getSelectionModel().selectedItemProperty().addListener((observable, oldValue, newValue) -> RemoveExcludeButton.setDisable(!Interactive || Current == null || newValue == null));

		SetFolder(null);
	}

	/**
	 * Binds the form to an entry.
	 *
	 * <p>Repopulating happens with {@link #Loading} set so the commit handlers
	 * stay quiet, and the invalid flag is reset because the fields now mirror the
	 * model again.
	 *
	 * @param Folder Entry to edit, or null to clear and disable the form.
	 */
	public void SetFolder(FolderConfig Folder)
	{
		Current = Folder;
		Loading = true;

		try
		{
			DirField.setText(Folder == null ? "" : Folder.GetDir());
			PercentField.setText(Folder == null ? "" : Integer.toString(Folder.GetCachePercent()));
			ThreadsField.setText(Folder == null ? "" : Integer.toString(Folder.GetThreads()));

			Excludes.clear();
			if (Folder != null)
			{
				Excludes.setAll(Folder.GetExcludeDir());
			}

			Invalid = false;
			ClearError();
			ApplyEnabled();
		}
		finally
		{
			Loading = false;
		}
	}

	/**
	 * Commits pending text-field edits to the model. Validation is atomic: the
	 * three text fields are checked together before any of them is applied, so a
	 * rejected percentage cannot leave a half-applied directory change behind.
	 *
	 * <p>The owner is notified only when a value actually changed, so committing
	 * unchanged text (a focus change, a row switch) does not mark settings dirty.
	 *
	 * @return True when every field holds valid input.
	 */
	public boolean Commit()
	{
		if (Loading || Current == null)
		{
			return true;
		}

		String beforeDir = Current.GetDir();
		int beforePercent = Current.GetCachePercent();
		int beforeThreads = Current.GetThreads();

		String error = ApplyFields(DirField.getText(), PercentField.getText(), ThreadsField.getText());

		if (error == null)
		{
			Invalid = false;
			ClearError();
		}
		else
		{
			Invalid = true;
			ShowError(error);
		}

		boolean changed = !beforeDir.equals(Current.GetDir()) || beforePercent != Current.GetCachePercent() || beforeThreads != Current.GetThreads();

		if (changed)
		{
			NotifyChanged();
		}

		return !Invalid;
	}

	/**
	 * Tells whether the last {@link #Commit()} accepted every field.
	 *
	 * @return True when the form holds valid input.
	 */
	public boolean IsValid()
	{
		return !Invalid;
	}

	/**
	 * Enables or disables editing, for example while a caching run is in flight.
	 * With no bound entry, the form always stays disabled.
	 *
	 * @param Enabled Whether editing is allowed.
	 */
	public void SetEnabled(boolean Enabled)
	{
		Interactive = Enabled;
		ApplyEnabled();
	}

	/**
	 * Opens a directory chooser and writes the selection into the model.
	 */
	private void BrowseDirectory()
	{
		if (Current == null)
		{
			return;
		}

		DirectoryChooser chooser = new DirectoryChooser();
		chooser.setTitle("Choose a folder to cache");

		Path current = TryPath(Current.GetDir());
		if (current != null && Files.isDirectory(current))
		{
			chooser.setInitialDirectory(current.toFile());
		}

		File chosen = chooser.showDialog(GetWindow());
		if (chosen != null)
		{
			DirField.setText(chosen.toPath().toAbsolutePath().normalize().toString());
			Commit();
		}
	}

	/**
	 * Adds an excluded sub-folder after checking that it sits inside the base.
	 */
	private void AddExclude()
	{
		if (Current == null)
		{
			return;
		}

		// Apply pending directory text first so exclusions are checked against
		// what the user just typed, not against the last committed path.
		if (!Commit())
		{
			ShowError("Fix the directory before adding exclusions.");
			return;
		}

		Path base = TryPath(Current.GetDir());
		if (base == null)
		{
			ShowError("Set a valid base directory before adding exclusions.");
			return;
		}

		DirectoryChooser chooser = new DirectoryChooser();
		chooser.setTitle("Choose a folder to exclude");

		if (Files.isDirectory(base))
		{
			chooser.setInitialDirectory(base.toFile());
		}

		File chosen = chooser.showDialog(GetWindow());
		if (chosen == null)
		{
			return;
		}

		Path exclude = chosen.toPath().toAbsolutePath().normalize();

		if (exclude.equals(base))
		{
			ShowError("The base directory itself cannot be excluded.");
			return;
		}

		if (!exclude.startsWith(base))
		{
			ShowError("The excluded folder must be inside " + base + ".");
			return;
		}

		List<String> before = Current.GetExcludeDir();

		try
		{
			Current.AddExcludeDir(exclude.toString());
		}
		catch (IllegalArgumentException error)
		{
			ShowError(error.getMessage());
			return;
		}

		Excludes.setAll(Current.GetExcludeDir());
		ClearError();

		if (!before.equals(Current.GetExcludeDir()))
		{
			NotifyChanged();
		}
	}

	/**
	 * Removes the selected excluded sub-folder from the model, notifying the owner
	 * only when the entry actually changed.
	 */
	private void RemoveExclude()
	{
		String selected = ExcludeList.getSelectionModel().getSelectedItem();
		if (Current == null || selected == null)
		{
			return;
		}

		List<String> before = Current.GetExcludeDir();

		Current.RemoveExcludeDir(selected);
		Excludes.setAll(Current.GetExcludeDir());
		RemoveExcludeButton.setDisable(true);
		ClearError();

		if (!before.equals(Current.GetExcludeDir()))
		{
			NotifyChanged();
		}
	}

	/**
	 * Applies the three text fields atomically, or reports the first problem.
	 *
	 * @param DirValue     Raw directory text.
	 * @param PercentValue Raw cache-percent text.
	 * @param ThreadsValue Raw thread-count text.
	 * @return Null when the model was updated, otherwise the message to display.
	 */
	private String ApplyFields(String DirValue, String PercentValue, String ThreadsValue)
	{
		String dir;
		int percent;
		int threads;

		dir = DirValue == null ? "" : DirValue.trim();

		try
		{
			percent = Integer.parseInt(PercentValue == null ? "" : PercentValue.trim());
		}
		catch (NumberFormatException error)
		{
			return "Cache percent must be a whole number between 0 and 100.";
		}

		try
		{
			threads = Integer.parseInt(ThreadsValue == null ? "" : ThreadsValue.trim());
		}
		catch (NumberFormatException error)
		{
			return "Threads must be 0 (all cores) or a whole number up to " + FolderConfig.MaxThreads + ".";
		}

		try
		{
			// Validate the whole combination first so a bad field cannot leave a
			// half-applied directory or percentage in the model.
			new FolderConfig(dir, percent, threads, Current.GetExcludeDir());
		}
		catch (IllegalArgumentException error)
		{
			return error.getMessage();
		}

		Current.SetDir(dir);
		Current.SetCachePercent(percent);
		Current.SetThreads(threads);
		return null;
	}

	/**
	 * Commits pending text when a field loses focus or the user presses Enter.
	 */
	private void InstallCommitHandlers(ATextField Field)
	{
		Field.setOnAction(event -> Commit());
		Field.focusedProperty().addListener((observable, wasFocused, isFocused) ->
		{
			if (!isFocused)
			{
				Commit();
			}
		});
	}

	/**
	 * Enables controls only when both the run state and a selection allow it.
	 */
	private void ApplyEnabled()
	{
		boolean enabled = Interactive && Current != null;

		DirField.setDisable(!enabled);
		PercentField.setDisable(!enabled);
		ThreadsField.setDisable(!enabled);
		ExcludeList.setDisable(!enabled);
		BrowseDirButton.setDisable(!enabled);
		AddExcludeButton.setDisable(!enabled);
		RemoveExcludeButton.setDisable(!enabled || ExcludeList.getSelectionModel().getSelectedItem() == null);
	}

	/**
	 * Sends the change notification upstream.
	 */
	private void NotifyChanged()
	{
		OnChanged.accept(Current);
	}

	/**
	 * Shows an inline validation message.
	 */
	private void ShowError(String Message)
	{
		ErrorText.setText(Message == null ? "" : Message);
	}

	/**
	 * Clears the inline validation message.
	 */
	private void ClearError()
	{
		ErrorText.setText("");
	}

	/**
	 * Returns the owning window, or null before the form is attached.
	 */
	private Window GetWindow()
	{
		return getScene() == null ? null : getScene().getWindow();
	}

	/**
	 * Parses a path, returning null when the text is not usable.
	 */
	private static Path TryPath(String Value)
	{
		try
		{
			return Value == null || Value.isBlank() ? null : Path.of(Value);
		}
		catch (RuntimeException error)
		{
			return null;
		}
	}
}

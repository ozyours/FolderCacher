package org.foldercacher.ui;

import com.atlasui.Type.ETextVariant;
import com.atlasui.UI.Components.AText;
import org.foldercacher.config.FolderConfig;
import javafx.scene.control.ListCell;
import javafx.scene.layout.VBox;

import java.nio.file.Path;

/**
 * Two-line list row for a configured directory: the folder name in bold and the
 * full path plus its settings in monospace muted text.
 *
 * <p>The row is a pure projection of the model — it re-reads the entry each time
 * it is filled — so the owner has to call {@code refresh()} after an edit instead
 * of relying on property bindings.
 */
final class FolderListCell extends ListCell<FolderConfig>
{
	/**
	 * Container reused for every row this cell renders.
	 */
	private final VBox Layout = new VBox(2);

	/**
	 * Folder name (last path segment).
	 */
	private final AText Name = new AText("", ETextVariant.BOLD);

	/**
	 * Full path and the entry's cache settings.
	 */
	private final AText Detail = new AText("", ETextVariant.MONO_MUTED);

	/**
	 * Builds the reusable row.
	 */
	FolderListCell()
	{
		super();
		Layout.getChildren().addAll(Name, Detail);
	}

	/**
	 * Fills the row for the item, or clears the graphic for empty cells.
	 *
	 * @param Item  Folder entry being rendered.
	 * @param Empty Whether the cell is empty.
	 */
	@Override
	protected void updateItem(FolderConfig Item, boolean Empty)
	{
		super.updateItem(Item, Empty);

		if (Empty || Item == null)
		{
			setGraphic(null);
			return;
		}

		Path dir = Item.GetDirPath();
		Path name = dir.getFileName();
		int threads = Item.GetThreads();
		int excludes = Item.GetExcludeDir().size();

		Name.setText(name == null ? dir.toString() : name.toString());

		StringBuilder detail = new StringBuilder();
		detail.append(dir).append("  ·  ").append(Item.GetCachePercent()).append("%").append("  ·  ").append(threads == 0 ? "all cores" : threads + " threads");

		if (excludes > 0)
		{
			detail.append("  ·  ").append(excludes).append(excludes == 1 ? " exclusion" : " exclusions");
		}

		Detail.setText(detail.toString());
		setGraphic(Layout);
	}
}

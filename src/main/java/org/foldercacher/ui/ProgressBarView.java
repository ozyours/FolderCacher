package org.foldercacher.ui;

import com.atlasui.Theme.ColorPalette;
import com.atlasui.Theme.IThemeChangeEvent;
import com.atlasui.Theme.ThemeManager;
import com.atlasui.Type.ThemeColor;
import javafx.beans.property.DoubleProperty;
import javafx.beans.property.SimpleDoubleProperty;
import javafx.scene.layout.Region;

import java.util.Map;

/**
 * Slim determinate progress bar drawn with palette colors. JavaFX's stock
 * {@code ProgressBar} is not part of AtlasUI's themed component set, so this
 * region-based bar re-colors itself through {@link IThemeChangeEvent} instead
 * of depending on the default Modena skin.
 */
public final class ProgressBarView extends Region implements IThemeChangeEvent
{
	/**
	 * Unfilled background.
	 */
	private final Region Track = new Region();

	/**
	 * Filled portion, whose width is the fraction of the track.
	 */
	private final Region Fill = new Region();

	/**
	 * Completion in the range 0..1.
	 */
	private final DoubleProperty Fraction = new SimpleDoubleProperty(0);

	/**
	 * Creates the bar and registers it as a theme listener.
	 */
	public ProgressBarView()
	{
		getChildren().addAll(Track, Fill);
		setMinHeight(8);
		setPrefHeight(8);
		setMaxWidth(Double.MAX_VALUE);

		Fraction.addListener((observable, oldValue, newValue) -> requestLayout());
		widthProperty().addListener((observable, oldValue, newValue) -> requestLayout());

		ThemeManager.Instance.AddIThemeChangeEvent(this);
		ApplyColors(ThemeManager.Instance.GetPalette());
	}

	/**
	 * Sets completion.
	 *
	 * @param Value Fraction in the range 0..1; values outside are clamped.
	 */
	public void SetFraction(double Value)
	{
		Fraction.set(Math.clamp(Value, 0.0, 1.0));
	}

	/**
	 * Returns current completion.
	 *
	 * @return Fraction in the range 0..1.
	 */
	public double GetFraction()
	{
		return Fraction.get();
	}

	/**
	 * Places the track across the full width and the fill across the completed
	 * share of it.
	 */
	@Override
	protected void layoutChildren()
	{
		double width = getWidth();
		double height = getHeight();

		Track.resizeRelocate(0, 0, width, height);
		Fill.resizeRelocate(0, 0, width * Fraction.get(), height);
	}

	/**
	 * Re-colors the bar when the palette changes.
	 *
	 * @param Palette Active palette.
	 */
	@Override
	public void Event(ColorPalette Palette)
	{
		ApplyColors(Palette);
	}

	/**
	 * Applies the secondary (track) and primary (fill) palette slots.
	 */
	private void ApplyColors(ColorPalette Palette)
	{
		Map<String, ThemeColor> lookup = Palette.GetColorLookup();
		Track.setStyle("-fx-background-color: " + Palette.GetSecondaryColor().GetHex(lookup) + "; -fx-background-radius: 4;");
		Fill.setStyle("-fx-background-color: " + Palette.GetPrimaryColor().GetHex(lookup) + "; -fx-background-radius: 4;");
	}
}

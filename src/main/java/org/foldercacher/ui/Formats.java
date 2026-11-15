package org.foldercacher.ui;

import java.time.Duration;
import java.util.Locale;

/**
 * Human-readable formatting used by the main view. Kept separate from the view
 * so the arithmetic is unit-testable without starting the JavaFX toolkit.
 */
public final class Formats
{
	private Formats()
	{
	}

	/**
	 * Formats a byte count with binary units.
	 *
	 * <p>Values above TiB keep the TiB unit rather than growing into PiB: the UI
	 * only needs a readable magnitude and the scale is capped to keep the unit
	 * table small.
	 *
	 * @param Bytes Count in bytes; negative values are treated as 0.
	 * @return Text such as {@code 512 B} or {@code 1.5 MiB}.
	 */
	public static String Bytes(long Bytes)
	{
		if (Bytes < 1024)
		{
			return Math.max(0, Bytes) + " B";
		}

		double value = Bytes;
		String[] units = { "KiB", "MiB", "GiB", "TiB" };
		int unit = -1;

		while (value >= 1024 && unit < units.length - 1)
		{
			value /= 1024;
			unit++;
		}

		return String.format(Locale.ROOT, "%.1f %s", value, units[unit]);
	}

	/**
	 * Formats an elapsed duration. Sub-minute values keep one decimal; longer
	 * values round to whole seconds so {@code 59.6 s} never renders as
	 * {@code 1 min 60 s}. Once an hour is involved the seconds are dropped too,
	 * because the footer only needs a coarse figure for long runs.
	 *
	 * @param Elapsed Duration to format; negative durations yield {@code 0.0 s}.
	 * @return Text such as {@code 3.4 s}, {@code 2 min 05 s} or {@code 1 h 07 min}.
	 */
	public static String Duration(Duration Elapsed)
	{
		double seconds = Math.max(0, Elapsed.toMillis()) / 1000.0;
		long total = Math.round(seconds);

		if (total < 60)
		{
			return String.format(Locale.ROOT, "%.1f s", seconds);
		}

		long hours = total / 3600;
		long minutes = (total % 3600) / 60;
		long remainder = total % 60;

		if (hours > 0)
		{
			return String.format(Locale.ROOT, "%d h %02d min", hours, minutes);
		}

		return String.format(Locale.ROOT, "%d min %02d s", minutes, remainder);
	}

	/**
	 * Formats a count with a plural suffix when needed.
	 *
	 * @param Count    Number of items.
	 * @param Singular Singular noun.
	 * @return Text such as {@code 1 file} or {@code 3 files}.
	 */
	public static String Plural(int Count, String Singular)
	{
		return Count + " " + Singular + (Count == 1 ? "" : "s");
	}
}

package org.foldercacher.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.time.Duration;

import org.junit.jupiter.api.Test;

/**
 * Pins the formatting rules the footer and the directory list depend on: binary
 * units, the sub-minute/minute boundary, hour output and plural suffixes.
 *
 * <p>{@link Formats} is static and toolkit-free by design, which is why these
 * cases can run without starting JavaFX.
 */
class FormatsTest
{
	@Test
	void FormatsBytesWithBinaryUnits()
	{
		assertEquals("0 B", Formats.Bytes(0));
		assertEquals("512 B", Formats.Bytes(512));
		assertEquals("1.0 KiB", Formats.Bytes(1024));
		assertEquals("1.5 KiB", Formats.Bytes(1536));
		assertEquals("1.0 MiB", Formats.Bytes(1024L * 1024));
		assertEquals("1.0 GiB", Formats.Bytes(1024L * 1024 * 1024));
	}

	@Test
	void FormatsDurations()
	{
		assertEquals("0.0 s", Formats.Duration(Duration.ofMillis(0)));
		assertEquals("0.0 s", Formats.Duration(Duration.ofMillis(-5)));
		assertEquals("3.4 s", Formats.Duration(Duration.ofMillis(3400)));
		assertEquals("1 min 05 s", Formats.Duration(Duration.ofSeconds(65)));
		assertEquals("1 min 00 s", Formats.Duration(Duration.ofMillis(59_600)));
		assertEquals("59 min 59 s", Formats.Duration(Duration.ofSeconds(3599)));
		assertEquals("1 h 00 min", Formats.Duration(Duration.ofSeconds(3600)));
		assertEquals("2 h 07 min", Formats.Duration(Duration.ofSeconds(7620)));
	}

	@Test
	void PluralizesCounts()
	{
		assertEquals("0 files", Formats.Plural(0, "file"));
		assertEquals("1 file", Formats.Plural(1, "file"));
		assertEquals("2 files", Formats.Plural(2, "file"));
	}
}

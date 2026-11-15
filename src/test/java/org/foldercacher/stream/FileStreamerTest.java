package org.foldercacher.stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class FileStreamerTest
{
	@TempDir
	Path Temp;

	@Test
	void PercentageIsRoundedUp()
	{
		assertEquals(0, FileStreamer.CalculateBytesToRead(0, 50));
		assertEquals(0, FileStreamer.CalculateBytesToRead(-5, 50));
		assertEquals(0, FileStreamer.CalculateBytesToRead(100, 0));
		assertEquals(50, FileStreamer.CalculateBytesToRead(100, 50));
		assertEquals(100, FileStreamer.CalculateBytesToRead(100, 100));
		assertEquals(1, FileStreamer.CalculateBytesToRead(1, 50));
		assertEquals(2, FileStreamer.CalculateBytesToRead(3, 50));
		assertEquals(51, FileStreamer.CalculateBytesToRead(101, 50));
	}

	@Test
	void ReadsOnlyRequestedShareAcrossMultipleBuffers() throws IOException
	{
		Path file = Temp.resolve("file.bin");
		Files.write(file, new byte[100]);
		FileStreamer streamer = new FileStreamer(8);

		StreamOutcome outcome = streamer.Stream(file, 50);

		assertEquals(50, outcome.BytesRead());
		assertFalse(outcome.Cancelled());
	}

	@Test
	void ReadsWholeFileAtHundredPercent() throws IOException
	{
		Path file = Temp.resolve("file.bin");
		Files.write(file, new byte[97]);
		FileStreamer streamer = new FileStreamer(8);

		assertEquals(97, streamer.Stream(file, 100).BytesRead());
	}

	@Test
	void ZeroPercentReadsNothing() throws IOException
	{
		Path file = Temp.resolve("file.bin");
		Files.write(file, new byte[10]);

		assertEquals(0, new FileStreamer(8).Stream(file, 0).BytesRead());
	}

	@Test
	void CancellationStopsBeforeFirstRead() throws IOException
	{
		Path file = Temp.resolve("file.bin");
		Files.write(file, new byte[100]);

		StreamOutcome outcome = new FileStreamer(8).Stream(file, 100, 100, () -> true);

		assertTrue(outcome.Cancelled());
		assertEquals(0, outcome.BytesRead());
	}

	@Test
	void SizeCapturedDuringEnumerationIsHonoured() throws IOException
	{
		Path file = Temp.resolve("file.bin");
		Files.write(file, new byte[100]);

		StreamOutcome outcome = new FileStreamer(8).Stream(file, 40, 50, () -> false);

		assertEquals(20, outcome.BytesRead());
		assertFalse(outcome.Cancelled());
	}

	@Test
	void MissingFileThrows()
	{
		Path missing = Temp.resolve("missing.bin");

		assertThrows(IOException.class, () -> new FileStreamer(8).Stream(missing, 50));
	}

	@Test
	void RejectsInvalidArguments()
	{
		assertThrows(IllegalArgumentException.class, () -> new FileStreamer(0));
		assertThrows(IllegalArgumentException.class, () -> FileStreamer.CalculateBytesToRead(10, 101));
		assertEquals(1024 * 1024, new FileStreamer().GetBufferSize());
	}
}

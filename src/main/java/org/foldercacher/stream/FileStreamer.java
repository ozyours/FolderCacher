package org.foldercacher.stream;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.function.BooleanSupplier;

/**
 * Reads a bounded prefix of a file through an {@link InputStream} so the
 * operating system can place the touched pages in its file cache. FolderCacher
 * deliberately does not cache anything itself: it only issues sequential reads.
 *
 * <p>The read cap is a percentage of the file size, rounded up, so a
 * non-empty file always contributes at least one byte when
 * {@code CachePercent > 0}. Reads go through a reusable per-thread buffer
 * (1 MiB by default): sequential bulk reads keep syscall overhead low and
 * avoid the per-file allocation costs of a fresh array.</p>
 *
 * <p>Thread safety: one instance may be shared by a whole worker pool. The
 * buffer is thread-local and never escapes the calling thread.</p>
 */
public final class FileStreamer
{
	/**
	 * Default read buffer: large enough to keep syscall overhead low, small
	 * enough that a fully saturated pool stays below a few dozen MiB.
	 */
	public static final int DefaultBufferSize = 1024 * 1024;

	/**
	 * Size of the per-thread read buffer.
	 */
	private final int BufferSize;

	/**
	 * Lazily allocated buffer, one per worker thread that streams files.
	 */
	private final ThreadLocal<byte[]> Buffers;

	/**
	 * Creates a streamer with {@link #DefaultBufferSize}.
	 */
	public FileStreamer()
	{
		this(DefaultBufferSize);
	}

	/**
	 * Creates a streamer with an explicit buffer size, which tests use to force
	 * multiple read iterations.
	 *
	 * @param BufferSize Positive buffer size in bytes.
	 */
	public FileStreamer(int BufferSize)
	{
		if (BufferSize <= 0)
		{
			throw new IllegalArgumentException("BufferSize must be positive but was " + BufferSize);
		}

		this.BufferSize = BufferSize;
		this.Buffers = ThreadLocal.withInitial(() -> new byte[this.BufferSize]);
	}

	/**
	 * Returns the configured buffer size.
	 *
	 * @return Buffer size in bytes.
	 */
	public int GetBufferSize()
	{
		return BufferSize;
	}

	/**
	 * Streams the configured share of a file, sizing it from disk.
	 *
	 * @param File         File to read; must be a regular file.
	 * @param CachePercent Percentage of the file to read (0..100).
	 * @return Bytes read and whether streaming was cancelled.
	 * @throws IOException If the file cannot be sized or read.
	 */
	public StreamOutcome Stream(Path File, int CachePercent) throws IOException
	{
		return Stream(File, Files.size(File), CachePercent, () -> false);
	}

	/**
	 * Streams the configured share of a file using a size captured earlier,
	 * avoiding a second stat call on the run hot path.
	 *
	 * @param File         File to read; must be a regular file.
	 * @param FileSize     Size observed during enumeration, in bytes.
	 * @param CachePercent Percentage of the file to read (0..100).
	 * @param Cancelled    Polled before each read; true stops early.
	 * @return Bytes read and whether streaming was cancelled.
	 * @throws IOException If the file cannot be opened or read.
	 */
	public StreamOutcome Stream(Path File, long FileSize, int CachePercent, BooleanSupplier Cancelled) throws IOException
	{
		if (File == null)
		{
			throw new IllegalArgumentException("File must not be null");
		}

		if (Cancelled == null)
		{
			throw new IllegalArgumentException("Cancelled must not be null");
		}

		long target = CalculateBytesToRead(FileSize, CachePercent);
		if (target <= 0)
		{
			return new StreamOutcome(0, false);
		}

		byte[] buffer = Buffers.get();
		long total = 0;

		try (InputStream stream = Files.newInputStream(File))
		{
			while (total < target)
			{
				if (Cancelled.getAsBoolean())
				{
					return new StreamOutcome(total, true);
				}

				int wanted = (int) Math.min(buffer.length, target - total);
				int read = stream.read(buffer, 0, wanted);
				if (read < 0)
				{
					break;
				}

				total += read;
			}
		}

		return new StreamOutcome(total, false);
	}

	/**
	 * Computes how many bytes make up {@code CachePercent} of a file.
	 * The result is rounded up so that small files still get touched, and it
	 * uses integer arithmetic that cannot overflow for any {@code long} size.
	 *
	 * @param FileSize     File size in bytes; negative values yield 0.
	 * @param CachePercent Percentage in the range 0..100.
	 * @return The byte cap for this file.
	 * @throws IllegalArgumentException If the percentage is outside 0..100.
	 */
	public static long CalculateBytesToRead(long FileSize, int CachePercent)
	{
		if (CachePercent < 0 || CachePercent > 100)
		{
			throw new IllegalArgumentException("CachePercent must be between 0 and 100 but was " + CachePercent);
		}

		if (FileSize <= 0 || CachePercent == 0)
		{
			return 0;
		}

		if (CachePercent == 100)
		{
			return FileSize;
		}

		long whole = FileSize / 100;
		long remainder = FileSize % 100;
		long bytes = whole * CachePercent + (remainder * CachePercent + 99) / 100;

		return Math.min(bytes, FileSize);
	}
}

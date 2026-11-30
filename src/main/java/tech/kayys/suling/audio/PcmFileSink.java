package tech.kayys.suling.audio;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.util.Objects;

/**
 * Writes bounded chunks of headerless interleaved PCM using positional file I/O.
 *
 * <p>The sink never changes the channel's shared position and does not truncate
 * the file. The caller chooses the initial byte offset and remains responsible
 * for any desired truncation.</p>
 */
public final class PcmFileSink implements PcmAudioSink {
    private final FileChannel channel;
    private final PcmAudioFormat format;
    private final int maxFramesPerWrite;
    private final int frameSizeBytes;
    private final byte[] scratch;
    private final boolean closeUnderlying;
    private long filePosition;
    private boolean finished;
    private boolean failed;
    private boolean closed;

    public PcmFileSink(
            FileChannel channel,
            PcmAudioFormat format,
            long startOffsetBytes,
            int maxFramesPerWrite,
            boolean closeUnderlying) {
        this.channel = Objects.requireNonNull(channel, "channel");
        this.format = Objects.requireNonNull(format, "format").withFrames(0);
        if (!channel.isOpen()) {
            throw new IllegalArgumentException("channel must be open");
        }
        if (startOffsetBytes < 0) {
            throw new IllegalArgumentException("startOffsetBytes must be >= 0");
        }
        if (maxFramesPerWrite < 1) {
            throw new IllegalArgumentException("maxFramesPerWrite must be positive");
        }
        this.frameSizeBytes = format.frameSizeBytes();
        if (startOffsetBytes % frameSizeBytes != 0) {
            throw new IllegalArgumentException("startOffsetBytes must be frame-aligned");
        }
        this.filePosition = startOffsetBytes;
        this.maxFramesPerWrite = maxFramesPerWrite;
        this.scratch = new byte[Math.multiplyExact(maxFramesPerWrite, frameSizeBytes)];
        this.closeUnderlying = closeUnderlying;
    }

    @Override
    public PcmAudioFormat format() {
        ensureOpen();
        return format;
    }

    @Override
    public int maxFramesPerWrite() {
        return maxFramesPerWrite;
    }

    public long positionBytes() {
        ensureOpen();
        return filePosition;
    }

    /**
     * Writes one borrowed view synchronously. Oversized chunks are rejected;
     * callers split them explicitly to preserve bounded memory use.
     *
     * <p>If an I/O failure occurs after a partial write, the sink is poisoned
     * because the chunk may already have been partially committed.</p>
     */
    @Override
    public void write(AudioBufferView input) throws IOException {
        Objects.requireNonNull(input, "input");
        ensureWritable();
        if (!sameFormat(input.format(), format)) {
            throw new IllegalArgumentException("Input PCM format does not match file format");
        }
        if (input.frameCount() > maxFramesPerWrite) {
            throw new IllegalArgumentException(
                    "Input exceeds maxFramesPerWrite: " + maxFramesPerWrite);
        }
        int byteCount = Math.toIntExact(input.byteSize());
        for (int i = 0; i < byteCount; i++) {
            scratch[i] = input.getByte(i);
        }

        ByteBuffer bytes = ByteBuffer.wrap(scratch, 0, byteCount);
        try {
            while (bytes.hasRemaining()) {
                int written = channel.write(bytes, filePosition);
                if (written <= 0) {
                    throw new IOException("FileChannel made no progress while writing PCM data");
                }
                filePosition = Math.addExact(filePosition, written);
            }
        } catch (IOException | RuntimeException failure) {
            failed = true;
            throw failure;
        }
    }

    /** Forces written data to the storage device and prevents further writes. */
    @Override
    public void finish() throws IOException {
        ensureOpen();
        if (failed) {
            throw new IllegalStateException("PCM file sink failed and cannot be finished");
        }
        if (!finished) {
            try {
                channel.force(false);
                finished = true;
            } catch (IOException failure) {
                failed = true;
                throw failure;
            }
        }
    }

    @Override
    public void close() throws IOException {
        if (!closed) {
            IOException closeFailure = null;
            try {
                if (!finished && !failed) {
                    finish();
                }
            } catch (IOException failure) {
                closeFailure = failure;
            } finally {
                closed = true;
                if (closeUnderlying) {
                    try {
                        channel.close();
                    } catch (IOException failure) {
                        if (closeFailure == null) {
                            closeFailure = failure;
                        } else {
                            closeFailure.addSuppressed(failure);
                        }
                    }
                }
            }
            if (closeFailure != null) {
                throw closeFailure;
            }
        }
    }

    private void ensureWritable() {
        ensureOpen();
        if (failed) {
            throw new IllegalStateException("PCM file sink failed and cannot accept more writes");
        }
        if (finished) {
            throw new IllegalStateException("PCM file sink has been finished");
        }
    }

    private void ensureOpen() {
        if (closed) {
            throw new IllegalStateException("PCM file sink is closed");
        }
    }

    private static boolean sameFormat(PcmAudioFormat left, PcmAudioFormat right) {
        return left.channels() == right.channels()
                && left.sampleRate() == right.sampleRate()
                && left.sampleFormat() == right.sampleFormat();
    }
}

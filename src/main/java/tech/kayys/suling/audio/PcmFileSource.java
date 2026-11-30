package tech.kayys.suling.audio;

import java.io.EOFException;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.util.Objects;

/**
 * Reads bounded chunks of headerless interleaved PCM using positional file I/O.
 *
 * <p>The file size is snapshotted at construction. The selected byte range must
 * contain complete PCM frames. Reads do not change the channel's shared position.
 * Returned buffers are independently owned by the caller.</p>
 */
public final class PcmFileSource implements PcmAudioSource {
    private final FileChannel channel;
    private final PcmAudioFormat format;
    private final int maxFramesPerRead;
    private final int frameSizeBytes;
    private final byte[] pending;
    private final boolean closeUnderlying;
    private long filePosition;
    private long fileBytesRemaining;
    private int pendingBytes;
    private boolean closed;

    public PcmFileSource(
            FileChannel channel,
            PcmAudioFormat format,
            long startOffsetBytes,
            int maxFramesPerRead,
            boolean closeUnderlying) throws IOException {
        this.channel = Objects.requireNonNull(channel, "channel");
        this.format = Objects.requireNonNull(format, "format").withFrames(0);
        if (!channel.isOpen()) {
            throw new IllegalArgumentException("channel must be open");
        }
        if (startOffsetBytes < 0) {
            throw new IllegalArgumentException("startOffsetBytes must be >= 0");
        }
        if (maxFramesPerRead < 1) {
            throw new IllegalArgumentException("maxFramesPerRead must be positive");
        }
        this.frameSizeBytes = format.frameSizeBytes();
        if (startOffsetBytes % frameSizeBytes != 0) {
            throw new IllegalArgumentException("startOffsetBytes must be frame-aligned");
        }
        long size = channel.size();
        if (startOffsetBytes > size) {
            throw new IllegalArgumentException("startOffsetBytes exceeds file size");
        }
        this.filePosition = startOffsetBytes;
        this.fileBytesRemaining = size - startOffsetBytes;
        if (fileBytesRemaining % frameSizeBytes != 0) {
            throw new IOException("Raw PCM file range ends with an incomplete sample frame");
        }
        this.maxFramesPerRead = maxFramesPerRead;
        this.pending = new byte[Math.multiplyExact(maxFramesPerRead, frameSizeBytes)];
        this.closeUnderlying = closeUnderlying;
    }

    @Override
    public PcmAudioFormat format() {
        ensureOpen();
        return format;
    }

    @Override
    public int maxFramesPerRead() {
        return maxFramesPerRead;
    }

    public long remainingFrames() {
        ensureOpen();
        return (pendingBytes + fileBytesRemaining) / frameSizeBytes;
    }

    @Override
    public boolean isEndOfStream() {
        return pendingBytes == 0 && fileBytesRemaining == 0;
    }

    /**
     * Reads up to the configured frame limit. Returns null when the snapshotted
     * file range has been consumed. If allocation fails, already-read bytes are
     * retained and the next call can retry.
     */
    @Override
    public AudioBuffer read(AudioMemoryAllocator allocator) throws IOException {
        Objects.requireNonNull(allocator, "allocator");
        ensureOpen();
        long targetLong = Math.min((long) pending.length, pendingBytes + fileBytesRemaining);
        if (targetLong == 0) {
            return null;
        }
        int targetBytes = Math.toIntExact(targetLong);
        while (pendingBytes < targetBytes) {
            ByteBuffer destination = ByteBuffer.wrap(pending, pendingBytes, targetBytes - pendingBytes);
            int count = channel.read(destination, filePosition);
            if (count < 0) {
                throw new EOFException("PCM file was truncated while being read");
            }
            if (count == 0) {
                throw new IOException("FileChannel made no progress while reading PCM data");
            }
            pendingBytes += count;
            filePosition = Math.addExact(filePosition, count);
            fileBytesRemaining -= count;
        }

        int frames = targetBytes / frameSizeBytes;
        int bytes = Math.multiplyExact(frames, frameSizeBytes);
        AudioBuffer result = Objects.requireNonNull(
                allocator.allocate(format.withFrames(frames), frames), "allocator returned null");
        boolean completed = false;
        try {
            if (result.isClosed() || result.frameCount() != frames
                    || result.byteSize() != bytes || !sameFormat(result.format(), format)) {
                throw new IllegalStateException("Allocator returned an incompatible PCM buffer");
            }
            for (int i = 0; i < bytes; i++) {
                result.putByte(i, pending[i]);
            }
            completed = true;
        } finally {
            if (!completed) {
                result.close();
            }
        }
        pendingBytes = 0;
        return result;
    }

    @Override
    public void close() throws IOException {
        if (!closed) {
            closed = true;
            if (closeUnderlying) {
                channel.close();
            }
        }
    }

    private void ensureOpen() {
        if (closed) {
            throw new IllegalStateException("PCM file source is closed");
        }
    }

    private static boolean sameFormat(PcmAudioFormat left, PcmAudioFormat right) {
        return left.channels() == right.channels()
                && left.sampleRate() == right.sampleRate()
                && left.sampleFormat() == right.sampleFormat();
    }
}

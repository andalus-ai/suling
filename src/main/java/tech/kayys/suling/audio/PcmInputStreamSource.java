package tech.kayys.suling.audio;

import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.util.Objects;

/**
 * Reads bounded chunks of headerless, interleaved PCM from a Java input stream.
 * The caller supplies the format; this adapter does not parse containers or decode codecs.
 * Returned buffers are independently owned by the caller.
 */
public final class PcmInputStreamSource implements PcmAudioSource {
    private final InputStream input;
    private final PcmAudioFormat format;
    private final int maxFramesPerRead;
    private final int frameSizeBytes;
    private final byte[] pending;
    private final boolean closeUnderlying;
    private int pendingBytes;
    private boolean endOfStream;
    private boolean closed;

    public PcmInputStreamSource(
            InputStream input, PcmAudioFormat format,
            int maxFramesPerRead, boolean closeUnderlying) {
        this.input = Objects.requireNonNull(input, "input");
        this.format = Objects.requireNonNull(format, "format").withFrames(0);
        if (maxFramesPerRead < 1) {
            throw new IllegalArgumentException("maxFramesPerRead must be positive");
        }
        this.maxFramesPerRead = maxFramesPerRead;
        this.frameSizeBytes = format.frameSizeBytes();
        this.pending = new byte[Math.addExact(
                Math.multiplyExact(maxFramesPerRead, frameSizeBytes), frameSizeBytes - 1)];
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

    @Override
    public boolean isEndOfStream() {
        return endOfStream && pendingBytes == 0;
    }

    /**
     * Reads at most maxFramesPerRead frames. Returns null at clean EOF.
     * Partial frame bytes are retained across calls; incomplete EOF is an error.
     * If allocation fails, buffered bytes remain available for retry.
     */
    @Override
    public AudioBuffer read(AudioMemoryAllocator allocator) throws IOException {
        Objects.requireNonNull(allocator, "allocator");
        ensureOpen();
        while (!endOfStream && pendingBytes < frameSizeBytes) {
            int count = input.read(pending, pendingBytes, pending.length - pendingBytes);
            if (count < 0) {
                endOfStream = true;
            } else if (count == 0) {
                int value = input.read();
                if (value < 0) {
                    endOfStream = true;
                } else {
                    pending[pendingBytes++] = (byte) value;
                }
            } else {
                pendingBytes += count;
            }
        }

        int frames = Math.min(maxFramesPerRead, pendingBytes / frameSizeBytes);
        if (frames == 0) {
            if (endOfStream && pendingBytes != 0) {
                throw new EOFException("PCM input ended with " + pendingBytes
                        + " trailing byte(s); expected complete " + frameSizeBytes
                        + "-byte sample frames");
            }
            return null;
        }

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
        pendingBytes -= bytes;
        System.arraycopy(pending, bytes, pending, 0, pendingBytes);
        return result;
    }

    @Override
    public void close() throws IOException {
        if (!closed) {
            closed = true;
            if (closeUnderlying) {
                input.close();
            }
        }
    }

    private void ensureOpen() {
        if (closed) {
            throw new IllegalStateException("PCM input source is closed");
        }
    }

    private static boolean sameFormat(PcmAudioFormat left, PcmAudioFormat right) {
        return left.channels() == right.channels()
                && left.sampleRate() == right.sampleRate()
                && left.sampleFormat() == right.sampleFormat();
    }
}

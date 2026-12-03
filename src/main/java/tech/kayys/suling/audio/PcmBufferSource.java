package tech.kayys.suling.audio;

import java.io.IOException;
import java.util.Objects;

/**
 * Bounded in-memory source over a caller-owned PCM buffer.
 *
 * <p>The source borrows the supplied view and never closes its owner. Each
 * successful read copies at most the configured frame limit into a newly
 * allocated buffer whose ownership transfers to the caller.</p>
 */
public final class PcmBufferSource implements PcmAudioSource {
    private final AudioBufferView input;
    private final PcmAudioFormat format;
    private final int maxFramesPerRead;
    private long position;
    private boolean closed;

    public PcmBufferSource(AudioBufferView input, int maxFramesPerRead) {
        this.input = Objects.requireNonNull(input, "input");
        if (maxFramesPerRead < 1) {
            throw new IllegalArgumentException("maxFramesPerRead must be positive");
        }
        this.format = input.format().withFrames(0);
        this.maxFramesPerRead = maxFramesPerRead;
    }

    @Override
    public PcmAudioFormat format() {
        return format;
    }

    @Override
    public int maxFramesPerRead() {
        return maxFramesPerRead;
    }

    @Override
    public AudioBuffer read(AudioMemoryAllocator allocator) throws IOException {
        ensureOpen();
        Objects.requireNonNull(allocator, "allocator");
        long remaining = input.frameCount() - position;
        if (remaining == 0) {
            return null;
        }

        int frames = Math.toIntExact(Math.min(remaining, maxFramesPerRead));
        AudioBuffer output = allocator.allocate(format.withFrames(frames), frames);
        try {
            AudioBufferView source = input.sliceFrames(position, frames);
            AudioBufferView target = output.writableView();
            for (long offset = 0; offset < source.byteSize(); offset++) {
                target.putByte(offset, source.getByte(offset));
            }
            position += frames;
            return output;
        } catch (RuntimeException | Error failure) {
            output.close();
            throw failure;
        }
    }

    @Override
    public boolean isEndOfStream() {
        return position == input.frameCount();
    }

    /** Number of frames already copied out of the borrowed input. */
    public long framesRead() {
        return position;
    }

    @Override
    public void close() {
        closed = true;
    }

    private void ensureOpen() {
        if (closed) {
            throw new IllegalStateException("PCM buffer source is closed");
        }
    }
}

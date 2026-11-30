package tech.kayys.suling.audio;

import java.io.IOException;
import java.util.Objects;

/**
 * Bounded in-memory sink writing into a caller-owned destination buffer.
 *
 * <p>The destination capacity is fixed at construction. Writes copy bytes
 * synchronously; the sink never closes or reallocates the destination. The
 * caller may inspect the written prefix through {@link #writtenView()}.</p>
 */
public final class PcmBufferSink implements PcmAudioSink {
    private final AudioBuffer destination;
    private final PcmAudioFormat format;
    private final int maxFramesPerWrite;
    private long writtenFrames;
    private boolean finished;
    private boolean closed;

    public PcmBufferSink(AudioBuffer destination, int maxFramesPerWrite) {
        this.destination = Objects.requireNonNull(destination, "destination");
        if (destination.isClosed()) {
            throw new IllegalArgumentException("Destination buffer is closed");
        }
        if (maxFramesPerWrite < 1) {
            throw new IllegalArgumentException("maxFramesPerWrite must be positive");
        }
        if (maxFramesPerWrite > destination.frameCount()) {
            throw new IllegalArgumentException("maxFramesPerWrite exceeds destination capacity");
        }
        this.format = destination.format().withFrames(0);
        this.maxFramesPerWrite = maxFramesPerWrite;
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

    @Override
    public void write(AudioBufferView input) throws IOException {
        ensureWritable();
        Objects.requireNonNull(input, "input");
        PcmAudioFormat actual = input.format();
        if (actual.channels() != format.channels()
                || actual.sampleRate() != format.sampleRate()
                || actual.sampleFormat() != format.sampleFormat()) {
            throw new IllegalArgumentException("PCM format mismatch: expected "
                    + format + " but received " + actual);
        }

        long frames = input.frameCount();
        if (frames < 1 || frames > maxFramesPerWrite) {
            throw new IllegalArgumentException(
                    "Write must contain between 1 and " + maxFramesPerWrite + " frames");
        }
        if (frames > destination.frameCount() - writtenFrames) {
            throw new IllegalArgumentException("PCM buffer sink capacity exceeded");
        }

        AudioBufferView target = destination.writableView().sliceFrames(writtenFrames, frames);
        for (long offset = 0; offset < input.byteSize(); offset++) {
            target.putByte(offset, input.getByte(offset));
        }
        writtenFrames += frames;
    }

    @Override
    public void finish() {
        ensureOpen();
        finished = true;
    }

    /** Number of frames successfully committed to the destination. */
    public long writtenFrames() {
        ensureOpen();
        return writtenFrames;
    }

    /** Returns a borrowed, read-only view of the committed destination prefix. */
    public AudioBufferView writtenView() {
        ensureOpen();
        return destination.view().sliceFrames(0, writtenFrames);
    }

    public boolean isFinished() {
        return finished;
    }

    @Override
    public void close() {
        closed = true;
    }

    private void ensureWritable() {
        ensureOpen();
        if (finished) {
            throw new IllegalStateException("PCM buffer sink is finished");
        }
    }

    private void ensureOpen() {
        if (closed) {
            throw new IllegalStateException("PCM buffer sink is closed");
        }
    }
}

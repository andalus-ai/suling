package tech.kayys.suling.audio;

import java.io.IOException;
import java.io.OutputStream;
import java.util.Objects;

/**
 * Writes bounded chunks of headerless, interleaved PCM to a Java output stream.
 * This adapter does not write containers or encode compressed media.
 */
public final class PcmOutputStreamSink implements PcmAudioSink {
    private final OutputStream output;
    private final PcmAudioFormat format;
    private final int maxFramesPerWrite;
    private final byte[] scratch;
    private final boolean closeUnderlying;
    private boolean finished;
    private boolean closed;

    public PcmOutputStreamSink(
            OutputStream output, PcmAudioFormat format,
            int maxFramesPerWrite, boolean closeUnderlying) {
        this.output = Objects.requireNonNull(output, "output");
        this.format = Objects.requireNonNull(format, "format").withFrames(0);
        if (maxFramesPerWrite < 1) {
            throw new IllegalArgumentException("maxFramesPerWrite must be positive");
        }
        this.maxFramesPerWrite = maxFramesPerWrite;
        this.scratch = new byte[Math.multiplyExact(maxFramesPerWrite, format.frameSizeBytes())];
        this.closeUnderlying = closeUnderlying;
    }

    @Override
    public PcmAudioFormat format() {
        ensureWritable();
        return format;
    }

    @Override
    public int maxFramesPerWrite() {
        return maxFramesPerWrite;
    }

    /** Writes synchronously; the borrowed view and its owner remain caller-owned. */
    @Override
    public void write(AudioBufferView input) throws IOException {
        Objects.requireNonNull(input, "input");
        ensureWritable();
        if (!sameFormat(input.format(), format)) {
            throw new IllegalArgumentException("Input PCM format does not match output stream format");
        }
        if (input.frameCount() > maxFramesPerWrite) {
            throw new IllegalArgumentException(
                    "Input exceeds maxFramesPerWrite: " + maxFramesPerWrite);
        }
        int byteCount = Math.toIntExact(input.byteSize());
        for (int i = 0; i < byteCount; i++) {
            scratch[i] = input.getByte(i);
        }
        output.write(scratch, 0, byteCount);
    }

    /** Flushes and logically finishes the sink without closing the underlying stream. */
    @Override
    public void finish() throws IOException {
        ensureOpen();
        if (!finished) {
            output.flush();
            finished = true;
        }
    }

    @Override
    public void close() throws IOException {
        if (!closed) {
            try {
                finish();
            } finally {
                closed = true;
                if (closeUnderlying) {
                    output.close();
                }
            }
        }
    }

    private void ensureWritable() {
        ensureOpen();
        if (finished) {
            throw new IllegalStateException("PCM output sink has been finished");
        }
    }

    private void ensureOpen() {
        if (closed) {
            throw new IllegalStateException("PCM output sink is closed");
        }
    }

    private static boolean sameFormat(PcmAudioFormat left, PcmAudioFormat right) {
        return left.channels() == right.channels()
                && left.sampleRate() == right.sampleRate()
                && left.sampleFormat() == right.sampleFormat();
    }
}

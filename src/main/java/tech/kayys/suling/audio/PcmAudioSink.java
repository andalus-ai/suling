package tech.kayys.suling.audio;

import java.io.IOException;

/**
 * Bounded, synchronous destination for codec-neutral interleaved PCM.
 *
 * <p>{@link #write(AudioBufferView)} borrows the supplied view only for the
 * duration of the call. Implementations do not take ownership of its buffer.
 * Call {@link #finish()} to complete output before closing the adapter.</p>
 */
public interface PcmAudioSink extends AutoCloseable {
    /** Returns the PCM representation accepted by this sink. */
    PcmAudioFormat format();

    /** Maximum number of frames accepted by one write. */
    int maxFramesPerWrite();

    /**
     * Writes one chunk synchronously without taking ownership of its storage.
     *
     * @throws IOException if output fails
     * @throws IllegalArgumentException if the format or chunk bound is invalid
     */
    void write(AudioBufferView input) throws IOException;

    /** Completes and flushes output; subsequent writes are rejected. */
    void finish() throws IOException;

    /** Releases adapter resources and, when configured, its underlying destination. */
    @Override
    void close() throws IOException;
}

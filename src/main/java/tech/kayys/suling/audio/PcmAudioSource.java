package tech.kayys.suling.audio;

import java.io.IOException;

/**
 * Bounded, pull-based source of codec-neutral interleaved PCM.
 *
 * <p>Each successful read transfers ownership of a newly allocated buffer to
 * the caller. A clean end of stream is represented by {@code null}. The
 * implementation is synchronous and not required to be thread-safe.</p>
 */
public interface PcmAudioSource extends AutoCloseable {
    /** Returns the stable PCM representation; the frame count is normally unknown (zero). */
    PcmAudioFormat format();

    /** Maximum number of frames returned by one read. */
    int maxFramesPerRead();

    /**
     * Reads at most {@link #maxFramesPerRead()} frames.
     *
     * @param allocator allocator used for the independently owned result
     * @return caller-owned PCM buffer, or {@code null} at clean end of stream
     * @throws IOException if the source cannot produce a valid PCM chunk
     */
    AudioBuffer read(AudioMemoryAllocator allocator) throws IOException;

    /** True when EOF has been observed and all buffered complete frames were delivered. */
    boolean isEndOfStream();

    /** Releases adapter resources and, when configured, its underlying source. */
    @Override
    void close() throws IOException;
}

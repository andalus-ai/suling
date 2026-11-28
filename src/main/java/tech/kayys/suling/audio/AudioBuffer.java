package tech.kayys.suling.audio;

/** Owned storage for interleaved PCM sample frames. */
public interface AudioBuffer extends AutoCloseable {
    PcmAudioFormat format();
    long frameCount();
    long byteSize();
    byte getByte(long byteOffset);
    void putByte(long byteOffset, byte value);
    boolean isClosed();

    /** Reads one interleaved channel sample using the conventional normalized range. */
    default double getSampleNormalized(long frame, int channel) {
        return PcmSampleCodec.readNormalized(this, frame, channel);
    }

    /** Writes one interleaved channel sample using the format's normalized conversion policy. */
    default void putSampleNormalized(long frame, int channel, double value) {
        PcmSampleCodec.writeNormalized(this, frame, channel, value);
    }

    /** Returns a read-only borrowed view over this allocation. */
    default AudioBufferView view() {
        return new AudioBufferView(this, 0, frameCount(), false);
    }

    /** Returns a writable borrowed view over this allocation. */
    default AudioBufferView writableView() {
        return new AudioBufferView(this, 0, frameCount(), true);
    }

    /** Releases owned storage. Implementations must make repeated calls harmless. */
    @Override
    void close();
}

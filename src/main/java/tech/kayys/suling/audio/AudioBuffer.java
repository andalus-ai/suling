package tech.kayys.suling.audio;

/** Owned storage for interleaved PCM sample frames. */
public interface AudioBuffer extends AutoCloseable {
    PcmAudioFormat format();
    long frameCount();
    long byteSize();
    byte getByte(long byteOffset);
    void putByte(long byteOffset, byte value);
    boolean isClosed();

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

package tech.kayys.suling.audio;

import java.util.Objects;

/** Allocates PCM buffers backed by Java heap byte arrays. */
public final class HeapAudioMemoryAllocator implements AudioMemoryAllocator {
    @Override
    public AudioBuffer allocate(PcmAudioFormat format, long frameCount) {
        Objects.requireNonNull(format, "format");
        if (frameCount < 0) {
            throw new IllegalArgumentException("frameCount must be >= 0");
        }
        long byteSize = Math.multiplyExact(frameCount, (long) format.frameSizeBytes());
        if (byteSize > Integer.MAX_VALUE) {
            throw new IllegalArgumentException(
                    "Heap audio allocation exceeds the maximum Java array size: " + byteSize);
        }
        return new HeapAudioBuffer(format.withFrames(frameCount), (int) byteSize);
    }
}

final class HeapAudioBuffer implements AudioBuffer {
    private final PcmAudioFormat format;
    private byte[] storage;

    HeapAudioBuffer(PcmAudioFormat format, int byteSize) {
        this.format = format;
        this.storage = new byte[byteSize];
    }

    @Override
    public PcmAudioFormat format() {
        ensureOpen();
        return format;
    }

    @Override
    public long frameCount() {
        ensureOpen();
        return format.frames();
    }

    @Override
    public long byteSize() {
        ensureOpen();
        return storage.length;
    }

    @Override
    public byte getByte(long byteOffset) {
        ensureByteOffset(byteOffset);
        return storage[(int) byteOffset];
    }

    @Override
    public void putByte(long byteOffset, byte value) {
        ensureByteOffset(byteOffset);
        storage[(int) byteOffset] = value;
    }

    @Override
    public boolean isClosed() {
        return storage == null;
    }

    @Override
    public void close() {
        storage = null;
    }

    private void ensureByteOffset(long byteOffset) {
        ensureOpen();
        if (byteOffset < 0 || byteOffset >= storage.length) {
            throw new IndexOutOfBoundsException("Byte offset is outside the audio buffer");
        }
    }

    private void ensureOpen() {
        if (storage == null) {
            throw new IllegalStateException("Audio buffer is closed");
        }
    }
}

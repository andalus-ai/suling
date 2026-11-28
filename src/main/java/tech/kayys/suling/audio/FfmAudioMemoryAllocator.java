package tech.kayys.suling.audio;

import java.lang.foreign.Arena;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;
import java.util.Objects;

/**
 * Allocates PCM buffers in native memory using the JDK Foreign Function
 * &amp; Memory API.
 *
 * <p>Each allocation owns a shared arena. Closing the returned buffer closes
 * that arena and invalidates all access to its native storage.
 */
public final class FfmAudioMemoryAllocator implements AudioMemoryAllocator {

    @Override
    public AudioBuffer allocate(PcmAudioFormat format, long frameCount) {
        Objects.requireNonNull(format, "format");
        if (frameCount < 0) {
            throw new IllegalArgumentException("frameCount must be >= 0");
        }

        long byteSize = Math.multiplyExact(frameCount, (long) format.frameSizeBytes());
        Arena arena = Arena.ofShared();
        try {
            // A zero-byte logical buffer still receives a valid, zeroed segment.
            MemorySegment storage = arena.allocate(Math.max(1L, byteSize), 1);
            return new FfmAudioBuffer(format.withFrames(frameCount), byteSize, arena, storage);
        } catch (RuntimeException | Error failure) {
            arena.close();
            throw failure;
        }
    }
}

final class FfmAudioBuffer implements AudioBuffer {

    private final PcmAudioFormat format;
    private final long byteSize;
    private final Arena arena;
    private final MemorySegment storage;
    private volatile boolean closed;

    FfmAudioBuffer(PcmAudioFormat format, long byteSize, Arena arena, MemorySegment storage) {
        this.format = format;
        this.byteSize = byteSize;
        this.arena = arena;
        this.storage = storage;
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
        return byteSize;
    }

    @Override
    public byte getByte(long byteOffset) {
        checkByteOffset(byteOffset);
        return storage.get(ValueLayout.JAVA_BYTE, byteOffset);
    }

    @Override
    public void putByte(long byteOffset, byte value) {
        checkByteOffset(byteOffset);
        storage.set(ValueLayout.JAVA_BYTE, byteOffset, value);
    }

    @Override
    public boolean isClosed() {
        return closed;
    }

    @Override
    public void close() {
        if (!closed) {
            synchronized (this) {
                if (!closed) {
                    arena.close();
                    closed = true;
                }
            }
        }
    }

    private void checkByteOffset(long byteOffset) {
        ensureOpen();
        if (byteOffset < 0 || byteOffset >= byteSize) {
            throw new IndexOutOfBoundsException("Byte offset is outside the audio buffer");
        }
    }

    private void ensureOpen() {
        if (closed) {
            throw new IllegalStateException("Audio buffer is closed");
        }
    }
}

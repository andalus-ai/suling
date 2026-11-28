package tech.kayys.suling.audio;

import java.util.Objects;

/**
 * A non-owning, frame-aligned view over an AudioBuffer.
 * The view does not extend the lifetime of its owner.
 */
public final class AudioBufferView {
    private final AudioBuffer owner;
    private final long frameOffset;
    private final long frameCount;
    private final boolean writable;

    AudioBufferView(AudioBuffer owner, long frameOffset, long frameCount, boolean writable) {
        this.owner = Objects.requireNonNull(owner, "owner");
        if (frameOffset < 0 || frameCount < 0
                || frameOffset > owner.frameCount()
                || frameCount > owner.frameCount() - frameOffset) {
            throw new IndexOutOfBoundsException("View range is outside the audio buffer");
        }
        this.frameOffset = frameOffset;
        this.frameCount = frameCount;
        this.writable = writable;
    }

    public PcmAudioFormat format() {
        ensureOpen();
        return owner.format().withFrames(frameCount);
    }

    public long frameOffset() {
        ensureOpen();
        return frameOffset;
    }

    public long frameCount() {
        ensureOpen();
        return frameCount;
    }

    public long byteSize() {
        ensureOpen();
        return Math.multiplyExact(frameCount, owner.format().frameSizeBytes());
    }

    public boolean isReadOnly() {
        return !writable;
    }

    public byte getByte(long byteOffset) {
        checkByteOffset(byteOffset);
        return owner.getByte(absoluteByteOffset(byteOffset));
    }

    public void putByte(long byteOffset, byte value) {
        checkByteOffset(byteOffset);
        if (!writable) {
            throw new UnsupportedOperationException("Audio buffer view is read-only");
        }
        owner.putByte(absoluteByteOffset(byteOffset), value);
    }

    /** Reads a sample at a frame index relative to this view. */
    public double getSampleNormalized(long frame, int channel) {
        return PcmSampleCodec.readNormalized(this, frame, channel);
    }

    /** Writes a sample at a frame index relative to this view. */
    public void putSampleNormalized(long frame, int channel, double value) {
        PcmSampleCodec.writeNormalized(this, frame, channel, value);
    }

    public AudioBufferView sliceFrames(long offset, long length) {
        ensureOpen();
        if (offset < 0 || length < 0 || offset > frameCount || length > frameCount - offset) {
            throw new IndexOutOfBoundsException("Slice range is outside the audio buffer view");
        }
        return new AudioBufferView(owner, Math.addExact(frameOffset, offset), length, writable);
    }

    private long absoluteByteOffset(long byteOffset) {
        return Math.addExact(
                Math.multiplyExact(frameOffset, owner.format().frameSizeBytes()),
                byteOffset);
    }

    private void checkByteOffset(long byteOffset) {
        ensureOpen();
        if (byteOffset < 0 || byteOffset >= byteSize()) {
            throw new IndexOutOfBoundsException("Byte offset is outside the audio buffer view");
        }
    }

    private void ensureOpen() {
        if (owner.isClosed()) {
            throw new IllegalStateException("Audio buffer owner is closed");
        }
    }
}

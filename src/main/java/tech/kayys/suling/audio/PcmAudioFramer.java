package tech.kayys.suling.audio;

import java.util.Objects;

/**
 * Bounded, format-preserving PCM framing for arbitrary input chunk boundaries.
 *
 * <p>Input is copied into a fixed-capacity ring. Complete frames can then be
 * polled as independently-owned AudioBuffers. The framer never retains an
 * input view or an allocator-produced output buffer.
 */
public final class PcmAudioFramer {
    private final PcmAudioFormat format;
    private final int frameLength;
    private final int capacityFrames;
    private final int frameSizeBytes;
    private final byte[] ring;
    private int readByteOffset;
    private int writeByteOffset;
    private int bufferedFrames;
    private boolean finished;
    private boolean finalTailHandled;

    /**
     * @param format stream format; its frames component is ignored
     * @param frameLength number of sample frames in each complete output frame
     * @param capacityFrames maximum number of sample frames buffered internally;
     *                       must be at least frameLength
     */
    public PcmAudioFramer(PcmAudioFormat format, int frameLength, int capacityFrames) {
        this.format = Objects.requireNonNull(format, "format").withFrames(0);
        if (frameLength < 1) {
            throw new IllegalArgumentException("frameLength must be positive");
        }
        if (capacityFrames < frameLength) {
            throw new IllegalArgumentException("capacityFrames must be >= frameLength");
        }
        this.frameLength = frameLength;
        this.capacityFrames = capacityFrames;
        this.frameSizeBytes = format.frameSizeBytes();
        long capacityBytes = Math.multiplyExact((long) capacityFrames, frameSizeBytes);
        if (capacityBytes > Integer.MAX_VALUE) {
            throw new IllegalArgumentException("Framer capacity exceeds maximum Java array size");
        }
        this.ring = new byte[(int) capacityBytes];
    }

    /**
     * Copies as many complete sample frames as fit and returns the accepted
     * count. A partial acceptance is normal backpressure; offer the remaining
     * input after polling output frames.
     */
    public int offer(AudioBufferView input) {
        Objects.requireNonNull(input, "input");
        if (finished) {
            throw new IllegalStateException("Framer has been finished");
        }
        PcmAudioFormat inputFormat = input.format();
        if (inputFormat.channels() != format.channels()
                || inputFormat.sampleRate() != format.sampleRate()
                || inputFormat.sampleFormat() != format.sampleFormat()) {
            throw new IllegalArgumentException("Input PCM format does not match framer format");
        }
        int accepted = Math.min(input.frameCount() > Integer.MAX_VALUE
                ? Integer.MAX_VALUE : (int) input.frameCount(),
                capacityFrames - bufferedFrames);
        for (int frame = 0; frame < accepted; frame++) {
            long sourceOffset = (long) frame * frameSizeBytes;
            for (int b = 0; b < frameSizeBytes; b++) {
                ring[writeByteOffset] = input.getByte(sourceOffset + b);
                writeByteOffset = increment(writeByteOffset, ring.length);
            }
        }
        bufferedFrames += accepted;
        return accepted;
    }

    /**
     * Polls a complete frame, or null when fewer than frameLength frames are
     * buffered. Returned storage is owned by the caller and must be closed.
     */
    public AudioBuffer pollFrame(AudioMemoryAllocator allocator) {
        Objects.requireNonNull(allocator, "allocator");
        if (bufferedFrames < frameLength) {
            return null;
        }
        return copyOut(frameLength, frameLength, allocator);
    }

    /**
     * Marks end-of-input. Complete frames remain available; the selected
     * policy is applied only to the final incomplete tail.
     */
    public void finish() {
        finished = true;
    }

    /**
     * Polls the final incomplete tail after finish. Returns null if the tail
     * has already been handled, no tail exists, or complete frames remain.
     */
    public AudioBuffer pollFinalFrame(
            FinalPcmFramePolicy policy, AudioMemoryAllocator allocator) {
        Objects.requireNonNull(policy, "policy");
        Objects.requireNonNull(allocator, "allocator");
        if (!finished) {
            throw new IllegalStateException("Call finish() before polling the final frame");
        }
        if (bufferedFrames >= frameLength || finalTailHandled) {
            return null;
        }
        if (bufferedFrames == 0 || policy == FinalPcmFramePolicy.DISCARD) {
            bufferedFrames = 0;
            readByteOffset = writeByteOffset;
            finalTailHandled = true;
            return null;
        }
        int actualFrames = bufferedFrames;
        int outputFrames = policy == FinalPcmFramePolicy.PAD_WITH_SILENCE
                ? frameLength : actualFrames;
        AudioBuffer tail = copyOut(actualFrames, outputFrames, allocator);
        finalTailHandled = true;
        return tail;
    }

    public int bufferedFrames() {
        return bufferedFrames;
    }

    public int remainingCapacityFrames() {
        return capacityFrames - bufferedFrames;
    }

    public int frameLength() {
        return frameLength;
    }

    public int capacityFrames() {
        return capacityFrames;
    }

    public boolean isFinished() {
        return finished;
    }

    public boolean isDrained() {
        return finished && bufferedFrames == 0
                && (finalTailHandled || bufferedFrames >= frameLength);
    }

    private AudioBuffer copyOut(
            int consumedFrames, int outputFrames, AudioMemoryAllocator allocator) {
        PcmAudioFormat outputFormat = format.withFrames(outputFrames);
        AudioBuffer output = Objects.requireNonNull(
                allocator.allocate(outputFormat, outputFrames), "allocator returned null");
        boolean completed = false;
        try {
            int outputBytes = Math.multiplyExact(outputFrames, frameSizeBytes);
            int copiedBytes = Math.multiplyExact(consumedFrames, frameSizeBytes);
            for (int i = 0; i < copiedBytes; i++) {
                output.putByte(i, ring[(readByteOffset + i) % ring.length]);
            }
            for (int i = copiedBytes; i < outputBytes; i++) {
                output.putByte(i, (byte) 0);
            }
            completed = true;
        } finally {
            if (!completed) {
                output.close();
            }
        }
        int consumedBytes = Math.multiplyExact(consumedFrames, frameSizeBytes);
        readByteOffset = (readByteOffset + consumedBytes) % ring.length;
        bufferedFrames -= consumedFrames;
        return output;
    }

    private static int increment(int value, int bound) {
        int next = value + 1;
        return next == bound ? 0 : next;
    }
}

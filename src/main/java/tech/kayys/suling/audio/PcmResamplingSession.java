package tech.kayys.suling.audio;

import java.util.Objects;

/**
 * Stateful, chunk-oriented linear resampling session.
 *
 * <p>The session retains one previous source frame and output phase, so its
 * working state is bounded by channel count rather than stream duration.
 * Each call consumes the complete input view and returns an independently
 * owned output chunk. Mark the final call with endOfInput=true to flush the
 * final interpolation interval. Sessions are single-threaded.
 */
public final class PcmResamplingSession {
    private final int sourceRate;
    private final int targetRate;
    private final int channels;
    private final PcmSampleFormat sampleFormat;
    private final double[] previousFrame;
    private long totalInputFrames;
    private long nextOutputFrame;
    private boolean initialized;
    private boolean finished;

    PcmResamplingSession(int sourceRate, int targetRate, int channels, PcmSampleFormat sampleFormat) {
        if (sourceRate < 1 || sourceRate > 1_048_575
                || targetRate < 1 || targetRate > 1_048_575) {
            throw new IllegalArgumentException("Sample rates must be positive and FLAC-compatible");
        }
        if (channels < 1 || channels > 64) {
            throw new IllegalArgumentException("channels must be between 1 and 64");
        }
        this.sourceRate = sourceRate;
        this.targetRate = targetRate;
        this.channels = channels;
        this.sampleFormat = Objects.requireNonNull(sampleFormat, "sampleFormat");
        this.previousFrame = new double[channels];
    }

    /**
     * Consumes every frame in input. The returned owned output chunk must be closed.
     * A final empty input view is valid and can be used to flush the session.
     */
    public AudioBuffer process(AudioBufferView input, boolean endOfInput, AudioMemoryAllocator allocator) {
        Objects.requireNonNull(input, "input");
        Objects.requireNonNull(allocator, "allocator");
        if (finished) {
            throw new IllegalStateException("Resampling session is already finished");
        }
        PcmAudioFormat format = input.format();
        if (format.sampleRate() != sourceRate || format.channels() != channels
                || format.sampleFormat() != sampleFormat) {
            throw new IllegalArgumentException("Input format does not match this resampling session");
        }

        long chunkFrames = input.frameCount();
        long resultingInputFrames = Math.addExact(totalInputFrames, chunkFrames);
        long lastInputIndex = resultingInputFrames - 1;
        long availableOutputFrames = Math.min(
                countAvailableOutputs(lastInputIndex),
                roundedOutputFrames(resultingInputFrames, sourceRate, targetRate));
        long finalOutputFrames = endOfInput
                ? roundedOutputFrames(resultingInputFrames, sourceRate, targetRate)
                : availableOutputFrames;
        if (finalOutputFrames < nextOutputFrame) {
            throw new IllegalStateException("Resampling phase exceeded final output frame count");
        }
        long outputFrames = finalOutputFrames - nextOutputFrame;
        PcmAudioFormat outputFormat = new PcmAudioFormat(channels, targetRate, sampleFormat, outputFrames);
        AudioBuffer output = Objects.requireNonNull(
                allocator.allocate(outputFormat, outputFrames), "allocator returned null");
        boolean completed = false;
        try {
            long outputOffset = 0;
            double[] current = new double[channels];
            for (long inputFrame = 0; inputFrame < chunkFrames; inputFrame++) {
                long absoluteIndex = totalInputFrames + inputFrame;
                for (int channel = 0; channel < channels; channel++) {
                    current[channel] = input.getSampleNormalized(inputFrame, channel);
                }

                if (!initialized) {
                    System.arraycopy(current, 0, previousFrame, 0, channels);
                    initialized = true;
                    if (nextOutputPosition() == 0.0) {
                        writeFrame(output, outputOffset++, previousFrame);
                        nextOutputFrame++;
                    }
                    continue;
                }

                while (nextOutputFrame < finalOutputFrames && nextOutputPosition() <= absoluteIndex) {
                    double fraction = nextOutputPosition() - (absoluteIndex - 1.0);
                    for (int channel = 0; channel < channels; channel++) {
                        double value = previousFrame[channel]
                                + (current[channel] - previousFrame[channel]) * fraction;
                        output.putSampleNormalized(outputOffset, channel, value);
                    }
                    outputOffset++;
                    nextOutputFrame++;
                }
                System.arraycopy(current, 0, previousFrame, 0, channels);
            }

            totalInputFrames = resultingInputFrames;
            if (endOfInput) {
                while (nextOutputFrame < finalOutputFrames) {
                    writeFrame(output, outputOffset++, previousFrame);
                    nextOutputFrame++;
                }
                finished = true;
            }
            if (outputOffset != outputFrames) {
                throw new IllegalStateException("Internal resampling frame accounting mismatch");
            }
            completed = true;
            return output;
        } finally {
            if (!completed) {
                output.close();
            }
        }
    }

    public long totalInputFrames() { return totalInputFrames; }
    public long totalOutputFrames() { return nextOutputFrame; }
    public boolean isFinished() { return finished; }

    private long countAvailableOutputs(long lastInputIndex) {
        if (lastInputIndex < 0) return nextOutputFrame;
        long count = nextOutputFrame;
        while (count * (sourceRate / (double) targetRate) <= lastInputIndex) count++;
        return count;
    }

    private double nextOutputPosition() {
        return nextOutputFrame * (sourceRate / (double) targetRate);
    }

    private static long roundedOutputFrames(long frames, int sourceRate, int targetRate) {
        if (frames == 0) return 0;
        double scaled = frames * (targetRate / (double) sourceRate);
        if (!Double.isFinite(scaled) || scaled > Long.MAX_VALUE - 0.5) {
            throw new IllegalArgumentException("Resampled frame count exceeds supported buffer size");
        }
        return Math.max(1, Math.round(scaled));
    }

    private void writeFrame(AudioBuffer output, long frame, double[] samples) {
        for (int channel = 0; channel < channels; channel++) {
            output.putSampleNormalized(frame, channel, samples[channel]);
        }
    }
}

package tech.kayys.suling.audio;

import java.util.Objects;

/**
 * Low-latency, bounded-working-memory PCM resampler using linear interpolation.
 *
 * <p>This is not a band-limited sample-rate converter. Downsampling can alias
 * high-frequency content; callers requiring higher fidelity should apply an
 * appropriate low-pass filter or select a band-limited implementation.
 */
public final class LinearPcmResampler implements PcmResampler {
    @Override
    public AudioBuffer resample(
            AudioBufferView source,
            int targetSampleRate,
            AudioMemoryAllocator allocator) {
        Objects.requireNonNull(source, "source");
        Objects.requireNonNull(allocator, "allocator");
        PcmAudioFormat sourceFormat = source.format();
        if (targetSampleRate < 1 || targetSampleRate > 1_048_575) {
            throw new IllegalArgumentException("targetSampleRate must be positive and FLAC-compatible");
        }

        long outputFrames = outputFrameCount(source.frameCount(),
                sourceFormat.sampleRate(), targetSampleRate);
        PcmAudioFormat outputFormat = new PcmAudioFormat(
                sourceFormat.channels(), targetSampleRate, sourceFormat.sampleFormat(), outputFrames);
        AudioBuffer output = Objects.requireNonNull(
                allocator.allocate(outputFormat, outputFrames), "allocator returned null");
        boolean completed = false;
        try {
            if (source.frameCount() == 0) {
                completed = true;
                return output;
            }

            double sourceStep = sourceFormat.sampleRate() / (double) targetSampleRate;
            for (long outFrame = 0; outFrame < outputFrames; outFrame++) {
                double sourcePosition = outFrame * sourceStep;
                long leftFrame = (long) sourcePosition;
                double fraction = sourcePosition - leftFrame;
                if (leftFrame >= source.frameCount() - 1) {
                    leftFrame = source.frameCount() - 1;
                    fraction = 0.0;
                }
                long rightFrame = Math.min(leftFrame + 1, source.frameCount() - 1);
                for (int channel = 0; channel < sourceFormat.channels(); channel++) {
                    double left = source.getSampleNormalized(leftFrame, channel);
                    double right = source.getSampleNormalized(rightFrame, channel);
                    output.putSampleNormalized(outFrame, channel,
                            left + (right - left) * fraction);
                }
            }
            completed = true;
            return output;
        } finally {
            if (!completed) {
                output.close();
            }
        }
    }

    /**
     * Creates a single-threaded session for incremental input chunks.
     * The session retains only one source frame per channel and its output phase.
     */
    public PcmResamplingSession newSession(
            int sourceRate, int targetRate, int channels, PcmSampleFormat sampleFormat) {
        return new PcmResamplingSession(sourceRate, targetRate, channels, sampleFormat);
    }

    private static long outputFrameCount(long inputFrames, int inputRate, int outputRate) {
        if (inputFrames == 0) {
            return 0;
        }
        double scaled = inputFrames * (outputRate / (double) inputRate);
        if (!Double.isFinite(scaled) || scaled > Long.MAX_VALUE - 0.5) {
            throw new IllegalArgumentException("Resampled frame count exceeds supported buffer size");
        }
        return Math.max(1, Math.round(scaled));
    }
}

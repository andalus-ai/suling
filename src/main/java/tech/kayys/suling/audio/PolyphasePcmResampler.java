package tech.kayys.suling.audio;

import java.util.Objects;

/**
 * Batch, band-limited PCM sample-rate converter using a windowed-sinc polyphase
 * coefficient bank.
 *
 * <p>The implementation is zero-phase/offline: each output sample is centered
 * on its corresponding source position. Input edges are extended by repeating
 * the first or last source frame. It has no externally visible group delay.
 */
public final class PolyphasePcmResampler implements PcmResampler {
    private static final int DEFAULT_TAPS = 63;
    private static final int DEFAULT_PHASES = 1_024;

    private final int taps;
    private final int phases;

    /** Creates a 63-tap, 1024-phase converter. */
    public PolyphasePcmResampler() {
        this(DEFAULT_TAPS, DEFAULT_PHASES);
    }

    /**
     * @param taps odd FIR tap count, from  seven through 511
     * @param phases number of fractional-delay phases, from 16 through 4096
     */
    public PolyphasePcmResampler(int taps, int phases) {
        if (taps < 7 || taps > 511 || (taps & 1) == 0) {
            throw new IllegalArgumentException("taps must be odd and between 7 and 511");
        }
        if (phases < 16 || phases > 4_096) {
            throw new IllegalArgumentException("phases must be between 16 and 4096");
        }
        this.taps = taps;
        this.phases = phases;
    }

    /** Creates a stateful session for a continuous PCM stream. */
    public PolyphasePcmResamplingSession newSession(
            int sourceSampleRate, int targetSampleRate, int channels, PcmSampleFormat sampleFormat) {
        return new PolyphasePcmResamplingSession(
                this, sourceSampleRate, targetSampleRate, channels, sampleFormat);
    }

    int taps() { return taps; }
    int phases() { return phases; }

    @Override
    public AudioBuffer resample(
            AudioBufferView source,
            int targetSampleRate,
            AudioMemoryAllocator allocator) {
        Objects.requireNonNull(source, "source");
        Objects.requireNonNull(allocator, "allocator");
        PcmAudioFormat inputFormat = source.format();
        if (targetSampleRate < 1 || targetSampleRate > 1_048_575) {
            throw new IllegalArgumentException("targetSampleRate must be positive and FLAC-compatible");
        }

        long outputFrames = outputFrameCount(
                source.frameCount(), inputFormat.sampleRate(), targetSampleRate);
        PcmAudioFormat outputFormat = new PcmAudioFormat(
                inputFormat.channels(), targetSampleRate, inputFormat.sampleFormat(), outputFrames);
        AudioBuffer output = Objects.requireNonNull(
                allocator.allocate(outputFormat, outputFrames), "allocator returned null");
        boolean completed = false;
        try {
            if (source.frameCount() == 0) {
                completed = true;
                return output;
            }

            double[][] bank = coefficientBank(inputFormat.sampleRate(), targetSampleRate);
            double sourceStep = inputFormat.sampleRate() / (double) targetSampleRate;
            int half = taps / 2;
            for (long outFrame = 0; outFrame < outputFrames; outFrame++) {
                double position = outFrame * sourceStep;
                long center = (long) Math.floor(position);
                double fractional = position - center;
                double phasePosition = fractional * phases;
                int phase0 = Math.min((int) phasePosition, phases - 1);
                int phase1 = Math.min(phase0 + 1, phases - 1);
                double phaseMix = phasePosition - phase0;
                for (int channel = 0; channel < inputFormat.channels(); channel++) {
                    double sample = 0.0;
                    for (int tap = 0; tap < taps; tap++) {
                        long sourceFrame = center + tap - half;
                        sourceFrame = Math.max(0, Math.min(sourceFrame, source.frameCount() - 1));
                        double coefficient = bank[phase0][tap]
                                + (bank[phase1][tap] - bank[phase0][tap]) * phaseMix;
                        sample += source.getSampleNormalized(sourceFrame, channel) * coefficient;
                    }
                    output.putSampleNormalized(outFrame, channel, sample);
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

    double[][] coefficientBank(int sourceRate, int targetRate) {
        double cutoff = 0.5 * Math.min(1.0, targetRate / (double) sourceRate) * 0.94;
        int half = taps / 2;
        double[][] bank = new double[phases][taps];
        for (int phase = 0; phase < phases; phase++) {
            double fraction = phase / (double) phases;
            double sum = 0.0;
            for (int tap = 0; tap < taps; tap++) {
                double distance = tap - half - fraction;
                double normalizedDistance = distance / (half + 1.0);
                double window = Math.abs(normalizedDistance) >= 1.0
                        ? 0.0
                        : 0.5 + 0.5 * Math.cos(Math.PI * normalizedDistance);
                double argument = 2.0 * cutoff * distance;
                double sinc = argument == 0.0
                        ? 1.0
                        : Math.sin(Math.PI * argument) / (Math.PI * argument);
                double coefficient = 2.0 * cutoff * sinc * window;
                bank[phase][tap] = coefficient;
                sum += coefficient;
            }
            if (Math.abs(sum) < 1.0e-12) {
                throw new IllegalStateException("Unable to normalize polyphase filter");
            }
            for (int tap = 0; tap < taps; tap++) {
                bank[phase][tap] /= sum;
            }
        }
        return bank;
    }

    static long outputFrameCount(long inputFrames, int inputRate, int outputRate) {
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

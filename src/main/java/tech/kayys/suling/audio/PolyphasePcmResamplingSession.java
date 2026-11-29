package tech.kayys.suling.audio;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Stateful, bounded-memory windowed-sinc resampling session.
 *
 * <p>Each call consumes the complete input view and returns an independently
 * owned output chunk. The session retains only the FIR history required by
 * subsequent output. It is single-threaded and must be finalized exactly once.
 */
public final class PolyphasePcmResamplingSession {
    private final int sourceRate;
    private final int targetRate;
    private final int channels;
    private final PcmSampleFormat sampleFormat;
    private final int taps;
    private final int phases;
    private final int half;
    private final double[][] coefficients;
    private final double[][] history;
    private double[] firstFrame;
    private long inputFrames;
    private long nextOutputFrame;
    private boolean finished;

    PolyphasePcmResamplingSession(
            PolyphasePcmResampler resampler,
            int sourceRate,
            int targetRate,
            int channels,
            PcmSampleFormat sampleFormat) {
        Objects.requireNonNull(resampler, "resampler");
        if (sourceRate < 1 || sourceRate > 1_048_575
                || targetRate < 1 || targetRate > 1_048_575) {
            throw new IllegalArgumentException("sample rates must be positive and FLAC-compatible");
        }
        if (channels < 1 || channels > 64) {
            throw new IllegalArgumentException("channels must be between 1 and 64");
        }
        this.sourceRate = sourceRate;
        this.targetRate = targetRate;
        this.channels = channels;
        this.sampleFormat = sampleFormat == null ? PcmSampleFormat.S16_LE : sampleFormat;
        this.taps = resampler.taps();
        this.phases = resampler.phases();
        this.half = taps / 2;
        this.coefficients = resampler.coefficientBank(sourceRate, targetRate);
        this.history = new double[taps + 2][channels];
    }

    /**
     * Consumes all frames from {@code input}. Pass an empty view with
     * {@code endOfInput=true} to flush and finalize the stream.
     */
    public AudioBuffer process(
            AudioBufferView input,
            boolean endOfInput,
            AudioMemoryAllocator allocator) {
        Objects.requireNonNull(input, "input");
        Objects.requireNonNull(allocator, "allocator");
        if (finished) {
            throw new IllegalStateException("Resampling session is already finished");
        }
        PcmAudioFormat format = input.format();
        if (format.sampleRate() != sourceRate || format.channels() != channels
                || format.sampleFormat() != sampleFormat) {
            throw new IllegalArgumentException("Input format does not match the resampling session");
        }

        List<double[]> produced = new ArrayList<>();
        for (long frame = 0; frame < input.frameCount(); frame++) {
            long absoluteFrame = inputFrames;
            double[] samples = history[(int) (absoluteFrame % history.length)];
            for (int channel = 0; channel < channels; channel++) {
                samples[channel] = input.getSampleNormalized(frame, channel);
            }
            if (absoluteFrame == 0) {
                firstFrame = samples.clone();
            }
            inputFrames = Math.addExact(inputFrames, 1);
            emitAvailable(produced, false);
        }
        if (endOfInput) {
            emitAvailable(produced, true);
            finished = true;
        }
        return toOwnedBuffer(produced, allocator);
    }

    public boolean isFinished() {
        return finished;
    }

    public long inputFramesConsumed() {
        return inputFrames;
    }

    public long outputFramesProduced() {
        return nextOutputFrame;
    }

    private void emitAvailable(List<double[]> output, boolean flush) {
        if (inputFrames == 0) {
            return;
        }
        long finalCount = flush
                ? PolyphasePcmResampler.outputFrameCount(inputFrames, sourceRate, targetRate)
                : Long.MAX_VALUE;
        double sourceStep = sourceRate / (double) targetRate;
        while (true) {
            double position = nextOutputFrame * sourceStep;
            long center = (long) Math.floor(position);
            if (flush) {
                if (nextOutputFrame >= finalCount) {
                    break;
                }
            } else if (center + half >= inputFrames) {
                break;
            }
            double fractional = position - center;
            double phasePosition = fractional * phases;
            int phase0 = Math.min((int) phasePosition, phases - 1);
            int phase1 = Math.min(phase0 + 1, phases - 1);
            double phaseMix = phasePosition - phase0;
            double[] frame = new double[channels];
            for (int channel = 0; channel < channels; channel++) {
                double value = 0.0;
                for (int tap = 0; tap < taps; tap++) {
                    long sourceFrame = center + tap - half;
                    sourceFrame = Math.max(0, Math.min(sourceFrame, inputFrames - 1));
                    double coefficient = coefficients[phase0][tap]
                            + (coefficients[phase1][tap] - coefficients[phase0][tap]) * phaseMix;
                    value += sampleAt(sourceFrame, channel) * coefficient;
                }
                frame[channel] = value;
            }
            output.add(frame);
            nextOutputFrame = Math.addExact(nextOutputFrame, 1);
        }
    }

    private double sampleAt(long absoluteFrame, int channel) {
        if (absoluteFrame == 0 && firstFrame != null) {
            return firstFrame[channel];
        }
        long oldestRetained = Math.max(0, inputFrames - history.length);
        if (absoluteFrame < oldestRetained || absoluteFrame >= inputFrames) {
            throw new IllegalStateException("Required FIR history is no longer available");
        }
        return history[(int) (absoluteFrame % history.length)][channel];
    }

    private AudioBuffer toOwnedBuffer(List<double[]> frames, AudioMemoryAllocator allocator) {
        long count = frames.size();
        PcmAudioFormat outputFormat = new PcmAudioFormat(
                channels, targetRate, sampleFormat, count);
        AudioBuffer output = Objects.requireNonNull(
                allocator.allocate(outputFormat, count), "allocator returned null");
        boolean completed = false;
        try {
            for (int frame = 0; frame < frames.size(); frame++) {
                double[] samples = frames.get(frame);
                for (int channel = 0; channel < channels; channel++) {
                    output.putSampleNormalized(frame, channel, samples[channel]);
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
}

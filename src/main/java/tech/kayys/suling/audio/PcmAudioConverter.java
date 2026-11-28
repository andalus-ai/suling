package tech.kayys.suling.audio;

import java.util.Objects;

/** Converts PCM sample representation and channel layout without changing sample rate or duration. */
public final class PcmAudioConverter {
    private PcmAudioConverter() { }

    public static AudioBuffer convert(AudioBuffer source, PcmAudioFormat targetFormat,
            ChannelConversionPolicy policy, AudioMemoryAllocator allocator) {
        Objects.requireNonNull(source, "source");
        return convert(source.view(), targetFormat, policy, allocator);
    }

    public static AudioBuffer convert(AudioBufferView source, PcmAudioFormat targetFormat,
            ChannelConversionPolicy policy, AudioMemoryAllocator allocator) {
        Objects.requireNonNull(source, "source");
        Objects.requireNonNull(targetFormat, "targetFormat");
        Objects.requireNonNull(policy, "policy");
        Objects.requireNonNull(allocator, "allocator");
        PcmAudioFormat sourceFormat = source.format();
        if (sourceFormat.sampleRate() != targetFormat.sampleRate()) {
            throw new IllegalArgumentException("Sample-rate conversion is not supported here");
        }
        validateChannels(sourceFormat.channels(), targetFormat.channels(), policy);
        long frames = source.frameCount();
        AudioBuffer output = allocator.allocate(targetFormat.withFrames(frames), frames);
        boolean completed = false;
        try {
            for (long frame = 0; frame < frames; frame++) {
                switch (policy) {
                    case REQUIRE_MATCH -> {
                        for (int channel = 0; channel < targetFormat.channels(); channel++) {
                            output.putSampleNormalized(frame, channel,
                                    source.getSampleNormalized(frame, channel));
                        }
                    }
                    case DUPLICATE_MONO -> {
                        double sample = source.getSampleNormalized(frame, 0);
                        for (int channel = 0; channel < targetFormat.channels(); channel++) {
                            output.putSampleNormalized(frame, channel, sample);
                        }
                    }
                    case AVERAGE_TO_MONO -> {
                        double sum = 0.0;
                        for (int channel = 0; channel < sourceFormat.channels(); channel++) {
                            sum += source.getSampleNormalized(frame, channel);
                        }
                        output.putSampleNormalized(frame, 0, sum / sourceFormat.channels());
                    }
                }
            }
            completed = true;
            return output;
        } finally {
            if (!completed) output.close();
        }
    }

    private static void validateChannels(int source, int target, ChannelConversionPolicy policy) {
        switch (policy) {
            case REQUIRE_MATCH -> {
                if (source != target) throw new IllegalArgumentException("Channel counts must match");
            }
            case DUPLICATE_MONO -> {
                if (source != 1) throw new IllegalArgumentException("DUPLICATE_MONO requires mono source");
            }
            case AVERAGE_TO_MONO -> {
                if (target != 1) throw new IllegalArgumentException("AVERAGE_TO_MONO requires mono target");
            }
        }
    }
}

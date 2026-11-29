package tech.kayys.suling.audio;

/**
 * One synchronous transformation in a {@link PcmAudioPipeline}.
 *
 * <p>The input is a borrowed, read-only view and remains owned by the caller
 * (or pipeline). The stage must return a new, independently owned buffer.
 * A stage must not retain the input view after returning.</p>
 */
@FunctionalInterface
public interface PcmAudioStage {
    AudioBuffer process(AudioBufferView input, PcmAudioProcessingContext context);
}

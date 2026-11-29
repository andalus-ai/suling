package tech.kayys.suling.audio;

/** Stateful synchronous transformation for a sequence of PCM chunks. */
@FunctionalInterface
public interface PcmAudioStreamStage {
    /**
     * Consumes the complete borrowed input view and returns one independently
     * owned output chunk. Preserve algorithmic state between calls. The final
     * input chunk is marked endOfInput=true; flush pending output and reject
     * subsequent calls. Do not retain the input view after returning.
     */
    AudioBuffer process(AudioBufferView input, boolean endOfInput, PcmAudioProcessingContext context);
}

package tech.kayys.suling.audio;

/** Controls what happens to a final incomplete frame when a PCM framer is drained. */
public enum FinalPcmFramePolicy {
    /** Drop the incomplete tail. */
    DISCARD,
    /** Return the tail with its actual frame count. */
    EMIT_PARTIAL,
    /** Return a full frame and fill the missing samples with digital silence. */
    PAD_WITH_SILENCE
}

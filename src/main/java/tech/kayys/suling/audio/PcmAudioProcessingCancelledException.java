package tech.kayys.suling.audio;

/** Raised when a PCM processing pipeline observes a cancellation request. */
public final class PcmAudioProcessingCancelledException extends RuntimeException {
    public PcmAudioProcessingCancelledException() {
        super("PCM audio processing was cancelled");
    }
}

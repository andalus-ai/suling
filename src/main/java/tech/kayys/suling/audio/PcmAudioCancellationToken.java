package tech.kayys.suling.audio;

/** Cooperative cancellation signal for synchronous PCM processing. */
@FunctionalInterface
public interface PcmAudioCancellationToken {
    PcmAudioCancellationToken NEVER_CANCELLED = () -> false;
    boolean isCancellationRequested();

    default void throwIfCancellationRequested() {
        if (isCancellationRequested()) throw new PcmAudioProcessingCancelledException();
    }

    static PcmAudioCancellationToken neverCancelled() { return NEVER_CANCELLED; }
}

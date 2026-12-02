package tech.kayys.suling.audio;

/**
 * Synchronous observation hooks for {@link PcmAudioStreamFlow}.
 *
 * <p>Callbacks execute on the flow's calling thread. Implementations should
 * return promptly and should not block the PCM path. Callback exceptions are
 * propagated; a callback failure is reported through {@link #onFailure(Failure)}
 * when possible.</p>
 */
public interface PcmAudioStreamFlowObserver {
    PcmAudioStreamFlowObserver NO_OP = new PcmAudioStreamFlowObserver() { };

    /** Receives a cumulative snapshot after a source read or successful sink write. */
    default void onProgress(Progress progress) { }

    /** Receives the final totals after the sink has been successfully finished. */
    default void onCompleted(PcmAudioStreamFlow.Result result) { }

    /** Receives the failing phase, last committed totals, and original cause. */
    default void onFailure(Failure failure) { }

    static PcmAudioStreamFlowObserver noOp() {
        return NO_OP;
    }

    enum Event {
        INPUT_READ,
        OUTPUT_WRITE,
        FINAL_OUTPUT_WRITE,
        SNAPSHOT
    }

    enum Phase {
        VALIDATION,
        SOURCE_READ,
        PIPELINE_PROCESS,
        SINK_WRITE,
        PIPELINE_FLUSH,
        SINK_FINISH,
        OBSERVER_CALLBACK
    }

    /** Immutable cumulative counters at one point in the flow. */
    record Progress(
            Event event,
            long inputFrames,
            long outputFrames,
            long inputChunks,
            long outputChunks) { }

    /** Failure details. Counters include only successfully observed/committed work. */
    record Failure(Phase phase, Progress progress, Throwable cause) { }
}

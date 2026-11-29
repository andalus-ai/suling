package tech.kayys.suling.audio;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Ordered synchronous PCM transformations with explicit buffer ownership.
 *
 * <p>Each stage receives a read-only view and returns a separately owned
 * output. Intermediate outputs are closed as soon as the next stage succeeds,
 * and are also closed on failure or cancellation. The original input is never
 * closed. Ownership of the final output transfers to the caller.</p>
 *
 * <p>Only one buffer is live between stages. No threads, queues, or
 * asynchronous work are created; downstream work naturally waits for the
 * preceding stage to finish.</p>
 */
public final class PcmAudioPipeline {
    private final List<PcmAudioStage> stages;

    private PcmAudioPipeline(List<PcmAudioStage> stages) {
        this.stages = List.copyOf(stages);
        if (this.stages.isEmpty()) {
            throw new IllegalArgumentException("A PCM pipeline must contain at least one stage");
        }
    }

    public static Builder builder() { return new Builder(); }

    public int stageCount() { return stages.size(); }

    /**
     * Processes one input buffer. The input remains caller-owned; the returned
     * output is independently owned and must be closed by the caller.
     */
    public AudioBuffer process(AudioBufferView input, PcmAudioProcessingContext context) {
        Objects.requireNonNull(input, "input");
        Objects.requireNonNull(context, "context");

        AudioBuffer current = null;
        AudioBufferView stageInput = input;
        boolean ownsCurrent = false;
        try {
            for (PcmAudioStage stage : stages) {
                context.cancellationToken().throwIfCancellationRequested();
                AudioBuffer next = Objects.requireNonNull(
                        stage.process(stageInput, context), "PCM stage returned null");
                if (next.isClosed()) {
                    throw new IllegalStateException("PCM stage returned a closed buffer");
                }
                AudioBuffer previous = current;
                boolean hadPrevious = ownsCurrent;
                current = next;
                ownsCurrent = true;
                stageInput = current.view();
                if (hadPrevious) previous.close();
                context.cancellationToken().throwIfCancellationRequested();
            }
            AudioBuffer result = current;
            current = null;
            ownsCurrent = false;
            return result;
        } finally {
            if (ownsCurrent && current != null) current.close();
        }
    }

    public static final class Builder {
        private final List<PcmAudioStage> stages = new ArrayList<>();

        public Builder addStage(PcmAudioStage stage) {
            stages.add(Objects.requireNonNull(stage, "stage"));
            return this;
        }

        public Builder addStages(Iterable<? extends PcmAudioStage> values) {
            Objects.requireNonNull(values, "values");
            for (PcmAudioStage stage : values) addStage(stage);
            return this;
        }

        public PcmAudioPipeline build() { return new PcmAudioPipeline(stages); }
    }
}

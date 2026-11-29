package tech.kayys.suling.audio;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Stateful, pull-by-call composition for bounded PCM chunks.
 *
 * <p>The caller supplies one chunk per invocation and receives one output
 * chunk. Stages execute in order and synchronously; no queue or worker thread
 * is created. Every input and stage output is limited by the configured
 * maximum frame count. Stage implementations must themselves bound temporary
 * working memory and preserve state across calls.</p>
 *
 * <p>The pipeline owns intermediate outputs only. It never closes the caller's
 * input and transfers ownership of the final output to the caller. A failed
 * invocation poisons the pipeline because stateful stages may already have
 * consumed part of the chunk; callers must create a new pipeline to restart.</p>
 */
public final class PcmAudioStreamPipeline {
    private final List<PcmAudioStreamStage> stages;
    private final int maxFramesPerChunk;
    private PcmAudioFormat inputFormat;
    private boolean finished;
    private boolean failed;

    private PcmAudioStreamPipeline(List<PcmAudioStreamStage> stages, int maxFramesPerChunk) {
        this.stages = List.copyOf(stages);
        if (this.stages.isEmpty()) {
            throw new IllegalArgumentException("A PCM stream pipeline must contain at least one stage");
        }
        if (maxFramesPerChunk < 1) {
            throw new IllegalArgumentException("maxFramesPerChunk must be positive");
        }
        this.maxFramesPerChunk = maxFramesPerChunk;
    }

    public static Builder builder() { return new Builder(); }
    public int stageCount() { return stages.size(); }
    public int maxFramesPerChunk() { return maxFramesPerChunk; }
    public boolean isFinished() { return finished; }
    public boolean isFailed() { return failed; }

    /**
     * Processes one chunk. Mark the final chunk with endOfInput=true; it may
     * be empty when stateful stages only need to flush pending output.
     * Input remains caller-owned; returned output is independently owned.
     */
    public AudioBuffer process(
            AudioBufferView input, boolean endOfInput, PcmAudioProcessingContext context) {
        Objects.requireNonNull(input, "input");
        Objects.requireNonNull(context, "context");
        if (finished) throw new IllegalStateException("PCM stream pipeline is finished");
        if (failed) throw new IllegalStateException("PCM stream pipeline failed; create a new pipeline");
        if (input.frameCount() > maxFramesPerChunk) {
            throw new IllegalArgumentException(
                    "Input chunk exceeds maxFramesPerChunk: " + maxFramesPerChunk);
        }

        PcmAudioFormat currentFormat = input.format().withFrames(0);
        if (inputFormat == null) inputFormat = currentFormat;
        else if (!inputFormat.equals(currentFormat)) {
            throw new IllegalArgumentException("Input chunk format changed during the stream");
        }

        AudioBuffer current = null;
        AudioBufferView stageInput = input;
        boolean ownsCurrent = false;
        try {
            for (PcmAudioStreamStage stage : stages) {
                context.cancellationToken().throwIfCancellationRequested();
                AudioBuffer next = Objects.requireNonNull(
                        stage.process(stageInput, endOfInput, context),
                        "PCM stream stage returned null");
                if (next.isClosed()) {
                    throw new IllegalStateException("PCM stream stage returned a closed buffer");
                }
                if (next.frameCount() > maxFramesPerChunk) {
                    next.close();
                    throw new IllegalStateException(
                            "PCM stream stage exceeded maxFramesPerChunk: " + maxFramesPerChunk);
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
            if (endOfInput) finished = true;
            return result;
        } catch (RuntimeException | Error failureCause) {
            failed = true;
            throw failureCause;
        } finally {
            if (ownsCurrent && current != null) current.close();
        }
    }

    public static final class Builder {
        private final List<PcmAudioStreamStage> stages = new ArrayList<>();
        private int maxFramesPerChunk = 8_192;

        public Builder addStage(PcmAudioStreamStage stage) {
            stages.add(Objects.requireNonNull(stage, "stage"));
            return this;
        }

        public Builder addStages(Iterable<? extends PcmAudioStreamStage> values) {
            Objects.requireNonNull(values, "values");
            for (PcmAudioStreamStage stage : values) addStage(stage);
            return this;
        }

        public Builder maxFramesPerChunk(int value) {
            maxFramesPerChunk = value;
            return this;
        }

        public PcmAudioStreamPipeline build() {
            return new PcmAudioStreamPipeline(stages, maxFramesPerChunk);
        }
    }
}

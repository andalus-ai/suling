package tech.kayys.suling.audio;

import java.io.IOException;
import java.util.Objects;

/** Synchronous bounded bridge from a PCM source through a stateful pipeline into a PCM sink. */
public final class PcmAudioStreamFlow {
    private PcmAudioStreamFlow() { }

    /**
     * Runs the complete flow without installing an observer.
     * The caller retains source/sink lifecycle ownership; this method closes
     * every source and pipeline buffer it receives.
     */
    public static Result run(PcmAudioSource source, PcmAudioStreamPipeline pipeline,
            PcmAudioSink sink, PcmAudioProcessingContext context) throws IOException {
        return run(source, pipeline, sink, context, PcmAudioStreamFlowObserver.noOp());
    }

    /**
     * Runs the complete flow and synchronously reports progress and terminal
     * outcome. Observer callbacks run on the calling thread and should not
     * block. Callback exceptions propagate and are reported as observer
     * failures where possible.
     */
    public static Result run(PcmAudioSource source, PcmAudioStreamPipeline pipeline,
            PcmAudioSink sink, PcmAudioProcessingContext context,
            PcmAudioStreamFlowObserver observer) throws IOException {
        Objects.requireNonNull(source, "source");
        Objects.requireNonNull(pipeline, "pipeline");
        Objects.requireNonNull(sink, "sink");
        Objects.requireNonNull(context, "context");
        Objects.requireNonNull(observer, "observer");

        FlowState state = new FlowState();
        try {
            state.phase = PcmAudioStreamFlowObserver.Phase.VALIDATION;
            PcmAudioFormat sourceFormat = source.format().withFrames(0);
            PcmAudioFormat sinkFormat = sink.format().withFrames(0);
            if (source.maxFramesPerRead() < 1) {
                throw new IllegalArgumentException("source maxFramesPerRead must be positive");
            }
            if (source.maxFramesPerRead() > pipeline.maxFramesPerChunk()) {
                throw new IllegalArgumentException(
                        "source read limit exceeds pipeline maxFramesPerChunk");
            }
            if (sink.maxFramesPerWrite() < 1) {
                throw new IllegalArgumentException("sink maxFramesPerWrite must be positive");
            }

            while (true) {
                state.phase = PcmAudioStreamFlowObserver.Phase.SOURCE_READ;
                context.cancellationToken().throwIfCancellationRequested();
                AudioBuffer input = source.read(context.allocator());
                if (input == null) {
                    break;
                }

                AudioBuffer output = null;
                try {
                    state.phase = PcmAudioStreamFlowObserver.Phase.VALIDATION;
                    if (input.frameCount() > source.maxFramesPerRead()) {
                        throw new IllegalArgumentException(
                                "Source chunk exceeds maxFramesPerRead: " + source.maxFramesPerRead());
                    }
                    requireSameFormat(sourceFormat, input.format(), "source chunk");
                    state.inputFrames = Math.addExact(state.inputFrames, input.frameCount());
                    state.inputChunks = Math.addExact(state.inputChunks, 1);
                    notifyProgress(observer, state, PcmAudioStreamFlowObserver.Event.INPUT_READ);

                    state.phase = PcmAudioStreamFlowObserver.Phase.PIPELINE_PROCESS;
                    output = pipeline.process(input.view(), false, context);
                    if (output != null) {
                        requireSameFormat(sinkFormat, output.format(), "pipeline output");
                        writeBounded(output, sink, context, observer, state,
                                PcmAudioStreamFlowObserver.Event.OUTPUT_WRITE);
                    }
                } finally {
                    try {
                        if (output != null) {
                            output.close();
                        }
                    } finally {
                        input.close();
                    }
                }
            }

            state.phase = PcmAudioStreamFlowObserver.Phase.VALIDATION;
            context.cancellationToken().throwIfCancellationRequested();
            if (!source.isEndOfStream()) {
                throw new IOException("PCM source returned EOF without reporting end of stream");
            }

            AudioBuffer empty = context.allocator().allocate(sourceFormat, 0);
            AudioBuffer finalOutput = null;
            try {
                state.phase = PcmAudioStreamFlowObserver.Phase.PIPELINE_FLUSH;
                finalOutput = pipeline.process(empty.view(), true, context);
                if (finalOutput != null) {
                    requireSameFormat(sinkFormat, finalOutput.format(), "pipeline final output");
                    writeBounded(finalOutput, sink, context, observer, state,
                            PcmAudioStreamFlowObserver.Event.FINAL_OUTPUT_WRITE);
                }
            } finally {
                try {
                    if (finalOutput != null) {
                        finalOutput.close();
                    }
                } finally {
                    empty.close();
                }
            }

            state.phase = PcmAudioStreamFlowObserver.Phase.SINK_FINISH;
            context.cancellationToken().throwIfCancellationRequested();
            sink.finish();

            Result result = state.result();
            state.phase = PcmAudioStreamFlowObserver.Phase.OBSERVER_CALLBACK;
            observer.onCompleted(result);
            return result;
        } catch (IOException | RuntimeException | Error failure) {
            notifyFailure(observer, state, failure);
            throw failure;
        }
    }

    private static void writeBounded(AudioBuffer output, PcmAudioSink sink,
            PcmAudioProcessingContext context, PcmAudioStreamFlowObserver observer,
            FlowState state, PcmAudioStreamFlowObserver.Event event) throws IOException {
        long frames = output.frameCount();
        long offset = 0;
        int limit = sink.maxFramesPerWrite();
        while (offset < frames) {
            state.phase = PcmAudioStreamFlowObserver.Phase.SINK_WRITE;
            context.cancellationToken().throwIfCancellationRequested();
            long count = Math.min((long) limit, frames - offset);
            sink.write(output.view().sliceFrames(offset, count));
            state.outputFrames = Math.addExact(state.outputFrames, count);
            state.outputChunks = Math.addExact(state.outputChunks, 1);
            offset += count;
            notifyProgress(observer, state, event);
        }
    }

    private static void notifyProgress(PcmAudioStreamFlowObserver observer,
            FlowState state, PcmAudioStreamFlowObserver.Event event) {
        PcmAudioStreamFlowObserver.Phase previous = state.phase;
        state.phase = PcmAudioStreamFlowObserver.Phase.OBSERVER_CALLBACK;
        observer.onProgress(state.progress(event));
        state.phase = previous;
    }

    private static void notifyFailure(PcmAudioStreamFlowObserver observer,
            FlowState state, Throwable cause) {
        try {
            observer.onFailure(new PcmAudioStreamFlowObserver.Failure(
                    state.phase, state.progress(PcmAudioStreamFlowObserver.Event.SNAPSHOT), cause));
        } catch (RuntimeException | Error observerFailure) {
            if (observerFailure != cause) {
                cause.addSuppressed(observerFailure);
            }
        }
    }

    private static void requireSameFormat(PcmAudioFormat expected,
            PcmAudioFormat actual, String role) {
        if (expected.channels() != actual.channels()
                || expected.sampleRate() != actual.sampleRate()
                || expected.sampleFormat() != actual.sampleFormat()) {
            throw new IllegalArgumentException(role + " PCM format mismatch: expected "
                    + expected + " but received " + actual);
        }
    }

    private static final class FlowState {
        private PcmAudioStreamFlowObserver.Phase phase =
                PcmAudioStreamFlowObserver.Phase.VALIDATION;
        private long inputFrames;
        private long outputFrames;
        private long inputChunks;
        private long outputChunks;

        private PcmAudioStreamFlowObserver.Progress progress(
                PcmAudioStreamFlowObserver.Event event) {
            return new PcmAudioStreamFlowObserver.Progress(
                    event, inputFrames, outputFrames, inputChunks, outputChunks);
        }

        private Result result() {
            return new Result(inputFrames, outputFrames, inputChunks, outputChunks);
        }
    }

    /** Immutable flow totals; outputChunks counts successful sink writes. */
    public record Result(long inputFrames, long outputFrames, long inputChunks, long outputChunks) { }
}

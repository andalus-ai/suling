package tech.kayys.suling.audio;

import java.io.IOException;
import java.util.Objects;

/** Synchronous bounded bridge from a PCM source through a stateful pipeline into a PCM sink. */
public final class PcmAudioStreamFlow {
    private PcmAudioStreamFlow() { }

    /**
     * Runs the complete flow. The caller retains source/sink lifecycle ownership;
     * this method closes every source and pipeline buffer it receives.
     */
    public static Result run(PcmAudioSource source, PcmAudioStreamPipeline pipeline,
            PcmAudioSink sink, PcmAudioProcessingContext context) throws IOException {
        Objects.requireNonNull(source, "source");
        Objects.requireNonNull(pipeline, "pipeline");
        Objects.requireNonNull(sink, "sink");
        Objects.requireNonNull(context, "context");
        if (source.maxFramesPerRead() < 1) {
            throw new IllegalArgumentException("source maxFramesPerRead must be positive");
        }
        if (source.maxFramesPerRead() > pipeline.maxFramesPerChunk()) {
            throw new IllegalArgumentException("source read limit exceeds pipeline maxFramesPerChunk");
        }
        if (sink.maxFramesPerWrite() < 1) {
            throw new IllegalArgumentException("sink maxFramesPerWrite must be positive");
        }

        long inputFrames = 0, outputFrames = 0, inputChunks = 0, outputChunks = 0;
        while (true) {
            context.cancellationToken().throwIfCancellationRequested();
            AudioBuffer input = source.read(context.allocator());
            if (input == null) break;
            AudioBuffer output = null;
            try {
                inputFrames = Math.addExact(inputFrames, input.frameCount());
                inputChunks++;
                output = pipeline.process(input.view(), false, context);
                if (output != null) {
                    outputFrames = Math.addExact(outputFrames,
                            writeBounded(output, sink, context.cancellationToken()));
                    outputChunks = Math.addExact(outputChunks,
                            chunksFor(output.frameCount(), sink.maxFramesPerWrite()));
                }
            } finally {
                try {
                    if (output != null) output.close();
                } finally {
                    input.close();
                }
            }
        }

        context.cancellationToken().throwIfCancellationRequested();
        if (!source.isEndOfStream()) {
            throw new IOException("PCM source returned EOF without reporting end of stream");
        }

        AudioBuffer empty = context.allocator().allocate(source.format().withFrames(0), 0);
        AudioBuffer finalOutput = null;
        try {
            finalOutput = pipeline.process(empty.view(), true, context);
            if (finalOutput != null) {
                outputFrames = Math.addExact(outputFrames,
                        writeBounded(finalOutput, sink, context.cancellationToken()));
                outputChunks = Math.addExact(outputChunks,
                        chunksFor(finalOutput.frameCount(), sink.maxFramesPerWrite()));
            }
        } finally {
            try {
                if (finalOutput != null) finalOutput.close();
            } finally {
                empty.close();
            }
        }

        sink.finish();
        return new Result(inputFrames, outputFrames, inputChunks, outputChunks);
    }

    private static long writeBounded(AudioBuffer output, PcmAudioSink sink,
            PcmAudioCancellationToken cancellationToken) throws IOException {
        long frames = output.frameCount(), offset = 0;
        int limit = sink.maxFramesPerWrite();
        while (offset < frames) {
            cancellationToken.throwIfCancellationRequested();
            long count = Math.min((long) limit, frames - offset);
            sink.write(output.view().sliceFrames(offset, count));
            offset += count;
        }
        return frames;
    }

    private static long chunksFor(long frames, int limit) {
        return frames == 0 ? 0 : 1 + (frames - 1) / limit;
    }

    /** Immutable flow totals. */
    public record Result(long inputFrames, long outputFrames, long inputChunks, long outputChunks) { }
}

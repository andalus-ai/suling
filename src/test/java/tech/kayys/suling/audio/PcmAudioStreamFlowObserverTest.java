package tech.kayys.suling.audio;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class PcmAudioStreamFlowObserverTest {
    private final AudioMemoryAllocator allocator = new HeapAudioMemoryAllocator();

    @Test
    void reportsCumulativeProgressAndCompletionAfterSinkFinish() throws Exception {
        PcmAudioFormat format = new PcmAudioFormat(1, 16_000, PcmSampleFormat.F32_LE, 5);
        List<PcmAudioStreamFlowObserver.Progress> progress = new ArrayList<>();
        List<PcmAudioStreamFlowObserver.Failure> failures = new ArrayList<>();
        List<PcmAudioStreamFlow.Result> completed = new ArrayList<>();

        try (AudioBuffer input = allocator.allocate(format, 5);
             AudioBuffer destination = allocator.allocate(format, 5);
             PcmBufferSource source = new PcmBufferSource(input.view(), 3);
             PcmBufferSink sink = new PcmBufferSink(destination, 2)) {
            for (int frame = 0; frame < 5; frame++) {
                input.putSampleNormalized(frame, 0, frame / 10.0);
            }

            PcmAudioStreamPipeline pipeline = PcmAudioStreamPipeline.builder()
                    .maxFramesPerChunk(3)
                    .addStage((chunk, end, context) -> copy(chunk, context))
                    .build();
            PcmAudioStreamFlowObserver observer = new PcmAudioStreamFlowObserver() {
                @Override public void onProgress(Progress value) { progress.add(value); }
                @Override public void onCompleted(PcmAudioStreamFlow.Result value) {
                    assertTrue(sink.isFinished());
                    completed.add(value);
                }
                @Override public void onFailure(Failure value) { failures.add(value); }
            };

            PcmAudioStreamFlow.Result result = PcmAudioStreamFlow.run(
                    source, pipeline, sink, new PcmAudioProcessingContext(allocator), observer);

            assertEquals(5, result.inputFrames());
            assertEquals(5, result.outputFrames());
            assertEquals(2, result.inputChunks());
            assertEquals(3, result.outputChunks());
            assertEquals(5, progress.size());
            assertEquals(PcmAudioStreamFlowObserver.Event.INPUT_READ, progress.get(0).event());
            assertEquals(PcmAudioStreamFlowObserver.Event.OUTPUT_WRITE, progress.get(1).event());
            assertEquals(PcmAudioStreamFlowObserver.Event.OUTPUT_WRITE, progress.get(2).event());
            assertEquals(PcmAudioStreamFlowObserver.Event.INPUT_READ, progress.get(3).event());
            assertEquals(PcmAudioStreamFlowObserver.Event.OUTPUT_WRITE, progress.get(4).event());
            assertEquals(5, progress.get(4).outputFrames());
            assertEquals(3, progress.get(4).outputChunks());
            assertEquals(List.of(result), completed);
            assertTrue(failures.isEmpty());
        }
    }

    @Test
    void reportsSourceReadFailureWithLastCommittedProgress() throws Exception {
        PcmAudioFormat format = new PcmAudioFormat(1, 16_000, PcmSampleFormat.F32_LE, 0);
        IOException expected = new IOException("synthetic source failure");
        PcmAudioSource source = new PcmAudioSource() {
            private int reads;
            @Override public PcmAudioFormat format() { return format; }
            @Override public int maxFramesPerRead() { return 1; }
            @Override public AudioBuffer read(AudioMemoryAllocator memory) throws IOException {
                if (reads++ > 0) throw expected;
                AudioBuffer chunk = memory.allocate(format, 1);
                chunk.putSampleNormalized(0, 0, 0.25);
                return chunk;
            }
            @Override public boolean isEndOfStream() { return false; }
            @Override public void close() { }
        };
        AudioBuffer destination = allocator.allocate(format.withFrames(1), 1);
        PcmBufferSink sink = new PcmBufferSink(destination, 1);
        List<PcmAudioStreamFlowObserver.Failure> failures = new ArrayList<>();
        PcmAudioStreamPipeline pipeline = PcmAudioStreamPipeline.builder()
                .maxFramesPerChunk(1)
                .addStage((chunk, end, context) -> copy(chunk, context))
                .build();

        try (destination; sink; source) {
            PcmAudioStreamFlowObserver observer = new PcmAudioStreamFlowObserver() {
                @Override public void onFailure(Failure failure) { failures.add(failure); }
            };
            IOException actual = org.junit.jupiter.api.Assertions.assertThrows(IOException.class,
                    () -> PcmAudioStreamFlow.run(source, pipeline, sink,
                            new PcmAudioProcessingContext(allocator), observer));
            assertSame(expected, actual);
            assertEquals(1, failures.size());
            assertEquals(PcmAudioStreamFlowObserver.Phase.SOURCE_READ, failures.get(0).phase());
            assertEquals(1, failures.get(0).progress().inputFrames());
            assertEquals(1, failures.get(0).progress().outputFrames());
            assertEquals(1, failures.get(0).progress().outputChunks());
            assertSame(expected, failures.get(0).cause());
        }
    }

    private AudioBuffer copy(AudioBufferView input, PcmAudioProcessingContext context) {
        AudioBuffer output = context.allocator().allocate(input.format(), input.frameCount());
        try {
            for (long frame = 0; frame < input.frameCount(); frame++) {
                output.putSampleNormalized(frame, 0, input.getSampleNormalized(frame, 0));
            }
            return output;
        } catch (RuntimeException | Error failure) {
            output.close();
            throw failure;
        }
    }
}

package tech.kayys.suling.audio;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class PcmAudioStreamFlowTest {
    private final AudioMemoryAllocator allocator = new HeapAudioMemoryAllocator();

    @Test
    void streamsBoundedSourceThroughPipelineIntoBoundedSinkAndFlushesEof() throws Exception {
        PcmAudioFormat format = new PcmAudioFormat(1, 16_000, PcmSampleFormat.F32_LE, 5);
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

            PcmAudioStreamFlow.Result result = PcmAudioStreamFlow.run(
                    source, pipeline, sink, new PcmAudioProcessingContext(allocator));

            assertEquals(5, result.inputFrames());
            assertEquals(5, result.outputFrames());
            assertEquals(2, result.inputChunks());
            assertEquals(3, result.outputChunks());
            assertEquals(5, sink.writtenFrames());
            assertTrue(sink.isFinished());
            assertTrue(pipeline.isFinished());
            for (int frame = 0; frame < 5; frame++) {
                assertEquals(frame / 10.0,
                        destination.getSampleNormalized(frame, 0), 0.0001);
            }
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

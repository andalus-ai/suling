package tech.kayys.suling.audio;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.Test;

class PcmAudioStreamPipelineTest {
    private final AudioMemoryAllocator allocator = new HeapAudioMemoryAllocator();
    private final PcmAudioProcessingContext context = new PcmAudioProcessingContext(allocator);

    @Test
    void preservesStageStateAcrossChunksAndFlushesOnFinalChunk() {
        List<Boolean> endFlags = new ArrayList<>();
        PcmAudioStreamPipeline pipeline = PcmAudioStreamPipeline.builder()
                .maxFramesPerChunk(4)
                .addStage((input, end, ctx) -> {
                    endFlags.add(end);
                    return copy(input, ctx);
                }).build();

        try (AudioBuffer first = source(2, 0.1);
             AudioBuffer second = source(1, 0.2);
             AudioBuffer finalEmpty = source(0, 0);
             AudioBuffer out1 = pipeline.process(first.view(), false, context);
             AudioBuffer out2 = pipeline.process(second.view(), false, context);
             AudioBuffer out3 = pipeline.process(finalEmpty.view(), true, context)) {
            assertEquals(2, out1.frameCount());
            assertEquals(1, out2.frameCount());
            assertEquals(0, out3.frameCount());
            assertEquals(List.of(false, false, true), endFlags);
            assertTrue(pipeline.isFinished());
            assertFalse(pipeline.isFailed());
        }

        try (AudioBuffer input = source(0, 0)) {
            assertThrows(IllegalStateException.class,
                    () -> pipeline.process(input.view(), true, context));
        }
    }

    @Test
    void composesWithPolyphaseResamplingSessionAndFlushesFinalOutput() {
        PolyphasePcmResamplingSession session = new PolyphasePcmResampler(15, 128)
                .newSession(16_000, 48_000, 1, PcmSampleFormat.F32_LE);
        PcmAudioStreamPipeline pipeline = PcmAudioStreamPipeline.builder()
                .maxFramesPerChunk(512)
                .addStage((input, end, ctx) -> session.process(input, end, ctx.allocator()))
                .build();

        try (AudioBuffer source = source(97, 0.2);
             AudioBuffer first = pipeline.process(source.view().sliceFrames(0, 31), false, context);
             AudioBuffer last = pipeline.process(source.view().sliceFrames(31, 66), true, context)) {
            assertEquals(291, first.frameCount() + last.frameCount());
            assertTrue(pipeline.isFinished());
            assertTrue(session.isFinished());
        }
    }

    @Test
    void closesIntermediateOnFailureAndPoisonsPipeline() {
        AtomicBoolean intermediateClosed = new AtomicBoolean();
        PcmAudioStreamPipeline pipeline = PcmAudioStreamPipeline.builder()
                .addStage((input, end, ctx) ->
                        new CloseTrackingBuffer(copy(input, ctx), intermediateClosed))
                .addStage((input, end, ctx) -> {
                    throw new IllegalStateException("stage failed");
                }).build();

        try (AudioBuffer input = source(2, 0.1)) {
            assertThrows(IllegalStateException.class,
                    () -> pipeline.process(input.view(), false, context));
            assertTrue(intermediateClosed.get());
            assertFalse(input.isClosed());
            assertTrue(pipeline.isFailed());
            assertThrows(IllegalStateException.class,
                    () -> pipeline.process(input.view(), true, context));
        }
    }

    @Test
    void enforcesInputAndOutputChunkBounds() {
        PcmAudioStreamPipeline oversizedInput = PcmAudioStreamPipeline.builder()
                .maxFramesPerChunk(2)
                .addStage((input, end, ctx) -> copy(input, ctx)).build();
        try (AudioBuffer input = source(3, 0.1)) {
            assertThrows(IllegalArgumentException.class,
                    () -> oversizedInput.process(input.view(), false, context));
        }

        PcmAudioStreamPipeline oversizedOutput = PcmAudioStreamPipeline.builder()
                .maxFramesPerChunk(2)
                .addStage((input, end, ctx) -> {
                    try (AudioBuffer tooLarge = source(3, 0.1)) {
                        return copy(tooLarge.view(), ctx);
                    }
                }).build();
        try (AudioBuffer input = source(1, 0.1)) {
            assertThrows(IllegalStateException.class,
                    () -> oversizedOutput.process(input.view(), false, context));
            assertTrue(oversizedOutput.isFailed());
        }
    }

    @Test
    void rejectsFormatChangesAndPropagatesCancellation() {
        PcmAudioStreamPipeline pipeline = PcmAudioStreamPipeline.builder()
                .addStage((input, end, ctx) -> copy(input, ctx)).build();
        try (AudioBuffer first = source(1, 0.1);
             AudioBuffer wrongFormat = allocator.allocate(
                     new PcmAudioFormat(2, 16_000, PcmSampleFormat.F32_LE, 1), 1)) {
            try (AudioBuffer output = pipeline.process(first.view(), false, context)) {
                assertEquals(1, output.frameCount());
            }
            assertThrows(IllegalArgumentException.class,
                    () -> pipeline.process(wrongFormat.view(), true, context));
        }

        PcmAudioStreamPipeline cancelled = PcmAudioStreamPipeline.builder()
                .addStage((input, end, ctx) -> copy(input, ctx)).build();
        PcmAudioProcessingContext cancelContext =
                new PcmAudioProcessingContext(allocator, () -> true);
        try (AudioBuffer input = source(1, 0.1)) {
            assertThrows(PcmAudioProcessingCancelledException.class,
                    () -> cancelled.process(input.view(), false, cancelContext));
            assertTrue(cancelled.isFailed());
        }
    }

    private AudioBuffer source(int frames, double value) {
        AudioBuffer buffer = allocator.allocate(
                new PcmAudioFormat(1, 16_000, PcmSampleFormat.F32_LE, frames), frames);
        for (int i = 0; i < frames; i++) buffer.putSampleNormalized(i, 0, value);
        return buffer;
    }

    private AudioBuffer copy(AudioBufferView input, PcmAudioProcessingContext ctx) {
        AudioBuffer output = ctx.allocator().allocate(input.format(), input.frameCount());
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

    private static final class CloseTrackingBuffer implements AudioBuffer {
        private final AudioBuffer delegate;
        private final AtomicBoolean closed;
        private CloseTrackingBuffer(AudioBuffer delegate, AtomicBoolean closed) {
            this.delegate = delegate;
            this.closed = closed;
        }
        @Override public PcmAudioFormat format() { return delegate.format(); }
        @Override public long frameCount() { return delegate.frameCount(); }
        @Override public long byteSize() { return delegate.byteSize(); }
        @Override public byte getByte(long offset) { return delegate.getByte(offset); }
        @Override public void putByte(long offset, byte value) { delegate.putByte(offset, value); }
        @Override public boolean isClosed() { return delegate.isClosed(); }
        @Override public AudioBufferView view() { return delegate.view(); }
        @Override public AudioBufferView writableView() { return delegate.writableView(); }
        @Override public void close() { closed.set(true); delegate.close(); }
    }
}

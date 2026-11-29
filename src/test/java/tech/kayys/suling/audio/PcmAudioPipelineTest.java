package tech.kayys.suling.audio;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

class PcmAudioPipelineTest {
    private final HeapAudioMemoryAllocator allocator = new HeapAudioMemoryAllocator();
    private final PcmAudioProcessingContext context = new PcmAudioProcessingContext(allocator);

    @Test
    void composesStagesAndClosesIntermediateBuffers() {
        AtomicBoolean intermediateClosed = new AtomicBoolean();
        PcmAudioPipeline pipeline = PcmAudioPipeline.builder()
                .addStage((input, ctx) -> new CloseTrackingBuffer(copyAndScale(input, ctx, 0.5), intermediateClosed))
                .addStage((input, ctx) -> copyAndScale(input, ctx, 2.0))
                .build();
        try (AudioBuffer source = source();
             AudioBuffer output = pipeline.process(source.view(), context)) {
            assertEquals(0.25, output.getSampleNormalized(0, 0), 1e-6);
            assertTrue(intermediateClosed.get());
            assertFalse(source.isClosed());
        }
    }

    @Test
    void closesIntermediateWhenLaterStageFails() {
        AtomicBoolean closed = new AtomicBoolean();
        PcmAudioPipeline pipeline = PcmAudioPipeline.builder()
                .addStage((input, ctx) -> new CloseTrackingBuffer(copyAndScale(input, ctx, 1), closed))
                .addStage((input, ctx) -> { throw new IllegalStateException("stage failed"); })
                .build();
        try (AudioBuffer source = source()) {
            assertThrows(IllegalStateException.class, () -> pipeline.process(source.view(), context));
            assertTrue(closed.get());
            assertFalse(source.isClosed());
        }
    }

    @Test
    void observesCancellationBetweenStagesAndReleasesCurrentOutput() {
        AtomicBoolean cancelled = new AtomicBoolean();
        AtomicBoolean closed = new AtomicBoolean();
        AtomicInteger secondCalls = new AtomicInteger();
        PcmAudioProcessingContext cancellable = new PcmAudioProcessingContext(allocator, cancelled::get);
        PcmAudioPipeline pipeline = PcmAudioPipeline.builder()
                .addStage((input, ctx) -> {
                    AudioBuffer output = copyAndScale(input, ctx, 1);
                    cancelled.set(true);
                    return new CloseTrackingBuffer(output, closed);
                })
                .addStage((input, ctx) -> {
                    secondCalls.incrementAndGet();
                    return copyAndScale(input, ctx, 1);
                }).build();
        try (AudioBuffer source = source()) {
            assertThrows(PcmAudioProcessingCancelledException.class,
                    () -> pipeline.process(source.view(), cancellable));
            assertTrue(closed.get());
            assertEquals(0, secondCalls.get());
            assertFalse(source.isClosed());
        }
    }

    @Test
    void rejectsEmptyPipelineAndNullStageOutput() {
        assertThrows(IllegalArgumentException.class, () -> PcmAudioPipeline.builder().build());
        PcmAudioPipeline pipeline = PcmAudioPipeline.builder().addStage((input, ctx) -> null).build();
        try (AudioBuffer source = source()) {
            assertThrows(NullPointerException.class, () -> pipeline.process(source.view(), context));
        }
    }

    private AudioBuffer source() {
        AudioBuffer source = allocator.allocate(new PcmAudioFormat(1, 16_000, PcmSampleFormat.F32_LE, 0), 2);
        source.putSampleNormalized(0, 0, 0.25);
        source.putSampleNormalized(1, 0, -0.5);
        return source;
    }

    private AudioBuffer copyAndScale(AudioBufferView input, PcmAudioProcessingContext ctx, double gain) {
        AudioBuffer output = ctx.allocator().allocate(input.format(), input.frameCount());
        try {
            for (long frame = 0; frame < input.frameCount(); frame++) {
                for (int channel = 0; channel < input.format().channels(); channel++) {
                    output.putSampleNormalized(frame, channel,
                            input.getSampleNormalized(frame, channel) * gain);
                }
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
            this.delegate = delegate; this.closed = closed;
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

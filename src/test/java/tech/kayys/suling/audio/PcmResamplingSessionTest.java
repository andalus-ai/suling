package tech.kayys.suling.audio;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class PcmResamplingSessionTest {
    private final HeapAudioMemoryAllocator allocator = new HeapAudioMemoryAllocator();

    @Test
    void preservesInterpolationAcrossChunkBoundaries() {
        PcmResamplingSession session = new LinearPcmResampler()
                .newSession(2, 4, 1, PcmSampleFormat.F32_LE);
        try (AudioBuffer firstInput = mono(2, 1, 0.0);
             AudioBuffer firstOutput = session.process(firstInput.view(), false, allocator);
             AudioBuffer secondInput = mono(2, 1, 1.0);
             AudioBuffer secondOutput = session.process(secondInput.view(), true, allocator)) {
            assertEquals(1, firstOutput.frameCount());
            assertEquals(0.0, firstOutput.getSampleNormalized(0, 0), 1e-7);
            assertEquals(3, secondOutput.frameCount());
            assertEquals(0.5, secondOutput.getSampleNormalized(0, 0), 1e-7);
            assertEquals(1.0, secondOutput.getSampleNormalized(1, 0), 1e-7);
            assertEquals(1.0, secondOutput.getSampleNormalized(2, 0), 1e-7);
            assertEquals(4, session.totalOutputFrames());
            assertTrue(session.isFinished());
        }
    }

    @Test
    void flushesWithEmptyFinalChunkAndRejectsReuse() {
        PcmResamplingSession session = new LinearPcmResampler()
                .newSession(16_000, 8_000, 1, PcmSampleFormat.F32_LE);
        try (AudioBuffer input = mono(16_000, 2, 0.25);
             AudioBuffer output = session.process(input.view(), false, allocator);
             AudioBuffer empty = mono(16_000, 0, 0.0);
             AudioBuffer tail = session.process(empty.view(), true, allocator)) {
            assertEquals(1, output.frameCount());
            assertEquals(0, tail.frameCount());
            assertTrue(session.isFinished());
            assertThrows(IllegalStateException.class,
                    () -> session.process(empty.view(), false, allocator));
        }
    }

    @Test
    void doesNotEmitPastCumulativeRoundedFrameCountWhenDownsampling() {
        PcmResamplingSession session = new LinearPcmResampler()
                .newSession(3, 1, 1, PcmSampleFormat.F32_LE);
        try (AudioBuffer first = mono(3, 4, 0.2);
             AudioBuffer firstOutput = session.process(first.view(), false, allocator);
             AudioBuffer second = mono(3, 1, 0.8);
             AudioBuffer secondOutput = session.process(second.view(), true, allocator)) {
            assertEquals(1, firstOutput.frameCount());
            assertEquals(1, secondOutput.frameCount());
            assertEquals(2, session.totalOutputFrames());
        }
    }

    @Test
    void rejectsMismatchedChunkFormat() {
        PcmResamplingSession session = new LinearPcmResampler()
                .newSession(16_000, 8_000, 1, PcmSampleFormat.F32_LE);
        try (AudioBuffer wrongRate = mono(8_000, 1, 0.0)) {
            assertThrows(IllegalArgumentException.class,
                    () -> session.process(wrongRate.view(), true, allocator));
        }
    }

    private AudioBuffer mono(int rate, int frames, double value) {
        AudioBuffer buffer = allocator.allocate(
                new PcmAudioFormat(1, rate, PcmSampleFormat.F32_LE, 0), frames);
        for (int frame = 0; frame < frames; frame++) {
            buffer.putSampleNormalized(frame, 0, value);
        }
        return buffer;
    }
}

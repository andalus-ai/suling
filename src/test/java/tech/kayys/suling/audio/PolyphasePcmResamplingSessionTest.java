package tech.kayys.suling.audio;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class PolyphasePcmResamplingSessionTest {
    private final AudioMemoryAllocator allocator = new HeapAudioMemoryAllocator();

    @Test
    void chunkedOutputMatchesBatchOutputForDownsampling() {
        PcmAudioFormat format = new PcmAudioFormat(1, 48_000, PcmSampleFormat.F32_LE, 4_803);
        try (AudioBuffer source = allocator.allocate(format, format.frames())) {
            for (long i = 0; i < source.frameCount(); i++) {
                source.putSampleNormalized(i, 0, Math.sin(i * 0.031) * 0.7);
            }
            PolyphasePcmResampler resampler = new PolyphasePcmResampler(31, 256);
            try (AudioBuffer batch = resampler.resample(source.view(), 16_000, allocator)) {
                PolyphasePcmResamplingSession session =
                        resampler.newSession(48_000, 16_000, 1, PcmSampleFormat.F32_LE);
                double[] streamed = new double[(int) batch.frameCount()];
                int offset = 0;
                long[] chunks = {1, 7, 113, 2, 509, 1_000, 3_171};
                long inputOffset = 0;
                for (long chunkSize : chunks) {
                    if (inputOffset >= source.frameCount()) break;
                    long size = Math.min(chunkSize, source.frameCount() - inputOffset);
                    try (AudioBuffer chunk = session.process(
                            source.view().sliceFrames(inputOffset, size), false, allocator)) {
                        for (long i = 0; i < chunk.frameCount(); i++) {
                            streamed[offset++] = chunk.getSampleNormalized(i, 0);
                        }
                    }
                    inputOffset += size;
                }
                try (AudioBuffer tail = session.process(
                        source.view().sliceFrames(inputOffset, source.frameCount() - inputOffset),
                        true, allocator)) {
                    for (long i = 0; i < tail.frameCount(); i++) {
                        streamed[offset++] = tail.getSampleNormalized(i, 0);
                    }
                }
                assertTrue(session.isFinished());
                assertEquals(batch.frameCount(), offset);
                for (int i = 0; i < offset; i++) {
                    assertEquals(batch.getSampleNormalized(i, 0), streamed[i], 1.0e-6);
                }
            }
        }
    }

    @Test
    void preservesStateAcrossUpsamplingChunksAndFlushesTail() {
        PcmAudioFormat format = new PcmAudioFormat(1, 16_000, PcmSampleFormat.F32_LE, 97);
        try (AudioBuffer source = allocator.allocate(format, format.frames())) {
            for (long i = 0; i < source.frameCount(); i++) {
                source.putSampleNormalized(i, 0, 0.2);
            }
            PolyphasePcmResampler resampler = new PolyphasePcmResampler(15, 128);
            PolyphasePcmResamplingSession session =
                    resampler.newSession(16_000, 48_000, 1, PcmSampleFormat.F32_LE);
            long produced = 0;
            try (AudioBuffer first = session.process(source.view().sliceFrames(0, 31), false, allocator);
                 AudioBuffer second = session.process(source.view().sliceFrames(31, 66), true, allocator)) {
                produced = first.frameCount() + second.frameCount();
                assertEquals(291, produced);
                assertTrue(session.isFinished());
            }
        }
    }

    @Test
    void validatesFormatAndLifecycle() {
        PolyphasePcmResamplingSession session = new PolyphasePcmResampler(15, 64)
                .newSession(48_000, 16_000, 1, PcmSampleFormat.S16_LE);
        PcmAudioFormat wrong = new PcmAudioFormat(2, 48_000, PcmSampleFormat.S16_LE, 0);
        try (AudioBuffer empty = allocator.allocate(wrong, 0)) {
            assertThrows(IllegalArgumentException.class,
                    () -> session.process(empty.view(), false, allocator));
        }
        PcmAudioFormat correct = new PcmAudioFormat(1, 48_000, PcmSampleFormat.S16_LE, 0);
        try (AudioBuffer empty = allocator.allocate(correct, 0);
             AudioBuffer tail = session.process(empty.view(), true, allocator)) {
            assertEquals(0, tail.frameCount());
            assertTrue(session.isFinished());
            assertThrows(IllegalStateException.class,
                    () -> session.process(empty.view(), false, allocator));
        }
    }
}

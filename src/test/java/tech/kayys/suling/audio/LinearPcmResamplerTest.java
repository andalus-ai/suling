package tech.kayys.suling.audio;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

class LinearPcmResamplerTest {
    private final HeapAudioMemoryAllocator allocator = new HeapAudioMemoryAllocator();
    private final PcmResampler resampler = new LinearPcmResampler();

    @Test
    void interpolatesAndChangesFrameCount() {
        try (AudioBuffer source = allocator.allocate(
                new PcmAudioFormat(1, 2, PcmSampleFormat.F32_LE, 0), 2)) {
            source.putSampleNormalized(0, 0, 0.0);
            source.putSampleNormalized(1, 0, 1.0);
            try (AudioBuffer result = resampler.resample(source.view(), 4, allocator)) {
                assertEquals(4, result.frameCount());
                assertEquals(4, result.format().sampleRate());
                assertEquals(0.0, result.getSampleNormalized(0, 0), 1e-7);
                assertEquals(0.5, result.getSampleNormalized(1, 0), 1e-7);
                assertEquals(1.0, result.getSampleNormalized(2, 0), 1e-7);
                assertEquals(1.0, result.getSampleNormalized(3, 0), 1e-7);
            }
        }
    }

    @Test
    void preservesChannelsAndSampleRepresentation() {
        try (AudioBuffer source = allocator.allocate(
                new PcmAudioFormat(2, 48_000, PcmSampleFormat.S16_LE, 0), 2)) {
            source.putSampleNormalized(0, 0, -0.5);
            source.putSampleNormalized(0, 1, 0.25);
            source.putSampleNormalized(1, 0, 0.5);
            source.putSampleNormalized(1, 1, 1.0);
            try (AudioBuffer result = resampler.resample(source.view(), 24_000, allocator)) {
                assertEquals(2, result.format().channels());
                assertEquals(PcmSampleFormat.S16_LE, result.format().sampleFormat());
                assertEquals(1, result.frameCount());
                assertEquals(-0.5, result.getSampleNormalized(0, 0), 1.0 / 32768);
                assertEquals(0.25, result.getSampleNormalized(0, 1), 1.0 / 32768);
            }
        }
    }

    @Test
    void resamplesOnlyTheSuppliedView() {
        try (AudioBuffer source = allocator.allocate(
                new PcmAudioFormat(1, 2, PcmSampleFormat.F32_LE, 0), 3)) {
            source.putSampleNormalized(0, 0, -1.0);
            source.putSampleNormalized(1, 0, 0.0);
            source.putSampleNormalized(2, 0, 1.0);
            try (AudioBuffer result = resampler.resample(source.view().sliceFrames(1, 2), 2, allocator)) {
                assertEquals(2, result.frameCount());
                assertEquals(0.0, result.getSampleNormalized(0, 0), 1e-7);
                assertEquals(1.0, result.getSampleNormalized(1, 0), 1e-7);
            }
        }
    }

    @Test
    void supportsEmptyInputAndRejectsInvalidTargetRate() {
        try (AudioBuffer empty = allocator.allocate(
                new PcmAudioFormat(1, 16_000, PcmSampleFormat.F32_LE, 0), 0);
             AudioBuffer result = resampler.resample(empty.view(), 8_000, allocator)) {
            assertEquals(0, result.frameCount());
            assertEquals(8_000, result.format().sampleRate());
        }
        try (AudioBuffer source = allocator.allocate(
                new PcmAudioFormat(1, 16_000, PcmSampleFormat.F32_LE, 0), 1)) {
            assertThrows(IllegalArgumentException.class,
                    () -> resampler.resample(source.view(), 0, allocator));
        }
    }
}

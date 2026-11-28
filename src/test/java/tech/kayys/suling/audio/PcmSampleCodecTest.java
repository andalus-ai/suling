package tech.kayys.suling.audio;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

class PcmSampleCodecTest {
    private final HeapAudioMemoryAllocator allocator = new HeapAudioMemoryAllocator();

    @Test
    void roundTripsAllIntegerAndFloatingPointFormats() {
        for (PcmSampleFormat sampleFormat : PcmSampleFormat.values()) {
            PcmAudioFormat format = new PcmAudioFormat(1, 48_000, sampleFormat, 0);
            try (AudioBuffer buffer = allocator.allocate(format, 3)) {
                buffer.putSampleNormalized(0, 0, -1.0);
                buffer.putSampleNormalized(1, 0, 0.25);
                buffer.putSampleNormalized(2, 0, 1.0);
                double tolerance = sampleFormat == PcmSampleFormat.F64_LE ? 1e-12
                        : sampleFormat == PcmSampleFormat.F32_LE ? 1e-7
                        : 1.0 / (1L << (sampleFormat.bitsPerSample() - 1));
                assertEquals(-1.0, buffer.getSampleNormalized(0, 0), tolerance);
                assertEquals(0.25, buffer.getSampleNormalized(1, 0), tolerance);
                assertEquals(1.0, buffer.getSampleNormalized(2, 0), tolerance);
            }
        }
    }

    @Test
    void addressesInterleavedChannelsAndViewOffsets() {
        try (AudioBuffer buffer = allocator.allocate(
                new PcmAudioFormat(2, 48_000, PcmSampleFormat.S16_LE, 0), 3)) {
            buffer.putSampleNormalized(1, 0, -0.5);
            buffer.putSampleNormalized(1, 1, 0.5);
            AudioBufferView view = buffer.writableView().sliceFrames(1, 1);
            assertEquals(-0.5, view.getSampleNormalized(0, 0), 1.0 / 32768);
            assertEquals(0.5, view.getSampleNormalized(0, 1), 1.0 / 32768);
            view.putSampleNormalized(0, 1, 0.75);
            assertEquals(0.75, buffer.getSampleNormalized(1, 1), 1.0 / 32768);
        }
    }

    @Test
    void integerWritesClampAndRejectNonFiniteValues() {
        try (AudioBuffer buffer = allocator.allocate(
                new PcmAudioFormat(1, 16_000, PcmSampleFormat.S8, 0), 1)) {
            buffer.putSampleNormalized(0, 0, -4.0);
            assertEquals(-1.0, buffer.getSampleNormalized(0, 0));
            assertThrows(IllegalArgumentException.class,
                    () -> buffer.putSampleNormalized(0, 0, Double.NaN));
        }
    }

    @Test
    void validatesFrameAndChannelIndexesAndReadOnlyViews() {
        try (AudioBuffer buffer = allocator.allocate(
                new PcmAudioFormat(1, 16_000, PcmSampleFormat.S16_LE, 0), 1)) {
            assertThrows(IndexOutOfBoundsException.class, () -> buffer.getSampleNormalized(1, 0));
            assertThrows(IndexOutOfBoundsException.class, () -> buffer.getSampleNormalized(0, 1));
            assertThrows(UnsupportedOperationException.class,
                    () -> buffer.view().putSampleNormalized(0, 0, 0.5));
        }
    }

    @Test
    void floatingPointStoragePreservesValuesOutsideNormalizedRange() {
        try (AudioBuffer buffer = allocator.allocate(
                new PcmAudioFormat(1, 16_000, PcmSampleFormat.F32_LE, 0), 1)) {
            buffer.putSampleNormalized(0, 0, 1.5);
            assertEquals(1.5, buffer.getSampleNormalized(0, 0), 1e-7);
        }
    }
}

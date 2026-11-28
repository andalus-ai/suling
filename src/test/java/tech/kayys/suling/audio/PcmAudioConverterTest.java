package tech.kayys.suling.audio;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

class PcmAudioConverterTest {
    private final HeapAudioMemoryAllocator allocator = new HeapAudioMemoryAllocator();

    @Test
    void convertsSampleRepresentationWithoutChangingFrames() {
        try (AudioBuffer source = allocator.allocate(
                new PcmAudioFormat(2, 48_000, PcmSampleFormat.F32_LE, 0), 2)) {
            source.putSampleNormalized(0, 0, -0.5);
            source.putSampleNormalized(0, 1, 0.25);
            source.putSampleNormalized(1, 0, 0.75);
            source.putSampleNormalized(1, 1, -1.0);
            try (AudioBuffer result = PcmAudioConverter.convert(source,
                    new PcmAudioFormat(2, 48_000, PcmSampleFormat.S16_LE, 0),
                    ChannelConversionPolicy.REQUIRE_MATCH, allocator)) {
                assertEquals(2, result.frameCount());
                assertEquals(-0.5, result.getSampleNormalized(0, 0), 1.0 / 32768);
                assertEquals(0.25, result.getSampleNormalized(0, 1), 1.0 / 32768);
                assertEquals(0.75, result.getSampleNormalized(1, 0), 1.0 / 32768);
                assertEquals(-1.0, result.getSampleNormalized(1, 1), 1.0 / 32768);
            }
        }
    }

    @Test
    void duplicatesMonoAndAveragesChannelsToMono() {
        try (AudioBuffer mono = allocator.allocate(
                new PcmAudioFormat(1, 16_000, PcmSampleFormat.F32_LE, 0), 1)) {
            mono.putSampleNormalized(0, 0, 0.4);
            try (AudioBuffer stereo = PcmAudioConverter.convert(mono,
                    new PcmAudioFormat(2, 16_000, PcmSampleFormat.F32_LE, 0),
                    ChannelConversionPolicy.DUPLICATE_MONO, allocator)) {
                assertEquals(0.4, stereo.getSampleNormalized(0, 0), 1e-7);
                assertEquals(0.4, stereo.getSampleNormalized(0, 1), 1e-7);
                try (AudioBuffer downmixed = PcmAudioConverter.convert(stereo,
                        new PcmAudioFormat(1, 16_000, PcmSampleFormat.F32_LE, 0),
                        ChannelConversionPolicy.AVERAGE_TO_MONO, allocator)) {
                    assertEquals(0.4, downmixed.getSampleNormalized(0, 0), 1e-7);
                }
            }
        }
    }

    @Test
    void convertsViewRelativeToItsFrameRange() {
        try (AudioBuffer source = allocator.allocate(
                new PcmAudioFormat(1, 16_000, PcmSampleFormat.F32_LE, 0), 3)) {
            source.putSampleNormalized(0, 0, -0.5);
            source.putSampleNormalized(1, 0, 0.1);
            source.putSampleNormalized(2, 0, 0.8);
            try (AudioBuffer result = PcmAudioConverter.convert(source.view().sliceFrames(1, 2),
                    new PcmAudioFormat(1, 16_000, PcmSampleFormat.F32_LE, 0),
                    ChannelConversionPolicy.REQUIRE_MATCH, allocator)) {
                assertEquals(2, result.frameCount());
                assertEquals(0.1, result.getSampleNormalized(0, 0), 1e-7);
                assertEquals(0.8, result.getSampleNormalized(1, 0), 1e-7);
            }
        }
    }

    @Test
    void rejectsImplicitChannelAndSampleRateChanges() {
        try (AudioBuffer source = allocator.allocate(
                new PcmAudioFormat(2, 48_000, PcmSampleFormat.S16_LE, 0), 1)) {
            assertThrows(IllegalArgumentException.class, () -> PcmAudioConverter.convert(source,
                    new PcmAudioFormat(1, 48_000, PcmSampleFormat.S16_LE, 0),
                    ChannelConversionPolicy.REQUIRE_MATCH, allocator));
            assertThrows(IllegalArgumentException.class, () -> PcmAudioConverter.convert(source,
                    new PcmAudioFormat(2, 44_100, PcmSampleFormat.S16_LE, 0),
                    ChannelConversionPolicy.REQUIRE_MATCH, allocator));
            assertThrows(IllegalArgumentException.class, () -> PcmAudioConverter.convert(source,
                    new PcmAudioFormat(2, 48_000, PcmSampleFormat.S16_LE, 0),
                    ChannelConversionPolicy.DUPLICATE_MONO, allocator));
        }
    }
}

package tech.kayys.suling.audio;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class PolyphasePcmResamplerTest {
    private final AudioMemoryAllocator allocator = new HeapAudioMemoryAllocator();

    @Test
    void preservesConstantSignalAndOutputMetadata() {
        PcmAudioFormat format = new PcmAudioFormat(1, 48_000, PcmSampleFormat.F32_LE, 480);
        try (AudioBuffer input = allocator.allocate(format, format.frames())) {
            for (long i = 0; i < input.frameCount(); i++) {
                input.putSampleNormalized(i, 0, 0.25);
            }
            try (AudioBuffer output = new PolyphasePcmResampler()
                    .resample(input.view(), 16_000, allocator)) {
                assertEquals(160, output.frameCount());
                assertEquals(16_000, output.format().sampleRate());
                assertEquals(PcmSampleFormat.F32_LE, output.format().sampleFormat());
                assertEquals(1, output.format().channels());
                for (long i = 8; i < output.frameCount() - 8; i++) {
                    assertEquals(0.25, output.getSampleNormalized(i, 0), 1.0e-4);
                }
            }
        }
    }

    @Test
    void attenuatesNyquistAlternationWhenDownsampling() {
        PcmAudioFormat format = new PcmAudioFormat(1, 48_000, PcmSampleFormat.F32_LE, 4_800);
        try (AudioBuffer input = allocator.allocate(format, format.frames())) {
            for (long i = 0; i < input.frameCount(); i++) {
                input.putSampleNormalized(i, 0, (i & 1) == 0 ? 0.8 : -0.8);
            }
            try (AudioBuffer output = new PolyphasePcmResampler()
                    .resample(input.view(), 16_000, allocator)) {
                double peak = 0.0;
                for (long i = 32; i < output.frameCount() - 32; i++) {
                    peak = Math.max(peak, Math.abs(output.getSampleNormalized(i, 0)));
                }
                assertTrue(peak < 0.03, "stop-band residual should be attenuated: " + peak);
            }
        }
    }

    @Test
    void rejectsInvalidFilterConfiguration() {
        assertThrows(IllegalArgumentException.class, () -> new PolyphasePcmResampler(32, 128));
        assertThrows(IllegalArgumentException.class, () -> new PolyphasePcmResampler(63, 8));
    }
}

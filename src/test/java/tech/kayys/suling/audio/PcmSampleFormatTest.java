package tech.kayys.suling.audio;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class PcmSampleFormatTest {

    @Test
    void exposesExpectedSampleWidths() {
        assertEquals(1, PcmSampleFormat.S8.bytesPerSample());
        assertEquals(2, PcmSampleFormat.S16_LE.bytesPerSample());
        assertEquals(3, PcmSampleFormat.S24_LE.bytesPerSample());
        assertEquals(4, PcmSampleFormat.S32_LE.bytesPerSample());
        assertEquals(4, PcmSampleFormat.F32_LE.bytesPerSample());
        assertEquals(8, PcmSampleFormat.F64_LE.bytesPerSample());
    }

    @Test
    void preservesExistingS16IdentifierAndParsingBehavior() {
        assertEquals("s16le", PcmSampleFormat.S16_LE.id());
        assertEquals(PcmSampleFormat.S16_LE, PcmSampleFormat.parse("pcm16"));
        assertEquals(PcmSampleFormat.S16_LE, PcmSampleFormat.parse("signed16le"));
        assertEquals(PcmSampleFormat.S16_LE, PcmSampleFormat.parse(null));
        assertEquals(PcmSampleFormat.S16_LE, PcmSampleFormat.parse("  "));
    }

    @Test
    void parsesCanonicalIdentifiersAndAliases() {
        assertEquals(PcmSampleFormat.S8, PcmSampleFormat.parse("S8"));
        assertEquals(PcmSampleFormat.S24_LE, PcmSampleFormat.parse("pcm24"));
        assertEquals(PcmSampleFormat.S32_LE, PcmSampleFormat.parse("signed32le"));
        assertEquals(PcmSampleFormat.F32_LE, PcmSampleFormat.parse("float"));
        assertEquals(PcmSampleFormat.F64_LE, PcmSampleFormat.parse("double"));
    }

    @Test
    void distinguishesIntegerAndFloatingPointRepresentations() {
        for (PcmSampleFormat format : new PcmSampleFormat[]{
                PcmSampleFormat.S8,
                PcmSampleFormat.S16_LE,
                PcmSampleFormat.S24_LE,
                PcmSampleFormat.S32_LE}) {
            assertTrue(format.isSignedInteger());
            assertFalse(format.isFloatingPoint());
        }

        for (PcmSampleFormat format : new PcmSampleFormat[]{
                PcmSampleFormat.F32_LE,
                PcmSampleFormat.F64_LE}) {
            assertFalse(format.isSignedInteger());
            assertTrue(format.isFloatingPoint());
        }
    }

    @Test
    void exposesConventionalNormalizedRangeWithoutConstrainingFloatStorage() {
        for (PcmSampleFormat format : PcmSampleFormat.values()) {
            assertEquals(-1.0, format.normalizedMinimum());
            assertEquals(1.0, format.normalizedMaximum());
            assertTrue(format.littleEndian());
        }
    }

    @Test
    void rejectsUnknownFormats() {
        assertThrows(IllegalArgumentException.class, () -> PcmSampleFormat.parse("u16le"));
        assertThrows(IllegalArgumentException.class, () -> PcmSampleFormat.parse("unknown"));
    }
}

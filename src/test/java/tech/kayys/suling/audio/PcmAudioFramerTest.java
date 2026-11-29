package tech.kayys.suling.audio;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class PcmAudioFramerTest {
    private final AudioMemoryAllocator allocator = new HeapAudioMemoryAllocator();
    private final PcmAudioFormat format =
            new PcmAudioFormat(1, 16_000, PcmSampleFormat.S16_LE, 0);

    @Test
    void assemblesFramesAcrossArbitraryInputBoundaries() {
        PcmAudioFramer framer = new PcmAudioFramer(format, 4, 8);
        try (AudioBuffer input = allocator.allocate(format.withFrames(11), 11)) {
            for (int i = 0; i < 7; i++) {
                input.putSampleNormalized(i, 0, i / 8.0);
            }
            assertEquals(2, framer.offer(input.view().sliceFrames(0, 2)));
            assertNull(framer.pollFrame(allocator));
            assertEquals(2, framer.offer(input.view().sliceFrames(2, 2)));
            try (AudioBuffer frame = framer.pollFrame(allocator)) {
                assertEquals(4, frame.frameCount());
                for (int i = 0; i < 4; i++) {
                    assertEquals(input.getSampleNormalized(i, 0),
                            frame.getSampleNormalized(i, 0), 1.0 / 32768);
                }
            }
            assertEquals(7, framer.offer(input.view().sliceFrames(4, 7)));
            framer.finish();
            try (AudioBuffer frame = framer.pollFrame(allocator)) {
                assertEquals(4, frame.frameCount());
            }
            try (AudioBuffer tail = framer.pollFinalFrame(
                    FinalPcmFramePolicy.EMIT_PARTIAL, allocator)) {
                assertEquals(3, tail.frameCount());
            }
            assertTrue(framer.isDrained());
        }
    }

    @Test
    void reportsBackpressureAndAcceptsRemainderAfterPolling() {
        PcmAudioFramer framer = new PcmAudioFramer(format, 3, 4);
        try (AudioBuffer input = allocator.allocate(format.withFrames(6), 6)) {
            assertEquals(4, framer.offer(input.view()));
            assertEquals(0, framer.remainingCapacityFrames());
            try (AudioBuffer ignored = framer.pollFrame(allocator)) {
                assertEquals(3, ignored.frameCount());
            }
            assertEquals(2, framer.offer(input.view().sliceFrames(4, 2)));
            assertEquals(3, framer.bufferedFrames());
        }
    }

    @Test
    void padsFinalTailWithDigitalSilenceAndRejectsPostFinishInput() {
        PcmAudioFramer framer = new PcmAudioFramer(format, 4, 8);
        try (AudioBuffer input = allocator.allocate(format.withFrames(2), 2)) {
            input.putSampleNormalized(0, 0, 0.5);
            input.putSampleNormalized(1, 0, -0.5);
            framer.offer(input.view());
            framer.finish();
            try (AudioBuffer padded = framer.pollFinalFrame(
                    FinalPcmFramePolicy.PAD_WITH_SILENCE, allocator)) {
                assertEquals(4, padded.frameCount());
                assertEquals(0.0, padded.getSampleNormalized(2, 0), 0.0);
                assertEquals(0.0, padded.getSampleNormalized(3, 0), 0.0);
            }
            assertTrue(framer.isDrained());
            assertThrows(IllegalStateException.class, () -> framer.offer(input.view()));
        }
    }

    @Test
    void validatesInputFormatAndFinalization() {
        PcmAudioFramer framer = new PcmAudioFramer(format, 4, 4);
        PcmAudioFormat stereo = new PcmAudioFormat(2, 16_000, PcmSampleFormat.S16_LE, 0);
        try (AudioBuffer wrong = allocator.allocate(stereo, 0);
             AudioBuffer empty = allocator.allocate(format, 0)) {
            assertThrows(IllegalArgumentException.class, () -> framer.offer(wrong.view()));
            assertThrows(IllegalStateException.class, () -> framer.pollFinalFrame(
                    FinalPcmFramePolicy.DISCARD, allocator));
            framer.finish();
            assertNull(framer.pollFinalFrame(FinalPcmFramePolicy.DISCARD, allocator));
            assertTrue(framer.isDrained());
        }
    }
}

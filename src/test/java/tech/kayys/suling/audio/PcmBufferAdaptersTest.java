package tech.kayys.suling.audio;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class PcmBufferAdaptersTest {
    private final HeapAudioMemoryAllocator allocator = new HeapAudioMemoryAllocator();
    private final PcmAudioFormat format =
            new PcmAudioFormat(1, 16_000, PcmSampleFormat.S8, 0);

    @Test
    void sourceReadsBoundedOwnedChunksWithoutClosingInput() throws Exception {
        try (AudioBuffer input = buffer(5, 1, 2, 3, 4, 5)) {
            PcmBufferSource source = new PcmBufferSource(input.view(), 2);
            try (AudioBuffer first = source.read(allocator);
                 AudioBuffer second = source.read(allocator);
                 AudioBuffer last = source.read(allocator)) {
                assertEquals(2, first.frameCount());
                assertEquals(2, second.frameCount());
                assertEquals(1, last.frameCount());
                assertEquals(5, source.framesRead());
                assertTrue(source.isEndOfStream());
                assertEquals(1, last.getByte(0));
                assertArrayEquals(new byte[] {1, 2}, bytes(first));
                assertArrayEquals(new byte[] {3, 4}, bytes(second));
                assertArrayEquals(new byte[] {5}, bytes(last));
            }
            assertTrue(source.read(allocator) == null);
            source.close();
            assertFalse(input.isClosed());
            assertThrows(IllegalStateException.class, () -> source.read(allocator));
        }
    }

    @Test
    void sinkCopiesIntoFixedCallerOwnedCapacityAndExposesReadOnlyPrefix() throws Exception {
        try (AudioBuffer destination = allocator.allocate(format, 5);
             AudioBuffer input = buffer(3, 9, 8, 7)) {
            PcmBufferSink sink = new PcmBufferSink(destination, 2);
            sink.write(input.view().sliceFrames(0, 2));
            sink.write(input.view().sliceFrames(2, 1));
            assertEquals(3, sink.writtenFrames());
            assertArrayEquals(new byte[] {9, 8, 7}, bytes(sink.writtenView()));
            assertTrue(sink.writtenView().isReadOnly());
            sink.finish();
            assertTrue(sink.isFinished());
            assertThrows(IllegalStateException.class,
                    () -> sink.write(input.view().sliceFrames(0, 1)));
            sink.close();
            assertFalse(destination.isClosed());
        }
    }

    @Test
    void sinkRejectsOversizedAndCapacityExceedingWrites() throws Exception {
        try (AudioBuffer destination = allocator.allocate(format, 3);
             AudioBuffer input = buffer(4, 1, 2, 3, 4)) {
            PcmBufferSink sink = new PcmBufferSink(destination, 2);
            assertThrows(IllegalArgumentException.class,
                    () -> sink.write(input.view().sliceFrames(0, 3)));
            sink.write(input.view().sliceFrames(0, 2));
            assertThrows(IllegalArgumentException.class,
                    () -> sink.write(input.view().sliceFrames(2, 2)));
            assertEquals(2, sink.writtenFrames());
        }
    }

    private AudioBuffer buffer(int frames, int... values) {
        AudioBuffer buffer = allocator.allocate(format, frames);
        for (int i = 0; i < values.length; i++) buffer.putByte(i, (byte) values[i]);
        return buffer;
    }

    private static byte[] bytes(AudioBuffer buffer) {
        return bytes(buffer.view());
    }

    private static byte[] bytes(AudioBufferView view) {
        byte[] result = new byte[Math.toIntExact(view.byteSize())];
        for (int i = 0; i < result.length; i++) result[i] = view.getByte(i);
        return result;
    }
}

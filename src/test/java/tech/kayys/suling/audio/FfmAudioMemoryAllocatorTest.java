package tech.kayys.suling.audio;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class FfmAudioMemoryAllocatorTest {

    private final FfmAudioMemoryAllocator allocator = new FfmAudioMemoryAllocator();

    @Test
    void allocatesNativeStorageAndSupportsBorrowedViews() {
        AudioBuffer buffer = allocator.allocate(
                new PcmAudioFormat(2, 48_000, PcmSampleFormat.S16_LE, 0), 8);
        try {
            assertEquals(8, buffer.frameCount());
            assertEquals(32, buffer.byteSize());
            assertEquals(0, buffer.getByte(0));
            AudioBufferView view = buffer.writableView().sliceFrames(2, 2);
            view.putByte(0, (byte) 91);
            assertEquals(91, buffer.getByte(8));
        } finally {
            buffer.close();
        }
    }

    @Test
    void closingBufferInvalidatesPreviouslyCreatedViews() {
        AudioBuffer buffer = allocator.allocate(
                new PcmAudioFormat(1, 16_000, PcmSampleFormat.S16_LE, 0), 2);
        AudioBufferView view = buffer.view();
        buffer.close();
        assertTrue(buffer.isClosed());
        assertThrows(IllegalStateException.class, view::byteSize);
        assertThrows(IllegalStateException.class, () -> buffer.getByte(0));
        buffer.close();
    }

    @Test
    void supportsZeroLengthLogicalBuffers() {
        AudioBuffer buffer = allocator.allocate(
                new PcmAudioFormat(1, 16_000, PcmSampleFormat.S16_LE, 0), 0);
        try {
            assertEquals(0, buffer.byteSize());
            assertEquals(0, buffer.frameCount());
            assertThrows(IndexOutOfBoundsException.class, () -> buffer.getByte(0));
        } finally {
            buffer.close();
        }
    }

    @Test
    void validatesNegativeAndOverflowingAllocations() {
        PcmAudioFormat format = new PcmAudioFormat(2, 48_000, PcmSampleFormat.S16_LE, 0);
        assertThrows(IllegalArgumentException.class, () -> allocator.allocate(format, -1));
        assertThrows(ArithmeticException.class, () -> allocator.allocate(format, Long.MAX_VALUE));
    }
}

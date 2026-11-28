package tech.kayys.suling.audio;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class HeapAudioMemoryAllocatorTest {
    private final HeapAudioMemoryAllocator allocator = new HeapAudioMemoryAllocator();

    @Test
    void allocatesZeroInitializedInterleavedPcmStorage() {
        AudioBuffer buffer = allocator.allocate(
                new PcmAudioFormat(2, 48_000, PcmSampleFormat.S16_LE, 0), 4);
        try {
            assertEquals(4, buffer.frameCount());
            assertEquals(16, buffer.byteSize());
            assertEquals(4, buffer.format().frames());
            assertEquals(0, buffer.getByte(0));
            assertEquals(0, buffer.getByte(15));
        } finally {
            buffer.close();
        }
    }

    @Test
    void writableViewsShareStorageAndSlicesAreFrameAligned() {
        AudioBuffer buffer = allocator.allocate(
                new PcmAudioFormat(2, 48_000, PcmSampleFormat.S16_LE, 0), 3);
        try {
            AudioBufferView middleFrame = buffer.writableView().sliceFrames(1, 1);
            middleFrame.putByte(0, (byte) 42);
            assertEquals(42, buffer.getByte(4));
            assertEquals(4, middleFrame.byteSize());
            assertEquals(1, middleFrame.frameOffset());
        } finally {
            buffer.close();
        }
    }

    @Test
    void readOnlyViewsRejectWrites() {
        AudioBuffer buffer = allocator.allocate(
                new PcmAudioFormat(1, 16_000, PcmSampleFormat.S16_LE, 0), 1);
        try {
            AudioBufferView view = buffer.view();
            assertTrue(view.isReadOnly());
            assertThrows(UnsupportedOperationException.class, () -> view.putByte(0, (byte) 1));
        } finally {
            buffer.close();
        }
    }

    @Test
    void viewsAndBufferFailAfterOwnerIsClosed() {
        AudioBuffer buffer = allocator.allocate(
                new PcmAudioFormat(1, 16_000, PcmSampleFormat.S16_LE, 0), 1);
        AudioBufferView view = buffer.view();
        buffer.close();
        assertTrue(buffer.isClosed());
        assertThrows(IllegalStateException.class, view::frameCount);
        assertThrows(IllegalStateException.class, () -> buffer.getByte(0));
        buffer.close();
        assertTrue(buffer.isClosed());
    }

    @Test
    void validatesAllocationSizesAndViewBounds() {
        PcmAudioFormat format = new PcmAudioFormat(2, 48_000, PcmSampleFormat.S16_LE, 0);
        assertThrows(IllegalArgumentException.class, () -> allocator.allocate(format, -1));
        assertThrows(ArithmeticException.class, () -> allocator.allocate(format, Long.MAX_VALUE));
        AudioBuffer buffer = allocator.allocate(format, 2);
        try {
            assertThrows(IndexOutOfBoundsException.class, () -> buffer.view().sliceFrames(2, 1));
            assertThrows(IndexOutOfBoundsException.class, () -> buffer.getByte(buffer.byteSize()));
        } finally {
            buffer.close();
        }
    }

    @Test
    void emptyViewsHaveNoAccessibleBytes() {
        AudioBuffer buffer = allocator.allocate(
                new PcmAudioFormat(1, 16_000, PcmSampleFormat.S16_LE, 0), 0);
        try {
            assertEquals(0, buffer.view().byteSize());
            assertFalse(buffer.isClosed());
            assertThrows(IndexOutOfBoundsException.class, () -> buffer.view().getByte(0));
        } finally {
            buffer.close();
        }
    }
}

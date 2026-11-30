package tech.kayys.suling.audio;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.EOFException;
import java.io.InputStream;
import java.util.Arrays;
import org.junit.jupiter.api.Test;

class PcmStreamIoAdaptersTest {
    private static final PcmAudioFormat FORMAT =
            new PcmAudioFormat(1, 16_000, PcmSampleFormat.S16_LE, 0);
    private final AudioMemoryAllocator allocator = new HeapAudioMemoryAllocator();

    @Test
    void readsBoundedChunksAndPreservesPartialFrameBytes() throws Exception {
        byte[] expected = {1, 2, 3, 4, 5, 6, 7, 8, 9, 10};
        ByteArrayOutputStream collected = new ByteArrayOutputStream();
        try (PcmAudioSource source = new PcmInputStreamSource(
                new ChunkedInputStream(expected, 3), FORMAT, 2, true)) {
            AudioBuffer chunk;
            while ((chunk = source.read(allocator)) != null) {
                try (AudioBuffer owned = chunk) {
                    assertTrue(owned.frameCount() <= 2);
                    for (int i = 0; i < owned.byteSize(); i++) {
                        collected.write(owned.getByte(i));
                    }
                }
            }
            assertTrue(source.isEndOfStream());
        }
        assertArrayEquals(expected, collected.toByteArray());
    }

    @Test
    void rejectsEofInsideSampleFrame() {
        var source = new PcmInputStreamSource(
                new ByteArrayInputStream(new byte[]{1, 2, 3}), FORMAT, 4, false);
        try (AudioBuffer completeFrame = source.read(allocator)) {
            assertTrue(completeFrame.frameCount() == 1);
        }
        assertThrows(EOFException.class, () -> source.read(allocator));
    }

    @Test
    void writesBorrowedChunksAndRejectsWritesAfterFinish() throws Exception {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (AudioBuffer buffer = allocator.allocate(FORMAT, 2);
             PcmAudioSink sink = new PcmOutputStreamSink(bytes, FORMAT, 2, false)) {
            buffer.putByte(0, (byte) 1);
            buffer.putByte(1, (byte) 2);
            buffer.putByte(2, (byte) 3);
            buffer.putByte(3, (byte) 4);
            sink.write(buffer.view());
            assertTrue(!buffer.isClosed());
            assertArrayEquals(new byte[]{1, 2, 3, 4}, bytes.toByteArray());
            sink.finish();
            assertThrows(IllegalStateException.class, () -> sink.write(buffer.view()));
        }
    }

    @Test
    void rejectsOversizedOutputChunk() throws Exception {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (AudioBuffer buffer = allocator.allocate(FORMAT, 3);
             PcmAudioSink sink = new PcmOutputStreamSink(bytes, FORMAT, 2, false)) {
            assertThrows(IllegalArgumentException.class, () -> sink.write(buffer.view()));
            assertTrue(bytes.size() == 0);
        }
    }

    private static final class ChunkedInputStream extends InputStream {
        private final ByteArrayInputStream delegate;
        private final int maxChunk;

        private ChunkedInputStream(byte[] bytes, int maxChunk) {
            delegate = new ByteArrayInputStream(Arrays.copyOf(bytes, bytes.length));
            this.maxChunk = maxChunk;
        }

        @Override
        public int read() {
            return delegate.read();
        }

        @Override
        public int read(byte[] target, int offset, int length) {
            return delegate.read(target, offset, Math.min(length, maxChunk));
        }
    }
}

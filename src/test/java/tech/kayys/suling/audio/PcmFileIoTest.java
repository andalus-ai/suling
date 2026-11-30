package tech.kayys.suling.audio;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class PcmFileIoTest {
    private static final PcmAudioFormat FORMAT =
            new PcmAudioFormat(1, 16_000, PcmSampleFormat.S16_LE, 0);
    private final AudioMemoryAllocator allocator = new HeapAudioMemoryAllocator();

    @TempDir
    Path tempDir;

    @Test
    void readsBoundedFramesPositionallyWithoutChangingChannelPosition() throws Exception {
        Path file = tempDir.resolve("input.pcm");
        byte[] expected = {1, 2, 3, 4, 5, 6, 7, 8, 9, 10};
        Files.write(file, expected);
        try (FileChannel channel = FileChannel.open(file, StandardOpenOption.READ)) {
            channel.position(7);
            try (PcmAudioSource source = new PcmFileSource(channel, FORMAT, 0, 2, false)) {
                assertEquals(5, ((PcmFileSource) source).remainingFrames());
                java.io.ByteArrayOutputStream collected = new java.io.ByteArrayOutputStream();
                AudioBuffer chunk;
                while ((chunk = source.read(allocator)) != null) {
                    try (AudioBuffer owned = chunk) {
                        assertTrue(owned.frameCount() <= 2);
                        for (int i = 0; i < owned.byteSize(); i++) {
                            collected.write(owned.getByte(i));
                        }
                    }
                }
                assertArrayEquals(expected, collected.toByteArray());
                assertEquals(7, channel.position());
                assertTrue(source.isEndOfStream());
            }
        }
    }

    @Test
    void readsAnAlignedRangeFromAnOffset() throws Exception {
        Path file = tempDir.resolve("range.pcm");
        Files.write(file, new byte[]{0, 0, 11, 12, 13, 14});
        try (FileChannel channel = FileChannel.open(file, StandardOpenOption.READ);
             var source = new PcmFileSource(channel, FORMAT, 2, 2, false);
             AudioBuffer buffer = source.read(allocator)) {
            assertEquals(2, buffer.frameCount());
            assertArrayEquals(new byte[]{11, 12, 13, 14}, bytes(buffer));
        }
    }

    @Test
    void rejectsMisalignedOffsetsAndIncompleteFileFrames() throws Exception {
        Path file = tempDir.resolve("invalid.pcm");
        Files.write(file, new byte[]{1, 2, 3});
        try (FileChannel channel = FileChannel.open(file, StandardOpenOption.READ)) {
            assertThrows(IllegalArgumentException.class,
                    () -> new PcmFileSource(channel, FORMAT, 1, 2, false));
            assertThrows(IOException.class,
                    () -> new PcmFileSource(channel, FORMAT, 0, 2, false));
        }
    }

    @Test
    void writesPositionallyAndLeavesChannelPositionAndOwnershipAlone() throws Exception {
        Path file = tempDir.resolve("output.pcm");
        try (FileChannel channel = FileChannel.open(file,
                StandardOpenOption.CREATE, StandardOpenOption.READ, StandardOpenOption.WRITE)) {
            channel.position(9);
            try (AudioBuffer buffer = allocator.allocate(FORMAT, 2);
                 PcmAudioSink sink = new PcmFileSink(channel, FORMAT, 0, 2, false)) {
                buffer.putByte(0, (byte) 21);
                buffer.putByte(1, (byte) 22);
                buffer.putByte(2, (byte) 23);
                buffer.putByte(3, (byte) 24);
                sink.write(buffer.view());
                sink.finish();
                assertEquals(FORMAT.sampleFormat(), sink.format().sampleFormat());
                assertEquals(4, ((PcmFileSink) sink).positionBytes());
                assertEquals(9, channel.position());
                assertTrue(!buffer.isClosed());
            }
            ByteBuffer readBack = ByteBuffer.allocate(4);
            assertEquals(4, channel.read(readBack, 0));
            assertArrayEquals(new byte[]{21, 22, 23, 24}, readBack.array());
        }
    }

    @Test
    void rejectsOversizedAndMisalignedWrites() throws Exception {
        Path file = tempDir.resolve("bounds.pcm");
        try (FileChannel channel = FileChannel.open(file,
                StandardOpenOption.CREATE, StandardOpenOption.READ, StandardOpenOption.WRITE)) {
            assertThrows(IllegalArgumentException.class,
                    () -> new PcmFileSink(channel, FORMAT, 1, 2, false));
            try (AudioBuffer buffer = allocator.allocate(FORMAT, 3);
                 var sink = new PcmFileSink(channel, FORMAT, 0, 2, false)) {
                assertThrows(IllegalArgumentException.class, () -> sink.write(buffer.view()));
            }
            assertEquals(0, channel.size());
        }
    }


    @Test
    void retainsReadBytesWhenAllocationFailsSoCallerCanRetry() throws Exception {
        Path file = tempDir.resolve("retry.pcm");
        Files.write(file, new byte[]{31, 32, 33, 34});
        try (FileChannel channel = FileChannel.open(file, StandardOpenOption.READ);
             var source = new PcmFileSource(channel, FORMAT, 0, 2, false)) {
            AtomicBoolean first = new AtomicBoolean(true);
            AudioMemoryAllocator flaky = (format, frames) -> {
                if (first.getAndSet(false)) {
                    throw new IllegalStateException("simulated allocation failure");
                }
                return allocator.allocate(format, frames);
            };
            assertThrows(IllegalStateException.class, () -> source.read(flaky));
            try (AudioBuffer recovered = source.read(allocator)) {
                assertArrayEquals(new byte[]{31, 32, 33, 34}, bytes(recovered));
            }
            assertTrue(source.isEndOfStream());
        }
    }

    @Test
    void reportsFileTruncationAfterSourceConstruction() throws Exception {
        Path file = tempDir.resolve("truncated.pcm");
        Files.write(file, new byte[]{41, 42, 43, 44});
        try (FileChannel channel = FileChannel.open(file,
                StandardOpenOption.READ, StandardOpenOption.WRITE);
             var source = new PcmFileSource(channel, FORMAT, 0, 2, false)) {
            channel.truncate(2);
            assertThrows(IOException.class, () -> source.read(allocator));
        }
    }

    private static byte[] bytes(AudioBuffer buffer) {
        byte[] result = new byte[Math.toIntExact(buffer.byteSize())];
        for (int i = 0; i < result.length; i++) {
            result[i] = buffer.getByte(i);
        }
        return result;
    }
}

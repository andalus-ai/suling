package tech.kayys.suling.audio;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class PcmAudioTransferTest {
    private static final PcmAudioFormat FORMAT =
            new PcmAudioFormat(1, 16_000, PcmSampleFormat.S8, 0);
    private final HeapAudioMemoryAllocator allocator = new HeapAudioMemoryAllocator();

    @Test
    void splitsSourceChunksToRespectSinkBoundAndFinishesAtEof() throws Exception {
        ArrayDeque<AudioBuffer> chunks = new ArrayDeque<>();
        chunks.add(samples(5, 1, 2, 3, 4, 5));
        chunks.add(samples(2, 6, 7));
        TestSource source = new TestSource(chunks, 5);
        TestSink sink = new TestSink(2);

        PcmAudioTransfer.Result result = PcmAudioTransfer.transfer(source, sink, allocator);

        assertEquals(new PcmAudioTransfer.Result(7, 4), result);
        assertEquals(List.of(2, 2, 1, 2), sink.writeFrameCounts);
        assertArrayEquals(new byte[] {1, 2, 3, 4, 5, 6, 7}, sink.bytes());
        assertTrue(sink.finished);
        assertFalse(source.closed);
        assertFalse(sink.closed);
    }

    @Test
    void rejectsIncompatibleFormatsBeforeReading() {
        TestSource source = new TestSource(new ArrayDeque<>(), 4);
        TestSink sink = new TestSink(4) {
            @Override public PcmAudioFormat format() {
                return new PcmAudioFormat(1, 8_000, PcmSampleFormat.S8, 0);
            }
        };

        assertThrows(IllegalArgumentException.class,
                () -> PcmAudioTransfer.transfer(source, sink, allocator));
        assertEquals(0, source.readCalls);
        assertFalse(sink.finished);
    }

    @Test
    void closesCurrentOwnedChunkWhenSinkWriteFailsAndDoesNotFinish() {
        AudioBuffer chunk = samples(2, 1, 2);
        TestSource source = new TestSource(new ArrayDeque<>(List.of(chunk)), 2);
        TestSink sink = new TestSink(1) {
            @Override public void write(AudioBufferView view) throws IOException {
                throw new IOException("sink failed");
            }
        };

        assertThrows(IOException.class,
                () -> PcmAudioTransfer.transfer(source, sink, allocator));
        assertTrue(chunk.isClosed());
        assertFalse(sink.finished);
    }

    private AudioBuffer samples(int frames, int... values) {
        AudioBuffer buffer = allocator.allocate(FORMAT, frames);
        for (int i = 0; i < values.length; i++) buffer.putByte(i, (byte) values[i]);
        return buffer;
    }

    private static class TestSource implements PcmAudioSource {
        private final ArrayDeque<AudioBuffer> chunks;
        private final int maxFrames;
        private int readCalls;
        private boolean closed;

        private TestSource(ArrayDeque<AudioBuffer> chunks, int maxFrames) {
            this.chunks = chunks;
            this.maxFrames = maxFrames;
        }
        @Override public PcmAudioFormat format() { return FORMAT; }
        @Override public int maxFramesPerRead() { return maxFrames; }
        @Override public AudioBuffer read(AudioMemoryAllocator allocator) {
            readCalls++;
            return chunks.poll();
        }
        @Override public boolean isEndOfStream() { return chunks.isEmpty(); }
        @Override public void close() { closed = true; }
    }

    private static class TestSink implements PcmAudioSink {
        private final int maxFrames;
        private final List<Integer> writeFrameCounts = new ArrayList<>();
        private final List<Byte> output = new ArrayList<>();
        private boolean finished;
        private boolean closed;

        private TestSink(int maxFrames) { this.maxFrames = maxFrames; }
        @Override public PcmAudioFormat format() { return FORMAT; }
        @Override public int maxFramesPerWrite() { return maxFrames; }
        @Override public void write(AudioBufferView view) throws IOException {
            if (finished) throw new IOException("finished");
            writeFrameCounts.add(Math.toIntExact(view.frameCount()));
            for (long i = 0; i < view.byteSize(); i++) output.add(view.getByte(i));
        }
        @Override public void finish() { finished = true; }
        @Override public void close() { closed = true; }
        private byte[] bytes() {
            byte[] result = new byte[output.size()];
            for (int i = 0; i < result.length; i++) result[i] = output.get(i);
            return result;
        }
    }
}

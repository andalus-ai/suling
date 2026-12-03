package tech.kayys.suling.audio;

import java.io.IOException;
import java.util.Objects;

/**
 * Copies a bounded PCM source into a compatible sink without taking ownership
 * of either adapter.
 *
 * <p>Source chunks are independently owned by this utility for the duration of
 * each iteration and are always closed. Writes borrow frame-aligned slices;
 * the sink must consume each slice synchronously. The utility introduces no
 * queue, worker, executor, or additional PCM allocation.</p>
 */
public final class PcmAudioTransfer {
    private PcmAudioTransfer() {
    }

    /**
     * Transfers until clean EOF, then calls {@link PcmAudioSink#finish()}.
     * The source and sink remain open and owned by the caller.
     *
     * @param source bounded source of PCM chunks
     * @param sink compatible bounded destination
     * @param allocator allocator used by the source for each owned read
     * @throws IOException when source, sink, or sink finalization fails
     * @throws IllegalArgumentException when formats or declared bounds differ
     * @throws IllegalStateException when a source violates its declared contract
     */
    public static Result transfer(
            PcmAudioSource source,
            PcmAudioSink sink,
            AudioMemoryAllocator allocator) throws IOException {
        Objects.requireNonNull(source, "source");
        Objects.requireNonNull(sink, "sink");
        Objects.requireNonNull(allocator, "allocator");

        PcmAudioFormat sourceFormat = Objects.requireNonNull(source.format(), "source.format");
        PcmAudioFormat sinkFormat = Objects.requireNonNull(sink.format(), "sink.format");
        requireCompatible(sourceFormat, sinkFormat);

        int sourceLimit = source.maxFramesPerRead();
        int sinkLimit = sink.maxFramesPerWrite();
        if (sourceLimit < 1 || sinkLimit < 1) {
            throw new IllegalArgumentException("Source and sink chunk limits must be positive");
        }

        long framesTransferred = 0;
        long chunksTransferred = 0;
        while (true) {
            AudioBuffer chunk = source.read(allocator);
            if (chunk == null) {
                break;
            }

            try (chunk) {
                PcmAudioFormat chunkFormat = chunk.format();
                requireCompatible(sourceFormat, chunkFormat);
                long frameCount = chunk.frameCount();
                if (frameCount < 1 || frameCount > sourceLimit) {
                    throw new IllegalStateException(
                            "Source returned " + frameCount
                                    + " frames; expected 1.." + sourceLimit);
                }

                AudioBufferView view = chunk.view();
                for (long offset = 0; offset < frameCount; ) {
                    long length = Math.min((long) sinkLimit, frameCount - offset);
                    sink.write(view.sliceFrames(offset, length));
                    offset += length;
                    framesTransferred = Math.addExact(framesTransferred, length);
                    chunksTransferred = Math.addExact(chunksTransferred, 1);
                }
            } catch (ArithmeticException overflow) {
                throw new IOException("PCM transfer counters exceeded their supported range", overflow);
            }
        }

        sink.finish();
        return new Result(framesTransferred, chunksTransferred);
    }

    private static void requireCompatible(PcmAudioFormat expected, PcmAudioFormat actual) {
        if (expected.channels() != actual.channels()
                || expected.sampleRate() != actual.sampleRate()
                || expected.sampleFormat() != actual.sampleFormat()) {
            throw new IllegalArgumentException(
                    "PCM format mismatch: expected " + expected + " but received " + actual);
        }
    }

    /** Immutable transfer totals. A chunk is one successful sink write. */
    public record Result(long framesTransferred, long chunksTransferred) {
        public Result {
            if (framesTransferred < 0 || chunksTransferred < 0) {
                throw new IllegalArgumentException("Transfer totals must be non-negative");
            }
        }
    }
}

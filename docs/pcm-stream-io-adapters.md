# Raw PCM stream adapters

Suling provides bounded adapters between Java byte streams and codec-neutral
interleaved PCM buffers:

- `PcmInputStreamSource` reads headerless PCM from an `InputStream`.
- `PcmOutputStreamSink` writes PCM to an `OutputStream`.

These adapters do not parse WAV/FLAC/container headers, decode compressed audio,
or encode media. Select the raw PCM format out of band or use a codec/container
adapter for encoded input and output.

## Reading

```java
var format = new PcmAudioFormat(1, 16_000, PcmSampleFormat.S16_LE, 0);
var allocator = new HeapAudioMemoryAllocator();

try (var source = new PcmInputStreamSource(inputStream, format, 4_096, false)) {
    AudioBuffer chunk;
    while ((chunk = source.read(allocator)) != null) {
        try (AudioBuffer owned = chunk) {
            // Pass owned.view() to a processing stage or pipeline.
        }
    }
}
```

The source returns at most the configured number of frames. It preserves
incomplete bytes between reads and reports an error if EOF splits a sample
frame. Each returned buffer belongs to the caller. If allocation fails, pending
input remains available for a retry.

## Writing

```java
try (var sink = new PcmOutputStreamSink(outputStream, format, 4_096, false)) {
    sink.write(processed.view());
    sink.finish();
}
```

The sink validates channel count, sample rate, and sample representation.
It rejects oversized chunks instead of hiding additional buffering. Writes
are synchronous; the caller controls pacing and backpressure. The sink borrows
the input view only for the duration of the call and never closes its owner.

## Lifecycle and ownership

The final constructor argument controls whether closing the adapter also
closes its underlying stream. `finish()` flushes and closes the write side
logically, but does not close the underlying stream. Both adapters are
single-threaded and are not safe for concurrent use. Neither creates worker
threads, queues, or unbounded buffers.

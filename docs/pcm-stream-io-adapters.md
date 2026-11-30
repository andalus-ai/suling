# PCM source and sink contracts

Suling defines codec-neutral, bounded contracts for moving interleaved PCM
between producers and consumers:

- `PcmAudioSource` is a pull-based source. One successful `read(allocator)`
  transfers an independently owned `AudioBuffer` to the caller; clean EOF is
  represented by `null`.
- `PcmAudioSink` is a synchronous destination. `write(view)` borrows the
  supplied view only for the duration of the call; the caller retains ownership.

Both contracts expose a stable `PcmAudioFormat` and a per-call frame bound.
They are intentionally synchronous and make no assumptions about executors,
queues, threads, codecs, containers, or transport protocols.

## Java stream adapters

- `PcmInputStreamSource` reads headerless PCM from an `InputStream`.
- `PcmOutputStreamSink` writes headerless PCM to an `OutputStream`.

These adapters do not parse WAV/FLAC/container headers, decode compressed audio,
or encode media. Select the raw PCM format out of band or use a codec/container
adapter for encoded input and output.

## Reading

```java
PcmAudioSource source = new PcmInputStreamSource(inputStream, format, 4_096, false);
var allocator = new HeapAudioMemoryAllocator();

try (source) {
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
PcmAudioSink sink = new PcmOutputStreamSink(outputStream, format, 4_096, false);
try (sink) {
    sink.write(processed.view());
    sink.finish();
}
```

The sink validates channel count, sample rate, and sample representation.
It rejects oversized chunks instead of hiding additional buffering. Writes
are synchronous; the caller controls pacing and backpressure. The sink borrows
the input view only for the duration of the call and never closes its owner.

## Lifecycle and ownership

The final constructor argument controls whether closing a concrete stream
adapter also closes its underlying stream. `finish()` flushes and logically
completes output but does not close the underlying stream. Sources and sinks
are single-threaded unless a concrete implementation documents otherwise.
Neither contract creates worker threads, queues, or unbounded buffers.

## Adapter evolution

File, memory, device, and network adapters can implement these same contracts
without changing downstream PCM processing code. A concrete adapter must
preserve the ownership and bounded-chunk semantics documented by its interface.

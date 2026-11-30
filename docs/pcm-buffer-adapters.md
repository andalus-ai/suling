# Bounded in-memory PCM adapters

Suling provides two bounded adapters for composing existing PCM buffers with
the same `PcmAudioSource` and `PcmAudioSink` contracts used by stream and file
I/O.

## Source

`PcmBufferSource` borrows an `AudioBufferView`, reads at most its configured
maximum frame count, and copies each read into a caller-allocated,
independently owned `AudioBuffer`.

```java
try (PcmBufferSource source = new PcmBufferSource(input.view(), 4096)) {
    AudioBuffer chunk = source.read(allocator);
    // The returned chunk belongs to the caller and must be closed.
}
```

Closing the source does not close the input buffer. The input owner must remain
open for the source lifetime.

## Sink

`PcmBufferSink` writes synchronously into a fixed-capacity caller-owned
`AudioBuffer`. It rejects writes that exceed either the per-write limit or
remaining capacity. `writtenView()` exposes a borrowed, read-only view of the
committed prefix; it remains valid only while the destination buffer remains
open.

```java
try (AudioBuffer destination = allocator.allocate(format, capacityFrames);
     PcmBufferSink sink = new PcmBufferSink(destination, 4096)) {
    sink.write(chunk.view());
    sink.finish();
    AudioBufferView result = sink.writtenView();
}
```

The sink never closes the destination. Closing the sink releases only adapter
state; the caller remains responsible for the destination allocation.

## Guarantees and limitations

- Both adapters are synchronous and single-threaded.
- Neither adapter allocates hidden queues or retains per-chunk copies.
- The source performs one bounded output allocation per successful read.
- The sink performs bounded in-place copies into caller-provided storage.
- Sample format, sample rate, and channel count must match exactly.
- Neither adapter performs resampling, channel conversion, or codec work.
- The destination capacity is fixed; there is no implicit growth policy.

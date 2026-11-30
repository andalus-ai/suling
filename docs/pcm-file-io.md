# File-backed raw PCM I/O

`PcmFileSource` and `PcmFileSink` provide bounded raw PCM access over
`FileChannel` and implement the common `PcmAudioSource` / `PcmAudioSink`
contracts. They are codec-neutral: no WAV/FLAC headers, metadata, or compressed
codecs are read or written.

Consumers can depend on the interfaces and select a stream or file adapter at
composition time. Source reads transfer ownership of each returned buffer to
the caller; sink writes borrow the supplied view only for the call. Both expose
per-operation frame bounds and remain synchronous.

## Reading

```java
var format = new PcmAudioFormat(2, 48_000, PcmSampleFormat.S16_LE, 0);
var allocator = new HeapAudioMemoryAllocator();

try (var channel = FileChannel.open(path, StandardOpenOption.READ);
     var source = new PcmFileSource(channel, format, 0, 8_192, false)) {
    AudioBuffer chunk;
    while ((chunk = source.read(allocator)) != null) {
        try (AudioBuffer owned = chunk) {
            // Process owned.view(); memory use is bounded by the chunk limit.
        }
    }
}
```

The constructor snapshots the selected range's file size. The offset must be
frame-aligned and the range must contain complete sample frames. If the file is
truncated after construction, a subsequent read reports EOF rather than
silently returning incomplete PCM. Reads are positional and do not mutate the
channel's shared position.

## Writing

```java
try (var channel = FileChannel.open(path,
        StandardOpenOption.CREATE, StandardOpenOption.WRITE,
        StandardOpenOption.READ);
     PcmAudioSink sink = new PcmFileSink(channel, format, 0, 8_192, false)) {
    sink.write(processed.view());
    sink.finish();
}
```

The sink writes positionally, rejects oversized chunks, and never truncates the
file. Choose the desired initial offset and truncate explicitly with the
`FileChannel` before creating the sink when replacing a file. The initial
offset must be frame-aligned. A partial I/O failure poisons the sink because a
chunk may already have been partly committed.

## Ownership and lifecycle

The final constructor argument determines whether closing the adapter also
closes the supplied channel. The caller owns all buffers and views. Both
adapters are synchronous and single-threaded; neither creates queues, worker
threads, memory maps, or whole-file allocations. The writer's `finish()`
forces written data and disallows subsequent writes.

# Bounded PCM source-to-sink transfer

`PcmAudioTransfer` copies chunks from a `PcmAudioSource` to a compatible
`PcmAudioSink` until clean EOF, then calls `finish()` on the sink.

```java
PcmAudioTransfer.Result result =
        PcmAudioTransfer.transfer(source, sink, allocator);
System.out.printf("Transferred %d frames in %d writes%n",
        result.framesTransferred(), result.chunksTransferred());
```

## Bounds and ownership

- Source and sink formats must match in channel count, sample rate, and sample
  representation. The frame-count metadata is deliberately ignored.
- Both adapters must declare positive per-operation frame limits.
- Each source read must return between one frame and its declared maximum.
  Empty chunks are rejected to prevent a non-progressing transfer loop.
- A source chunk larger than the sink's write limit is split into borrowed,
  frame-aligned views. No additional PCM buffer is allocated.
- Every source-owned chunk is closed after its writes complete, including when
  a sink write fails. The source and sink adapters themselves remain caller-owned.
- The caller supplies the allocator used for source reads; this permits heap or
  FFM-backed storage without forcing a memory strategy on the transfer layer.
- The sink is finished only after clean source EOF. On read/write failure,
  finalization is not attempted; the caller decides whether to close or recover
  the adapters.
- The transfer is synchronous and single-threaded. It creates no queue,
  executor, worker, or implicit buffering.

The returned chunk count is the number of successful sink writes, not the
number of source reads.

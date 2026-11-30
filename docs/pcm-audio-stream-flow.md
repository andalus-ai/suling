# PCM source-to-pipeline-to-sink flow

`PcmAudioStreamFlow` composes the bounded source, stateful stream pipeline,
and sink contracts without adding queues, threads, executors, or another
stage abstraction.

```java
var context = new PcmAudioProcessingContext(allocator, cancellationToken);
var result = PcmAudioStreamFlow.run(source, pipeline, sink, context);
System.out.printf("Processed %d input frames into %d output frames%n",
        result.inputFrames(), result.outputFrames());
```

## Bounds and backpressure

- The source's declared read bound must not exceed the pipeline's configured
  `maxFramesPerChunk`.
- Pipeline output is written as borrowed views no larger than
  `sink.maxFramesPerWrite()`. Writes are synchronous, so the sink controls
  when the flow proceeds.
- Stages remain responsible for bounding their own temporary allocations.
- The flow retains no output queue; each output is closed before the next read.

## Ownership and lifecycle

- The caller owns and closes the source and sink.
- The flow closes every buffer returned by source reads and pipeline processing.
- Views passed to the pipeline and sink are borrowed only for each call.
- At clean EOF, the flow submits an empty input with `endOfInput=true`, writes
  the final flush output, and only then calls `sink.finish()`.
- On read, processing, write, or cancellation failure, the sink is not
  finished. The caller remains responsible for closing adapters. A failed
  stateful pipeline must not be reused.

## Scope

This utility does not resample, convert channels, select codecs, retry I/O,
schedule asynchronously, or close adapters. Those responsibilities remain
with existing primitives or the application runtime (such as AQLI).

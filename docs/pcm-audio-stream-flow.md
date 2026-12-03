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

## Progress and failure observation

Pass an optional `PcmAudioStreamFlowObserver` to receive cumulative progress
snapshots, completion, and failure details:

```java
var observer = new PcmAudioStreamFlowObserver() {
    @Override
    public void onProgress(Progress progress) {
        metrics.record(progress.inputFrames(), progress.outputFrames());
    }

    @Override
    public void onFailure(Failure failure) {
        logger.accept(failure.phase() + ": " + failure.cause());
    }
};

var result = PcmAudioStreamFlow.run(source, pipeline, sink, context, observer);
```

Callbacks execute synchronously on the flow's calling thread. Keep them fast
and non-blocking. Progress is reported after each successful source read and
each successful sink write. Failure snapshots count only completed reads and
writes. Failure phases distinguish validation, source read, pipeline process,
sink write, final pipeline flush, sink finish, and observer callback failures.
If an observer callback throws, the exception propagates; a failure callback
is attempted and any failure from that callback is attached as suppressed.

The four-argument `run` overload uses a no-op observer and has no metrics or
logging dependency.

## Bounds and backpressure

- The source's declared read bound must not exceed the pipeline's configured
  `maxFramesPerChunk`.
- Pipeline output is written as borrowed views no larger than
  `sink.maxFramesPerWrite()`. Writes are synchronous, so the sink controls
  when the flow proceeds.
- Stages remain responsible for bounding their own temporary allocations.
- The flow retains no output queue; each output is closed before the next read.
- Source chunks must match the source format; pipeline outputs (including
  empty final output) must match the sink format.

## Ownership and lifecycle

- The caller owns and closes the source and sink.
- The flow closes every buffer returned by source reads and pipeline processing.
- Views passed to the pipeline and sink are borrowed only for each call.
- At clean EOF, the flow submits an empty input with `endOfInput=true`, writes
  the final flush output, and only then calls `sink.finish()`.
- On read, processing, write, cancellation, or progress-callback failure, the
  sink is not automatically finished. If `onCompleted` throws, the sink has
  already been finished successfully; the callback failure is still reported.
  The caller remains responsible for closing adapters. A failed stateful
  pipeline must not be reused.

## Scope

This utility does not resample, convert channels, select codecs, retry I/O,
schedule asynchronously, or close adapters. Those responsibilities remain
with existing primitives or the application runtime (such as AQLI).

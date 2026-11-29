# Synchronous PCM processing pipeline

PcmAudioPipeline composes reusable, synchronous transformations without
introducing an executor, worker threads, or an unbounded queue.

## Stage contract

Implement PcmAudioStage for one transformation:

- Input is a borrowed, read-only AudioBufferView.
- The view is valid only for the duration of process; do not retain it.
- Return a new, independently owned AudioBuffer.
- Allocate outputs through PcmAudioProcessingContext.allocator().
- Close a partially allocated output before propagating a failure.
- Poll context.cancellationToken() during long-running work when prompt
  cancellation is required.

A stage must not return a buffer that aliases the input allocation. Each stage
owns the output it creates until it returns it to the pipeline.

## Composition and ownership

Build an ordered pipeline with PcmAudioPipeline.builder().addStage(...).build().
For each invocation:

1. The caller retains ownership of the input buffer.
2. The pipeline invokes stages in order, passing each output as the next
   stage's read-only input.
3. Once a stage succeeds, the previous pipeline-owned intermediate is closed.
4. If a stage fails or cancellation is observed, the current intermediate is
   closed before the failure is propagated.
5. On success, ownership of the final output transfers to the caller.

The caller must close the returned output. A pipeline instance is immutable
after construction and can be reused; individual stages must provide their own
thread-safety if a pipeline is shared concurrently.

## Cancellation and backpressure

Cancellation is cooperative. The pipeline checks before and after each stage;
a long-running stage should also check the token inside its processing loop.
PcmAudioCancellationToken.neverCancelled() is used by default when a context
is constructed with only an allocator.

The pipeline processes one complete buffer at a time. There is no queue between
stages: a downstream stage cannot run until its upstream stage has completed.
This bounds in-flight pipeline storage to the current intermediate plus the
next stage's output. Use PcmAudioFramer when a producer/consumer boundary
needs explicit fixed-capacity buffering and partial-acceptance backpressure.
This API does not provide asynchronous scheduling or transport semantics.

## Example

```java
PcmAudioPipeline pipeline = PcmAudioPipeline.builder()
        .addStage((input, context) -> normalize(input, context))
        .addStage((input, context) -> resample(input, context))
        .build();

try (AudioBuffer output = pipeline.process(
        decodedPcm.view(),
        new PcmAudioProcessingContext(allocator, cancellationToken))) {
    consume(output.view());
}
```

The example stage functions are application-defined. Suling supplies the
composition and lifecycle contract, not model-specific or codec-specific DSP.

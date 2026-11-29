# Bounded PCM stream pipeline

PcmAudioStreamPipeline composes stateful, synchronous PCM transformations over
a sequence of caller-supplied chunks. It is deliberately pull-by-call: the
caller controls when the next chunk is supplied and when output is consumed.
No executor, thread, transport, or internal queue is created.

## Stage contract

Implement PcmAudioStreamStage for a stateful transformation:

- Each call consumes the complete borrowed, read-only AudioBufferView.
- Return one independently owned AudioBuffer chunk, including a valid
  zero-frame buffer when the stage has no output for this call.
- Preserve algorithmic state in the stage instance between calls.
- Do not retain the input view after returning.
- On the final call, endOfInput is true; flush pending output and finalize
  the stage. Do not expect another call after finalization.
- Use the invocation context allocator and poll its cancellation token during
  long-running work.

Stages must bound their own temporary working memory. The pipeline validates
that both input and each returned output fit maxFramesPerChunk; this is a
chunk-size guard, not a substitute for bounding temporary allocations inside
a stage.

## Lifecycle and ownership

Configure the maximum chunk size and ordered stages:

```java
PolyphasePcmResamplingSession resampler = new PolyphasePcmResampler()
        .newSession(48_000, 16_000, 1, PcmSampleFormat.F32_LE);
PcmAudioStreamPipeline pipeline = PcmAudioStreamPipeline.builder()
        .maxFramesPerChunk(4_096)
        .addStage((input, end, context) ->
                resampler.process(input, end, context.allocator()))
        .addStage(myStatefulPcmStage)
        .build();
```

Construct one resampling session per stream, using that stream's source and
target rates, channel count, and sample format.

For each process call:

1. The caller retains ownership of its input chunk.
2. Each stage consumes its input view and returns a separately owned chunk.
3. The pipeline closes the previous intermediate after the next stage
   succeeds.
4. The caller owns and must close the final output chunk.
5. On failure or cancellation, current intermediates are closed and the
   pipeline becomes failed. Stateful stage state may already have advanced,
   so the same pipeline cannot safely be retried.

Input channel count, sample rate, and sample format must remain constant
throughout a stream. A final empty input chunk is valid and is useful when
the upstream source has delivered all data but stages still need to flush.
endOfInput=true finalizes the pipeline exactly once.

## Backpressure and memory bounds

The caller controls the pull cadence and should consume or release each
returned output before requesting more work for a strict one-chunk-at-a-time
policy. There is no hidden queue. The pipeline holds at most one intermediate
chunk between stages plus the output currently being produced. With a
configured maximum chunk size and stages that bound their own working memory,
storage remains predictable. Use PcmAudioFramer for fixed-capacity byte
buffering at a producer/consumer boundary; do not add another queue here.

This is a synchronous primitive. AQLI or an application can place its own
executor, network transport, or session scheduler around it.

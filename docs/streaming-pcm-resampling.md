# Streaming PCM resampling

LinearPcmResampler.newSession(sourceRate, targetRate, channels, sampleFormat) creates a stateful, single-threaded PcmResamplingSession.

## Processing contract

- Each process(input.view(), endOfInput, allocator) call consumes the entire input view.
- Each call returns an independently-owned output chunk; the caller must close it.
- Input chunks must keep the session's source rate, channel count, and sample format.
- The session retains only one previous source frame per channel and the next output phase. It does not retain input buffers or accumulate the stream.
- Mark exactly the final call with endOfInput=true. An empty final view is allowed to flush the final interpolation interval.
- A finished session rejects further processing. Sessions are not thread-safe.
- Chunk boundaries do not reset interpolation phase; processing the same samples in different chunk sizes yields the same output sequence.

## Output sizing and latency

Output chunks contain samples whose interpolation endpoints are available from the input received so far. The final call flushes remaining output frames using endpoint hold, matching the batch resampler's frame-count and edge convention. A fractional output sample may be deferred until the next input chunk or final flush.

The session's retained working state is O(channels), independent of stream duration. Each returned output chunk is allocated separately, so callers control downstream backpressure by consuming and closing each chunk before or after requesting the next one.

## Quality

This session uses the same linear interpolation as the batch implementation. It is low latency and computationally simple, but it is not band-limited; downsampling may alias. It is not a substitute for a high-quality speech resampler. A future windowed-sinc/polyphase session must explicitly specify filter delay, startup/flush behavior, and bounded filter history.

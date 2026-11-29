# Bounded PCM audio framing

`PcmAudioFramer` converts arbitrary input chunk boundaries into fixed-size
sample-frame blocks without depending on codecs, transports, or AI models.

## Configuration

Construct the framer with a stream `PcmAudioFormat`, a positive
`frameLength`, and a `capacityFrames` value greater than or equal to the
frame length. Internal storage is a fixed-size ring of
`capacityFrames × format.frameSizeBytes()`; configuration is rejected if
that byte count exceeds a Java array.

## Backpressure and ownership

- `offer(view)` copies as many complete sample frames as currently fit and
  returns the accepted count. It may accept fewer than the input contains.
- Poll complete frames with `pollFrame(allocator)`, then offer the remaining
  input. A null result means no complete frame is currently available.
- Input views are not retained. The framer copies bytes into its bounded ring.
- Every polled output is a separate owned `AudioBuffer` and must be closed by
  the caller.
- The framer does not own the allocator or output buffers.
- The implementation is single-threaded; external synchronization is required
  if producers and consumers run on different threads.

## End of input

Call `finish()` when no more input will arrive. Drain complete frames first,
then call `pollFinalFrame(policy, allocator)` to handle the remaining tail:

- `DISCARD`: drop an incomplete tail.
- `EMIT_PARTIAL`: return only the remaining sample frames.
- `PAD_WITH_SILENCE`: return a full-size frame with missing bytes set to
  digital silence (zero).

After final-tail handling, the framer is drained and rejects further input.

## Scope

This is a synchronous bounded framing primitive, not a thread-safe queue,
transport, asynchronous publisher, or codec. It deliberately does not add
threads, scheduling, or an unbounded queue. Those policies belong to the
calling runtime.

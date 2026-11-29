# Streaming polyphase PCM resampling

`PolyphasePcmResampler.newSession(...)` creates a stateful
`PolyphasePcmResamplingSession` for a continuous PCM stream.

## Processing contract

- Each call consumes the complete input view and returns an independently
  owned output buffer. The caller closes every returned buffer.
- Source rate, target rate, channel count, and sample representation are fixed
  for the lifetime of the session.
- The session retains only a circular FIR history of `taps + 2` frames:
  memory is O(taps × channels), independent of stream duration.
- Output is emitted only when its complete right-hand FIR support has arrived.
  This introduces look-ahead of `taps / 2` source frames, plus chunk scheduling.
- Call once with `endOfInput=true` (an empty view is allowed) to flush the
  remaining output frames using endpoint extension and finalize the session.
  Further calls are rejected.
- The session is single-threaded. Synchronization is the caller's responsibility.

## Timing and quality

The same windowed-sinc coefficient bank, phase interpolation, and nearest
integer cumulative frame-count rule are used by the batch implementation.
Interior samples therefore match batch output; final samples are emitted only
after end-of-input establishes the right-edge extension.

This is a causal streaming schedule for a symmetric, zero-phase FIR: it waits
for future source samples rather than shifting the output timeline. The
algorithmic look-ahead is approximately `(taps / 2) / sourceRate` seconds.
No input buffers are retained after `process` returns.

## Example

    PolyphasePcmResamplingSession session = new PolyphasePcmResampler()
        .newSession(48_000, 16_000, 1, PcmSampleFormat.S16_LE);
    try (AudioBuffer chunk = session.process(input.view(), false, allocator)) {
        // consume currently available converted frames
    }
    try (AudioBuffer tail = session.process(emptyInput.view(), true, allocator)) {
        // consume the flushed tail
    }

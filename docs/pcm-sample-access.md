# PCM sample access and conversion

`AudioBuffer` and `AudioBufferView` expose normalized sample access through
`getSampleNormalized(frame, channel)` and
`putSampleNormalized(frame, channel, value)`. Frame indices are local to
the receiver; channel indices address the interleaved channels in one frame.

`PcmSampleCodec` centralizes conversion so storage implementations remain
byte-oriented and independent of sample policy.

## Integer PCM

S8, S16_LE, S24_LE, and S32_LE use signed two's-complement little-endian
storage. S24_LE is packed into exactly three bytes. Reads map the minimum
representable integer to -1.0 and the maximum positive integer close to 1.0.
Writes require finite values and clamp values outside [-1.0, 1.0]. The
negative endpoint maps to the signed minimum; the positive endpoint maps to
the signed maximum.

## Floating-point PCM

F32_LE and F64_LE use IEEE 754 little-endian bit representations. Reads and
writes preserve values outside [-1.0, 1.0], including IEEE special values.
F32_LE naturally rounds to 32-bit precision.

## Views and ownership

A view's frame index is relative to that view. Sample access observes its
frame offset while preserving channel alignment. Read-only views reject writes.
The codec does not resample, remix channels, apply gain, dither, or perform
codec-specific processing; those remain separate DSP and codec concerns.

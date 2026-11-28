# PCM buffer conversion

PcmAudioConverter converts between supported PCM sample representations and
explicit channel layouts. It accepts an AudioBuffer or frame-aligned
AudioBufferView, allocates independent output through AudioMemoryAllocator,
and leaves the source untouched.

## Channel policies

- REQUIRE_MATCH preserves channel order and requires equal channel counts.
- DUPLICATE_MONO copies a mono source sample to every target channel.
- AVERAGE_TO_MONO averages all source channels with equal weight into one
  target channel.

There is no implicit truncation, channel dropping, or guessed speaker-layout
mapping. Equal-weight averaging is a simple utility, not a standardized
speaker downmix matrix.

## Sample rate

Source and target sample rates must match. This converter does not resample or
alter duration. Sample-rate conversion is a separate time-domain DSP concern
and should be implemented by a dedicated resampler, not hidden inside sample
format or channel conversion.

## Ownership and failure

The returned output buffer is owned by the caller and must be closed. If
conversion fails after allocation, the converter closes the partial output
before propagating the failure. The source and its view remain caller-owned.

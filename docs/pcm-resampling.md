# PCM sample-rate conversion

Suling exposes sample-rate conversion through the PcmResampler interface.
The initial implementation, LinearPcmResampler, performs linear
interpolation and allocates an independently-owned output through the caller's
AudioMemoryAllocator.

## Contract

- Input is a frame-aligned AudioBufferView; view offsets are respected.
- Output preserves channel count and PcmSampleFormat, and uses the requested
  sample rate.
- Output frame count is the nearest integer to
  inputFrames * targetRate / sourceRate (zero input produces zero frames).
- The result is owned by the caller and must be closed.
- The source is never modified or retained.
- Auxiliary working memory is constant with respect to input duration; output
  storage is allocated once and written frame by frame.
- Channel conversion and sample-representation conversion remain the
  responsibility of PcmAudioConverter.

## Quality and latency

Linear interpolation is intentionally a low-latency, low-compute baseline. It
does not apply a band-limiting filter. Downsampling can therefore introduce
aliasing, and this implementation should not be described as studio-quality
or as a high-fidelity speech resampler.

The PcmResampler interface allows later windowed-sinc or polyphase
implementations to be selected without changing callers. Such implementations
must document filter characteristics, group delay, edge handling, and memory
bounds. A streaming/session API is a separate extension: this batch API does
not claim continuity across independently resampled chunks.

## Example

    PcmResampler resampler = new LinearPcmResampler();
    try (AudioBuffer converted = resampler.resample(
            input.view(), 16_000, new HeapAudioMemoryAllocator())) {
        // consume converted PCM
    }

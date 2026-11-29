# Band-limited polyphase PCM resampling

Suling provides `PolyphasePcmResampler` as a higher-fidelity batch
implementation of the `PcmResampler` SPI. It uses a windowed-sinc FIR
coefficient bank with fractional-delay phases and a conservative cutoff
(`0.94 × min(1, targetRate/sourceRate) × Nyquist`). This applies low-pass
filtering before downsampling and reduces aliasing compared with linear
interpolation.

## Configuration

The default configuration uses 63 taps and 1024 fractional phases. The
constructor permits odd tap counts from 7 through 511 and phase counts from
16 through 4096. The coefficient bank is built per conversion; its memory is
bounded by `phases × taps`, independent of audio duration. Output storage
is allocated once through the supplied `AudioMemoryAllocator`.

## Timing and boundaries

This is a batch, zero-phase/offline converter. Each output sample is centered
at its source-time position, so the symmetric FIR does not add an externally
visible group delay to the returned signal. At either input boundary, samples
outside the available range are extended using the nearest endpoint frame.
This avoids requiring padded input from callers, but can create short edge
transients. The frame count matches the existing resampler contract:
nearest integer to `inputFrames × targetRate/sourceRate`.

## Limitations

This is a practical windowed-sinc baseline, not a claim of broadcast or
studio certification. Stop-band attenuation and pass-band ripple depend on
the configured tap count and the fixed Hann window/cutoff. It is a batch API:
filter history is not retained between chunks, so independently converting
chunks is not seamless. A streaming polyphase session must separately define
history retention, look-ahead, end-of-stream flushing, and bounded latency.

## Example

    PcmResampler resampler = new PolyphasePcmResampler();
    try (AudioBuffer converted = resampler.resample(
            input.view(), 16_000, new HeapAudioMemoryAllocator())) {
        // consume band-limited PCM
    }

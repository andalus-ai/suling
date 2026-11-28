# PCM sample formats

Suling's codec-neutral PCM API describes sample representation with
`PcmSampleFormat`.

## Supported representations

| Format | Bits | Bytes | Representation |
| --- | ---: | ---: | --- |
| `S8` | 8 | 1 | Signed integer |
| `S16_LE` | 16 | 2 | Signed little-endian integer |
| `S24_LE` | 24 | 3 | Packed signed little-endian integer |
| `S32_LE` | 32 | 4 | Signed little-endian integer |
| `F32_LE` | 32 | 4 | IEEE 754 little-endian float |
| `F64_LE` | 64 | 8 | IEEE 754 little-endian double |

The existing `S16_LE` identifier and canonical id `s16le` remain unchanged.
A null or blank format identifier continues to default to `S16_LE`.

## Normalization and conversion

The `normalizedMinimum()` and `normalizedMaximum()` methods describe the
conventional audio range used by conversion operations. They do not constrain
floating-point storage. F32 and F64 buffers may contain values outside
`[-1.0, 1.0]`; clipping and quantization must be explicit conversion policies.

S24_LE is packed into exactly three bytes per sample. It must not be treated as
a 32-bit container when calculating frame sizes or byte offsets.

This change adds representation metadata only. It does not claim that every
codec or the current PCM processing pipeline supports every newly described
format. Codec and processing support must be declared and tested separately.

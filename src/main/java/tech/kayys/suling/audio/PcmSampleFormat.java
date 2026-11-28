package tech.kayys.suling.audio;

import java.util.Locale;

/**
 * Linear PCM sample representations supported by Suling.
 *
 * <p>Integer formats use signed two's-complement samples. Floating-point
 * formats use IEEE 754 representations. Multi-byte formats are little-endian.
 *
 * <p>The normalized range describes the conventional audio range used when
 * converting between integer PCM and floating-point PCM. It is not a storage
 * constraint for floating-point samples: floating-point buffers may contain
 * values outside {@code [-1.0, 1.0]}.
 */
public enum PcmSampleFormat {
    S8("s8", 8, false, true),
    S16_LE("s16le", 16, false, true),
    S24_LE("s24le", 24, false, true),
    S32_LE("s32le", 32, false, true),
    F32_LE("f32le", 32, true, false),
    F64_LE("f64le", 64, true, false);

    private final String id;
    private final int bitsPerSample;
    private final boolean floatingPoint;
    private final boolean signedInteger;

    PcmSampleFormat(
            String id,
            int bitsPerSample,
            boolean floatingPoint,
            boolean signedInteger) {
        this.id = id;
        this.bitsPerSample = bitsPerSample;
        this.floatingPoint = floatingPoint;
        this.signedInteger = signedInteger;
    }

    /** Returns the canonical, stable identifier for this format. */
    public String id() {
        return id;
    }

    /** Returns the number of significant bits in one sample. */
    public int bitsPerSample() {
        return bitsPerSample;
    }

    /**
     * Returns the number of bytes occupied by one sample.
     *
     * <p>S24_LE is packed into three bytes; it is not a four-byte container.
     */
    public int bytesPerSample() {
        return (bitsPerSample + 7) / 8;
    }

    /**
     * Returns whether the byte representation is little-endian.
     *
     * <p>For S8 this value is {@code true} by convention because byte order
     * does not apply to a single-byte sample.
     */
    public boolean littleEndian() {
        return true;
    }

    /** Returns whether samples use an IEEE 754 floating-point representation. */
    public boolean isFloatingPoint() {
        return floatingPoint;
    }

    /** Returns whether samples use signed integer PCM representation. */
    public boolean isSignedInteger() {
        return signedInteger;
    }

    /**
     * Returns the conventional normalized minimum used for PCM conversion.
     *
     * <p>This does not imply that floating-point storage is clamped to this
     * range.
     */
    public double normalizedMinimum() {
        return -1.0;
    }

    /**
     * Returns the conventional normalized maximum used for PCM conversion.
     *
     * <p>This does not imply that floating-point storage is clamped to this
     * range.
     */
    public double normalizedMaximum() {
        return 1.0;
    }

    /**
     * Parses canonical identifiers and commonly used PCM aliases.
     *
     * @param value format identifier or alias; {@code null} and blank values
     *              retain the historical S16_LE default
     * @return parsed sample format
     * @throws IllegalArgumentException when the identifier is not supported
     */
    public static PcmSampleFormat parse(String value) {
        if (value == null || value.isBlank()) {
            return S16_LE;
        }
        String normalized = value.trim()
                .toLowerCase(Locale.ROOT)
                .replace("-", "")
                .replace("_", "")
                .replace(" ", "");
        return switch (normalized) {
            case "s8", "pcm8", "signed8" -> S8;
            case "s16le", "pcm16", "pcm16le", "signed16le" -> S16_LE;
            case "s24le", "pcm24", "pcm24le", "signed24le" -> S24_LE;
            case "s32le", "pcm32", "pcm32le", "signed32le" -> S32_LE;
            case "f32", "f32le", "float", "float32", "float32le", "pcmfloat" -> F32_LE;
            case "f64", "f64le", "double", "float64", "float64le" -> F64_LE;
            default -> throw new IllegalArgumentException(
                    "Unsupported PCM sample format: " + value);
        };
    }
}

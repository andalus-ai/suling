package tech.kayys.suling.audio;

import java.util.Objects;

/**
 * Stateless conversion between interleaved PCM storage and normalized samples.
 *
 * <p>Integer PCM reads map the most-negative value to {@code -1.0} and the
 * largest positive value to {@code 1.0}. Integer writes clamp finite input to
 * that range. Floating-point formats preserve their IEEE 754 values; F32
 * writes naturally round to the precision of a float.
 */
public final class PcmSampleCodec {
    private PcmSampleCodec() { }

    public static double readNormalized(AudioBuffer buffer, long frame, int channel) {
        Objects.requireNonNull(buffer, "buffer");
        checkPosition(buffer.format(), buffer.frameCount(), frame, channel);
        return read(buffer::getByte, buffer.format(), frame, channel);
    }

    public static void writeNormalized(AudioBuffer buffer, long frame, int channel, double value) {
        Objects.requireNonNull(buffer, "buffer");
        checkPosition(buffer.format(), buffer.frameCount(), frame, channel);
        write(buffer::putByte, buffer.format(), frame, channel, value);
    }

    public static double readNormalized(AudioBufferView view, long frame, int channel) {
        Objects.requireNonNull(view, "view");
        checkPosition(view.format(), view.frameCount(), frame, channel);
        return read(view::getByte, view.format(), frame, channel);
    }

    public static void writeNormalized(AudioBufferView view, long frame, int channel, double value) {
        Objects.requireNonNull(view, "view");
        checkPosition(view.format(), view.frameCount(), frame, channel);
        if (view.isReadOnly()) {
            throw new UnsupportedOperationException("Audio buffer view is read-only");
        }
        write(view::putByte, view.format(), frame, channel, value);
    }

    private static double read(ByteReader source, PcmAudioFormat format, long frame, int channel) {
        PcmSampleFormat sampleFormat = format.sampleFormat();
        long offset = sampleOffset(format, frame, channel);
        int b0 = u(source.get(offset));
        return switch (sampleFormat) {
            case S8 -> (byte) b0 / 128.0;
            case S16_LE -> (short) (b0 | (u(source.get(offset + 1)) << 8)) / 32768.0;
            case S24_LE -> signExtend24(b0 | (u(source.get(offset + 1)) << 8)
                    | (u(source.get(offset + 2)) << 16)) / 8_388_608.0;
            case S32_LE -> (int) (b0 | (u(source.get(offset + 1)) << 8)
                    | (u(source.get(offset + 2)) << 16) | (u(source.get(offset + 3)) << 24))
                    / 2_147_483_648.0;
            case F32_LE -> Float.intBitsToFloat((int) readUnsigned(source, offset, 4));
            case F64_LE -> Double.longBitsToDouble(readUnsigned(source, offset, 8));
        };
    }

    private static void write(ByteWriter target, PcmAudioFormat format, long frame, int channel, double value) {
        PcmSampleFormat sampleFormat = format.sampleFormat();
        long offset = sampleOffset(format, frame, channel);
        if (sampleFormat.isFloatingPoint()) {
            long bits = sampleFormat == PcmSampleFormat.F32_LE
                    ? Integer.toUnsignedLong(Float.floatToRawIntBits((float) value))
                    : Double.doubleToRawLongBits(value);
            writeUnsigned(target, offset, bits, sampleFormat.bytesPerSample());
            return;
        }
        if (!Double.isFinite(value)) {
            throw new IllegalArgumentException("Integer PCM samples must be finite");
        }
        double normalized = Math.max(-1.0, Math.min(1.0, value));
        int bits = sampleFormat.bitsPerSample();
        long scale = 1L << (bits - 1);
        long minimum = -scale;
        long maximum = scale - 1;
        long encoded = Math.round(normalized * scale);
        encoded = Math.max(minimum, Math.min(maximum, encoded));
        writeUnsigned(target, offset, encoded, sampleFormat.bytesPerSample());
    }

    private static long readUnsigned(ByteReader source, long offset, int bytes) {
        long value = 0;
        for (int i = 0; i < bytes; i++) {
            value |= (long) u(source.get(offset + i)) << (8 * i);
        }
        return value;
    }

    private static void writeUnsigned(ByteWriter target, long offset, long value, int bytes) {
        for (int i = 0; i < bytes; i++) {
            target.put(offset + i, (byte) (value >>> (8 * i)));
        }
    }

    private static int signExtend24(int value) {
        return (value & 0x800000) == 0 ? value : value | 0xff000000;
    }

    private static int u(byte value) {
        return value & 0xff;
    }

    private static long sampleOffset(PcmAudioFormat format, long frame, int channel) {
        return Math.addExact(Math.multiplyExact(frame, (long) format.frameSizeBytes()),
                Math.multiplyExact((long) channel, format.bytesPerSample()));
    }

    private static void checkPosition(PcmAudioFormat format, long frameCount, long frame, int channel) {
        if (frame < 0 || frame >= frameCount) {
            throw new IndexOutOfBoundsException("Frame index is outside the audio buffer");
        }
        if (channel < 0 || channel >= format.channels()) {
            throw new IndexOutOfBoundsException("Channel index is outside the audio format");
        }
    }

    @FunctionalInterface private interface ByteReader { byte get(long offset); }
    @FunctionalInterface private interface ByteWriter { void put(long offset, byte value); }
}

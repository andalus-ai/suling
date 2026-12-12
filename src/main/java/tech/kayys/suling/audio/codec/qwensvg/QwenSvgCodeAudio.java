package tech.kayys.suling.audio.codec.qwensvg;

import java.util.List;
import java.util.Objects;

/**
 * Immutable q9 CodeAudio input for the Qwen-SVG codec.
 *
 * <p>This is an audio-codec value model, independent of SVG parsing. An SVG
 * parser (for example the optional Aljabr SVG module) maps its validated
 * CodeAudio element data into this type. Suling deliberately does not depend
 * on Aljabr.</p>
 */
public record QwenSvgCodeAudio(
        int sampleRate,
        int sampleCount,
        int transformSize,
        List<Frame> frames,
        List<Band> bands) {

    /** Upper bound prevents pathological transform sizes and window-size overflow. */
    public static final int MAX_TRANSFORM_SIZE = 1_048_576;

    public QwenSvgCodeAudio {
        if (sampleRate <= 0 || sampleCount < 0
                || transformSize <= 0 || transformSize > MAX_TRANSFORM_SIZE) {
            throw new IllegalArgumentException("Invalid CodeAudio stream dimensions or transform size");
        }
        frames = List.copyOf(Objects.requireNonNull(frames, "frames"));
        bands = List.copyOf(Objects.requireNonNull(bands, "bands"));
        if (sampleCount > (long) sampleRate * 600) {
            throw new IllegalArgumentException("CodeAudio duration exceeds 600 seconds");
        }
        for (Frame frame : frames) {
            double hopPosition = frame.timeSeconds() * sampleRate / transformSize;
            if (Math.abs(hopPosition - Math.rint(hopPosition)) > 1e-6) {
                throw new IllegalArgumentException("CodeAudio frame is not aligned to the hop grid");
            }
            for (CoefficientRun run : frame.runs()) {
                if ((long) run.firstBin() + run.quantizedCoefficients().size() > transformSize) {
                    throw new IllegalArgumentException("CodeAudio coefficient run exceeds the MDCT bin range");
                }
            }
        }
        for (Band band : bands) {
            if (band.highBin() >= transformSize) {
                throw new IllegalArgumentException("CodeAudio band exceeds the MDCT bin range");
            }
        }
    }

    public int windowSize() {
        return Math.multiplyExact(transformSize, 2);
    }

    public record Frame(double timeSeconds, double gainOffsetDb, double groupGainDb,
                        List<CoefficientRun> runs) {
        public Frame {
            if (!Double.isFinite(timeSeconds) || timeSeconds < 0
                    || !Double.isFinite(gainOffsetDb) || !Double.isFinite(groupGainDb)) {
                throw new IllegalArgumentException("Invalid CodeAudio frame metadata");
            }
            runs = List.copyOf(Objects.requireNonNull(runs, "runs"));
        }

        public double gainDb() {
            return groupGainDb + gainOffsetDb;
        }
    }

    public record CoefficientRun(int firstBin, List<Integer> quantizedCoefficients) {
        public CoefficientRun {
            if (firstBin < 0) {
                throw new IllegalArgumentException("firstBin must be non-negative");
            }
            quantizedCoefficients = List.copyOf(
                    Objects.requireNonNull(quantizedCoefficients, "quantizedCoefficients"));
            if (quantizedCoefficients.isEmpty() || quantizedCoefficients.size() > 16) {
                throw new IllegalArgumentException("A q9 run must contain between 1 and 16 coefficients");
            }
            for (int value : quantizedCoefficients) {
                if (value < -9 || value > 9) {
                    throw new IllegalArgumentException("q9 coefficients must be in [-9, 9]");
                }
            }
        }
    }

    /** Band envelope metadata; background synthesis is a separate decoder stage. */
    public record Band(int lowBin, int highBin, List<EnvelopeKnot> knots) {
        public Band {
            if (lowBin < 0 || highBin < lowBin) {
                throw new IllegalArgumentException("Invalid CodeAudio band range");
            }
            knots = List.copyOf(Objects.requireNonNull(knots, "knots"));
            if (knots.isEmpty()) {
                throw new IllegalArgumentException("CodeAudio band requires at least one envelope knot");
            }
            double previous = -1;
            for (EnvelopeKnot knot : knots) {
                if (knot.timeSeconds() <= previous) {
                    throw new IllegalArgumentException("Band knots must be strictly time-ordered");
                }
                previous = knot.timeSeconds();
            }
        }
    }

    public record EnvelopeKnot(double timeSeconds, double levelDb) {
        public EnvelopeKnot {
            if (!Double.isFinite(timeSeconds) || timeSeconds < 0 || !Double.isFinite(levelDb)) {
                throw new IllegalArgumentException("Invalid CodeAudio envelope knot");
            }
        }
    }
}

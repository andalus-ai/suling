package tech.kayys.suling.audio.codec.qwensvg;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Map;
import java.util.Objects;
import tech.kayys.suling.audio.PcmAudio;
import tech.kayys.suling.audio.PcmAudioFormat;
import tech.kayys.suling.audio.PcmSampleFormat;

/**
 * Scalar reference decoder for the documented Qwen-SVG q9 main audio component.
 *
 * <p>The implementation follows the published sine-windowed cosine basis and
 * q9 gain mapping. It intentionally rejects streams containing background
 * bands until their stochastic fill behavior has a verified reference
 * implementation. This class is a correctness baseline, not an optimized
 * real-time decoder.</p>
 */
public final class QwenSvgCodeAudioDecoder {
    /** Conservative allocation ceiling for the reference decoder (16 million samples). */
    public static final int DEFAULT_MAXIMUM_SAMPLES = 16_000_000;

    private final int maximumSamples;

    public QwenSvgCodeAudioDecoder() {
        this(DEFAULT_MAXIMUM_SAMPLES);
    }

    public QwenSvgCodeAudioDecoder(int maximumSamples) {
        if (maximumSamples < 0) {
            throw new IllegalArgumentException("maximumSamples must be non-negative");
        }
        this.maximumSamples = maximumSamples;
    }

    /**
     * Decodes the sparse q9 main component to mono IEEE-754 F64 little-endian PCM.
     *
     * @throws UnsupportedOperationException when background bands are present
     */
    public PcmAudio decodeMainComponent(QwenSvgCodeAudio audio) {
        double[] samples = synthesize(audio);
        ByteBuffer pcm = ByteBuffer.allocate(Math.multiplyExact(samples.length, Double.BYTES))
                .order(ByteOrder.LITTLE_ENDIAN);
        for (double sample : samples) {
            pcm.putDouble(sample);
        }
        return new PcmAudio(
                pcm.array(),
                new PcmAudioFormat(1, audio.sampleRate(), PcmSampleFormat.F64_LE, audio.sampleCount()),
                Map.of("codec", "qwen-svg-codeaudio", "component", "main"));
    }

    /** Exposes scalar reference samples for numerical tests and DSP composition. */
    public double[] synthesize(QwenSvgCodeAudio audio) {
        Objects.requireNonNull(audio, "audio");
        if (!audio.bands().isEmpty()) {
            throw new UnsupportedOperationException(
                    "Qwen-SVG background-band synthesis is not implemented; refusing partial decode");
        }
        if (audio.sampleCount() > maximumSamples) {
            throw new IllegalArgumentException("CodeAudio sample count exceeds decoder allocation limit: "
                    + maximumSamples);
        }

        double[] output = new double[audio.sampleCount()];
        int n = audio.transformSize();
        int windowSize = audio.windowSize();
        double rate = audio.sampleRate();

        for (QwenSvgCodeAudio.Frame frame : audio.frames()) {
            long frameStart = Math.round(frame.timeSeconds() * rate);
            double gain = Math.pow(10.0, frame.gainDb() / 20.0);

            for (QwenSvgCodeAudio.CoefficientRun run : frame.runs()) {
                int bin = run.firstBin();
                for (int q : run.quantizedCoefficients()) {
                    if (q != 0) {
                        double magnitude = Math.pow(Math.abs(q) / 9.0, 2.0);
                        double coefficient = Math.copySign(magnitude * gain, q);
                        double frequencyScale = Math.PI / n * (bin + 0.5);

                        for (int r = 0; r < windowSize; r++) {
                            long sampleIndex = frameStart + r;
                            if (sampleIndex < 0 || sampleIndex >= output.length) {
                                continue;
                            }
                            double window = Math.sin(Math.PI / (2.0 * n) * (r + 0.5));
                            double phase = (r + 0.5 + n / 2.0) * frequencyScale;
                            output[(int) sampleIndex] += coefficient * window * Math.cos(phase);
                        }
                    }
                    bin++;
                }
            }
        }
        return output;
    }
}

package tech.kayys.suling.audio.codec.qwensvg;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.List;
import org.junit.jupiter.api.Test;
import tech.kayys.suling.audio.PcmSampleFormat;

class QwenSvgCodeAudioDecoderTest {

    @Test
    void synthesizesSparseQ9FrameUsingDocumentedWindowAndGain() {
        var audio = new QwenSvgCodeAudio(
                8, 16, 4,
                List.of(new QwenSvgCodeAudio.Frame(0, 0, 0,
                        List.of(new QwenSvgCodeAudio.CoefficientRun(0, List.of(9))))),
                List.of());

        double[] actual = new QwenSvgCodeAudioDecoder().synthesize(audio);
        double expected = Math.sin(Math.PI / 8.0 * 0.5)
                * Math.cos((0.5 + 2.0) * Math.PI / 4.0 * 0.5);
        assertEquals(expected, actual[0], 1e-12);
    }

    @Test
    void appliesFrameAndGroupGainInDecibels() {
        var audio = new QwenSvgCodeAudio(
                8, 16, 4,
                List.of(new QwenSvgCodeAudio.Frame(0, 6, 0,
                        List.of(new QwenSvgCodeAudio.CoefficientRun(0, List.of(9))))),
                List.of());

        double[] actual = new QwenSvgCodeAudioDecoder().synthesize(audio);
        double expected = Math.pow(10.0, 6.0 / 20.0)
                * Math.sin(Math.PI / 8.0 * 0.5)
                * Math.cos((0.5 + 2.0) * Math.PI / 4.0 * 0.5);
        assertEquals(expected, actual[0], 1e-12);
    }

    @Test
    void returnsF64PcmFromDecodeFacade() {
        var audio = new QwenSvgCodeAudio(
                16_000, 8, 4,
                List.of(new QwenSvgCodeAudio.Frame(0, 0, 0,
                        List.of(new QwenSvgCodeAudio.CoefficientRun(0, List.of(1))))),
                List.of());

        var pcm = new QwenSvgCodeAudioDecoder().decodeMainComponent(audio);
        assertEquals(PcmSampleFormat.F64_LE, pcm.format().sampleFormat());
        assertEquals(1, pcm.format().channels());
        assertEquals(8, pcm.format().frames());
    }

    @Test
    void rejectsPathologicalTransformSizesBeforeWindowArithmetic() {
        assertThrows(IllegalArgumentException.class,
                () -> new QwenSvgCodeAudio(16_000, 0,
                        QwenSvgCodeAudio.MAX_TRANSFORM_SIZE + 1, List.of(), List.of()));
    }

    @Test
    void refusesToSilentlyDropBackgroundBands() {
        var audio = new QwenSvgCodeAudio(
                8, 16, 4,
                List.of(),
                List.of(new QwenSvgCodeAudio.Band(0, 1,
                        List.of(new QwenSvgCodeAudio.EnvelopeKnot(0, -30)))));

        assertThrows(UnsupportedOperationException.class,
                () -> new QwenSvgCodeAudioDecoder().synthesize(audio));
    }
}

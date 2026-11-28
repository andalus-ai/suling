package tech.kayys.suling.audio;

/** Converts the sample rate of interleaved PCM while preserving channel count and representation. */
@FunctionalInterface
public interface PcmResampler {
    /** Returns an independently-owned output buffer; the caller must close it. */
    AudioBuffer resample(AudioBufferView source, int targetSampleRate, AudioMemoryAllocator allocator);
}

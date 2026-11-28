package tech.kayys.suling.audio;

/** Allocates owned storage for PCM audio. */
@FunctionalInterface
public interface AudioMemoryAllocator {
    /** Allocates storage for the requested number of frames; format.frames is ignored. */
    AudioBuffer allocate(PcmAudioFormat format, long frameCount);
}

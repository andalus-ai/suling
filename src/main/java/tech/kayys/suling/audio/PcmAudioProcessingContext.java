package tech.kayys.suling.audio;

import java.util.Objects;

/** Immutable services shared by all stages in one pipeline invocation. */
public record PcmAudioProcessingContext(
        AudioMemoryAllocator allocator,
        PcmAudioCancellationToken cancellationToken) {
    public PcmAudioProcessingContext {
        Objects.requireNonNull(allocator, "allocator");
        cancellationToken = cancellationToken == null
                ? PcmAudioCancellationToken.neverCancelled() : cancellationToken;
    }

    public PcmAudioProcessingContext(AudioMemoryAllocator allocator) {
        this(allocator, PcmAudioCancellationToken.neverCancelled());
    }
}

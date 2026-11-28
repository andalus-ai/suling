package tech.kayys.suling.audio;

/** Explicit channel-layout policies for PcmAudioConverter. */
public enum ChannelConversionPolicy {
    /** Require identical channel counts and preserve channel order. */
    REQUIRE_MATCH,
    /** Copy a mono source sample to every target channel. */
    DUPLICATE_MONO,
    /** Average all source channels with equal weight into one mono target. */
    AVERAGE_TO_MONO
}

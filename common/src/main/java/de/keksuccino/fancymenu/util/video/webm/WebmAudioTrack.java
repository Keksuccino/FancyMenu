package de.keksuccino.fancymenu.util.video.webm;

import org.jetbrains.annotations.NotNull;

/**
 * The audio track that gets played. The headers of the codec are what counts when they say something else.
 *
 * @param codecPrivate Setup data of the codec, empty if there is none.
 * @param codecDelayNanos How much audio at the start of the track has to get thrown away. The timestamps of the packets already include it, so that audio has negative
 * timestamps if the track starts together with the video.
 * @param seekPreRollNanos How much audio has to get decoded before the target of a seek until the sound is right.
 */
public record WebmAudioTrack(long number, @NotNull String codecId, byte @NotNull [] codecPrivate, double sampleRate, int channels, long codecDelayNanos, long seekPreRollNanos) {
}

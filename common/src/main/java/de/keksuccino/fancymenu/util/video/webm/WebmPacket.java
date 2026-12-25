package de.keksuccino.fancymenu.util.video.webm;

import org.jetbrains.annotations.NotNull;

/**
 * One encoded video frame or a small piece of encoded audio. The data belongs to the packet, nobody changes it later. Only packets that are stored together in the file
 * share one array.
 *
 * @param timestampNanos When the packet gets shown or played. Can be negative at the start of the audio, see {@link WebmAudioTrack#codecDelayNanos()}.
 * @param durationNanos 0 if the file doesn't have it, which is normal.
 * @param discardPaddingNanos How much of the decoded audio has to get cut off at the end of the packet, or at its start if it's negative.
 * @param keyFrame If decoding can start at this packet.
 */
public record WebmPacket(@NotNull TrackType track, long timestampNanos, long durationNanos, long discardPaddingNanos, boolean keyFrame, byte @NotNull [] data, int offset, int size) {

    public boolean isVideo() {
        return this.track == TrackType.VIDEO;
    }

    public enum TrackType {

        VIDEO,
        AUDIO

    }

}

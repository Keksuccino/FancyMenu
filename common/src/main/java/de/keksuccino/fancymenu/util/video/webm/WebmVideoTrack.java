package de.keksuccino.fancymenu.util.video.webm;

import org.jetbrains.annotations.NotNull;

/**
 * The video track that gets played. The values come from the file and don't have to fit to the video data, so the headers of the video data are what counts.
 *
 * @param codecPrivate Setup data of the codec, empty if there is none.
 * @param width Width of the video in pixels, 0 if the file has no usable value.
 * @param height Height of the video in pixels, 0 if the file has no usable value.
 * @param displayWidth Width the video should get shown with, in pixels. Differs from the width for videos without square pixels.
 * @param displayHeight Height the video should get shown with, in pixels.
 * @param frameDurationNanos Duration of one frame, 0 if the file doesn't have it.
 */
public record WebmVideoTrack(long number, @NotNull String codecId, byte @NotNull [] codecPrivate, int width, int height, int displayWidth, int displayHeight, long frameDurationNanos, @NotNull WebmColorInfo colorInfo) {
}

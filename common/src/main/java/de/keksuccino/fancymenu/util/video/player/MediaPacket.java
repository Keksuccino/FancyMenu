package de.keksuccino.fancymenu.util.video.player;

import org.jetbrains.annotations.NotNull;

/**
 * One packet of compressed video or audio data.
 *
 * @param data Never gets changed anymore, because decoders read it later on other threads.
 * @param timestamp Time in the video in microseconds.
 * @param duration In microseconds, 0 if the file doesn't tell it.
 * @param discardPadding Audio only: how many microseconds have to get cut off at the end of the decoded packet, or at its start if it's negative.
 */
record MediaPacket(byte @NotNull [] data, int offset, int size, long timestamp, long duration, long discardPadding, boolean keyFrame) {
}

package de.keksuccino.fancymenu.util.video.player;

import org.jetbrains.annotations.NotNull;

/**
 * Gets told what a {@link VideoPlayer} does. All methods get called on the client thread, right before its next tick.
 */
public interface VideoPlayerListener {

    default void onStateChanged(@NotNull VideoPlayer player, @NotNull VideoPlayerState oldState, @NotNull VideoPlayerState newState) {
    }

    /**
     * The video reached its end and goes on at its start, because looping is enabled.
     *
     * @param completedPlayCycles How many times the video got played completely since it got stopped the last time.
     */
    default void onLooped(@NotNull VideoPlayer player, int completedPlayCycles) {
    }

    /**
     * The video reached its end and stopped.
     */
    default void onEnded(@NotNull VideoPlayer player) {
    }

}

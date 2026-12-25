package de.keksuccino.fancymenu.util.video.player;

import org.jetbrains.annotations.NotNull;
import java.lang.ref.WeakReference;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Knows all open video players. It updates the textures of the visible ones before the game renders a frame, because nothing may get uploaded while the level or the GUI already
 * gets rendered. And it closes all of them before the game destroys its window.
 */
public final class VideoPlayerUpdater {

    /** Weak references, so forgotten players can still get garbage collected. */
    private static final List<WeakReference<VideoPlayer>> PLAYERS = new CopyOnWriteArrayList<>();
    /** When {@link #onFrameStart()} got called the last time, and how long it took. Only used by the render thread. */
    private static long updateStartNanos;
    private static long updateDurationNanos;

    private VideoPlayerUpdater() {
    }

    static void add(@NotNull VideoPlayer player) {
        PLAYERS.add(new WeakReference<>(player));
    }

    /**
     * Has to get called by the render thread at the start of every frame.
     */
    public static void onFrameStart() {
        if (PLAYERS.isEmpty()) return;
        updateStartNanos = System.nanoTime();
        for (WeakReference<VideoPlayer> reference : PLAYERS) {
            VideoPlayer player = reference.get();
            if ((player == null) || player.isClosed()) {
                PLAYERS.remove(reference);
            } else {
                player.updateTexture();
            }
        }
        updateDurationNanos = System.nanoTime() - updateStartNanos;
    }

    /**
     * The {@link System#nanoTime()} of the last frame start, which is when the players decided what to show. Only for the render thread.
     */
    public static long getUpdateStartNanos() {
        return updateStartNanos;
    }

    /**
     * How many nanoseconds the render thread needed for all videos together at the last frame start. Only for the render thread.
     */
    public static long getUpdateDurationNanos() {
        return updateDurationNanos;
    }

    /**
     * Closes all players right away. Has to get called by the render thread while the window still exists, because the players write into memory that belongs to it.
     */
    public static void shutdown() {
        for (WeakReference<VideoPlayer> reference : PLAYERS) {
            VideoPlayer player = reference.get();
            if (player != null) player.closeNow();
        }
        PLAYERS.clear();
    }

}

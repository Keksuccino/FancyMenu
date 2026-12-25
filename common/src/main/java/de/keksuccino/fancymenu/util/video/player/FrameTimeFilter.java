package de.keksuccino.fancymenu.util.video.player;

/**
 * Smooths the times at which the game renders its frames. The game never asks for the picture at exactly the same moment of every frame, but its frames appear on screen in
 * regular intervals. Without smoothing, a picture whose time is close to these moments would sometimes come one frame too early or too late, which looks like stuttering.
 */
final class FrameTimeFilter {

    /** Calls that are closer together belong to the same frame, like when a video is on screen twice. */
    private static final long SAME_FRAME_NANOS = 1_000_000L;
    /** The game didn't render for a while, so there is no interval to follow anymore. */
    private static final long MAX_INTERVAL_NANOS = 150_000_000L;
    private static final double INTERVAL_WEIGHT = 0.1D;
    /** How much of the difference to the real time gets corrected with every frame. */
    private static final double CORRECTION_WEIGHT = 0.2D;

    private long lastNanos;
    private boolean started;
    private double interval = 1_000_000_000.0D / 60.0D;
    /** Smoothed time of the last frame minus its real time. */
    private double offset;

    /**
     * Has to get called for every rendered frame.
     *
     * @return The smoothed time of the frame, which is never more than half a frame away from the real time.
     */
    long next(long now) {
        long elapsed = now - this.lastNanos;
        if (!this.started || (elapsed > MAX_INTERVAL_NANOS)) {
            this.started = true;
            this.lastNanos = now;
            this.offset = 0.0D;
            return now;
        }
        if (elapsed < SAME_FRAME_NANOS) return this.lastNanos + (long) this.offset;
        this.lastNanos = now;
        this.interval += (elapsed - this.interval) * INTERVAL_WEIGHT;
        double expectedOffset = this.offset + this.interval - elapsed;
        // Never goes back in time, not even when it starts following the real time again
        this.offset = (Math.abs(expectedOffset) > (this.interval / 2.0D)) ? Math.max(0.0D, this.offset - elapsed) : (expectedOffset * (1.0D - CORRECTION_WEIGHT));
        return now + (long) this.offset;
    }

    /**
     * Average time between two frames.
     */
    long getInterval() {
        return (long) this.interval;
    }

}

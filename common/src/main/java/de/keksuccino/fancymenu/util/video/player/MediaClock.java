package de.keksuccino.fancymenu.util.video.player;

/**
 * The time of the video that is playing right now, in microseconds. Between two calls it moves on with the system clock, which is much smoother than the position an audio
 * device reports: that one only moves in steps of 5 to 25 milliseconds. {@link #measure(long, long)} slowly pulls the clock to the real position of the audio.<br>
 * Not thread-safe. The {@code now} parameters are nanoseconds of a clock that never jumps.
 */
final class MediaClock {

    /** Larger differences between the clock and the audio get corrected at once instead of slowly. */
    static final long MAX_DRIFT = 100_000L;
    /** How often in a row the difference has to be that large. On a busy computer, the sound card can be late for a moment and then catch up again. */
    static final int MIN_LARGE_DIFFERENCES = 3;
    /** How much of the difference gets corrected per second. A larger value would let the steps of the audio position shine through. */
    private static final double CORRECTION_PER_SECOND = 2.0D;
    /** The clock never gets faster or slower than this while it corrects a difference. Slow videos get corrected as fast as normal ones, otherwise it would take forever. */
    private static final double MAX_SPEED_CHANGE = 0.05D;

    private double position;
    private long positionNanos;
    private double speed = 1.0D;
    private boolean running;
    private long limit = Long.MAX_VALUE;
    /** When the clock got compared with the audio the last time, or when it started. */
    private long measuredNanos;
    private int largeDifferences;

    /**
     * Jumps to another position. A running clock keeps running.
     */
    void set(long position, long now) {
        this.position = position;
        this.positionNanos = now;
    }

    long get(long now) {
        return (long) this.getExact(now);
    }

    private double getExact(long now) {
        if (!this.running) return this.position;
        double position = this.position + ((Math.max(0L, now - this.positionNanos) / 1000.0D) * this.speed);
        return Math.max(this.position, Math.min(this.limit, position));
    }

    void start(long now) {
        if (this.running) return;
        this.positionNanos = now;
        this.measuredNanos = now;
        this.largeDifferences = 0;
        this.running = true;
    }

    void stop(long now) {
        this.set(now);
        this.running = false;
    }

    private void set(long now) {
        this.position = this.getExact(now);
        this.positionNanos = now;
    }

    boolean isRunning() {
        return this.running;
    }

    void setSpeed(double speed, long now) {
        this.set(now);
        this.speed = speed;
    }

    double getSpeed() {
        return this.speed;
    }

    /**
     * The clock waits at this position until the limit gets moved. For audio, that's the end of the samples that are there, because the audio can't be further than that.
     */
    void setLimit(long limit, long now) {
        this.set(now);
        this.limit = limit;
    }

    /**
     * Pulls the clock to the real position of the audio. Has to get called regularly while audio plays.
     */
    void measure(long measuredPosition, long now) {
        double elapsedSeconds = Math.max(0L, now - this.measuredNanos) / 1_000_000_000.0D;
        this.measuredNanos = now;
        this.set(now);
        double difference = measuredPosition - this.position;
        double scale = Math.max(1.0D, this.speed);
        this.largeDifferences = (Math.abs(difference) > (MAX_DRIFT * scale)) ? (this.largeDifferences + 1) : 0;
        if (this.largeDifferences >= MIN_LARGE_DIFFERENCES) {
            this.largeDifferences = 0;
            this.position = measuredPosition;
            return;
        }
        double maxCorrection = elapsedSeconds * 1_000_000.0D * scale * MAX_SPEED_CHANGE;
        double correction = difference * Math.min(1.0D, elapsedSeconds * CORRECTION_PER_SECOND);
        this.position += Math.max(-maxCorrection, Math.min(maxCorrection, correction));
    }

}

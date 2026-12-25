package de.keksuccino.fancymenu.util.video.player;

import de.keksuccino.fancymenu.util.video.av1.DecodedPicture;
import org.jetbrains.annotations.NotNull;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.function.BooleanSupplier;

/**
 * Runs a {@link PlaybackEngine} on fake time in a single thread: every step lets one part of a millisecond pass and then calls everything that is due.
 */
final class PlaybackSimulation implements PlaybackEngine.Listener, PictureSink {

    private static final long STEP_NANOS = 250_000L;

    /** Starts close to the point where the numbers get negative, because real clocks can have any value. */
    private long now = -500_000_000L;
    final FakeMedia media;
    final FakeAudioOutput audio;
    final PlaybackEngine engine;
    private final ArrayDeque<Runnable> events = new ArrayDeque<>();
    private final Random random = new Random(1234L);

    /** 0 while the game doesn't render. */
    double rendersPerSecond = 60.0D;
    /** How much the moments differ at which the game asks for the picture. */
    long renderJitterNanos = 2_000_000L;
    private long nextRender;
    private long renderTime;
    private boolean workerBlocked;
    int workPerStep = 4;
    private long audioDue;
    private boolean finished;

    final List<Shown> shown = new ArrayList<>();
    final List<VideoPlayerState> states = new ArrayList<>();
    int loops;
    int ends;
    int failures;
    int renderedFrames;
    boolean sinkClosed;
    /** How often the worker thread did something. */
    int work;
    private long stagedTime = -1L;
    /** Only every nth frame can upload something. */
    int uploadInterval = 1;

    PlaybackSimulation(int frames, double framesPerSecond, int keyFrameInterval, int audioFrames) {
        this.media = new FakeMedia(frames, framesPerSecond, keyFrameInterval, audioFrames, () -> this.now);
        this.audio = new FakeAudioOutput(() -> this.now);
        this.engine = new PlaybackEngine(this.media, this, this.audio, this, this.events::add, feeder -> this.audioDue = this.now, () -> this.now);
        this.audioDue = this.now;
        this.nextRender = this.now;
        this.renderTime = this.now;
    }

    @NotNull
    PlaybackSimulation run(double milliseconds) {
        long end = this.now + (long) (milliseconds * 1_000_000.0D);
        while (this.now < end) {
            this.now += STEP_NANOS;
            this.step();
        }
        return this;
    }

    /**
     * Lets time pass while none of the threads gets to do anything, like when the whole computer is busy.
     */
    void freeze(double milliseconds) {
        this.now += (long) (milliseconds * 1_000_000.0D);
    }

    void setWorkerBlocked(boolean blocked) {
        this.workerBlocked = blocked;
    }

    private void step() {
        if (!this.workerBlocked && !this.finished) {
            try {
                // Real threads would get woken up, here the engine just gets asked more often than needed
                for (int i = 0; i < this.workPerStep; i++) {
                    long wait = this.engine.getWorker().work();
                    if (wait == PlaybackWorker.FINISHED) this.finished = true;
                    if (wait != 0L) break;
                    this.work++;
                }
            } catch (InterruptedException ex) {
                throw new AssertionError(ex);
            }
        }
        if ((this.audioDue - this.now) <= 0L) {
            long wait = this.engine.getAudioFeeder().service();
            this.audioDue = this.now + ((wait == AudioFeeder.WAIT_FOR_CHANGE) ? 3_600_000_000_000L : wait);
        }
        if ((this.rendersPerSecond > 0.0D) && ((this.nextRender - this.now) <= 0L)) {
            this.engine.renderFrame();
            this.renderedFrames++;
            long interval = (long) (1_000_000_000.0D / this.rendersPerSecond);
            this.renderTime = Math.max(this.renderTime + interval, this.now - interval);
            this.nextRender = this.renderTime + ((this.renderJitterNanos > 0L) ? this.random.nextLong(Math.min(this.renderJitterNanos, interval / 2L)) : 0L);
        }
        Runnable event;
        while ((event = this.events.poll()) != null) event.run();
    }

    long getNow() {
        return this.now;
    }

    /**
     * Runs until the condition is true.
     *
     * @return How many milliseconds it took.
     */
    double runUntil(@NotNull BooleanSupplier condition, double maxMilliseconds) {
        long start = this.now;
        while (!condition.getAsBoolean()) {
            if ((this.now - start) > (maxMilliseconds * 1_000_000.0D)) throw new AssertionError("It didn't happen in " + maxMilliseconds + " ms, state: " + this.engine.getState() + ", time: " + this.engine.getTime());
            this.run(0.25D);
        }
        return (this.now - start) / 1_000_000.0D;
    }

    boolean isFinished() {
        return this.finished;
    }

    /**
     * Time in the file of the picture that is on screen, or -1.
     */
    long getVisibleTime() {
        return this.shown.isEmpty() ? -1L : this.shown.get(this.shown.size() - 1).time();
    }

    @Override
    public void stage(@NotNull DecodedPicture picture) {
        this.stagedTime = FakeMedia.readTime(picture);
    }

    @Override
    public boolean uploadStaged() {
        if (this.stagedTime < 0L) throw new AssertionError("There is no staged picture");
        if ((this.renderedFrames % this.uploadInterval) != 0) return false;
        this.shown.add(new Shown(this.now, this.renderedFrames, this.stagedTime, this.engine.getTime(), this.audio.getCurrentSample()));
        this.stagedTime = -1L;
        return true;
    }

    @Override
    public void close() {
        this.sinkClosed = true;
    }

    @Override
    public void onStateChanged(@NotNull VideoPlayerState oldState, @NotNull VideoPlayerState newState) {
        this.states.add(newState);
    }

    @Override
    public void onLooped(int completedCycles) {
        this.loops++;
    }

    @Override
    public void onEnded() {
        this.ends++;
    }

    @Override
    public void onFailed(@NotNull Exception problem) {
        this.failures++;
    }

    /**
     * @param nanos When it got shown.
     * @param render Number of the rendered frame.
     * @param time Time of the picture in the file.
     * @param position What the engine said about its position.
     * @param sample What could be heard at the same moment.
     */
    record Shown(long nanos, int render, long time, long position, short sample) {
    }

}

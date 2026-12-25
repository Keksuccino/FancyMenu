package de.keksuccino.fancymenu.util.video.player;

import org.jetbrains.annotations.NotNull;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.function.LongSupplier;

/**
 * A sound card on fake time. Like real ones, it reports its position in steps, needs a moment to start and stops when it runs out of samples. It remembers everything that
 * could be heard.
 */
final class FakeAudioOutput implements AudioOutput {

    private static final int BUFFER_FRAMES = 1200;
    private static final int BUFFERS = 12;
    private static final int STEP_FRAMES = 1024;
    private static final long START_NANOS = 25_000_000L;

    private final LongSupplier nanoTime;
    volatile boolean available = true;
    private boolean created;
    private final ArrayDeque<short[]> queue = new ArrayDeque<>();
    private long queuedFrames;
    private double playedFrames;
    private long removedFrames;
    private boolean playing;
    private boolean silentStart;
    private long lastNanos;
    private double speed = 1.0D;
    /** Every sample that got played, one after the other. */
    short[] heard = new short[1 << 16];
    int heardFrames;

    FakeAudioOutput(@NotNull LongSupplier nanoTime) {
        this.nanoTime = nanoTime;
    }

    /**
     * Destroys everything without telling anybody, like when the game loads its sound engine again.
     */
    void lose() {
        this.created = false;
        this.reset();
    }

    private void reset() {
        this.queue.clear();
        this.queuedFrames = 0L;
        this.playedFrames = 0.0D;
        this.removedFrames = 0L;
        this.playing = false;
        this.silentStart = true;
    }

    private void update() {
        long now = this.nanoTime.getAsLong();
        long elapsed = now - this.lastNanos;
        this.lastNanos = now;
        if (!this.playing) return;
        if (this.silentStart) {
            this.silentStart = elapsed < START_NANOS;
            // Counts the whole starting time again until it's over, so it has to get called often enough
            if (this.silentStart) this.lastNanos = now - elapsed;
            return;
        }
        long before = (long) this.playedFrames;
        this.playedFrames = Math.min(this.queuedFrames, this.playedFrames + ((elapsed * this.speed * FakeMedia.SAMPLE_RATE) / 1_000_000_000.0D));
        this.hear((int) ((long) this.playedFrames - before));
        if (this.playedFrames >= this.queuedFrames) this.playing = false;
    }

    private void hear(int frames) {
        long position = (long) this.playedFrames - frames;
        for (int i = 0; i < frames; i++) {
            while ((position + i) >= (this.removedFrames + this.queue.peek().length)) this.removedFrames += this.queue.poll().length;
            if (this.heardFrames == this.heard.length) this.heard = Arrays.copyOf(this.heard, this.heardFrames * 2);
            this.heard[this.heardFrames++] = this.queue.peek()[(int) ((position + i) - this.removedFrames)];
        }
    }

    /**
     * The sample that can be heard right now, or 0 if there is none.
     */
    short getCurrentSample() {
        this.update();
        return (this.playing && !this.silentStart && (this.heardFrames > 0)) ? this.heard[this.heardFrames - 1] : 0;
    }

    boolean isPlaying() {
        this.update();
        return this.playing;
    }

    boolean isCreated() {
        return this.created;
    }

    @Override
    @NotNull
    public Status prepare(int sampleRate, int channels) {
        if (!this.available) {
            this.lose();
            return Status.UNAVAILABLE;
        }
        this.update();
        if (this.created) return Status.READY;
        this.created = true;
        this.reset();
        return Status.RECREATED;
    }

    @Override
    public int getBufferFrames() {
        return BUFFER_FRAMES;
    }

    @Override
    public int getFreeBuffers() {
        return BUFFERS - (int) (((this.queuedFrames - (long) this.playedFrames) + (BUFFER_FRAMES - 1)) / BUFFER_FRAMES);
    }

    @Override
    public void queue(short @NotNull [] samples, int frames) {
        if (this.getFreeBuffers() <= 0) throw new IllegalStateException("The queue is full");
        this.queue.add(Arrays.copyOf(samples, frames));
        this.queuedFrames += frames;
    }

    @Override
    public void play() {
        this.update();
        if (this.playing || ((long) this.playedFrames >= this.queuedFrames)) return;
        this.playing = true;
        this.lastNanos = this.nanoTime.getAsLong();
    }

    @Override
    public void pause() {
        this.update();
        this.playing = false;
    }

    @Override
    public void flush() {
        this.reset();
    }

    @Override
    public long getPlayedFrames() {
        this.update();
        long played = (long) this.playedFrames;
        return (played >= this.queuedFrames) ? played : (played - (played % STEP_FRAMES));
    }

    @Override
    public boolean isDry() {
        this.update();
        return !this.playing && (this.queuedFrames > 0L) && ((long) this.playedFrames >= this.queuedFrames);
    }

    @Override
    public void updateVolume() {
    }

    @Override
    public void setSpeed(float speed) {
        this.update();
        this.speed = speed;
    }

    @Override
    public void release() {
        this.lose();
    }

}

package de.keksuccino.fancymenu.util.video.player;

import de.keksuccino.fancymenu.util.video.player.AudioOutput.Status;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.NotNull;
import java.util.Arrays;

/**
 * Moves the decoded audio of a {@link PlaybackEngine} to its {@link AudioOutput} and keeps the clock of the engine in sync with what can be heard. Without a working audio
 * device, the clock just goes on alone, and the audio joins in again at the right position as soon as there is one.<br>
 * All methods belong to the audio thread.
 */
final class AudioFeeder {

    private static final Logger LOGGER = LogManager.getLogger();

    /** The return value of {@link #service()} when nothing has to happen until something changes. */
    static final long WAIT_FOR_CHANGE = Long.MAX_VALUE;
    private static final long PLAYING_INTERVAL_NANOS = 10_000_000L;
    private static final long WITHOUT_OUTPUT_INTERVAL_NANOS = 25_000_000L;

    private final PlaybackEngine engine;
    private final Object lock;
    private final AudioOutput output;
    private boolean broken;
    private boolean outputReady;
    private boolean outputPlaying;
    private short[] samples = new short[0];

    /** The state of the engine the queued audio belongs to, see {@link PlaybackEngine#getAudioGeneration()}. */
    private int generation;
    /** If something got queued since the last flush. */
    private boolean queued;
    /** Number of the frame in the audio buffer that belongs to the first queued one. */
    private long firstFrame;
    /** Silence that has to get queued before the next frame of the audio buffer. */
    private long silence;

    AudioFeeder(@NotNull PlaybackEngine engine, @NotNull AudioOutput output) {
        this.engine = engine;
        this.lock = engine.lock;
        this.output = output;
    }

    /**
     * Does everything that has to get done right now.
     *
     * @return How many nanoseconds the thread can wait if nothing changes until then.
     */
    long service() {
        PcmBuffer buffer;
        boolean play;
        boolean idle;
        boolean outdated;
        double speed;
        long preparation;
        synchronized (this.lock) {
            long now = this.engine.nanoTime.getAsLong();
            this.engine.advance(now);
            buffer = this.engine.audioBuffer;
            play = this.engine.mayPlay();
            preparation = this.engine.getPreparationNanos(now);
            idle = this.engine.isDead() || this.engine.isIdle(now);
            outdated = this.generation != this.engine.getAudioGeneration();
            this.generation = this.engine.getAudioGeneration();
            speed = this.engine.clock.getSpeed();
        }
        if (buffer == null) return WAIT_FOR_CHANGE;
        if (idle || this.broken) {
            this.releaseOutput();
            return (idle || !play) ? WAIT_FOR_CHANGE : this.playWithoutOutput(buffer);
        }
        if (!play && !this.outputPlaying) {
            // What is still queued gets thrown away when it plays again
            if (outdated) this.queued = false;
            // Nothing changes when the time for preparing pictures is over, so nobody else would wake up this thread
            return (preparation > 0L) ? preparation : WAIT_FOR_CHANGE;
        }
        try {
            return this.updateOutput(buffer, play, outdated, speed);
        } catch (RuntimeException | LinkageError | OutOfMemoryError ex) {
            LOGGER.error("[FANCYMENU] The audio output of a video failed, so it goes on without sound.", ex);
            this.broken = true;
            return 0L;
        }
    }

    private long updateOutput(@NotNull PcmBuffer buffer, boolean play, boolean outdated, double speed) {
        Status status = this.output.prepare(buffer.getSampleRate(), buffer.getChannels());
        this.outputReady = status != Status.UNAVAILABLE;
        if (status != Status.READY) {
            this.queued = false;
            this.outputPlaying = false;
        }
        if (status == Status.UNAVAILABLE) return play ? this.playWithoutOutput(buffer) : WAIT_FOR_CHANGE;
        if (outdated || !this.queued) {
            this.output.flush();
            this.queued = false;
            this.outputPlaying = false;
        }
        if (!play) {
            if (this.outputPlaying) this.output.pause();
            this.outputPlaying = false;
            return WAIT_FOR_CHANGE;
        }
        this.output.updateVolume();
        this.output.setSpeed((float) speed);
        this.fillOutput(buffer);
        if (!this.queued) return PLAYING_INTERVAL_NANOS;
        this.output.play();
        this.outputPlaying = true;
        this.updateClock(buffer);
        return PLAYING_INTERVAL_NANOS;
    }

    private void fillOutput(@NotNull PcmBuffer buffer) {
        int bufferFrames = this.output.getBufferFrames();
        int channels = buffer.getChannels();
        if (this.samples.length != (bufferFrames * channels)) this.samples = new short[bufferFrames * channels];
        while (this.output.getFreeBuffers() > 0) {
            int frames;
            synchronized (this.lock) {
                if (this.generation != this.engine.getAudioGeneration()) return;
                if (!this.queued) this.alignToClock(buffer);
                frames = (int) Math.min(this.silence, bufferFrames);
                // A small rest only gets played if nothing comes after it, because small buffers can run out too fast
                if (((frames + buffer.getSize()) < bufferFrames) && !this.engine.audioDrained) return;
                Arrays.fill(this.samples, 0, frames * channels, (short) 0);
                this.silence -= frames;
                frames += buffer.read(this.samples, frames, bufferFrames - frames);
                if (frames == 0) {
                    // Playback starts right at the end of the video, so there is nothing to hear that could start the clock
                    if (!this.queued) this.startClockWithoutAudio(buffer);
                    return;
                }
                this.queued = true;
                this.engine.audioStarted = true;
            }
            this.output.queue(this.samples, frames);
        }
    }

    /**
     * The clock runs already when an audio device comes back, so what should have been audible until now gets left out. If the audio starts later than the clock instead,
     * silence fills the gap.
     */
    private void alignToClock(@NotNull PcmBuffer buffer) {
        long time = this.engine.clock.get(this.engine.nanoTime.getAsLong());
        buffer.skipTo(time);
        this.firstFrame = Math.min(buffer.getFrame(time), buffer.getReadFrame());
        this.silence = buffer.getReadFrame() - this.firstFrame;
    }

    /**
     * Needs the lock.
     */
    private void startClockWithoutAudio(@NotNull PcmBuffer buffer) {
        if (!this.engine.mayPlay()) return;
        long now = this.engine.nanoTime.getAsLong();
        this.engine.clock.setLimit(this.getClockLimit(buffer), now);
        this.engine.audioStarted = true;
        this.engine.startClock(now);
    }

    private void updateClock(@NotNull PcmBuffer buffer) {
        long played = this.output.getPlayedFrames();
        boolean dry = this.output.isDry();
        synchronized (this.lock) {
            if ((this.generation != this.engine.getAudioGeneration()) || !this.engine.mayPlay()) return;
            long now = this.engine.nanoTime.getAsLong();
            MediaClock clock = this.engine.clock;
            clock.setLimit(this.getClockLimit(buffer), now);
            if (dry) {
                if (this.engine.audioDrained) {
                    // Only the rest of the time until the end of the video is left
                    this.engine.startClock(now);
                } else {
                    this.engine.onAudioRanOut(now);
                }
                return;
            }
            // It takes a moment until the first sample can be heard, and the picture has to wait for it
            if (!clock.isRunning()) {
                if (played <= 0L) return;
                this.engine.startClock(now);
            }
            clock.measure(buffer.getTime(this.firstFrame + played), now);
            this.engine.advance(now);
        }
    }

    /**
     * If the audio output uses something that has to get freed.
     */
    boolean hasOutput() {
        return this.outputReady;
    }

    /**
     * The clock can't be further than the audio. At the end of the video there is no limit, because rounding could make it a tiny bit too low to ever reach the end.
     */
    private long getClockLimit(@NotNull PcmBuffer buffer) {
        return this.engine.audioDrained ? Long.MAX_VALUE : buffer.getEndTime();
    }

    private long playWithoutOutput(@NotNull PcmBuffer buffer) {
        synchronized (this.lock) {
            if (!this.engine.mayPlay()) return WAIT_FOR_CHANGE;
            this.startClockWithoutAudio(buffer);
            long now = this.engine.nanoTime.getAsLong();
            buffer.skipTo(this.engine.clock.get(now));
            if ((buffer.getSize() == 0) && !this.engine.audioDrained) this.engine.onAudioRanOut(now);
            this.engine.advance(now);
        }
        return WITHOUT_OUTPUT_INTERVAL_NANOS;
    }

    /**
     * Frees the audio output. It gets created again as soon as it's needed.
     */
    void releaseOutput() {
        this.queued = false;
        this.outputReady = false;
        this.outputPlaying = false;
        try {
            this.output.release();
        } catch (RuntimeException | LinkageError ex) {
            LOGGER.error("[FANCYMENU] Failed to free the audio output of a video.", ex);
        }
    }

}

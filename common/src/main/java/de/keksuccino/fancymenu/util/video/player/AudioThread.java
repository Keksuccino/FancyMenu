package de.keksuccino.fancymenu.util.video.player;

import de.keksuccino.fancymenu.util.threading.FancyMenuThreads;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

/**
 * The thread that fills the audio outputs of all playing videos. It's independent of the render thread and of the threads that decode, so the sound goes on when one of them
 * is busy. Paused videos don't need it, and it ends when no video played for a while.
 */
final class AudioThread {

    private static final Logger LOGGER = LogManager.getLogger();

    static final AudioThread INSTANCE = new AudioThread();

    private static final long KEEP_ALIVE_NANOS = 5_000_000_000L;

    /** When the feeders want to get called the next time. Guarded by this object. */
    private final Map<AudioFeeder, Long> deadlines = new LinkedHashMap<>();
    private boolean running;
    /** Gets held while a feeder works with its audio output, so the outputs can't change in the middle of it. */
    private final Object outputLock = new Object();
    /** All feeders that have an audio output, also the ones of paused videos. Guarded by the output lock. */
    private final Set<AudioFeeder> feedersWithOutput = new LinkedHashSet<>();

    private AudioThread() {
    }

    /**
     * Calls the feeder as soon as possible.
     */
    synchronized void wake(@NotNull AudioFeeder feeder) {
        this.deadlines.put(feeder, System.nanoTime());
        if (!this.running) {
            FancyMenuThreads.startDaemonThread(this::run, "VideoAudio");
            this.running = true;
        }
        this.notifyAll();
    }

    /**
     * Frees the audio outputs of all videos and waits until none of them is in use anymore. They get created again when the audio goes on.
     */
    void releaseOutputs() {
        synchronized (this.outputLock) {
            for (AudioFeeder feeder : this.feedersWithOutput) feeder.releaseOutput();
            this.feedersWithOutput.clear();
        }
    }

    private void run() {
        // The sound card can't wait
        Thread.currentThread().setPriority(Thread.MAX_PRIORITY);
        AudioFeeder feeder;
        while ((feeder = this.awaitNext()) != null) {
            long wait = this.service(feeder);
            if (wait == AudioFeeder.WAIT_FOR_CHANGE) continue;
            synchronized (this) {
                // If something woke up the feeder in the meantime, it's in there again already
                this.deadlines.putIfAbsent(feeder, System.nanoTime() + wait);
            }
        }
    }

    private long service(@NotNull AudioFeeder feeder) {
        synchronized (this.outputLock) {
            try {
                return feeder.service();
            } catch (Throwable ex) {
                LOGGER.error("[FANCYMENU] Failed to update the audio of a video.", ex);
                return AudioFeeder.WAIT_FOR_CHANGE;
            } finally {
                if (feeder.hasOutput()) {
                    this.feedersWithOutput.add(feeder);
                } else {
                    this.feedersWithOutput.remove(feeder);
                }
            }
        }
    }

    /**
     * Waits until the next feeder has to get called and takes it out of the map.
     *
     * @return NULL if the thread should end, because there was nothing to do for a long time.
     */
    @Nullable
    private synchronized AudioFeeder awaitNext() {
        long idleSince = System.nanoTime();
        while (true) {
            long now = System.nanoTime();
            long wait = KEEP_ALIVE_NANOS - (now - idleSince);
            if (this.deadlines.isEmpty() && (wait <= 0L)) {
                this.running = false;
                return null;
            }
            for (Map.Entry<AudioFeeder, Long> entry : this.deadlines.entrySet()) {
                AudioFeeder feeder = entry.getKey();
                long left = entry.getValue() - now;
                if (left <= 0L) {
                    this.deadlines.remove(feeder);
                    return feeder;
                }
                wait = Math.min(wait, left);
            }
            try {
                this.wait(Math.max(1L, wait / 1_000_000L));
            } catch (InterruptedException ex) {
                // Nobody interrupts this thread on purpose, and the sound of all videos depends on it
                LOGGER.warn("[FANCYMENU] The audio thread of the videos got interrupted.", ex);
            }
        }
    }

}

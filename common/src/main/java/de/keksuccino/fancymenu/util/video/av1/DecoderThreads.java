package de.keksuccino.fancymenu.util.video.av1;

import org.jetbrains.annotations.NotNull;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.Condition;
import java.util.concurrent.locks.ReentrantLock;

/**
 * The worker threads that all video decoders share, so several videos at the same time don't start more threads than the computer has cores. The threads start with the first
 * decoder and end a few seconds after the last one got closed. They sleep while there is nothing to do.
 */
final class DecoderThreads {

    /** System property for the number of threads, for testing. */
    private static final String THREADS_PROPERTY = "fancymenu.video.threads";
    private static final int MAX_THREADS = 8;
    private static final long IDLE_SECONDS = 10L;

    static final DecoderThreads INSTANCE = new DecoderThreads();

    /** Guards the state of all decoders and their jobs. It's only held for picking and finishing tasks, never while working on them. */
    final ReentrantLock lock = new ReentrantLock();
    private final Condition workAvailable = this.lock.newCondition();
    /** Gets signaled when a frame or an output picture is complete. */
    final Condition completed = this.lock.newCondition();
    private final List<Av1Decoder> decoders = new ArrayList<>();
    private final int maxThreads = Math.max(1, Integer.getInteger(THREADS_PROPERTY, Math.min(MAX_THREADS, Runtime.getRuntime().availableProcessors() - 1)));
    private int threads;
    /** The decoder that gets asked for work first, so all of them get their turn. */
    private int nextDecoder;
    /** Number of sleeping threads. Threads that make progress read it without the lock, so waking nobody up costs nothing. */
    private volatile int idleThreads;

    private DecoderThreads() {
    }

    int getMaxThreads() {
        return this.maxThreads;
    }

    void add(@NotNull Av1Decoder decoder) {
        this.lock.lock();
        try {
            // Without enough memory this fails. Then the decoder doesn't get added, and only threads that really run count
            while (this.threads < this.maxThreads) {
                new DecoderWorker(this, this.threads + 1).start();
                this.threads++;
            }
            this.decoders.add(decoder);
        } finally {
            this.lock.unlock();
        }
    }

    void remove(@NotNull Av1Decoder decoder) {
        this.lock.lock();
        try {
            this.decoders.remove(decoder);
        } finally {
            this.lock.unlock();
        }
    }

    boolean hasOtherDecoders(@NotNull Av1Decoder decoder) {
        this.lock.lock();
        try {
            return this.decoders.size() > (this.decoders.contains(decoder) ? 1 : 0);
        } finally {
            this.lock.unlock();
        }
    }

    /**
     * The loop of the worker threads.
     */
    void work(@NotNull DecoderWorker worker) {
        this.lock.lock();
        try {
            while (this.waitForTask(worker)) {
                // There could be more to do. Every woken thread does the same, so all of them wake up one after another as long as there is enough work.
                if (this.idleThreads > 0) this.workAvailable.signal();
                this.lock.unlock();
                try {
                    worker.runTask();
                } finally {
                    this.lock.lock();
                }
            }
        } finally {
            this.threads--;
            this.lock.unlock();
        }
    }

    /**
     * @return False if there was no video for a while, so the thread isn't needed anymore.
     */
    private boolean waitForTask(DecoderWorker worker) {
        while (!this.pick(worker)) {
            this.idleThreads++;
            try {
                // Running tasks publish their progress first and look for idle threads afterwards. So a thread has to look for tasks once more after it counts as idle, because
                // nobody wakes it up for progress that happened right before.
                if (this.pick(worker)) return true;
                if (!this.workAvailable.await(IDLE_SECONDS, TimeUnit.SECONDS) && this.decoders.isEmpty()) return false;
            } catch (InterruptedException ignored) {
                // Nobody has a reason to interrupt these threads
            } finally {
                this.idleThreads--;
            }
        }
        return true;
    }

    private boolean pick(DecoderWorker worker) {
        int count = this.decoders.size();
        for (int i = 0; i < count; i++) {
            int index = (this.nextDecoder + i) % count;
            if (this.decoders.get(index).pick(worker)) {
                this.nextDecoder = (index + 1) % count;
                return true;
            }
        }
        return false;
    }

    /**
     * Wakes up a sleeping thread, if there is one, because something changed that other tasks may have waited for.
     */
    void signalWork() {
        if (this.idleThreads == 0) return;
        this.lock.lock();
        try {
            this.workAvailable.signal();
        } finally {
            this.lock.unlock();
        }
    }

}

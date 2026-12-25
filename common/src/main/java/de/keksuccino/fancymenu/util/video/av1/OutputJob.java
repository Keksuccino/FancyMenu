package de.keksuccino.fancymenu.util.video.av1;

import de.keksuccino.fancymenu.util.video.av1.frame.Av1Frame;
import de.keksuccino.fancymenu.util.video.av1.grain.FilmGrainSynthesizer;
import de.keksuccino.fancymenu.util.video.av1.header.FilmGrainParams;
import de.keksuccino.fancymenu.util.video.av1.header.FrameHeader;
import de.keksuccino.fancymenu.util.video.av1.header.SequenceHeader;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.ArrayDeque;

/**
 * A picture that gets shown. It waits until its frame is decoded and adds film grain to a copy of it if the video has some. All fields are guarded by the lock of the threads.
 */
final class OutputJob extends DecoderJob {

    private static final int PREPARE = 0;
    private static final int APPLY = 1;
    /** How many rows with a height of 32 pixels a task does. */
    private static final int ROWS_PER_TASK = 4;

    @NotNull
    private final Av1Decoder decoder;
    @NotNull
    private final Av1Frame frame;
    @NotNull
    private final SequenceHeader sequence;
    private final int width;
    private final int height;
    private final long timestamp;
    /** NULL if the picture has no film grain. */
    @Nullable
    private final FilmGrainParams grain;
    /** Unused synthesizers, shared by all pictures of a decoder. */
    @NotNull
    private final ArrayDeque<FilmGrainSynthesizer> synthesizers;
    @Nullable
    private FilmGrainSynthesizer synthesizer;
    @Nullable
    private Av1Frame grainFrame;
    private boolean preparing;
    private boolean prepared;
    private int nextRow;
    private int runningTasks;
    private boolean failed;
    private boolean cancelled;

    /**
     * Takes over one reference to the frame.
     */
    OutputJob(@NotNull Av1Decoder decoder, @NotNull Av1Frame frame, @NotNull FrameHeader frameHeader, @NotNull FilmGrainParams grain, long timestamp, @NotNull ArrayDeque<FilmGrainSynthesizer> synthesizers) {
        this.decoder = decoder;
        this.frame = frame;
        this.sequence = frameHeader.sequence;
        this.width = frameHeader.upscaledWidth;
        this.height = frameHeader.frameHeight;
        this.timestamp = timestamp;
        this.grain = (this.sequence.filmGrainParamsPresent && grain.applyGrain) ? grain : null;
        this.synthesizers = synthesizers;
    }

    private int getRows() {
        return (this.height + 31) >> 5;
    }

    boolean isFailed() {
        return this.failed || this.frame.failed;
    }

    boolean isComplete() {
        if (!this.frame.isFinished()) return false;
        return this.isFailed() || (this.grain == null) || (this.prepared && (this.nextRow >= this.getRows()) && (this.runningTasks == 0));
    }

    /**
     * Gives the worker a part of the film grain if there is something to do.
     */
    boolean pick(@NotNull DecoderWorker worker) {
        if ((this.grain == null) || !this.frame.isFinished() || this.isFailed()) return false;
        if (!this.prepared) {
            if (this.preparing) return false;
            this.preparing = true;
            this.synthesizer = this.synthesizers.pollFirst();
            worker.assign(this, PREPARE, 0);
        } else {
            if (this.nextRow >= this.getRows()) return false;
            worker.assign(this, APPLY, this.nextRow);
            this.nextRow += ROWS_PER_TASK;
        }
        this.runningTasks++;
        return true;
    }

    @Override
    void run(@NotNull DecoderWorker worker, int task, int index) {
        Throwable error = null;
        try {
            if (task == PREPARE) {
                if (this.synthesizer == null) this.synthesizer = new FilmGrainSynthesizer();
                this.grainFrame = this.decoder.getFramePool().acquireLike(this.frame);
                this.synthesizer.prepare(this.grain, this.sequence.monoChrome, this.sequence.matrixCoefficients == 0);
            } else {
                this.synthesizer.apply(this.frame, this.grainFrame, this.width, this.height, index, Math.min(this.getRows(), index + ROWS_PER_TASK));
            }
        } catch (Throwable ex) {
            error = ex;
        }
        DecoderThreads threads = this.decoder.getThreads();
        threads.lock.lock();
        try {
            this.runningTasks--;
            if (error != null) {
                if (!this.failed) this.decoder.reportError(error);
                this.failed = true;
            } else if (task == PREPARE) {
                this.prepared = true;
            }
            if (this.isComplete()) threads.completed.signalAll();
            if (this.cancelled && (this.runningTasks == 0)) this.releaseAll();
        } finally {
            threads.lock.unlock();
        }
    }

    /**
     * Turns the complete job into the picture for the user of the decoder.
     */
    @NotNull
    DecodedPicture toPicture() {
        Av1Frame shown = this.frame;
        if (this.grainFrame != null) {
            shown = this.grainFrame;
            this.grainFrame = null;
            this.frame.release();
        }
        this.releaseSynthesizer();
        return new DecodedPicture(shown, this.width, this.height, this.timestamp, this.sequence);
    }

    /**
     * Throws the picture away, right now or once its last running task is done.
     */
    void cancel() {
        this.cancelled = true;
        this.failed = true;
        if (this.runningTasks == 0) this.releaseAll();
    }

    private void releaseAll() {
        this.releaseSynthesizer();
        if (this.grainFrame != null) this.grainFrame.release();
        this.grainFrame = null;
        this.frame.release();
    }

    private void releaseSynthesizer() {
        if (this.synthesizer != null) this.synthesizers.addFirst(this.synthesizer);
        this.synthesizer = null;
    }

}

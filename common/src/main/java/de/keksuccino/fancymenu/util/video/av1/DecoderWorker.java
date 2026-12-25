package de.keksuccino.fancymenu.util.video.av1;

import de.keksuccino.fancymenu.util.video.av1.filter.CdefFilter;
import de.keksuccino.fancymenu.util.video.av1.filter.DeblockFilter;
import de.keksuccino.fancymenu.util.video.av1.filter.LoopRestoration;
import de.keksuccino.fancymenu.util.video.av1.filter.SuperResolution;
import de.keksuccino.fancymenu.util.video.av1.parse.TileParser;
import de.keksuccino.fancymenu.util.video.av1.recon.ReconstructionContext;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * A thread that decodes video, with the scratch objects for all kinds of tasks. See {@link DecoderThreads}.
 */
final class DecoderWorker extends Thread {

    @NotNull
    private final DecoderThreads threads;
    final ReconstructionContext reconstruction = new ReconstructionContext();
    final TileParser parser = new TileParser();
    final DeblockFilter deblock = new DeblockFilter();
    final CdefFilter cdef = new CdefFilter();
    final SuperResolution superResolution = new SuperResolution();
    final LoopRestoration restoration = new LoopRestoration();

    @Nullable
    private DecoderJob job;
    private int task;
    private int index;

    DecoderWorker(@NotNull DecoderThreads threads, int number) {
        super("FancyMenu-VideoDecoder-" + number);
        this.threads = threads;
        this.setDaemon(true);
        // The game should win when there aren't enough cores
        this.setPriority(Thread.NORM_PRIORITY - 1);
    }

    /**
     * Sets the task that the thread runs next.
     */
    void assign(@NotNull DecoderJob job, int task, int index) {
        this.job = job;
        this.task = task;
        this.index = index;
    }

    void runTask() {
        DecoderJob job = this.job;
        this.job = null;
        if (job != null) job.run(this, this.task, this.index);
        this.reconstruction.clearFrame();
    }

    @Override
    public void run() {
        this.threads.work(this);
    }

}

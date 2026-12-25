package de.keksuccino.fancymenu.util.video.av1;

import de.keksuccino.fancymenu.util.video.VideoFormatException;
import de.keksuccino.fancymenu.util.video.av1.frame.Av1Frame;
import de.keksuccino.fancymenu.util.video.av1.frame.Av1FramePool;
import de.keksuccino.fancymenu.util.video.av1.grain.FilmGrainSynthesizer;
import de.keksuccino.fancymenu.util.video.av1.header.FrameHeader;
import de.keksuccino.fancymenu.util.video.av1.header.FrameHeaderParser;
import de.keksuccino.fancymenu.util.video.av1.header.MissingReferenceException;
import de.keksuccino.fancymenu.util.video.av1.header.ObuParser;
import de.keksuccino.fancymenu.util.video.av1.header.SequenceHeader;
import de.keksuccino.fancymenu.util.video.av1.header.SequenceHeaderParser;
import de.keksuccino.fancymenu.util.video.av1.header.TileGroupHeader;
import de.keksuccino.fancymenu.util.video.av1.parse.RowCommands;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.io.Closeable;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * Decodes AV1 video (Main profile, 8-bit) in pure Java. The work happens on worker threads that all decoders share, so several frames get decoded at the same time.<br>
 * A decoder has to be used by one thread at a time. Only {@link #close()} can get called by any thread.
 */
public final class Av1Decoder implements Closeable {

    private static final int ALL_SLOTS = 0xFF;
    /**
     * Only this many of the next pictures get their film grain ahead of time, because every one of them needs its own frame then. A few bytes of data can show the same frame
     * thousands of times.
     */
    private static final int MAX_PREPARED_OUTPUTS = 4;
    /** Far more pictures than any player lets wait. Without a limit, they would need a lot more memory than the few bytes of data that show the same frame again and again. */
    private static final int MAX_PENDING_PICTURES = 1000;

    @NotNull
    private final DecoderThreads threads = DecoderThreads.INSTANCE;
    @NotNull
    private final Av1FramePool framePool = new Av1FramePool();
    /** More frames at once keep more threads busy, but every one of them needs several megabytes of memory. */
    private final int maxActiveJobs = Math.min(4, 1 + (this.threads.getMaxThreads() + 1) / 2);

    // Only used by the thread that uses the decoder
    private final FrameHeaderParser headerParser = new FrameHeaderParser();
    private final TileGroupHeader tileGroup = new TileGroupHeader();
    @Nullable
    private SequenceHeader sequence;
    /** The reference slots. */
    private final Av1Frame[] slots = new Av1Frame[Av1Constants.NUM_REF_FRAMES];
    private final FrameHeader[] slotHeaders = new FrameHeader[Av1Constants.NUM_REF_FRAMES];
    /**
     * If the decoder didn't see a complete start of the video yet, because it just started, moved to another position or found broken data. Frames whose reference frames are
     * missing get dropped then.
     */
    private boolean starting = true;
    /** The header of the frame whose tile groups come next, NULL if there is none. */
    @Nullable
    private FrameHeader currentHeader;
    /** The job for {@link #currentHeader}, NULL if the frame gets dropped. */
    @Nullable
    private FrameJob currentJob;
    private int currentTiles;
    @NotNull
    private volatile Degradation degradation = Degradation.NONE;
    private volatile boolean closed;

    // Guarded by the lock of the threads
    /** The frames that get decoded, in decoding order. */
    private final List<FrameJob> activeJobs = new ArrayList<>();
    private final ArrayDeque<FrameJob> unusedJobs = new ArrayDeque<>();
    private final ArrayDeque<RowCommands> commandPool = new ArrayDeque<>();
    private final ArrayDeque<FilmGrainSynthesizer> synthesizers = new ArrayDeque<>();
    /** The pictures that didn't get returned yet, in the order of the video. */
    private final ArrayDeque<OutputJob> outputs = new ArrayDeque<>();
    @Nullable
    private Throwable error;

    public Av1Decoder() {
        this(null);
    }

    /**
     * @param sequence The sequence header from the codec private data of the video file, see {@link SequenceHeaderParser#parseCodecPrivate(byte[])}. WebM files may leave out sequence
     *                 headers in the video data that are the same as this one.
     */
    public Av1Decoder(@Nullable SequenceHeader sequence) {
        this.sequence = sequence;
        this.threads.add(this);
    }

    /**
     * Starts to decode one temporal unit (the data of one video packet). Waits while too many frames are in the works already.<br>
     * Finished pictures keep their memory until they get picked up with {@link #poll()} or {@link #await(long)}, so don't submit much more data while pictures are waiting.
     *
     * @param data Must not get changed anymore, because worker threads read it later.
     * @param timestamp Gets passed on to the pictures of the packet.
     * @throws VideoFormatException If the video isn't supported or broken. Worker threads find some problems later, so the exception can also belong to older data. The new data gets
     *                              decoded anyway then. There are no pictures of broken frames and the ones that need them, so it can take until the next key frame until
     *                              there are pictures again.
     */
    public void submit(byte @NotNull [] data, int offset, int size, long timestamp) throws VideoFormatException {
        if (this.closed) return;
        VideoFormatException olderProblem = this.takePendingProblem();
        try {
            this.readObus(data, offset, size, timestamp);
        } catch (VideoFormatException ex) {
            this.restart();
            // Closing drops frames, so the ones after them can miss their references
            if (!this.closed) throw ex;
        } catch (RuntimeException ex) {
            this.restart();
            if (this.closed) return;
            VideoFormatException wrapped = new VideoFormatException(VideoFormatException.Problem.BROKEN_DATA, "AV1 data is invalid");
            wrapped.initCause(ex);
            throw wrapped;
        }
        // Frames that need the broken one fail on their own, so there is no reason to restart because of it. All others are fine, like a key frame that came in the meantime
        if (olderProblem != null) throw olderProblem;
    }

    private void readObus(byte[] data, int offset, int size, long timestamp) throws VideoFormatException {
        ObuParser obus = new ObuParser(data, offset, size);
        LayerSelection layers = new LayerSelection();
        try {
            while (obus.next((this.sequence != null) ? this.sequence.operatingPointIdc[0] : 0)) {
                int position = obus.getPayloadOffset();
                int length = obus.getPayloadSize();
                switch (obus.getType()) {
                    // Packets have one temporal unit and no delimiter most of the time, but nothing forbids more of them
                    case ObuParser.OBU_TEMPORAL_DELIMITER -> layers.finishTemporalUnit();
                    case ObuParser.OBU_SEQUENCE_HEADER -> this.setSequence(SequenceHeaderParser.parse(data, position, length));
                    case ObuParser.OBU_FRAME_HEADER, ObuParser.OBU_FRAME -> {
                        // A frame header can get repeated before the last tile group of its frame
                        if (this.currentHeader != null) continue;
                        this.readFrameHeader(data, position, length, obus, timestamp, layers);
                        if (obus.getType() == ObuParser.OBU_FRAME) this.readTileGroup(data, this.headerParser.getEndOffset(), position + length, timestamp, layers);
                    }
                    case ObuParser.OBU_TILE_GROUP -> this.readTileGroup(data, position, position + length, timestamp, layers);
                    default -> {
                    }
                }
            }
            if (this.currentHeader != null) throw new VideoFormatException(VideoFormatException.Problem.BROKEN_DATA, "AV1 frame has missing tiles");
        } finally {
            layers.finishTemporalUnit();
        }
    }

    private void setSequence(SequenceHeader sequence) {
        if ((this.sequence != null) && this.sequence.isSameSequence(sequence)) return;
        // Another coded video sequence starts, which has to begin with a key frame
        this.sequence = sequence;
        this.framePool.startSequence();
        this.clearSlots(ALL_SLOTS);
        this.starting = true;
    }

    private void readFrameHeader(byte[] data, int position, int length, ObuParser obus, long timestamp, LayerSelection layers) throws VideoFormatException {
        SequenceHeader sequence = this.sequence;
        if (sequence == null) throw new VideoFormatException(VideoFormatException.Problem.BROKEN_DATA, "AV1 sequence header is missing");
        if (this.getPendingPictures() >= MAX_PENDING_PICTURES) throw new VideoFormatException(VideoFormatException.Problem.BROKEN_DATA, "AV1 data has too many pictures");
        FrameHeader header;
        try {
            header = this.headerParser.parse(data, position, length, sequence, this.slotHeaders, obus.getTemporalId(), obus.getSpatialId());
        } catch (MissingReferenceException ex) {
            if (!this.starting) throw ex;
            // The frame belongs to the part of the video before this position. The frames it would have replaced can't get used by later frames anymore.
            this.clearSlots(ex.getRefreshFrameFlags());
            return;
        }
        if (header.showExistingFrame) {
            this.showExistingFrame(header, timestamp, layers);
            return;
        }
        this.currentHeader = header;
        this.currentTiles = 0;
        this.currentJob = null;
        boolean unusedFrame = header.refreshFrameFlags == 0;
        if (unusedFrame && (this.degradation == Degradation.SKIP_FRAMES)) return;
        Av1Frame[] references = new Av1Frame[Av1Constants.TOTAL_REFS_PER_FRAME];
        if (!header.frameIsIntra) {
            for (int i = 0; i < Av1Constants.REFS_PER_FRAME; i++) {
                references[i + 1] = this.slots[header.refFrameIdx[i]];
            }
        }
        FrameJob job = this.takeJob();
        if (job == null) return;
        for (Av1Frame reference : references) {
            if (reference != null) reference.retain();
        }
        Av1Frame picture = this.framePool.acquire(header.upscaledWidth, header.frameHeight, sequence.numPlanes);
        picture.header = header;
        job.start(header, picture, references, unusedFrame && (this.degradation == Degradation.SKIP_FILTERS));
        this.currentJob = job;
    }

    /**
     * Waits until there is room for another frame.
     *
     * @return NULL if the decoder got closed.
     */
    @Nullable
    private FrameJob takeJob() {
        this.threads.lock.lock();
        try {
            this.removeCompleteJobs();
            while (!this.closed && (this.activeJobs.size() >= this.maxActiveJobs)) {
                this.threads.completed.awaitUninterruptibly();
                this.removeCompleteJobs();
            }
            if (this.closed) return null;
            FrameJob job = this.unusedJobs.pollFirst();
            return (job != null) ? job : new FrameJob(this, this.commandPool);
        } finally {
            this.threads.lock.unlock();
        }
    }

    private void removeCompleteJobs() {
        this.activeJobs.removeIf(job -> {
            if (!job.isComplete()) return false;
            this.unusedJobs.addFirst(job);
            return true;
        });
    }

    private void readTileGroup(byte[] data, int position, int end, long timestamp, LayerSelection layers) throws VideoFormatException {
        FrameHeader header = this.currentHeader;
        if (header == null) return;
        this.tileGroup.parse(data, position, end - position, header, this.currentTiles);
        this.currentTiles = this.tileGroup.tgEnd + 1;
        if (this.currentJob != null) this.currentJob.setTiles(data, this.tileGroup);
        if (this.currentTiles < (header.tileCols * header.tileRows)) return;
        FrameJob job = this.currentJob;
        this.currentHeader = null;
        this.currentJob = null;
        if (job != null) this.startJob(job, header, timestamp, layers);
    }

    /**
     * Hands a complete frame to the worker threads, updates the reference slots (section 7.20 of the specification) and shows the frame.
     */
    private void startJob(FrameJob job, FrameHeader header, long timestamp, LayerSelection layers) {
        Av1Frame picture = job.frame.picture;
        if (header.showFrame) layers.select(new OutputJob(this, picture.retain(), header, header.filmGrain, timestamp, this.synthesizers));
        this.updateSlots(header.refreshFrameFlags, picture, header);
        if ((header.frameType == Av1Constants.KEY_FRAME) && header.showFrame) this.starting = false;
        this.threads.lock.lock();
        try {
            this.activeJobs.add(job);
        } finally {
            this.threads.lock.unlock();
        }
        this.threads.signalWork();
    }

    private void showExistingFrame(FrameHeader header, long timestamp, LayerSelection layers) {
        Av1Frame frame = this.slots[header.frameToShowMapIdx];
        FrameHeader frameHeader = this.slotHeaders[header.frameToShowMapIdx];
        layers.select(new OutputJob(this, frame.retain(), frameHeader, header.filmGrain, timestamp, this.synthesizers));
        if (frameHeader.frameType == Av1Constants.KEY_FRAME) {
            this.updateSlots(ALL_SLOTS, frame, frameHeader);
            this.starting = false;
        }
    }

    private void updateSlots(int slots, Av1Frame frame, FrameHeader header) {
        for (int i = 0; i < this.slots.length; i++) {
            if ((slots & (1 << i)) == 0) continue;
            frame.retain();
            if (this.slots[i] != null) this.slots[i].release();
            this.slots[i] = frame;
            this.slotHeaders[i] = header;
        }
    }

    private void clearSlots(int slots) {
        for (int i = 0; i < this.slots.length; i++) {
            if ((slots & (1 << i)) == 0) continue;
            if (this.slots[i] != null) this.slots[i].release();
            this.slots[i] = null;
            this.slotHeaders[i] = null;
        }
    }

    private void addOutput(@Nullable OutputJob output) {
        if (output == null) return;
        this.threads.lock.lock();
        try {
            if (this.closed) {
                output.cancel();
                return;
            }
            this.outputs.addLast(output);
        } finally {
            this.threads.lock.unlock();
        }
        this.threads.signalWork();
    }

    /**
     * Returns the next picture in the order of the video if it's finished, otherwise NULL.
     */
    @Nullable
    public DecodedPicture poll() {
        this.threads.lock.lock();
        try {
            return this.pollLocked();
        } finally {
            this.threads.lock.unlock();
        }
    }

    @Nullable
    private DecodedPicture pollLocked() {
        while (!this.outputs.isEmpty() && this.outputs.peekFirst().isComplete()) {
            OutputJob output = this.outputs.removeFirst();
            // Another picture can get its film grain now
            this.threads.signalWork();
            if (!output.isFailed()) return output.toPicture();
            output.cancel();
        }
        return null;
    }

    /**
     * Waits until the next picture is finished.
     *
     * @return NULL if there is no picture left that the decoder works on, or if the time is over.
     */
    @Nullable
    public DecodedPicture await(long timeoutMillis) throws InterruptedException {
        long nanos = TimeUnit.MILLISECONDS.toNanos(timeoutMillis);
        this.threads.lock.lock();
        try {
            while (true) {
                DecodedPicture picture = this.pollLocked();
                if ((picture != null) || this.outputs.isEmpty() || (nanos <= 0L)) return picture;
                nanos = this.threads.completed.awaitNanos(nanos);
            }
        } finally {
            this.threads.lock.unlock();
        }
    }

    /**
     * How many submitted pictures didn't get returned yet.
     */
    public int getPendingPictures() {
        this.threads.lock.lock();
        try {
            return this.outputs.size();
        } finally {
            this.threads.lock.unlock();
        }
    }

    /**
     * Throws all frames away, to go on at another position of the video. The next data has to start with a key frame.
     */
    public void reset() {
        this.restart();
        this.threads.lock.lock();
        try {
            for (OutputJob output : this.outputs) {
                output.cancel();
            }
            this.outputs.clear();
            for (FrameJob job : this.activeJobs) {
                job.cancel();
            }
            this.error = null;
        } finally {
            this.threads.lock.unlock();
        }
    }

    /**
     * Forgets all reference frames, so decoding can start again at the next key frame. Frames that already get decoded and pictures that wait for getting returned stay.
     */
    private void restart() {
        this.clearSlots(ALL_SLOTS);
        this.starting = true;
        this.currentHeader = null;
        FrameJob job = this.currentJob;
        this.currentJob = null;
        if (job == null) return;
        this.threads.lock.lock();
        try {
            job.cancel();
            this.unusedJobs.addFirst(job);
        } finally {
            this.threads.lock.unlock();
        }
    }

    /**
     * How much quality the decoder may give up when the computer is too slow for the video. Only frames that no other frame uses as reference get worse or left out, so
     * errors never add up.
     */
    public void setDegradation(@NotNull Degradation degradation) {
        this.degradation = degradation;
    }

    @Override
    public void close() {
        this.threads.remove(this);
        this.threads.lock.lock();
        try {
            if (this.closed) return;
            this.closed = true;
            for (OutputJob output : this.outputs) {
                output.cancel();
            }
            this.outputs.clear();
            for (FrameJob job : this.activeJobs) {
                job.cancel();
            }
            // Wakes up the thread that uses the decoder. The frames in the slots belong to that thread, they just get garbage collected together with the decoder.
            this.threads.completed.signalAll();
        } finally {
            this.threads.lock.unlock();
        }
        this.framePool.close();
    }

    // For the jobs and threads

    @NotNull
    DecoderThreads getThreads() {
        return this.threads;
    }

    @NotNull
    Av1FramePool getFramePool() {
        return this.framePool;
    }

    /**
     * Gives the worker the most important task that can start now. Gets called with the lock.
     */
    boolean pick(@NotNull DecoderWorker worker) {
        int count = 0;
        for (OutputJob output : this.outputs) {
            if (output.pick(worker)) return true;
            if (++count == MAX_PREPARED_OUTPUTS) break;
        }
        // Parsing depends on the frame before most of the time, so it can't be split between many threads. It should never wait for a free thread, but one thread is enough.
        if (!this.isParsing() && this.pickParsing(worker)) return true;
        for (FrameJob job : this.activeJobs) {
            if (job.pickPixels(worker)) return true;
        }
        return this.pickParsing(worker);
    }

    private boolean isParsing() {
        for (FrameJob job : this.activeJobs) {
            if (job.isParsing()) return true;
        }
        return false;
    }

    private boolean pickParsing(DecoderWorker worker) {
        for (FrameJob job : this.activeJobs) {
            if (job.pickParsing(worker)) return true;
        }
        return false;
    }

    /**
     * Remembers the first problem of a worker thread. The thread that uses the decoder gets it with the next data.
     */
    void reportError(@NotNull Throwable error) {
        this.threads.lock.lock();
        try {
            if (this.error == null) this.error = error;
        } finally {
            this.threads.lock.unlock();
        }
    }

    @Nullable
    private VideoFormatException takePendingProblem() {
        Throwable error;
        this.threads.lock.lock();
        try {
            error = this.error;
            this.error = null;
        } finally {
            this.threads.lock.unlock();
        }
        if (error == null) return null;
        VideoFormatException exception = new VideoFormatException(VideoFormatException.Problem.BROKEN_DATA, "AV1 frame is broken");
        exception.initCause(error);
        return exception;
    }

    public enum Degradation {

        /** Decode everything exactly like the specification says. */
        NONE,
        /** Leave out CDEF and loop restoration for frames that aren't used as reference. */
        SKIP_FILTERS,
        /** Don't decode frames that aren't used as reference at all. They don't get returned as pictures then. */
        SKIP_FRAMES

    }

    /**
     * Videos with several spatial layers have one picture per layer in every temporal unit. Only the one of the highest layer gets shown (section 7.18.1 of the specification).
     */
    private final class LayerSelection {

        @Nullable
        private OutputJob output;

        private void select(OutputJob output) {
            boolean hasLayers = (Av1Decoder.this.sequence.operatingPointIdc[0] >> 9) != 0;
            if (hasLayers && (this.output != null)) {
                this.output.cancel();
            } else {
                Av1Decoder.this.addOutput(this.output);
            }
            this.output = output;
        }

        private void finishTemporalUnit() {
            Av1Decoder.this.addOutput(this.output);
            this.output = null;
        }

    }

}

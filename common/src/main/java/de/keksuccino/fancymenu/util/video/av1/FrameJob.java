package de.keksuccino.fancymenu.util.video.av1;

import de.keksuccino.fancymenu.util.video.av1.frame.Av1Frame;
import de.keksuccino.fancymenu.util.video.av1.frame.DecodingFrame;
import de.keksuccino.fancymenu.util.video.av1.header.FrameHeader;
import de.keksuccino.fancymenu.util.video.av1.header.TileGroupHeader;
import de.keksuccino.fancymenu.util.video.av1.parse.RowCommands;
import de.keksuccino.fancymenu.util.video.av1.parse.TileParser;
import de.keksuccino.fancymenu.util.video.av1.recon.ReconstructionContext;
import de.keksuccino.fancymenu.util.video.av1.recon.SuperblockReconstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.concurrent.atomic.AtomicIntegerArray;

/**
 * A frame that gets decoded, split into tasks for the {@link DecoderThreads}. {@link DecodingFrame} describes the steps.<br><br>
 *
 * All fields are guarded by the lock of the threads, except for the progress counters, which tasks publish while they run. A task never waits for another one: the row of a
 * reconstruction task that can't go on gets paused, and the thread looks for something else to do. That way threads can't block each other, no matter how many there are.
 */
final class FrameJob extends DecoderJob {

    /** Kinds of tasks. */
    private static final int PREPARE = 0;
    private static final int PARSE_TILE = 1;
    private static final int RECONSTRUCT_ROW = 2;
    private static final int DEBLOCK_ROW = 3;
    private static final int FILTER_STRIPE = 4;
    private static final int PROJECT_MOTION_FIELD = 5;

    private static final int ROW_WAITING = 0;
    private static final int ROW_RUNNING = 1;
    private static final int ROW_DONE = 2;

    /** A paused row only goes on once the row above is this many more superblocks ahead than necessary, so rows don't get paused over and over again. */
    private static final int RESUME_MARGIN = 2;
    /** How often a row checks if it can go on before it gets paused. That's only a few microseconds. */
    private static final int SPINS = 200;

    @NotNull
    private final Av1Decoder decoder;
    @NotNull
    private final DecoderThreads threads;
    /** Unused command buffers, shared by all jobs of a decoder. */
    @NotNull
    private final ArrayDeque<RowCommands> commandPool;
    final DecodingFrame frame = new DecodingFrame();
    private FrameHeader header;
    private Av1Frame picture;
    private boolean skipFilters;

    // Tiles
    private byte[][] tileData = new byte[1][];
    private int[] tileOffsets = new int[1];
    private int[] tileSizes = new int[1];
    private int tiles;
    private int nextTile;
    private int parsedTiles;
    private boolean preparing;
    private boolean prepared;
    /** If the motion field still has to get projected. The parser would do that on its own, but it's faster when another thread is ahead of it. */
    private boolean motionFieldNeeded;
    /** Number of parsed superblock rows per tile. */
    private AtomicIntegerArray parsedRows = new AtomicIntegerArray(1);
    /** The command buffers of all superblock rows, at {@code row * tile columns + tile column}. The parser sets them before it publishes the row. */
    private RowCommands[] commands = new RowCommands[1];

    // Superblock rows
    private int columns;
    private int rows;
    /** How many superblocks a row has to stay behind the row above. */
    private int columnLag;
    private int[] rowStates = new int[1];
    private int firstOpenRow;
    /** Number of reconstructed superblocks per row. */
    private AtomicIntegerArray columnsDone = new AtomicIntegerArray(1);
    /** For paused rows, how many superblocks the row above needs until the row can go on, otherwise 0. */
    private AtomicIntegerArray resumeAt = new AtomicIntegerArray(1);
    private int nextDeblockRow;
    private boolean deblocking;

    // Stripes
    private int readyStripes;
    private int nextStripe;
    private int doneStripes;
    private boolean[] stripeDone = new boolean[1];

    private int runningTasks;
    private boolean failed;
    private boolean complete;

    FrameJob(@NotNull Av1Decoder decoder, @NotNull ArrayDeque<RowCommands> commandPool) {
        this.decoder = decoder;
        this.threads = decoder.getThreads();
        this.commandPool = commandPool;
    }

    /**
     * Sets the job up for a new frame. The job takes over one reference to the picture and to every reference frame.
     *
     * @param skipFilters If CDEF and loop restoration get left out to save time.
     */
    void start(@NotNull FrameHeader header, @NotNull Av1Frame picture, @Nullable Av1Frame @NotNull [] references, boolean skipFilters) {
        this.header = header;
        this.picture = picture;
        this.skipFilters = skipFilters;
        this.frame.header = header;
        this.frame.picture = picture;
        System.arraycopy(references, 0, this.frame.references, 0, references.length);
        this.tiles = header.tileCols * header.tileRows;
        if (this.tileData.length < this.tiles) {
            this.tileData = new byte[this.tiles][];
            this.tileOffsets = new int[this.tiles];
            this.tileSizes = new int[this.tiles];
            this.parsedRows = new AtomicIntegerArray(this.tiles);
        }
        for (int i = 0; i < this.tiles; i++) {
            this.parsedRows.set(i, 0);
        }
        this.nextTile = 0;
        this.parsedTiles = 0;
        this.preparing = false;
        this.prepared = false;
        this.motionFieldNeeded = header.useRefFrameMvs;
        int size4 = header.sequence.use128x128Superblock ? 32 : 16;
        this.columns = (header.miCols + size4 - 1) / size4;
        this.rows = (header.miRows + size4 - 1) / size4;
        // Intra prediction needs the superblock above and the one to the right of it. Intra block copy can read much further to the right, see section 6.10.25 of the specification.
        this.columnLag = !header.allowIntrabc ? 2 : (size4 == 32) ? 4 : 6;
        if (this.rowStates.length < this.rows) {
            this.rowStates = new int[this.rows];
            this.columnsDone = new AtomicIntegerArray(this.rows);
            this.resumeAt = new AtomicIntegerArray(this.rows);
        }
        for (int i = 0; i < this.rows; i++) {
            this.rowStates[i] = ROW_WAITING;
            this.columnsDone.set(i, 0);
            this.resumeAt.set(i, 0);
        }
        if (this.commands.length < (this.rows * header.tileCols)) this.commands = new RowCommands[this.rows * header.tileCols];
        this.firstOpenRow = 0;
        this.nextDeblockRow = 0;
        this.deblocking = false;
        int stripes = (header.frameHeight + 8 + 63) >> 6;
        if (this.stripeDone.length < stripes) this.stripeDone = new boolean[stripes];
        Arrays.fill(this.stripeDone, false);
        this.readyStripes = 0;
        this.nextStripe = 0;
        this.doneStripes = 0;
        this.runningTasks = 0;
        this.failed = false;
        this.complete = false;
    }

    /**
     * Sets the data of the tiles of a tile group. All tiles have to be there before the job gets handed to the threads.
     */
    void setTiles(byte @NotNull [] data, @NotNull TileGroupHeader group) {
        for (int tile = group.tgStart; tile <= group.tgEnd; tile++) {
            this.tileData[tile] = data;
            this.tileOffsets[tile] = group.tileOffsets[tile];
            this.tileSizes[tile] = group.tileSizes[tile];
        }
    }

    boolean isComplete() {
        return this.complete;
    }

    /**
     * If a thread parses this frame right now.
     */
    boolean isParsing() {
        return !this.complete && ((this.preparing && !this.prepared) || (this.nextTile > this.parsedTiles));
    }

    /**
     * Gives the worker the next step of parsing if there is one that can start now.
     */
    boolean pickParsing(@NotNull DecoderWorker worker) {
        if (this.failed) return false;
        if (!this.prepared) {
            if (this.preparing || !this.canPrepare()) return false;
            if (this.hasFailedReference()) {
                this.cancel();
                return false;
            }
            this.preparing = true;
            return this.assign(worker, PREPARE, 0);
        }
        if (this.nextTile >= this.tiles) return false;
        return this.assign(worker, PARSE_TILE, this.nextTile++);
    }

    /**
     * Gives the worker the next step that works with pixels if there is one that can start now.
     */
    boolean pickPixels(@NotNull DecoderWorker worker) {
        if (this.failed || !this.prepared) return false;
        if (this.motionFieldNeeded) {
            this.motionFieldNeeded = false;
            return this.assign(worker, PROJECT_MOTION_FIELD, 0);
        }
        if (this.nextStripe < this.readyStripes) return this.assign(worker, FILTER_STRIPE, this.nextStripe++);
        if (!this.deblocking && (this.nextDeblockRow < this.rows) && (this.rowStates[this.nextDeblockRow] == ROW_DONE)) {
            this.deblocking = true;
            return this.assign(worker, DEBLOCK_ROW, this.nextDeblockRow);
        }
        for (int row = this.firstOpenRow; row < this.rows; row++) {
            if (this.rowStates[row] == ROW_WAITING) {
                if (this.isRowParsed(row) && this.canReconstruct(row, this.columnsDone.get(row), RESUME_MARGIN)) {
                    this.rowStates[row] = ROW_RUNNING;
                    this.resumeAt.set(row, 0);
                    return this.assign(worker, RECONSTRUCT_ROW, row);
                }
                // The rows below can't be further than this one
                if (this.columnsDone.get(row) == 0) return false;
            }
        }
        return false;
    }

    private boolean assign(DecoderWorker worker, int task, int index) {
        this.runningTasks++;
        worker.assign(this, task, index);
        return true;
    }

    /**
     * If everything that parsing needs from other frames is there.
     */
    private boolean canPrepare() {
        if ((this.header.primaryRefFrame != Av1Constants.PRIMARY_REF_NONE) && !this.frame.references[this.header.primaryRefFrame + 1].parsed) return false;
        if (this.header.useRefFrameMvs) {
            for (Av1Frame reference : this.frame.references) {
                if ((reference != null) && !reference.parsed) return false;
            }
        }
        return true;
    }

    private boolean hasFailedReference() {
        for (Av1Frame reference : this.frame.references) {
            if ((reference != null) && reference.failed) return true;
        }
        return false;
    }

    private boolean isRowParsed(int row) {
        int miRow = row * this.frame.superblockSize4;
        int tileRow = 0;
        while (this.header.miRowStarts[tileRow + 1] <= miRow) tileRow++;
        int needed = row - (this.header.miRowStarts[tileRow] / this.frame.superblockSize4) + 1;
        for (int tileCol = 0; tileCol < this.header.tileCols; tileCol++) {
            if (this.parsedRows.get((tileRow * this.header.tileCols) + tileCol) < needed) return false;
        }
        return true;
    }

    /**
     * If the row above and the reference frames are far enough for a superblock.
     */
    private boolean canReconstruct(int row, int column, int margin) {
        if ((row > 0) && (this.columnsDone.get(row - 1) < Math.min(this.columns, column + this.columnLag + margin))) return false;
        if (this.header.frameIsIntra) return true;
        int tileCol = this.findTileColumn(column);
        int[] requiredRows = this.commands[(row * this.header.tileCols) + tileCol].requiredRows;
        int index = (column - (this.header.miColStarts[tileCol] / this.frame.superblockSize4)) * 8;
        for (int reference = 1; reference < 8; reference++) {
            if (requiredRows[index + reference] > this.frame.references[reference].finishedRows) return false;
        }
        return true;
    }

    private int findTileColumn(int column) {
        int miCol = column * this.frame.superblockSize4;
        int tileCol = 0;
        while (this.header.miColStarts[tileCol + 1] <= miCol) tileCol++;
        return tileCol;
    }

    @Override
    void run(@NotNull DecoderWorker worker, int task, int index) {
        Throwable error = null;
        boolean finished = true;
        try {
            switch (task) {
                case PREPARE -> this.prepare();
                case PARSE_TILE -> this.parseTile(worker.parser, index);
                case RECONSTRUCT_ROW -> finished = this.reconstructRow(worker, index);
                case DEBLOCK_ROW -> this.deblockRow(worker, index);
                case PROJECT_MOTION_FIELD -> this.projectMotionField();
                default -> this.filterStripe(worker, index);
            }
        } catch (Throwable ex) {
            // Broken data can cause any exception, like reading outside of an array
            error = ex;
        }
        this.threads.lock.lock();
        try {
            this.runningTasks--;
            if (error != null) {
                // Tasks of a job that already failed or got cancelled can fail because of that, so only the first error counts
                if (!this.failed) this.decoder.reportError(error);
                this.fail();
            } else if (finished && !this.failed) {
                this.finishTask(task, index);
            } else if (!finished) {
                this.rowStates[index] = ROW_WAITING;
            }
            // The pixels can be done before the parser finished its last task, so all tasks have to be over
            if ((this.runningTasks == 0) && (this.failed || ((this.parsedTiles == this.tiles) && (this.doneStripes == this.frame.stripes)))) this.complete();
        } finally {
            this.threads.lock.unlock();
        }
    }

    private void finishTask(int task, int index) {
        switch (task) {
            case PREPARE -> this.prepared = true;
            case PARSE_TILE -> {
                if (++this.parsedTiles == this.tiles) this.picture.parsed = true;
            }
            case RECONSTRUCT_ROW -> {
                this.rowStates[index] = ROW_DONE;
                while ((this.firstOpenRow < this.rows) && (this.rowStates[this.firstOpenRow] == ROW_DONE)) this.firstOpenRow++;
                for (int tileCol = 0; tileCol < this.header.tileCols; tileCol++) {
                    this.recycle((index * this.header.tileCols) + tileCol);
                }
            }
            case DEBLOCK_ROW -> {
                this.deblocking = false;
                this.nextDeblockRow = index + 1;
                this.readyStripes = (this.nextDeblockRow == this.rows) ? this.frame.stripes : (this.nextDeblockRow * (this.frame.superblockSize4 >> 4));
            }
            case FILTER_STRIPE -> this.finishStripe(index);
            default -> {
            }
        }
    }

    private void finishStripe(int stripe) {
        if (this.hasFailedReference()) {
            this.fail();
            return;
        }
        this.stripeDone[stripe] = true;
        int before = this.doneStripes;
        while ((this.doneStripes < this.frame.stripes) && this.stripeDone[this.doneStripes]) this.doneStripes++;
        if (this.doneStripes == this.frame.stripes) {
            this.picture.finishedRows = Av1Frame.ALL_ROWS;
            this.threads.completed.signalAll();
        } else if (this.doneStripes != before) {
            this.picture.finishedRows = (this.doneStripes * 64) - 8;
        }
    }

    /**
     * Gives up on the frame. Frames that wait for it get to know that through {@link Av1Frame#failed}.
     */
    private void fail() {
        this.failed = true;
        this.picture.failed = true;
        this.picture.parsed = true;
    }

    private void complete() {
        this.complete = true;
        this.picture.finishedRows = Av1Frame.ALL_ROWS;
        this.releaseAll();
        this.threads.completed.signalAll();
    }

    /**
     * Throws the job away if none of its tasks is running. Otherwise, the last running task does it.
     */
    void cancel() {
        if (this.complete) return;
        this.fail();
        if (this.runningTasks == 0) this.complete();
    }

    private void releaseAll() {
        for (int i = 0; i < this.commands.length; i++) {
            this.recycle(i);
        }
        Arrays.fill(this.tileData, null);
        for (int i = 0; i < this.frame.references.length; i++) {
            Av1Frame reference = this.frame.references[i];
            this.frame.references[i] = null;
            if (reference != null) reference.release();
        }
        this.frame.inter.clearPictures();
        this.frame.previousSegmentIds = null;
        this.frame.picture = null;
        Av1Frame picture = this.picture;
        this.picture = null;
        picture.release();
    }

    private void recycle(int index) {
        RowCommands commands = this.commands[index];
        this.commands[index] = null;
        if (commands != null) this.commandPool.addFirst(commands);
    }

    // The tasks

    private void prepare() {
        FrameHeader header = this.header;
        Av1Frame primary = (header.primaryRefFrame == Av1Constants.PRIMARY_REF_NONE) ? null : this.frame.references[header.primaryRefFrame + 1];
        this.frame.previousSegmentIds = null;
        if (primary == null) {
            this.frame.cdfs.setDefaults(header.baseQIdx);
        } else {
            this.frame.cdfs.copyFrom(primary.cdfs);
            boolean sameSize = (primary.header != null) && (primary.header.miCols == header.miCols) && (primary.header.miRows == header.miRows);
            if (header.segmentationEnabled && primary.hasSegmentIds && sameSize) this.frame.previousSegmentIds = primary.segmentIds;
        }
        this.prepareSegmentIds();
        this.frame.prepare();
    }

    /**
     * Segment ids that the tiles don't have are the ones of the previous frame (step 7 in section 7.4 of the specification), or 0.
     */
    private void prepareSegmentIds() {
        if (!this.header.segmentationEnabled) return;
        int size = this.header.miRows * this.header.miCols;
        if (this.picture.segmentIds.length < size) this.picture.segmentIds = new byte[size];
        if (this.header.segmentationUpdateMap) {
            this.picture.hasSegmentIds = true;
        } else if (this.frame.previousSegmentIds != null) {
            System.arraycopy(this.frame.previousSegmentIds, 0, this.picture.segmentIds, 0, size);
            this.picture.hasSegmentIds = true;
        }
    }

    private void parseTile(TileParser parser, int tile) {
        FrameHeader header = this.header;
        int tileRow = tile / header.tileCols;
        int tileCol = tile % header.tileCols;
        parser.startTile(this.frame, tileRow, tileCol, this.tileData[tile], this.tileOffsets[tile], this.tileSizes[tile]);
        int firstRow = header.miRowStarts[tileRow] / this.frame.superblockSize4;
        int endRow = (header.miRowStarts[tileRow + 1] + this.frame.superblockSize4 - 1) / this.frame.superblockSize4;
        for (int row = firstRow; row < endRow; row++) {
            if (this.picture.failed) return;
            RowCommands commands = this.takeCommands((row * header.tileCols) + tileCol);
            parser.parseRow(commands);
            this.parsedRows.set(tile, row - firstRow + 1);
            this.threads.signalWork();
        }
        if (tile == header.contextUpdateTileId) this.picture.cdfs.saveFrom(header.disableFrameEndUpdateCdf ? this.frame.cdfs : parser.cdfs);
    }

    private void projectMotionField() {
        // The parser needs the first row right away, so it does that one itself
        for (int row = 1; row < this.frame.rows64; row++) {
            this.frame.motionField.ensureRow(row);
        }
    }

    private RowCommands takeCommands(int index) {
        this.threads.lock.lock();
        try {
            RowCommands commands = this.commandPool.pollFirst();
            if (commands == null) commands = new RowCommands();
            this.commands[index] = commands;
            return commands;
        } finally {
            this.threads.lock.unlock();
        }
    }

    /**
     * Reconstructs superblocks until the row is complete or can't go on.
     *
     * @return True if the row is complete.
     */
    private boolean reconstructRow(DecoderWorker worker, int row) {
        ReconstructionContext context = worker.reconstruction;
        FrameHeader header = this.header;
        int size4 = this.frame.superblockSize4;
        context.frame = this.frame;
        context.picture = this.picture;
        context.superblockMiRow = row * size4;
        int tileRow = 0;
        while (header.miRowStarts[tileRow + 1] <= context.superblockMiRow) tileRow++;
        context.tileMiRowEnd = header.miRowStarts[tileRow + 1];
        int column = this.columnsDone.get(row);
        int tileCol = this.findTileColumn(column);
        while (column < this.columns) {
            if (!this.waitForSuperblock(row, column)) return false;
            int miCol = column * size4;
            while (header.miColStarts[tileCol + 1] <= miCol) tileCol++;
            context.superblockMiCol = miCol;
            context.tileMiColStart = header.miColStarts[tileCol];
            context.tileMiColEnd = header.miColStarts[tileCol + 1];
            SuperblockReconstructor.reconstruct(context, this.commands[(row * header.tileCols) + tileCol], column - (context.tileMiColStart / size4));
            this.columnsDone.set(row, ++column);
            if ((row + 1) < this.rows) {
                int resumeAt = this.resumeAt.get(row + 1);
                if ((resumeAt != 0) && (column >= resumeAt)) this.threads.signalWork();
            }
        }
        worker.deblock.filterVerticalEdges(this.frame, row);
        return true;
    }

    /**
     * @return False if the superblock can't get reconstructed yet, so the row has to get paused.
     */
    private boolean waitForSuperblock(int row, int column) {
        if (this.canReconstruct(row, column, 0)) return true;
        for (int i = 0; i < SPINS; i++) {
            Thread.onSpinWait();
            if (this.canReconstruct(row, column, 0)) return true;
        }
        this.resumeAt.set(row, Math.min(this.columns, column + this.columnLag + RESUME_MARGIN));
        return false;
    }

    private void deblockRow(DecoderWorker worker, int row) {
        worker.deblock.filterHorizontalEdges(this.frame, row);
        if (this.skipFilters) return;
        int rows64PerRow = this.frame.superblockSize4 >> 4;
        for (int stripe = row * rows64PerRow; stripe < Math.min(this.frame.rows64, (row + 1) * rows64PerRow); stripe++) {
            this.frame.boundaries.save(this.frame, stripe);
        }
    }

    private void filterStripe(DecoderWorker worker, int stripe) {
        if (!this.skipFilters) worker.cdef.filterStripe(this.frame, stripe);
        if (this.header.useSuperres) worker.superResolution.upscaleStripe(this.frame, stripe);
        if (!this.skipFilters && this.header.usesLr) worker.restoration.filterStripe(this.frame, stripe);
    }

}

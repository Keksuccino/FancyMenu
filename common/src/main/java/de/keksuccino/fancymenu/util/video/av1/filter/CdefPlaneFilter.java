package de.keksuccino.fancymenu.util.video.av1.filter;

import de.keksuccino.fancymenu.util.video.av1.frame.Av1Frame;
import de.keksuccino.fancymenu.util.video.av1.frame.DecodingFrame;
import org.jetbrains.annotations.NotNull;

import static de.keksuccino.fancymenu.util.video.av1.ByteAccess.LONGS;
import static de.keksuccino.fancymenu.util.video.av1.filter.CdefLanes.*;

/**
 * Filters the blocks of a stripe either in the luma plane or in both chroma planes, and decides for every block which way is the fastest one.
 */
final class CdefPlaneFilter {

    private static final int MAX_SECONDARY_STRENGTH = 4;
    /** Differences up to this number fit into 8 bits. */
    private static final int MAX_LOW_CONTRAST = 127;
    /** Used instead of the shift of the primary strength for batches without one. */
    private static final int NO_PRIMARY = 7;

    final CdefSource source;
    private final CdefContrast contrast = new CdefContrast();
    private final CdefCrossFilter crossFilter = new CdefCrossFilter();
    /** Batches for all combinations that are in use: secondary strength << 3 | shift of the primary strength. */
    private final CdefBatch[] batches = new CdefBatch[(MAX_SECONDARY_STRENGTH + 1) << 3];
    private final int[] openBatches = new int[this.batches.length];
    private final boolean[] isOpen = new boolean[this.batches.length];
    private int openBatchCount;
    // The columns of blocks without a primary strength in the current row of blocks, for every secondary strength
    private final int[][] crossColumns = new int[MAX_SECONDARY_STRENGTH + 1][0];
    private final int[] crossCounts = new int[MAX_SECONDARY_STRENGTH + 1];

    /** The result of {@link CdefSmoothFilter}. */
    private final long[] smoothRows = new long[8];

    private DecodingFrame frame;
    /** The first row of blocks of the stripe. */
    private int startRow;
    private int columnCount;
    private int damping;
    // The current row of blocks: its number in the stripe, the index of its first pixel in the source and in the picture, and if it's at the top or the bottom of the picture
    private int row;
    private int position;
    private int picturePosition;
    private int rowEdges;
    /** If {@link #contrast} knows about the current row. */
    private boolean contrastStarted;

    CdefPlaneFilter(boolean chroma) {
        this.source = new CdefSource(chroma);
    }

    /** Copies the stripe. The parameters are the ones of {@link CdefSource#copy}. */
    void start(@NotNull DecodingFrame frame, int stripe, int startBlockRow, int endBlockRow, boolean[] needed, int damping) {
        this.source.copy(frame, stripe, startBlockRow, endBlockRow, needed);
        this.crossFilter.start();
        this.frame = frame;
        this.startRow = startBlockRow;
        this.columnCount = frame.header.miCols >> 1;
        this.damping = damping;
        for (int i = 1; i <= MAX_SECONDARY_STRENGTH; i++) {
            if (this.crossColumns[i].length < this.columnCount) this.crossColumns[i] = new int[this.columnCount];
            this.crossCounts[i] = 0;
        }
        // Another stripe may have failed with an exception
        for (int i = 0; i < this.openBatchCount; i++) {
            this.isOpen[this.openBatches[i]] = false;
        }
        this.openBatchCount = 0;
    }

    /** Has to get called before anything gets filtered in a row of blocks. */
    void startRow(int row) {
        int plane = this.source.chroma ? 1 : 0;
        this.row = row;
        this.position = CdefSource.position(row * this.source.blockRows);
        this.picturePosition = Av1Frame.ORIGIN + ((this.startRow + row) * this.source.blockRows * this.frame.picture.strides[plane]);
        this.rowEdges = 0;
        if ((this.startRow + row) == 0) this.rowEdges |= CdefBatch.EDGE_TOP;
        if ((this.startRow + row) == ((this.frame.header.miRows >> 1) - 1)) this.rowEdges |= CdefBatch.EDGE_BOTTOM;
        this.contrastStarted = false;
    }

    /**
     * Filters a block of the current row that has a primary strength. That may happen later, but {@link #finish()} filters all that are left.
     *
     * @param primaryStrength The final strength, which can be 0.
     */
    void filter(int column, int direction, int primaryStrength, int secondaryStrength) {
        if ((primaryStrength | secondaryStrength) == 0) return;
        int edges = this.rowEdges;
        if (column == 0) edges |= CdefBatch.EDGE_LEFT;
        if (column == (this.columnCount - 1)) edges |= CdefBatch.EDGE_RIGHT;
        int position = this.position + (column * 8);
        int picturePosition = this.picturePosition + (column * (this.source.chroma ? 4 : 8));
        if ((edges == 0) && (secondaryStrength == 0) && CdefSmoothFilter.filterPrimary(this.source, position, direction, primaryStrength, this.damping, this.smoothRows)) {
            this.writeSmoothBlock(picturePosition);
            return;
        }
        if (!this.contrastStarted) this.contrast.startRow(this.source, this.row, this.columnCount);
        this.contrastStarted = true;
        int contrast = this.contrast.get(column);
        if ((edges == 0) && (secondaryStrength != 0) && CdefSmoothFilter.isPromising(contrast, primaryStrength, secondaryStrength, this.damping)) {
            if (CdefSmoothFilter.filter(this.source, position, direction, primaryStrength, secondaryStrength, this.damping, this.smoothRows)) {
                this.writeSmoothBlock(picturePosition);
                return;
            }
        }
        this.getBatch(primaryStrength, secondaryStrength).add(position, picturePosition, direction, primaryStrength, edges, contrast > MAX_LOW_CONTRAST);
    }

    private void writeSmoothBlock(int picturePosition) {
        byte[][] planes = this.frame.picture.planes;
        if (this.source.chroma) {
            int stride = this.frame.picture.strides[1];
            for (int row = 0; row < 4; row++) {
                writeChroma(planes[1], planes[2], picturePosition + (row * stride), this.smoothRows[row]);
            }
        } else {
            int stride = this.frame.picture.strides[0];
            for (int row = 0; row < 8; row++) {
                LONGS.set(planes[0], picturePosition + (row * stride), this.smoothRows[row]);
            }
        }
    }

    /** Adds a block without a primary strength. {@link #filterCrossBlocks()} filters it. */
    void addCrossBlock(int column, int secondaryStrength) {
        this.crossColumns[secondaryStrength][this.crossCounts[secondaryStrength]++] = column;
    }

    /** Filters all blocks without a primary strength of the current row. */
    void filterCrossBlocks() {
        for (int strength = 1; strength <= MAX_SECONDARY_STRENGTH; strength++) {
            int count = this.crossCounts[strength];
            int[] columns = this.crossColumns[strength];
            for (int start = 0; start < count;) {
                int end = start + 1;
                while ((end < count) && ((columns[end] - columns[end - 1]) <= (CdefCrossFilter.MAX_GAP + 1))) {
                    end++;
                }
                if ((end - start) >= CdefCrossFilter.MIN_BLOCKS) {
                    this.crossFilter.filter(this.source, this.row * this.source.blockRows, columns, start, end, this.columnCount, this.frame.picture, this.picturePosition, (this.rowEdges & CdefBatch.EDGE_TOP) != 0, (this.rowEdges & CdefBatch.EDGE_BOTTOM) != 0, strength, this.damping);
                } else {
                    for (int i = start; i < end; i++) {
                        this.filter(columns[i], 0, 0, strength);
                    }
                }
                start = end;
            }
            this.crossCounts[strength] = 0;
        }
    }

    /** Filters all blocks that are still waiting in batches. */
    void finish() {
        for (int i = 0; i < this.openBatchCount; i++) {
            this.batches[this.openBatches[i]].close();
            this.isOpen[this.openBatches[i]] = false;
        }
        this.openBatchCount = 0;
    }

    @NotNull
    private CdefBatch getBatch(int primaryStrength, int secondaryStrength) {
        int primaryShift = (primaryStrength != 0) ? CdefTaps.shift(primaryStrength, this.damping) : NO_PRIMARY;
        int index = (secondaryStrength << 3) | primaryShift;
        CdefBatch batch = this.batches[index];
        if (this.isOpen[index]) return batch;
        if (batch == null) {
            batch = new CdefBatch();
            this.batches[index] = batch;
        }
        batch.start(this.source, this.frame.picture, primaryStrength != 0, primaryShift, secondaryStrength, this.damping);
        this.isOpen[index] = true;
        this.openBatches[this.openBatchCount++] = index;
        return batch;
    }

}

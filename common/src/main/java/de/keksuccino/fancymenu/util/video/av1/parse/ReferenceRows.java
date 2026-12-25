package de.keksuccino.fancymenu.util.video.av1.parse;

import de.keksuccino.fancymenu.util.video.av1.Av1Constants;
import de.keksuccino.fancymenu.util.video.av1.frame.DecodingFrame;
import org.jetbrains.annotations.NotNull;

/**
 * Calculates how many rows of the reference frames have to be finished before a superblock can get reconstructed ({@link RowCommands#requiredRows}). The results are never too
 * small, but they can be a few rows larger than needed.
 */
final class ReferenceRows {

    /** Rows below a block that the 8-tap filters read. It's 4 rows in every plane, and a chroma row is as high as 2 luma rows. */
    private static final int FILTER_ROWS = 8;
    /**
     * Rows below the projected bottom edge of a block that the warp filter reads. It reads 8 rows from the projected centers of 8x8 blocks on, which are 16 luma rows for chroma,
     * but the centers of chroma blocks are 8 luma rows above the bottom edge. Warping can make that distance up to 1/8 smaller.
     */
    private static final int WARP_ROWS = 12;

    private final int[] heights = new int[8];
    private final boolean[] scaled = new boolean[8];

    private int[] requiredRows;
    private int offset;

    void startTile(@NotNull DecodingFrame frame) {
        for (int ref = Av1Constants.LAST_FRAME; ref <= Av1Constants.ALTREF_FRAME; ref++) {
            this.heights[ref] = frame.references[ref].header.frameHeight;
            this.scaled[ref] = frame.inter.isScaled(ref);
        }
    }

    void startSuperblock(@NotNull RowCommands output, int superblock) {
        this.requiredRows = output.requiredRows;
        this.offset = superblock * 8;
    }

    /** is_scaled of the specification. */
    boolean isScaled(int refFrame) {
        return this.scaled[refFrame];
    }

    /**
     * Adds the rows for a normal prediction of all planes.
     *
     * @param endRow The luma row after the last predicted one.
     */
    void add(int refFrame, int endRow, int mv) {
        int mvRow = BlockCommands.mvRow(mv);
        // Whole pixels in both luma and chroma don't need a filter
        this.addRows(refFrame, endRow + (mvRow >> 3) + (((mvRow & 15) != 0) ? FILTER_ROWS : 0));
    }

    /**
     * Adds the rows for a warped prediction. The centers of the 8x8 blocks are all inside of the block, and the projection is linear, so the corners give the limits.
     */
    void addWarped(int refFrame, int[] warpParams, @NotNull Block block) {
        long left = block.miCol * 4L;
        long right = left + (block.width4 * 4L);
        long top = block.miRow * 4L;
        long bottom = top + (block.height4 * 4L);
        long row = Math.max(warpParams[4] * left, warpParams[4] * right) + Math.max(warpParams[5] * top, warpParams[5] * bottom) + warpParams[1];
        row = Math.max(0L, Math.min(1L << 24, row >> Av1Constants.WARPEDMODEL_PREC_BITS));
        this.addRows(refFrame, (int) row + WARP_ROWS);
    }

    private void addRows(int refFrame, int rows) {
        // Rows above the frame are copies of the first one, which is part of the first two luma rows for chroma
        rows = this.scaled[refFrame] ? this.heights[refFrame] : Math.min(Math.max(rows, 2), this.heights[refFrame]);
        int index = this.offset + refFrame;
        if (this.requiredRows[index] < rows) this.requiredRows[index] = rows;
    }

}

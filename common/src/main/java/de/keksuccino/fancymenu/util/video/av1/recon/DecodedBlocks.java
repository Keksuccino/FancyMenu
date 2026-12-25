package de.keksuccino.fancymenu.util.video.av1.recon;

import java.util.Arrays;

/**
 * BlockDecoded of the specification: which 4x4 blocks in and around the current superblock already have their final prediction, so intra prediction can use them as
 * neighbors. Positions are in units of 4 pixels of the plane, relative to the superblock.<br>
 * U and V need their own flags, because intra blocks with several chroma transform blocks reconstruct all of U before they start with V.
 */
public final class DecodedBlocks {

    /** 32 rows of units in the superblock, one above and one below it. */
    private static final int ROWS = 34;
    private static final int MAX_SIZE = 32;
    /** Rows with only the unit on the left, followed by the same number of empty rows and one more. Parts of it are the start values of all rows of a plane. */
    private static final long[] LEFT_UNITS = new long[(2 * MAX_SIZE) + 1];

    static {
        Arrays.fill(LEFT_UNITS, 0, MAX_SIZE, 1L);
    }

    // One row of units per long, bit 0 is the unit on the left of the superblock. The first row of every plane is the one above the superblock.
    private final long[] rows = new long[ROWS * 3];

    /**
     * clear_block_decoded_flags: prepares the object for a new superblock.
     *
     * @param size4 Width of a superblock in units of 4 luma pixels.
     * @param miRowEnd MiRowEnd of the tile.
     * @param miColEnd MiColEnd of the tile.
     */
    public void startSuperblock(int miRow, int miCol, int size4, int miRowEnd, int miColEnd) {
        this.startPlane(0, size4, miRowEnd - miRow, miColEnd - miCol);
        this.startPlane(1, size4 >> 1, (miRowEnd - miRow) >> 1, (miColEnd - miCol) >> 1);
        this.startPlane(2, size4 >> 1, (miRowEnd - miRow) >> 1, (miColEnd - miCol) >> 1);
    }

    private void startPlane(int plane, int size, int rowsLeft, int columnsLeft) {
        long[] rows = this.rows;
        int first = plane * ROWS;
        // Units -1 to columnsLeft - 1 of the row above, but at most up to the first unit of the next superblock
        rows[first] = (1L << (Math.min(columnsLeft, size + 1) + 1)) - 1L;
        // The unit on the left of every row that belongs to the tile, and nothing in the rows after that
        System.arraycopy(LEFT_UNITS, MAX_SIZE - Math.min(rowsLeft, size), rows, first + 1, size + 1);
    }

    /**
     * Marks units as decoded, for both chroma planes at once. They have to be inside of the superblock.
     */
    public void mark(boolean chroma, int x4, int y4, int width4, int height4) {
        if (chroma) {
            this.mark(1, x4, y4, width4, height4);
            this.mark(2, x4, y4, width4, height4);
        } else {
            this.mark(0, x4, y4, width4, height4);
        }
    }

    /**
     * Marks units of one plane as decoded. They have to be inside of the superblock.
     */
    public void mark(int plane, int x4, int y4, int width4, int height4) {
        long[] rows = this.rows;
        long mask = ((1L << width4) - 1L) << (x4 + 1);
        int first = (plane * ROWS) + y4 + 1;
        for (int row = first; row < (first + height4); row++) {
            rows[row] |= mask;
        }
    }

    /**
     * If the unit at the top right of a transform block at the given position is available (haveAboveRt).
     */
    public boolean hasAboveRight(int plane, int x4, int y4, int width4) {
        return ((this.rows[(plane * ROWS) + y4] >>> (x4 + width4 + 1)) & 1L) != 0L;
    }

    /**
     * If the unit at the bottom left of a transform block at the given position is available (haveBelowLft).
     */
    public boolean hasBelowLeft(int plane, int x4, int y4, int height4) {
        return ((this.rows[(plane * ROWS) + y4 + height4 + 1] >>> x4) & 1L) != 0L;
    }

}

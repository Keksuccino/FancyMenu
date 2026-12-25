package de.keksuccino.fancymenu.util.video.av1.filter;

import org.jetbrains.annotations.NotNull;

import static de.keksuccino.fancymenu.util.video.av1.ByteAccess.LONGS;
import static de.keksuccino.fancymenu.util.video.av1.filter.CdefLanes.*;

/**
 * Finds out how different the pixels of a block and its border of 2 pixels are. The smaller the differences are, the less work it can be to filter the block.<br>
 * It works with columns of 8 bytes, because neighbor blocks need the same columns.
 */
final class CdefContrast {

    // For every column of blocks the highest pixels and 127 minus the lowest pixels of 8 lanes, both halved, so the comparisons have a free bit.
    // Index 0 is the column on the left of the picture.
    private long[] highest = new long[0];
    private long[] lowest = new long[0];
    /** The row of blocks that the values of a column belong to. */
    private int[] rows = new int[0];
    private int row;
    private CdefSource source;
    private int position;

    /** Has to get called for every row of blocks before {@link #get(int)}. */
    void startRow(@NotNull CdefSource source, int blockRow, int columns) {
        if (this.rows.length < (columns + 2)) {
            this.highest = new long[columns + 2];
            this.lowest = new long[columns + 2];
            this.rows = new int[columns + 2];
        }
        this.row++;
        this.source = source;
        this.position = CdefSource.position(blockRow * source.blockRows);
    }

    /**
     * Returns the highest difference between two pixels of the same plane in and around a block, or up to 1 more than that.
     */
    int get(int column) {
        for (int i = column; i <= (column + 2); i++) {
            if (this.rows[i] != this.row) this.measure(i);
        }
        boolean chroma = this.source.chroma;
        int contrast;
        if (chroma) {
            long high = max(this.highest[column + 1], (this.highest[column] >>> 32) | (this.highest[column + 2] << 32));
            long low = max(this.lowest[column + 1], (this.lowest[column] >>> 32) | (this.lowest[column + 2] << 32));
            // The highest pixels in the lower half, the lowest pixels in the upper half, U and V in turns
            long both = max((high & 0xFFFFFFFFL) | (low << 32), (high >>> 32) | (low & 0xFFFFFFFF00000000L));
            both = max(both, both >>> 16);
            contrast = Math.max((int) (both & 127) + (int) ((both >>> 32) & 127), (int) ((both >>> 8) & 127) + (int) ((both >>> 40) & 127)) - 127;
        } else {
            long high = max(this.highest[column + 1], (this.highest[column] >>> 48) | (this.highest[column + 2] << 48));
            long low = max(this.lowest[column + 1], (this.lowest[column] >>> 48) | (this.lowest[column + 2] << 48));
            long both = max((high & 0xFFFFFFFFL) | (low << 32), (high >>> 32) | (low & 0xFFFFFFFF00000000L));
            both = max(both, both >>> 16);
            both = max(both, both >>> 8);
            contrast = (int) (both & 127) + (int) ((both >>> 32) & 127) - 127;
        }
        return (contrast * 2) + 1;
    }

    private void measure(int index) {
        byte[] pixels = this.source.pixels;
        int position = this.position + ((index - 1) * 8) - (CdefSource.STRIDE * 2);
        long high = 0L;
        long low = 0L;
        for (int i = (this.source.blockRows + 4) >> 1; i > 0; i--) {
            long a = ((long) LONGS.get(pixels, position) >>> 1) & LOW;
            long b = ((long) LONGS.get(pixels, position + CdefSource.STRIDE) >>> 1) & LOW;
            // Sorting two rows first is less work than comparing both of them with the highest and the lowest pixels
            long difference = above128((a | HIGH) - b);
            high = max(high, b + difference);
            low = max(low, (a - difference) ^ LOW);
            position += CdefSource.STRIDE * 2;
        }
        this.highest[index] = high;
        this.lowest[index] = low;
        this.rows[index] = this.row;
    }

}

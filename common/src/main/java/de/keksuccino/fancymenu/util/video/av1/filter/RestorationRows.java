package de.keksuccino.fancymenu.util.video.av1.filter;

import org.jetbrains.annotations.NotNull;
import java.util.Arrays;

import static de.keksuccino.fancymenu.util.video.av1.ByteAccess.LONGS;

/**
 * Gives the loop restoration filters the unfiltered pixels of a unit, including the ones around it (get_source_sample, section 7.17.6 of the specification).<br><br>
 *
 * Only the part of the unit inside of one stripe gets filtered at a time. Its rows are numbered from 0 to {@link #height} - 1, the rows around it reach from -3 to
 * {@link #height} + 2. The filters write their results directly into the picture, row after row from top to bottom. That works because they load every row before they
 * overwrite it, and because {@link #keepRightPixels()} saves the pixels that the next unit still needs unfiltered.
 */
final class RestorationRows {

    /** No unit is wider, because the last one gets less than half a unit (of 256 pixels at most) on top. */
    static final int MAX_WIDTH = 384;
    /** Index of the first pixel of the unit in a loaded row. */
    static final int PADDING = 8;
    /** Size for arrays of loaded rows. Filters can read 24 bytes behind the unit. */
    static final int ROW_SIZE = PADDING + MAX_WIDTH + 24;

    byte[] picture;
    int stride;
    int width;
    int height;
    /** Index of the first pixel of the unit in {@link #picture}. */
    int offset;

    private boolean firstColumn;
    private boolean lastColumn;
    private byte[] boundaryRows;
    /** Index of the first pixel of the unit in the two rows above and below the stripe, or -1 where the picture ends. */
    private final int[] above = new int[2];
    private final int[] below = new int[2];
    /** The last 8 unfiltered pixels of every row of the unit to the left, if that unit got filtered already. */
    private long[] leftPixels = new long[64];
    private long[] rightPixels = new long[64];
    private boolean hasLeftPixels;

    /**
     * Starts a stripe.
     *
     * @param offset Index of its first pixel in the picture.
     * @param boundaryRows The array with the rows around the stripe.
     * @param above0 Index of the first pixel of the second row above the stripe, or -1 if the stripe is at the top of the picture.
     * @param above1 The same for the row directly above the stripe.
     * @param below0 The same for the row directly below the stripe, or -1 if the stripe ends at the bottom of the picture.
     * @param below1 The same for the second row below the stripe. If the picture only has one more row, it's that one again.
     */
    void startStripe(byte @NotNull [] picture, int offset, int stride, int height, byte @NotNull [] boundaryRows, int above0, int above1, int below0, int below1) {
        this.picture = picture;
        this.offset = offset;
        this.stride = stride;
        this.height = height;
        this.boundaryRows = boundaryRows;
        this.above[0] = above0;
        this.above[1] = above1;
        this.below[0] = below0;
        this.below[1] = below1;
        this.width = 0;
        this.hasLeftPixels = false;
        this.firstColumn = true;
    }

    /** Goes on with the next unit to the right. */
    void nextUnit(int width, boolean lastColumn) {
        if (this.width > 0) {
            this.firstColumn = false;
            this.offset += this.width;
            for (int i = 0; i < 2; i++) {
                if (this.above[i] >= 0) this.above[i] += this.width;
                if (this.below[i] >= 0) this.below[i] += this.width;
            }
        }
        this.width = width;
        this.lastColumn = lastColumn;
    }

    /** Has to get called before a unit gets filtered. */
    void keepRightPixels() {
        if (this.lastColumn) return;
        int position = this.offset + this.width - 8;
        for (int row = 0; row < this.height; row++, position += this.stride) this.rightPixels[row] = (long) LONGS.get(this.picture, position);
    }

    /** Has to get called after every unit, no matter if it got filtered. */
    void finishUnit(boolean filtered) {
        this.hasLeftPixels = filtered;
        if (!filtered) return;
        long[] pixels = this.leftPixels;
        this.leftPixels = this.rightPixels;
        this.rightPixels = pixels;
    }

    /**
     * Copies a row of the unit together with the 3 pixels to its left and right. The first pixel of the unit is at {@link #PADDING}.
     */
    void load(int row, byte @NotNull [] target) {
        byte[] source = this.picture;
        int position;
        boolean inside = false;
        if ((row < 0) && (this.above[0] >= 0)) {
            source = this.boundaryRows;
            position = this.above[Math.max(row + 2, 0)];
        } else if ((row >= this.height) && (this.below[0] >= 0)) {
            source = this.boundaryRows;
            position = this.below[Math.min(row - this.height, 1)];
        } else {
            row = Math.max(0, Math.min(this.height - 1, row));
            position = this.offset + (row * this.stride);
            inside = true;
        }
        int left = this.firstColumn ? 0 : 3;
        int right = this.lastColumn ? 0 : 3;
        System.arraycopy(source, position - left, target, PADDING - left, left + this.width + right);
        if (this.firstColumn) {
            Arrays.fill(target, PADDING - 3, PADDING, target[PADDING]);
        } else if (inside && this.hasLeftPixels) {
            LONGS.set(target, PADDING - 8, this.leftPixels[row]);
        }
        if (this.lastColumn) {
            int end = PADDING + this.width;
            Arrays.fill(target, end, end + 3, target[end - 1]);
        }
    }

}

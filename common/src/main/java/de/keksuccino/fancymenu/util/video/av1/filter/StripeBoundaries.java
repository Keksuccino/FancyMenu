package de.keksuccino.fancymenu.util.video.av1.filter;

import de.keksuccino.fancymenu.util.video.av1.frame.Av1Frame;
import de.keksuccino.fancymenu.util.video.av1.frame.DecodingFrame;
import org.jetbrains.annotations.NotNull;

/**
 * The rows around the borders between stripes, like they are after deblocking and before CDEF. CDEF and loop restoration work in place, so they can't read those rows from
 * the frame anymore once a neighbor stripe is done.<br><br>
 *
 * There are 4 saved rows per border: the last 2 rows of the stripe above it, followed by the first 2 rows of the stripe below it. Loop restoration needs the same rows
 * after super resolution (UpscaledCurrFrame of the specification), so with super resolution there is a second, stretched copy of them. Both have the same layout.
 */
public final class StripeBoundaries {

    private static final int ROWS_PER_BORDER = 4;

    private final byte[][] rows = {new byte[0], new byte[0], new byte[0]};
    private final byte[][] stretchedRows = {new byte[0], new byte[0], new byte[0]};
    private final int[] strides = new int[3];
    private final SuperResolution superResolution = new SuperResolution();
    private int borders;
    private boolean stretched;

    /** Has to get called after {@link CdefInfo#prepare(DecodingFrame)}. */
    public void prepare(@NotNull DecodingFrame frame) {
        this.borders = (frame.cdef.isUsed() || frame.header.usesLr) ? (frame.stripes - 1) : 0;
        this.stretched = frame.header.usesLr && frame.header.useSuperres;
        for (int plane = 0; plane < frame.sequence.numPlanes; plane++) {
            this.strides[plane] = frame.picture.strides[plane];
            int length = this.borders * ROWS_PER_BORDER * this.strides[plane];
            if (this.rows[plane].length < length) this.rows[plane] = new byte[length];
            if (this.stretched && (this.stretchedRows[plane].length < length)) this.stretchedRows[plane] = new byte[length];
        }
    }

    /**
     * Saves the rows around the end of a stripe, after the horizontal edges of the 64 row with the same number got deblocked. Does nothing if there is no stripe below it.
     * Different stripes of a frame must not get saved at the same time.
     */
    public void save(@NotNull DecodingFrame frame, int stripe) {
        if (stripe >= this.borders) return;
        for (int plane = 0; plane < frame.sequence.numPlanes; plane++) {
            int shift = (plane == 0) ? 0 : 1;
            int stride = this.strides[plane];
            // The memory of a frame always has complete blocks of 8x8 luma pixels, so the pixels up to miCols * 4 exist, and CDEF and super resolution need all of them
            int width = (frame.header.miCols * 4) >> shift;
            int source = Av1Frame.ORIGIN + (((((stripe * 64) + 56) >> shift) - 2) * stride);
            int target = this.rowAbove(plane, stripe + 1, 0);
            for (int row = 0; row < ROWS_PER_BORDER; row++) {
                System.arraycopy(frame.picture.planes[plane], source, this.rows[plane], target, width);
                if (this.stretched) this.superResolution.upscaleRow(frame, plane, this.rows[plane], target, this.stretchedRows[plane], target);
                source += stride;
                target += stride;
            }
        }
    }

    /**
     * The saved rows of all planes for CDEF. They have valid pixels up to {@code miCols * 4} (luma).
     */
    byte[][] cdefRows() {
        return this.rows;
    }

    /**
     * The saved rows of a plane for loop restoration, already stretched if the frame uses super resolution.
     */
    public byte @NotNull [] restorationRows(int plane) {
        return this.stretched ? this.stretchedRows[plane] : this.rows[plane];
    }

    /**
     * Index of the first pixel of a row above a stripe, in the array from {@link #restorationRows(int)}. There is none above the first stripe.
     *
     * @param index 0 for the second row above the stripe, 1 for the row directly above it.
     */
    public int restorationRowAbove(int plane, int stripe, int index) {
        return this.rowAbove(plane, stripe, index);
    }

    /**
     * Index of the first pixel of a row below a stripe, in the array from {@link #restorationRows(int)}. There is none below the last stripe.
     *
     * @param index 0 for the row directly below the stripe, 1 for the row after it.
     */
    public int restorationRowBelow(int plane, int stripe, int index) {
        return this.rowBelow(plane, stripe, index);
    }

    /** Like {@link #restorationRowAbove(int, int, int)}, for all arrays. */
    int rowAbove(int plane, int stripe, int index) {
        return Av1Frame.ORIGIN + ((((stripe - 1) * ROWS_PER_BORDER) + index) * this.strides[plane]);
    }

    /** Like {@link #restorationRowBelow(int, int, int)}, for all arrays. */
    int rowBelow(int plane, int stripe, int index) {
        return this.rowAbove(plane, stripe + 1, 2 + index);
    }

}

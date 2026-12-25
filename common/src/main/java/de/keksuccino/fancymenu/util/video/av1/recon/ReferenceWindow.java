package de.keksuccino.fancymenu.util.video.av1.recon;

import java.util.Arrays;

/**
 * The part of a reference frame that a prediction reads. Reference frames have no border, but motion vectors can point far outside of them, where the specification repeats the
 * pixels at the edge. So areas inside of the frame get read directly, and all others from a copy with repeated edges. One object per thread.
 */
final class ReferenceWindow {

    /** The largest area is the one of a block with 128x128 pixels from a reference frame with twice the size of the current frame. */
    private static final int MAX_SIZE = (2 * 128) + 8;
    /** Has some space behind every row, because filters read 8 pixels at once and only use the ones they need. */
    private static final int COPY_STRIDE = MAX_SIZE + 24;

    /** The array with the pixels of the area. */
    byte[] pixels;
    int stride;
    /** Index of the first pixel of the area. */
    int offset;
    private final byte[] copy = new byte[COPY_STRIDE * MAX_SIZE];

    /**
     * If all pixels of an area exist, so it can be read directly.
     */
    static boolean isInside(int lastX, int lastY, int x, int y, int width, int height) {
        return (x >= 0) && (y >= 0) && ((x + width - 1) <= lastX) && ((y + height - 1) <= lastY);
    }

    /**
     * Makes an area of a plane available.
     *
     * @param origin Index of the first pixel of the plane.
     * @param lastX Position of the last column of the plane that exists.
     * @param x Position of the area, can be anywhere.
     */
    void select(byte[] plane, int origin, int planeStride, int lastX, int lastY, int x, int y, int width, int height) {
        if (isInside(lastX, lastY, x, y, width, height)) {
            this.pixels = plane;
            this.stride = planeStride;
            this.offset = origin + (y * planeStride) + x;
        } else {
            this.copyWithEdges(plane, origin, planeStride, lastX, lastY, x, y, width, height);
        }
    }

    private void copyWithEdges(byte[] plane, int origin, int planeStride, int lastX, int lastY, int x, int y, int width, int height) {
        byte[] copy = this.copy;
        this.pixels = copy;
        this.stride = COPY_STRIDE;
        this.offset = 0;
        int left = Math.max(0, Math.min(width, -x));
        int right = Math.max(0, Math.min(width, x + width - 1 - lastX));
        // Not above 0 if the whole area is on the left or on the right of the frame. Tiny frames can have pixels missing on both sides.
        int middle = width - left - right;
        int previousRow = -1;
        int target = 0;
        for (int i = 0; i < height; i++) {
            int row = Math.max(0, Math.min(lastY, y + i));
            if (row == previousRow) {
                System.arraycopy(copy, target - COPY_STRIDE, copy, target, width);
            } else {
                int start = origin + (row * planeStride);
                if (middle > 0) System.arraycopy(plane, start + x + left, copy, target + left, middle);
                if (left > 0) Arrays.fill(copy, target, target + left, plane[start]);
                if (right > 0) Arrays.fill(copy, target + width - right, target + width, plane[start + lastX]);
                previousRow = row;
            }
            target += COPY_STRIDE;
        }
    }

}

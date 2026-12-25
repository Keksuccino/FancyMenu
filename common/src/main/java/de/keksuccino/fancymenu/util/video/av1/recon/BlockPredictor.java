package de.keksuccino.fancymenu.util.video.av1.recon;

import de.keksuccino.fancymenu.util.video.av1.frame.Av1Frame;
import de.keksuccino.fancymenu.util.video.av1.parse.BlockCommands;

/**
 * Predicts a block of one plane from one reference frame (steps 7 to 13 of section 7.11.3.1 of the specification). It finds the pixels in the reference frame and picks the
 * right kind of prediction. One object per thread, because it has scratch memory.<br><br>
 *
 * The methods have a lot of parameters, because they run for every block. These are always the same:
 * <ul>
 *     <li>{@code x} and {@code y}: position of the block in the plane.</li>
 *     <li>{@code width} and {@code height}: size of the whole block, it decides about the filters.</li>
 *     <li>{@code visibleWidth} and {@code visibleHeight}: size of the part that gets predicted. The output always has a width that is a multiple of 8, so there have to be 8 pixels of
 *     space for blocks with a width of 2 or 4.</li>
 *     <li>{@code target}, {@code offset} and {@code targetStride}: where finished pixels go. If the target is NULL, {@code lanes} gets predictions for {@link CompoundBlender}
 *     instead. If both are there, {@code target} gets the average with the predictions in {@code lanes}. That's not possible for warped blocks and scaled reference frames.</li>
 * </ul>
 */
final class BlockPredictor {

    private final SubpelPredictor subpel = new SubpelPredictor();
    private final ScaledPredictor scaled = new ScaledPredictor();
    private final WarpPredictor warped = new WarpPredictor();
    private final ReferenceWindow window = new ReferenceWindow();

    /**
     * @param reference The reference frame, or 0 (INTRA_FRAME) for the current frame.
     * @param mv Packed motion vector.
     * @param warp The motion model for a warped block, otherwise NULL.
     */
    void predict(InterFrameInfo info, int reference, int plane, int x, int y, int width, int height, int visibleWidth, int visibleHeight, int mv, int filterX, int filterY, WarpModel warp, byte[] target, int offset, int targetStride, long[] lanes) {
        if ((warp != null) || !info.unscaled[reference]) {
            this.predictTransformed(info, reference, plane, x, y, width, height, visibleWidth, visibleHeight, mv, filterX, filterY, warp, target, offset, targetStride, lanes);
            return;
        }
        int subsampling = (plane == 0) ? 0 : 1;
        Av1Frame source = info.pictures[reference];
        // The position in units of 1/16 pixels of the plane. Without scaling, that's all the motion vector scaling process (section 7.11.3.3) does.
        int positionX = (x << 4) + ((2 * BlockCommands.mvColumn(mv)) >> subsampling);
        int positionY = (y << 4) + ((2 * BlockCommands.mvRow(mv)) >> subsampling);
        int fractionX = positionX & 15;
        int fractionY = positionY & 15;
        int beforeX = (fractionX == 0) ? 0 : 3;
        int beforeY = (fractionY == 0) ? 0 : 3;
        int sourceWidth = visibleWidth + ((fractionX == 0) ? 0 : 7);
        int sourceHeight = visibleHeight + ((fractionY == 0) ? 0 : 7);
        ReferenceWindow window = this.window;
        int area = (reference * 2) + subsampling;
        window.select(source.planes[plane], Av1Frame.ORIGIN, source.strides[plane], info.lastX[area], info.lastY[area], (positionX >> 4) - beforeX, (positionY >> 4) - beforeY, sourceWidth, sourceHeight);
        this.subpel.predict(window.pixels, window.offset + (beforeY * window.stride) + beforeX, window.stride, SubpelFilters.select(filterX, width), fractionX, SubpelFilters.select(filterY, height), fractionY, visibleWidth, visibleHeight, target, offset, targetStride, lanes);
    }

    /**
     * Predicts warped blocks and blocks from reference frames with another size than the current frame.
     */
    private void predictTransformed(InterFrameInfo info, int reference, int plane, int x, int y, int width, int height, int visibleWidth, int visibleHeight, int mv, int filterX, int filterY, WarpModel warp, byte[] target, int offset, int targetStride, long[] lanes) {
        int subsampling = (plane == 0) ? 0 : 1;
        Av1Frame source = info.pictures[reference];
        byte[] pixels = source.planes[plane];
        int stride = source.strides[plane];
        int lastX = info.lastX[(reference * 2) + subsampling];
        int lastY = info.lastY[(reference * 2) + subsampling];
        ReferenceWindow window = this.window;
        if (warp != null) {
            this.warped.predict(warp, subsampling, window, pixels, Av1Frame.ORIGIN, stride, lastX, lastY, x, y, visibleWidth, visibleHeight, target, offset, targetStride, lanes);
            return;
        }
        int startX = scale((x << 4) + ((2 * BlockCommands.mvColumn(mv)) >> subsampling), info.scaleX[reference]);
        int startY = scale((y << 4) + ((2 * BlockCommands.mvRow(mv)) >> subsampling), info.scaleY[reference]);
        // Round2Signed( scale, REF_SCALE_SHIFT - SCALE_SUBPEL_BITS )
        int stepX = (info.scaleX[reference] + 8) >> 4;
        int stepY = (info.scaleY[reference] + 8) >> 4;
        int fractionX = startX & 1023;
        int fractionY = startY & 1023;
        int sourceWidth = ((fractionX + (stepX * (visibleWidth - 1))) >> 10) + 8;
        int sourceHeight = ((fractionY + (stepY * (visibleHeight - 1))) >> 10) + 8;
        window.select(pixels, Av1Frame.ORIGIN, stride, lastX, lastY, (startX >> 10) - 3, (startY >> 10) - 3, sourceWidth, sourceHeight);
        this.scaled.predict(window, SubpelFilters.select(filterX, width), fractionX, stepX, SubpelFilters.select(filterY, height), fractionY, stepY, visibleWidth, visibleHeight, target, offset, targetStride, lanes);
    }

    /**
     * startX and startY of the motion vector scaling process (section 7.11.3.3 of the specification).
     *
     * @param position Position in the current frame, in units of 1/16 pixels.
     * @return Position in the reference frame, in units of 1/1024 pixels.
     */
    private static int scale(int position, int scale) {
        long base = ((position + 8L) * scale) - (8L << 14);
        return (int) ((base >= 0L) ? ((base + 128L) >> 8) : -((128L - base) >> 8)) + 32;
    }

}

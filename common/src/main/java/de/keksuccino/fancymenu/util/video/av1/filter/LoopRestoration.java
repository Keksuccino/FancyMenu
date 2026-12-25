package de.keksuccino.fancymenu.util.video.av1.filter;

import de.keksuccino.fancymenu.util.video.av1.Av1Constants;
import de.keksuccino.fancymenu.util.video.av1.frame.Av1Frame;
import de.keksuccino.fancymenu.util.video.av1.frame.DecodingFrame;
import de.keksuccino.fancymenu.util.video.av1.header.FrameHeader;
import org.jetbrains.annotations.NotNull;

/**
 * The loop restoration filters (section 7.17 of the specification). One object per thread, because it has scratch memory.
 */
public final class LoopRestoration {

    @NotNull
    private final RestorationRows rows = new RestorationRows();
    @NotNull
    private final WienerFilter wiener = new WienerFilter();
    @NotNull
    private final SelfGuidedFilter selfGuided = new SelfGuidedFilter();

    /**
     * Filters one stripe in place, after CDEF and super resolution of the stripe are done.
     */
    public void filterStripe(@NotNull DecodingFrame frame, int stripe) {
        FrameHeader header = frame.header;
        for (int plane = 0; plane < frame.sequence.numPlanes; plane++) {
            if (header.frameRestorationType[plane] != Av1Constants.RESTORE_NONE) this.filterPlane(frame, plane, stripe);
        }
    }

    private void filterPlane(@NotNull DecodingFrame frame, int plane, int stripe) {
        FrameHeader header = frame.header;
        RestorationInfo info = frame.restoration;
        int shift = (plane == 0) ? 0 : 1;
        int planeWidth = (header.upscaledWidth + shift) >> shift;
        int planeHeight = (header.frameHeight + shift) >> shift;
        int startY = Math.max(0, ((64 * stripe) - 8) >> shift);
        int endY = Math.min(planeHeight, ((64 * stripe) + 56) >> shift);

        int unitSize = header.loopRestorationSize[plane];
        int unitColumns = info.unitColumns(plane);
        // Units are shifted up by 8 luma rows like the stripes, so all rows of a stripe belong to the same row of units
        int unitRow = Math.min(info.unitRows(plane) - 1, ((64 * stripe) >> shift) / unitSize);
        if (!hasFilteredUnit(info, plane, unitRow, unitColumns)) return;

        int stride = frame.picture.strides[plane];
        StripeBoundaries boundaries = frame.boundaries;
        int above0 = -1;
        int above1 = -1;
        if (startY > 0) {
            above0 = boundaries.restorationRowAbove(plane, stripe, 0);
            above1 = boundaries.restorationRowAbove(plane, stripe, 1);
        }
        int below0 = -1;
        int below1 = -1;
        if (endY < planeHeight) {
            below0 = boundaries.restorationRowBelow(plane, stripe, 0);
            below1 = ((endY + 1) < planeHeight) ? boundaries.restorationRowBelow(plane, stripe, 1) : below0;
        }
        this.rows.startStripe(frame.picture.planes[plane], Av1Frame.ORIGIN + (startY * stride), stride, endY - startY, boundaries.restorationRows(plane), above0, above1, below0, below1);
        for (int unitColumn = 0; unitColumn < unitColumns; unitColumn++) {
            boolean last = unitColumn == (unitColumns - 1);
            this.rows.nextUnit(last ? (planeWidth - (unitColumn * unitSize)) : unitSize, last);
            this.rows.finishUnit(this.filterUnit(info.get(plane, unitRow, unitColumn)));
        }
        // A thread without work shouldn't keep the memory of the picture alive
        this.rows.picture = null;
    }

    private static boolean hasFilteredUnit(@NotNull RestorationInfo info, int plane, int unitRow, int unitColumns) {
        for (int unitColumn = 0; unitColumn < unitColumns; unitColumn++) {
            if (RestorationInfo.type(info.get(plane, unitRow, unitColumn)) != Av1Constants.RESTORE_NONE) return true;
        }
        return false;
    }

    private boolean filterUnit(long unit) {
        int type = RestorationInfo.type(unit);
        if (type == Av1Constants.RESTORE_NONE) return false;
        this.rows.keepRightPixels();
        if (type == Av1Constants.RESTORE_WIENER) {
            this.wiener.filter(this.rows, unit);
        } else {
            this.selfGuided.filter(this.rows, RestorationInfo.parameter(unit, 0), RestorationInfo.parameter(unit, 1), RestorationInfo.parameter(unit, 2));
        }
        return true;
    }

}

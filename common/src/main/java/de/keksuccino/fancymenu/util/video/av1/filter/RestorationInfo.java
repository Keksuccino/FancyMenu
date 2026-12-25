package de.keksuccino.fancymenu.util.video.av1.filter;

import de.keksuccino.fancymenu.util.video.av1.Av1Constants;
import de.keksuccino.fancymenu.util.video.av1.frame.DecodingFrame;
import de.keksuccino.fancymenu.util.video.av1.header.FrameHeader;
import org.jetbrains.annotations.NotNull;
import java.util.Arrays;

/**
 * The parameters of all loop restoration units of a frame. The parser fills it.<br><br>
 *
 * Every unit is a single {@code long}, so tiles that get parsed at the same time never write to the same array element: the lowest 8 bits are its type (one of the
 * RESTORE constants), and each of the next bytes is one signed parameter, in the order of the set methods.
 */
public final class RestorationInfo {

    private final long[][] units = {new long[0], new long[0], new long[0]};
    private final int[] unitRows = new int[3];
    private final int[] unitColumns = new int[3];

    public void prepare(@NotNull DecodingFrame frame) {
        FrameHeader header = frame.header;
        for (int plane = 0; plane < 3; plane++) {
            this.unitRows[plane] = 0;
            this.unitColumns[plane] = 0;
            if ((plane >= frame.sequence.numPlanes) || (header.frameRestorationType[plane] == Av1Constants.RESTORE_NONE)) continue;
            int shift = (plane == 0) ? 0 : 1;
            int unitSize = header.loopRestorationSize[plane];
            int rows = countUnits(unitSize, (header.frameHeight + shift) >> shift);
            int columns = countUnits(unitSize, (header.upscaledWidth + shift) >> shift);
            this.unitRows[plane] = rows;
            this.unitColumns[plane] = columns;
            if (this.units[plane].length < (rows * columns)) {
                this.units[plane] = new long[rows * columns];
            } else {
                Arrays.fill(this.units[plane], 0, rows * columns, Av1Constants.RESTORE_NONE);
            }
        }
    }

    /** count_units_in_frame of section 5.11.57. */
    private static int countUnits(int unitSize, int frameSize) {
        return Math.max((frameSize + (unitSize >> 1)) / unitSize, 1);
    }

    /** unitRows of a plane, 0 if the plane has no loop restoration. */
    public int unitRows(int plane) {
        return this.unitRows[plane];
    }

    /** unitCols of a plane, 0 if the plane has no loop restoration. */
    public int unitColumns(int plane) {
        return this.unitColumns[plane];
    }

    public void setNone(int plane, int unitRow, int unitColumn) {
        this.set(plane, unitRow, unitColumn, Av1Constants.RESTORE_NONE);
    }

    /** LrWiener[ plane ][ unitRow ][ unitCol ][ pass ][ i ], pass 0 is vertical and pass 1 is horizontal. */
    public void setWiener(int plane, int unitRow, int unitColumn, int v0, int v1, int v2, int h0, int h1, int h2) {
        this.set(plane, unitRow, unitColumn, Av1Constants.RESTORE_WIENER | pack(v0, 0) | pack(v1, 1) | pack(v2, 2) | pack(h0, 3) | pack(h1, 4) | pack(h2, 5));
    }

    /** LrSgrSet and LrSgrXqd. */
    public void setSelfGuided(int plane, int unitRow, int unitColumn, int set, int xqd0, int xqd1) {
        this.set(plane, unitRow, unitColumn, Av1Constants.RESTORE_SGRPROJ | pack(set, 0) | pack(xqd0, 1) | pack(xqd1, 2));
    }

    private void set(int plane, int unitRow, int unitColumn, long unit) {
        this.units[plane][(unitRow * this.unitColumns[plane]) + unitColumn] = unit;
    }

    private static long pack(int parameter, int index) {
        return (parameter & 255L) << (8 + (8 * index));
    }

    /** Returns a unit in its packed form, for {@link #type(long)} and {@link #parameter(long, int)}. */
    long get(int plane, int unitRow, int unitColumn) {
        return this.units[plane][(unitRow * this.unitColumns[plane]) + unitColumn];
    }

    static int type(long unit) {
        return (int) unit & 255;
    }

    static int parameter(long unit, int index) {
        return (byte) (unit >>> (8 + (8 * index)));
    }

}

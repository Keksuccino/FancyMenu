package de.keksuccino.fancymenu.util.video.av1.parse;

import de.keksuccino.fancymenu.util.video.av1.Av1Constants;
import de.keksuccino.fancymenu.util.video.av1.header.FrameHeader;
import org.jetbrains.annotations.NotNull;

/**
 * The setup global MV process (section 7.10.2.1 of the specification): the motion vectors of blocks that follow the global motion of a frame. One object per tile parser.
 */
final class GlobalMvPredictor {

    private int[][] params;
    /** See {@link MvMath#lowerPrecision(int, int)}. */
    private int precision;
    /** If the global motion of a reference frame is more than a translation, so its motion vector depends on the position of the block. */
    private final boolean[] warped = new boolean[8];
    /** The motion vectors of all other reference frames. */
    private final int[] constantMvs = new int[8];

    void startFrame(@NotNull FrameHeader header, int precision) {
        this.params = header.gmParams;
        this.precision = precision;
        int shift = Av1Constants.WARPEDMODEL_PREC_BITS - 3;
        for (int reference = Av1Constants.LAST_FRAME; reference <= Av1Constants.ALTREF_FRAME; reference++) {
            int[] params = this.params[reference];
            int type = header.gmType[reference];
            this.warped[reference] = type > Av1Constants.TRANSLATION;
            this.constantMvs[reference] = (type == Av1Constants.TRANSLATION) ? MvMath.lowerPrecision(BlockCommands.packMv(params[0] >> shift, params[1] >> shift), precision) : 0;
        }
    }

    boolean isWarped(int reference) {
        return this.warped[reference];
    }

    /**
     * The global motion vector of a block. It's 0 for INTRA_FRAME.
     */
    int predict(@NotNull Block block, int reference) {
        return this.warped[reference] ? this.predictWarped(block, this.params[reference]) : this.constantMvs[reference];
    }

    private int predictWarped(@NotNull Block block, int[] params) {
        int x = (block.miCol * 4) + (block.width4 * 2) - 1;
        int y = (block.miRow * 4) + (block.height4 * 2) - 1;
        int one = 1 << Av1Constants.WARPEDMODEL_PREC_BITS;
        int xc = ((params[2] - one) * x) + (params[3] * y) + params[0];
        int yc = (params[4] * x) + ((params[5] - one) * y) + params[1];
        if (this.precision == MvMath.PRECISION_HIGH) {
            int shift = Av1Constants.WARPEDMODEL_PREC_BITS - 3;
            return BlockCommands.packMv(MvMath.round2Signed(yc, shift), MvMath.round2Signed(xc, shift));
        }
        int shift = Av1Constants.WARPEDMODEL_PREC_BITS - 2;
        return MvMath.lowerPrecision(BlockCommands.packMv(MvMath.round2Signed(yc, shift) * 2, MvMath.round2Signed(xc, shift) * 2), this.precision);
    }

}

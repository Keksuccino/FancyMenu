package de.keksuccino.fancymenu.util.video.av1.parse;

import de.keksuccino.fancymenu.util.video.av1.Av1Constants;
import de.keksuccino.fancymenu.util.video.av1.Av1Tables;
import de.keksuccino.fancymenu.util.video.av1.header.FrameHeader;
import org.jetbrains.annotations.NotNull;
import java.util.Arrays;

/**
 * What the syntax of a block needs to know about the blocks directly above and on the left. There is one entry per 4 luma pixels: for the row above as wide as the frame, for the
 * column on the left as high as a superblock. Most of it is packed into one int per entry, so a block only has to read and write a single value per position.<br>
 * Entries without an available block have default values that give the contexts of unavailable neighbors, so most contexts don't have to check AvailU and AvailL.
 */
final class BlockContexts {

    /** 5 bits: MiSize. */
    static final int SIZE_MASK = 31;
    /** 1 bit each: skip, skip_mode, is_inter, comp_group_idx and compound_idx. */
    static final int SKIP_SHIFT = 5;
    static final int SKIP_MODE_SHIFT = 6;
    static final int INTER_SHIFT = 7;
    static final int COMP_GROUP_IDX_SHIFT = 8;
    static final int COMPOUND_IDX_SHIFT = 9;
    /** 3 bits each: RefFrame[ 0 ] and RefFrame[ 1 ]. The second one is 0 for both INTRA_FRAME and NONE, because no context needs the difference. */
    static final int REF0_SHIFT = 10;
    static final int REF1_SHIFT = 13;
    /** 2 bits each: interp_filter[ 0 ] and interp_filter[ 1 ]. */
    static final int FILTER_Y_SHIFT = 16;
    static final int FILTER_X_SHIFT = 18;
    /** 5 bits: YMode. */
    static final int MODE_SHIFT = 20;

    // The largest size never looks like a partitioned neighbor. All other values are 0: not skip, INTRA_FRAME, DC_PRED.
    private static final int UNAVAILABLE = Av1Constants.BLOCK_128X128;
    // 64 pixels, see get_above_tx_width
    private static final byte UNAVAILABLE_TX = 16;

    /** The entries of the blocks above and on the left of the current block. */
    int above;
    int left;

    int[] aboveInfo = new int[0];
    final int[] leftInfo = new int[32];
    /** Width (above) and height (left) of the nearest transform blocks, or of the whole block if it's an inter block with skip, in units of 4 pixels. Only filled for TX_MODE_SELECT. */
    byte[] aboveTx = new byte[0];
    final byte[] leftTx = new byte[32];
    // 1 if the chroma mode is one of the smooth modes, one entry per 4 chroma pixels. Blocks without chroma don't change it.
    private byte[] aboveSmoothChroma = new byte[0];
    private final byte[] leftSmoothChroma = new byte[16];

    private boolean selectTx;

    void startTile(@NotNull FrameHeader header, int miColStart, int miColEnd) {
        int length = header.miCols + 32;
        if (this.aboveInfo.length < length) {
            this.aboveInfo = new int[length];
            this.aboveTx = new byte[length];
            this.aboveSmoothChroma = new byte[length >> 1];
        }
        Arrays.fill(this.aboveInfo, miColStart, miColEnd, UNAVAILABLE);
        Arrays.fill(this.aboveTx, miColStart, miColEnd, UNAVAILABLE_TX);
        Arrays.fill(this.aboveSmoothChroma, miColStart >> 1, (miColEnd + 1) >> 1, (byte) 0);
        this.selectTx = header.txMode == Av1Constants.TX_MODE_SELECT;
    }

    void startSuperblockRow() {
        Arrays.fill(this.leftInfo, UNAVAILABLE);
        Arrays.fill(this.leftTx, UNAVAILABLE_TX);
        Arrays.fill(this.leftSmoothChroma, (byte) 0);
    }

    void startBlock(int miRow, int miCol) {
        this.above = this.aboveInfo[miCol];
        this.left = this.leftInfo[miRow & 31];
    }

    /**
     * Stores a block after all of it got read.
     */
    void finishBlock(@NotNull Block block) {
        int column = block.miCol;
        int row = block.miRow & 31;
        int width4 = block.width4;
        int height4 = block.height4;
        int info = pack(block);
        fill(this.aboveInfo, column, width4, info);
        fill(this.leftInfo, row, height4, info);
        if (this.selectTx && !block.hasInterTxSizes) {
            boolean wholeBlock = block.skip && block.isInter;
            fill(this.aboveTx, column, width4, wholeBlock ? width4 : (Av1Tables.TX_WIDTH[block.txSize] >> 2));
            fill(this.leftTx, row, height4, wholeBlock ? height4 : (Av1Tables.TX_HEIGHT[block.txSize] >> 2));
        }
        if (block.hasChroma) {
            int smooth = (!block.isInter && isSmooth(block.uvMode)) ? 1 : 0;
            fill(this.aboveSmoothChroma, column >> 1, (width4 + 1) >> 1, smooth);
            fill(this.leftSmoothChroma, row >> 1, (height4 + 1) >> 1, smooth);
        }
    }

    private static int pack(Block block) {
        int info = block.size | (block.yMode << MODE_SHIFT);
        if (block.skip) info |= 1 << SKIP_SHIFT;
        if (block.isInter) {
            info |= (1 << INTER_SHIFT) | (block.refFrame0 << REF0_SHIFT) | (Math.max(block.refFrame1, 0) << REF1_SHIFT) | (block.interpFilterY << FILTER_Y_SHIFT) | (block.interpFilterX << FILTER_X_SHIFT);
            info |= (block.compGroupIdx << COMP_GROUP_IDX_SHIFT) | (block.compoundIdx << COMPOUND_IDX_SHIFT);
            if (block.skipMode) info |= 1 << SKIP_MODE_SHIFT;
        }
        return info;
    }

    static void fill(int[] array, int start, int count, int value) {
        for (int i = start; i < start + count; i++) {
            array[i] = value;
        }
    }

    static void fill(byte[] array, int start, int count, int value) {
        for (int i = start; i < start + count; i++) {
            array[i] = (byte) value;
        }
    }

    static int refFrame0(int info) {
        return (info >>> REF0_SHIFT) & 7;
    }

    static int refFrame1(int info) {
        return (info >>> REF1_SHIFT) & 7;
    }

    private static boolean isSmooth(int mode) {
        return (mode >= Av1Constants.SMOOTH_PRED) && (mode <= Av1Constants.SMOOTH_H_PRED);
    }

    /** get_filter_type for luma. */
    boolean hasSmoothNeighbor() {
        return isSmooth((this.above >>> MODE_SHIFT) & 31) || isSmooth((this.left >>> MODE_SHIFT) & 31);
    }

    /** get_filter_type for the chroma planes. The block that the specification looks at is always the last one that had chroma at the position. */
    boolean hasSmoothNeighborChroma(@NotNull Block block) {
        return (this.aboveSmoothChroma[block.miCol >> 1] | this.leftSmoothChroma[(block.miRow & 31) >> 1]) != 0;
    }

}

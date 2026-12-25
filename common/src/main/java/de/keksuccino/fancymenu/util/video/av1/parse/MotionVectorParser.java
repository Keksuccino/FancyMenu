package de.keksuccino.fancymenu.util.video.av1.parse;

import de.keksuccino.fancymenu.util.video.av1.entropy.Cdfs;
import de.keksuccino.fancymenu.util.video.av1.entropy.RangeDecoder;
import de.keksuccino.fancymenu.util.video.av1.header.FrameHeader;
import org.jetbrains.annotations.NotNull;

/**
 * Reads motion vectors (sections 5.11.26, 5.11.31 and 5.11.32 of the specification).
 */
final class MotionVectorParser {

    /** MV_INTRABC_CONTEXT. */
    private static final int INTRABC_CONTEXT = 1;
    private static final int INTRABC_DELAY_PIXELS = 256;
    private static final int INTRABC_DELAY_SB64 = 4;

    private final RangeDecoder decoder;
    private final Block block;
    private final MvPredictor predictor;

    private boolean integerOnly;
    private boolean highPrecision;
    private boolean use128x128Superblock;
    private int miRowStart;
    private int miRowEnd;
    private int miColStart;
    private int miColEnd;

    MotionVectorParser(@NotNull RangeDecoder decoder, @NotNull Block block, @NotNull MvPredictor predictor) {
        this.decoder = decoder;
        this.block = block;
        this.predictor = predictor;
    }

    void startTile(@NotNull FrameHeader header, int miRowStart, int miRowEnd, int miColStart, int miColEnd) {
        this.integerOnly = header.forceIntegerMv;
        this.highPrecision = header.allowHighPrecisionMv;
        this.use128x128Superblock = header.sequence.use128x128Superblock;
        this.miRowStart = miRowStart;
        this.miRowEnd = miRowEnd;
        this.miColStart = miColStart;
        this.miColEnd = miColEnd;
    }

    /**
     * read_mv: reads the difference to a predicted motion vector and returns the result, packed.
     */
    int readMv(int prediction, int context) {
        int joint = this.decoder.symbol(Cdfs.MV_JOINT + (context * Cdfs.MV_JOINT_SIZE), 4);
        int row = BlockCommands.mvRow(prediction);
        int column = BlockCommands.mvColumn(prediction);
        if (joint >= 2) row += this.readComponent(context * 2);
        if ((joint & 1) != 0) column += this.readComponent((context * 2) + 1);
        return BlockCommands.packMv(row, column);
    }

    /**
     * read_mv_component.
     *
     * @param context MvCtx * 2 + comp.
     */
    private int readComponent(int context) {
        RangeDecoder decoder = this.decoder;
        boolean negative = decoder.bool(Cdfs.MV_SIGN + (context * Cdfs.MV_SIGN_SIZE));
        int mvClass = decoder.symbol(Cdfs.MV_CLASS + (context * Cdfs.MV_CLASS_SIZE), 11);
        int integer = 0;
        int fraction = 3;
        int high = 1;
        int base = 0;
        if (mvClass == 0) {
            if (decoder.bool(Cdfs.MV_CLASS0_BIT + (context * Cdfs.MV_CLASS0_BIT_SIZE))) integer = 1;
            if (!this.integerOnly) fraction = decoder.symbol(Cdfs.MV_CLASS0_FR + (((context * 2) + integer) * Cdfs.MV_CLASS0_FR_SIZE), 4);
            if (this.highPrecision) high = decoder.bool(Cdfs.MV_CLASS0_HP + (context * Cdfs.MV_CLASS0_HP_SIZE)) ? 1 : 0;
        } else {
            for (int i = 0; i < mvClass; i++) {
                if (decoder.bool(Cdfs.MV_BIT + (((context * 10) + i) * Cdfs.MV_BIT_SIZE))) integer |= 1 << i;
            }
            base = 2 << (mvClass + 2);
            if (!this.integerOnly) fraction = decoder.symbol(Cdfs.MV_FR + (context * Cdfs.MV_FR_SIZE), 4);
            if (this.highPrecision) high = decoder.bool(Cdfs.MV_HP + (context * Cdfs.MV_HP_SIZE)) ? 1 : 0;
        }
        int magnitude = base + ((integer << 3) | (fraction << 1) | high) + 1;
        return negative ? -magnitude : magnitude;
    }

    /**
     * assign_mv for intra block copy.
     *
     * @throws IllegalStateException If the vector points to pixels that can't be used. Only broken streams have such vectors.
     */
    void readIntrabcMv() {
        int prediction = this.predictor.refStackMv0[0];
        if (prediction == 0) prediction = this.predictor.refStackMv0[1];
        if (prediction == 0) {
            int superblockSize4 = this.use128x128Superblock ? 32 : 16;
            if ((this.block.miRow - superblockSize4) < this.miRowStart) {
                prediction = BlockCommands.packMv(0, -((superblockSize4 * 4) + INTRABC_DELAY_PIXELS) * 8);
            } else {
                prediction = BlockCommands.packMv(-(superblockSize4 * 4 * 8), 0);
            }
        }
        this.block.mv0 = this.readMv(prediction, INTRABC_CONTEXT);
        this.block.mv1 = 0;
        if (!this.isValidIntrabcMv()) throw new IllegalStateException("Invalid AV1 intra block copy vector");
    }

    /** is_mv_valid for intra block copy. */
    private boolean isValidIntrabcMv() {
        Block block = this.block;
        int mvRow = BlockCommands.mvRow(block.mv0);
        int mvColumn = BlockCommands.mvColumn(block.mv0);
        if ((Math.abs(mvRow) >= (1 << 14)) || (Math.abs(mvColumn) >= (1 << 14)) || (((mvRow | mvColumn) & 7) != 0)) return false;
        int top = (block.miRow * 4) + (mvRow >> 3);
        int left = (block.miCol * 4) + (mvColumn >> 3);
        int bottom = top + (block.height4 * 4);
        int right = left + (block.width4 * 4);
        if (block.hasChroma) {
            if (block.width4 == 1) left -= 4;
            if (block.height4 == 1) top -= 4;
        }
        if ((top < (this.miRowStart * 4)) || (left < (this.miColStart * 4)) || (bottom > (this.miRowEnd * 4)) || (right > (this.miColEnd * 4))) return false;
        int superblockShift = this.use128x128Superblock ? 7 : 6;
        int superblockRow = (block.miRow * 4) >> superblockShift;
        int column64 = block.miCol >> 4;
        int sourceSuperblockRow = (bottom - 1) >> superblockShift;
        int sourceColumn64 = (right - 1) >> 6;
        int columns64 = ((this.miColEnd - this.miColStart - 1) >> 4) + 1;
        if (((sourceSuperblockRow * columns64) + sourceColumn64) >= ((superblockRow * columns64) + column64 - INTRABC_DELAY_SB64)) return false;
        // The source has to stay behind a diagonal wavefront, so decoders can reconstruct several superblock rows at the same time
        int gradient = 1 + INTRABC_DELAY_SB64 + (this.use128x128Superblock ? 1 : 0);
        int wavefrontOffset = gradient * (superblockRow - sourceSuperblockRow);
        return (sourceSuperblockRow <= superblockRow) && (sourceColumn64 < (column64 - INTRABC_DELAY_SB64 + wavefrontOffset));
    }

}

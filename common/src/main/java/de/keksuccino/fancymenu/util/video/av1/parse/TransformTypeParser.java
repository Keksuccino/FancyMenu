package de.keksuccino.fancymenu.util.video.av1.parse;

import de.keksuccino.fancymenu.util.video.av1.Av1Constants;
import de.keksuccino.fancymenu.util.video.av1.Av1Tables;
import de.keksuccino.fancymenu.util.video.av1.entropy.Cdfs;
import de.keksuccino.fancymenu.util.video.av1.entropy.RangeDecoder;
import de.keksuccino.fancymenu.util.video.av1.header.FrameHeader;
import org.jetbrains.annotations.NotNull;
import java.util.Arrays;

/**
 * Finds out the transform types of transform blocks (sections 5.11.40, 5.11.47 and 5.11.48 of the specification). They are only coded for luma.
 */
final class TransformTypeParser {

    /** Transform sets (get_tx_set). The numbers of the intra and inter sets are independent of each other. */
    private static final int SET_DCT_ONLY = 0;
    private static final int SET_INTRA_1 = 1;
    private static final int SET_INTRA_2 = 2;
    private static final int SET_INTER_1 = 1;
    private static final int SET_INTER_2 = 2;
    private static final int SET_INTER_3 = 3;
    /** Tx_Type_In_Set_Intra and Tx_Type_In_Set_Inter: one bit per transform type. */
    private static final int[] INTRA_SET_TYPES = {0x0001, 0x0E0F, 0x020F};
    private static final int[] INTER_SET_TYPES = {0x0001, 0xFFFF, 0x0FFF, 0x0201};
    /** Tx_Type_Intra_Inv_Set1 and so on: the transform type of every symbol. */
    private static final byte[] INTRA_SET1_TYPES = {
            Av1Constants.IDTX, Av1Constants.DCT_DCT, Av1Constants.V_DCT, Av1Constants.H_DCT, Av1Constants.ADST_ADST, Av1Constants.ADST_DCT, Av1Constants.DCT_ADST
    };
    private static final byte[] INTRA_SET2_TYPES = {
            Av1Constants.IDTX, Av1Constants.DCT_DCT, Av1Constants.ADST_ADST, Av1Constants.ADST_DCT, Av1Constants.DCT_ADST
    };
    private static final byte[] INTER_SET1_TYPES = {
            Av1Constants.IDTX, Av1Constants.V_DCT, Av1Constants.H_DCT, Av1Constants.V_ADST, Av1Constants.H_ADST, Av1Constants.V_FLIPADST, Av1Constants.H_FLIPADST,
            Av1Constants.DCT_DCT, Av1Constants.ADST_DCT, Av1Constants.DCT_ADST, Av1Constants.FLIPADST_DCT, Av1Constants.DCT_FLIPADST, Av1Constants.ADST_ADST,
            Av1Constants.FLIPADST_FLIPADST, Av1Constants.ADST_FLIPADST, Av1Constants.FLIPADST_ADST
    };
    private static final byte[] INTER_SET2_TYPES = {
            Av1Constants.IDTX, Av1Constants.V_DCT, Av1Constants.H_DCT, Av1Constants.DCT_DCT, Av1Constants.ADST_DCT, Av1Constants.DCT_ADST, Av1Constants.FLIPADST_DCT,
            Av1Constants.DCT_FLIPADST, Av1Constants.ADST_ADST, Av1Constants.FLIPADST_FLIPADST, Av1Constants.ADST_FLIPADST, Av1Constants.FLIPADST_ADST
    };
    /** Filter_Intra_Mode_To_Intra_Dir. */
    private static final byte[] FILTER_INTRA_MODES = {
            Av1Constants.DC_PRED, Av1Constants.V_PRED, Av1Constants.H_PRED, Av1Constants.D157_PRED, Av1Constants.DC_PRED
    };

    /** TxTypes of the current inter block, per 4x4 luma pixels relative to the block, 32 entries per row. */
    private final byte[] lumaTypes = new byte[32 * 32];
    /** If blocks of a segment have transform types: get_qindex( 1, segment_id ) &gt; 0. */
    private final boolean[] codedTypes = new boolean[Av1Constants.MAX_SEGMENTS];
    private FrameHeader header;
    private RangeDecoder decoder;

    void startTile(@NotNull FrameHeader header, @NotNull RangeDecoder decoder) {
        this.header = header;
        this.decoder = decoder;
        for (int segment = 0; segment < Av1Constants.MAX_SEGMENTS; segment++) {
            this.codedTypes[segment] = header.getQIndex(segment, header.baseQIdx) > 0;
        }
    }

    /**
     * get_tx_set of the specification.
     */
    private int txSet(Block block, int txSize) {
        int sqrUp = Av1Tables.TX_SIZE_SQR_UP[txSize];
        if (sqrUp > Av1Constants.TX_32X32) return SET_DCT_ONLY;
        boolean is16x16 = Av1Tables.TX_SIZE_SQR[txSize] == Av1Constants.TX_16X16;
        if (block.isInter) {
            if (this.header.reducedTxSet || (sqrUp == Av1Constants.TX_32X32)) return SET_INTER_3;
            return is16x16 ? SET_INTER_2 : SET_INTER_1;
        }
        if (sqrUp == Av1Constants.TX_32X32) return SET_DCT_ONLY;
        return (this.header.reducedTxSet || is16x16) ? SET_INTRA_2 : SET_INTRA_1;
    }

    /**
     * transform_type of the specification: reads the type of a luma transform block that isn't all 0.
     */
    int readLuma(@NotNull Block block, int txSize) {
        int set = this.txSet(block, txSize);
        if ((set == SET_DCT_ONLY) || !this.codedTypes[block.segmentId]) return Av1Constants.DCT_DCT;
        int sqr = Av1Tables.TX_SIZE_SQR[txSize];
        if (block.isInter) {
            return switch (set) {
                case SET_INTER_1 -> INTER_SET1_TYPES[this.decoder.symbol(Cdfs.INTER_TX_TYPE_SET1 + (sqr * Cdfs.INTER_TX_TYPE_SET1_SIZE), 16)];
                case SET_INTER_2 -> INTER_SET2_TYPES[this.decoder.symbol(Cdfs.INTER_TX_TYPE_SET2, 12)];
                default -> this.decoder.bool(Cdfs.INTER_TX_TYPE_SET3 + (sqr * Cdfs.INTER_TX_TYPE_SET3_SIZE)) ? Av1Constants.DCT_DCT : Av1Constants.IDTX;
            };
        }
        int mode = (sqr * 13) + (block.useFilterIntra ? FILTER_INTRA_MODES[block.filterIntraMode] : block.yMode);
        if (set == SET_INTRA_1) return INTRA_SET1_TYPES[this.decoder.symbol(Cdfs.INTRA_TX_TYPE_SET1 + (mode * Cdfs.INTRA_TX_TYPE_SET1_SIZE), 7)];
        return INTRA_SET2_TYPES[this.decoder.symbol(Cdfs.INTRA_TX_TYPE_SET2 + (mode * Cdfs.INTRA_TX_TYPE_SET2_SIZE), 5)];
    }

    /**
     * Stores the type of a luma transform block of an inter block for {@link #getChroma}. Blocks that are all 0 have the type DCT_DCT.
     *
     * @param x4 Position in the block, in units of 4 pixels.
     */
    void storeLuma(int x4, int y4, int width4, int height4, int txType) {
        for (int y = y4; y < y4 + height4; y++) {
            Arrays.fill(this.lumaTypes, (y << 5) + x4, (y << 5) + x4 + width4, (byte) txType);
        }
    }

    /**
     * compute_tx_type for chroma: inter blocks use the type of the luma transform block at the same position, intra blocks the default type of their mode.
     *
     * @param x4 Position in the chroma block, in units of 4 pixels.
     */
    int getChroma(@NotNull Block block, int txSize, int x4, int y4) {
        if (block.lossless) return Av1Constants.DCT_DCT;
        int set = this.txSet(block, txSize);
        int txType = block.isInter ? this.lumaTypes[(y4 << 6) + (x4 << 1)] : Av1Tables.MODE_TO_TX_TYPE[block.uvMode];
        int allowed = block.isInter ? INTER_SET_TYPES[set] : INTRA_SET_TYPES[set];
        return (((allowed >> txType) & 1) != 0) ? txType : Av1Constants.DCT_DCT;
    }

}

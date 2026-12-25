package de.keksuccino.fancymenu.util.video.av1;

/**
 * Constants of the AV1 specification, with the names and values from there.
 */
public final class Av1Constants {

    // Values of sequence header elements that leave the choice to the frame headers
    public static final int SELECT_SCREEN_CONTENT_TOOLS = 2;
    public static final int SELECT_INTEGER_MV = 2;

    // Frame types
    public static final int KEY_FRAME = 0;
    public static final int INTER_FRAME = 1;
    public static final int INTRA_ONLY_FRAME = 2;
    public static final int SWITCH_FRAME = 3;

    /** The denominator of super resolution that stands for no scaling, and the numerator of all others. */
    public static final int SUPERRES_NUM = 8;

    // Reference frames
    public static final int NONE = -1;
    public static final int INTRA_FRAME = 0;
    public static final int LAST_FRAME = 1;
    public static final int LAST2_FRAME = 2;
    public static final int LAST3_FRAME = 3;
    public static final int GOLDEN_FRAME = 4;
    public static final int BWDREF_FRAME = 5;
    public static final int ALTREF2_FRAME = 6;
    public static final int ALTREF_FRAME = 7;
    public static final int NUM_REF_FRAMES = 8;
    public static final int REFS_PER_FRAME = 7;
    public static final int TOTAL_REFS_PER_FRAME = 8;
    public static final int PRIMARY_REF_NONE = 7;

    // Block sizes
    public static final int BLOCK_4X4 = 0;
    public static final int BLOCK_4X8 = 1;
    public static final int BLOCK_8X4 = 2;
    public static final int BLOCK_8X8 = 3;
    public static final int BLOCK_8X16 = 4;
    public static final int BLOCK_16X8 = 5;
    public static final int BLOCK_16X16 = 6;
    public static final int BLOCK_16X32 = 7;
    public static final int BLOCK_32X16 = 8;
    public static final int BLOCK_32X32 = 9;
    public static final int BLOCK_32X64 = 10;
    public static final int BLOCK_64X32 = 11;
    public static final int BLOCK_64X64 = 12;
    public static final int BLOCK_64X128 = 13;
    public static final int BLOCK_128X64 = 14;
    public static final int BLOCK_128X128 = 15;
    public static final int BLOCK_4X16 = 16;
    public static final int BLOCK_16X4 = 17;
    public static final int BLOCK_8X32 = 18;
    public static final int BLOCK_32X8 = 19;
    public static final int BLOCK_16X64 = 20;
    public static final int BLOCK_64X16 = 21;
    public static final int BLOCK_SIZES = 22;
    public static final int BLOCK_INVALID = 22;

    // Partitions
    public static final int PARTITION_NONE = 0;
    public static final int PARTITION_HORZ = 1;
    public static final int PARTITION_VERT = 2;
    public static final int PARTITION_SPLIT = 3;
    public static final int PARTITION_HORZ_A = 4;
    public static final int PARTITION_HORZ_B = 5;
    public static final int PARTITION_VERT_A = 6;
    public static final int PARTITION_VERT_B = 7;
    public static final int PARTITION_HORZ_4 = 8;
    public static final int PARTITION_VERT_4 = 9;

    // Intra modes. UV_CFL_PRED only exists for chroma.
    public static final int DC_PRED = 0;
    public static final int V_PRED = 1;
    public static final int H_PRED = 2;
    public static final int D45_PRED = 3;
    public static final int D135_PRED = 4;
    public static final int D113_PRED = 5;
    public static final int D157_PRED = 6;
    public static final int D203_PRED = 7;
    public static final int D67_PRED = 8;
    public static final int SMOOTH_PRED = 9;
    public static final int SMOOTH_V_PRED = 10;
    public static final int SMOOTH_H_PRED = 11;
    public static final int PAETH_PRED = 12;
    public static final int UV_CFL_PRED = 13;
    public static final int INTRA_MODES = 13;

    // Inter modes, which use the numbers after the intra modes
    public static final int NEARESTMV = 14;
    public static final int NEARMV = 15;
    public static final int GLOBALMV = 16;
    public static final int NEWMV = 17;
    public static final int NEAREST_NEARESTMV = 18;
    public static final int NEAR_NEARMV = 19;
    public static final int NEAREST_NEWMV = 20;
    public static final int NEW_NEARESTMV = 21;
    public static final int NEAR_NEWMV = 22;
    public static final int NEW_NEARMV = 23;
    public static final int GLOBAL_GLOBALMV = 24;
    public static final int NEW_NEWMV = 25;

    // Motion modes
    public static final int SIMPLE = 0;
    public static final int OBMC = 1;
    public static final int LOCALWARP = 2;

    // Compound types
    public static final int COMPOUND_WEDGE = 0;
    public static final int COMPOUND_DIFFWTD = 1;
    public static final int COMPOUND_AVERAGE = 2;
    public static final int COMPOUND_INTRA = 3;
    public static final int COMPOUND_DISTANCE = 4;

    // Inter-intra modes
    public static final int II_DC_PRED = 0;
    public static final int II_V_PRED = 1;
    public static final int II_H_PRED = 2;
    public static final int II_SMOOTH_PRED = 3;

    // Interpolation filters
    public static final int EIGHTTAP = 0;
    public static final int EIGHTTAP_SMOOTH = 1;
    public static final int EIGHTTAP_SHARP = 2;
    public static final int BILINEAR = 3;
    public static final int SWITCHABLE = 4;

    // Warp model types
    public static final int IDENTITY = 0;
    public static final int TRANSLATION = 1;
    public static final int ROTZOOM = 2;
    public static final int AFFINE = 3;
    public static final int WARPEDMODEL_PREC_BITS = 16;

    // Transform sizes
    public static final int TX_4X4 = 0;
    public static final int TX_8X8 = 1;
    public static final int TX_16X16 = 2;
    public static final int TX_32X32 = 3;
    public static final int TX_64X64 = 4;
    public static final int TX_4X8 = 5;
    public static final int TX_8X4 = 6;
    public static final int TX_8X16 = 7;
    public static final int TX_16X8 = 8;
    public static final int TX_16X32 = 9;
    public static final int TX_32X16 = 10;
    public static final int TX_32X64 = 11;
    public static final int TX_64X32 = 12;
    public static final int TX_4X16 = 13;
    public static final int TX_16X4 = 14;
    public static final int TX_8X32 = 15;
    public static final int TX_32X8 = 16;
    public static final int TX_16X64 = 17;
    public static final int TX_64X16 = 18;
    public static final int TX_SIZES_ALL = 19;

    // Transform modes
    public static final int ONLY_4X4 = 0;
    public static final int TX_MODE_LARGEST = 1;
    public static final int TX_MODE_SELECT = 2;

    // Transform types, the vertical type comes first in the name
    public static final int DCT_DCT = 0;
    public static final int ADST_DCT = 1;
    public static final int DCT_ADST = 2;
    public static final int ADST_ADST = 3;
    public static final int FLIPADST_DCT = 4;
    public static final int DCT_FLIPADST = 5;
    public static final int FLIPADST_FLIPADST = 6;
    public static final int ADST_FLIPADST = 7;
    public static final int FLIPADST_ADST = 8;
    public static final int IDTX = 9;
    public static final int V_DCT = 10;
    public static final int H_DCT = 11;
    public static final int V_ADST = 12;
    public static final int H_ADST = 13;
    public static final int V_FLIPADST = 14;
    public static final int H_FLIPADST = 15;

    // Segmentation
    public static final int MAX_SEGMENTS = 8;
    public static final int SEG_LVL_ALT_Q = 0;
    public static final int SEG_LVL_ALT_LF_Y_V = 1;
    public static final int SEG_LVL_REF_FRAME = 5;
    public static final int SEG_LVL_SKIP = 6;
    public static final int SEG_LVL_GLOBALMV = 7;
    public static final int SEG_LVL_MAX = 8;

    // Loop filter
    public static final int FRAME_LF_COUNT = 4;
    public static final int MAX_LOOP_FILTER = 63;

    // Loop restoration types
    public static final int RESTORE_NONE = 0;
    public static final int RESTORE_WIENER = 1;
    public static final int RESTORE_SGRPROJ = 2;
    public static final int RESTORE_SWITCHABLE = 3;

    private Av1Constants() {
    }

}

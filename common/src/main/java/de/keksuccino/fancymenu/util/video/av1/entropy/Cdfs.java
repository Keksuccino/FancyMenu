package de.keksuccino.fancymenu.util.video.av1.entropy;

/**
 * Where every adaptive CDF of the AV1 specification lives inside the CDF array of a {@link CdfContext}.<br>
 * For every CDF table there is the index of its first CDF and, as {@code _SIZE}, the distance between two CDFs of the table. A table with the contexts {@code [A][B]}
 * has the CDF of the contexts {@code a} and {@code b} at {@code TABLE + (a * B + b) * TABLE_SIZE}. The motion vector tables start with the contexts {@code [MvCtx][comp]}
 * ({@code [MvCtx]} for the joint type), like in the specification.<br>
 * All code outside of this package has to use these constants and never assume a layout.<br><br>
 *
 * A CDF with N symbols is stored as N - 1 inverse values (32768 - cdf[ i ]), three per long: value {@code i} has the 15 bits from bit {@code (i % 3) * 19} of the long
 * {@code i / 3}. Values after the last one are 0. The 4 bits above every value are 0 too, because {@link RangeDecoder} calculates with all three values at once and needs
 * the space.<br>
 * The adaptation counter (cdf[ N ], 0 to 32) is in the highest 7 bits of the first long, which are {@code 16 * (3 + min(log2(N), 2)) + counter}. This way the highest 3 bits
 * are always the adaptation rate.
 */
public final class Cdfs {

    /** 13 symbols, contexts [5][5]. */
    public static final int INTRA_FRAME_Y_MODE = 0;
    public static final int INTRA_FRAME_Y_MODE_SIZE = 4;
    /** 13 symbols, contexts [4]. */
    public static final int Y_MODE = 100;
    public static final int Y_MODE_SIZE = 4;
    /** 13 symbols, contexts [13]. */
    public static final int UV_MODE_CFL_NOT_ALLOWED = 116;
    public static final int UV_MODE_CFL_NOT_ALLOWED_SIZE = 4;
    /** 14 symbols, contexts [13]. */
    public static final int UV_MODE_CFL_ALLOWED = 168;
    public static final int UV_MODE_CFL_ALLOWED_SIZE = 5;
    /** 7 symbols, contexts [8]. */
    public static final int ANGLE_DELTA = 233;
    public static final int ANGLE_DELTA_SIZE = 2;
    /** 2 symbols. */
    public static final int INTRABC = 249;
    public static final int INTRABC_SIZE = 1;
    /** 4 symbols, contexts [4]. */
    public static final int PARTITION_W8 = 250;
    public static final int PARTITION_W8_SIZE = 1;
    /** 10 symbols, contexts [4]. */
    public static final int PARTITION_W16 = 254;
    public static final int PARTITION_W16_SIZE = 3;
    /** 10 symbols, contexts [4]. */
    public static final int PARTITION_W32 = 266;
    public static final int PARTITION_W32_SIZE = 3;
    /** 10 symbols, contexts [4]. */
    public static final int PARTITION_W64 = 278;
    public static final int PARTITION_W64_SIZE = 3;
    /** 8 symbols, contexts [4]. */
    public static final int PARTITION_W128 = 290;
    public static final int PARTITION_W128_SIZE = 3;
    /** 2 symbols, contexts [3]. */
    public static final int TX_8X8 = 302;
    public static final int TX_8X8_SIZE = 1;
    /** 3 symbols, contexts [3]. */
    public static final int TX_16X16 = 305;
    public static final int TX_16X16_SIZE = 1;
    /** 3 symbols, contexts [3]. */
    public static final int TX_32X32 = 308;
    public static final int TX_32X32_SIZE = 1;
    /** 3 symbols, contexts [3]. */
    public static final int TX_64X64 = 311;
    public static final int TX_64X64_SIZE = 1;
    /** 2 symbols, contexts [21]. */
    public static final int TXFM_SPLIT = 314;
    public static final int TXFM_SPLIT_SIZE = 1;
    /** 5 symbols. */
    public static final int FILTER_INTRA_MODE = 335;
    public static final int FILTER_INTRA_MODE_SIZE = 2;
    /** 2 symbols, contexts [22]. */
    public static final int FILTER_INTRA = 337;
    public static final int FILTER_INTRA_SIZE = 1;
    /** 8 symbols, contexts [3]. */
    public static final int SEGMENT_ID = 359;
    public static final int SEGMENT_ID_SIZE = 3;
    /** 2 symbols, contexts [3]. */
    public static final int SEGMENT_ID_PREDICTED = 368;
    public static final int SEGMENT_ID_PREDICTED_SIZE = 1;
    /** 2 symbols, contexts [2][2]. */
    public static final int MV_CLASS0_HP = 371;
    public static final int MV_CLASS0_HP_SIZE = 1;
    /** 2 symbols, contexts [2][2]. */
    public static final int MV_HP = 375;
    public static final int MV_HP_SIZE = 1;
    /** 2 symbols, contexts [2][2]. */
    public static final int MV_SIGN = 379;
    public static final int MV_SIGN_SIZE = 1;
    /** 2 symbols, contexts [2][2][10]. */
    public static final int MV_BIT = 383;
    public static final int MV_BIT_SIZE = 1;
    /** 2 symbols, contexts [2][2]. */
    public static final int MV_CLASS0_BIT = 423;
    public static final int MV_CLASS0_BIT_SIZE = 1;
    /** 2 symbols, contexts [6]. */
    public static final int NEW_MV = 427;
    public static final int NEW_MV_SIZE = 1;
    /** 2 symbols, contexts [2]. */
    public static final int ZERO_MV = 433;
    public static final int ZERO_MV_SIZE = 1;
    /** 2 symbols, contexts [6]. */
    public static final int REF_MV = 435;
    public static final int REF_MV_SIZE = 1;
    /** 2 symbols, contexts [3]. */
    public static final int DRL_MODE = 441;
    public static final int DRL_MODE_SIZE = 1;
    /** 2 symbols, contexts [4]. */
    public static final int IS_INTER = 444;
    public static final int IS_INTER_SIZE = 1;
    /** 2 symbols, contexts [5]. */
    public static final int COMP_MODE = 448;
    public static final int COMP_MODE_SIZE = 1;
    /** 2 symbols, contexts [3]. */
    public static final int SKIP_MODE = 453;
    public static final int SKIP_MODE_SIZE = 1;
    /** 2 symbols, contexts [3]. */
    public static final int SKIP = 456;
    public static final int SKIP_SIZE = 1;
    /** 2 symbols, contexts [3][3]. */
    public static final int COMP_REF = 459;
    public static final int COMP_REF_SIZE = 1;
    /** 2 symbols, contexts [3][2]. */
    public static final int COMP_BWD_REF = 468;
    public static final int COMP_BWD_REF_SIZE = 1;
    /** 2 symbols, contexts [3][6]. */
    public static final int SINGLE_REF = 474;
    public static final int SINGLE_REF_SIZE = 1;
    /** 8 symbols, contexts [8]. */
    public static final int COMPOUND_MODE = 492;
    public static final int COMPOUND_MODE_SIZE = 3;
    /** 3 symbols, contexts [16]. */
    public static final int INTERP_FILTER = 516;
    public static final int INTERP_FILTER_SIZE = 1;
    /** 3 symbols, contexts [22]. */
    public static final int MOTION_MODE = 532;
    public static final int MOTION_MODE_SIZE = 1;
    /** 4 symbols, contexts [2]. */
    public static final int MV_JOINT = 554;
    public static final int MV_JOINT_SIZE = 1;
    /** 11 symbols, contexts [2][2]. */
    public static final int MV_CLASS = 556;
    public static final int MV_CLASS_SIZE = 4;
    /** 4 symbols, contexts [2][2][2]. */
    public static final int MV_CLASS0_FR = 572;
    public static final int MV_CLASS0_FR_SIZE = 1;
    /** 4 symbols, contexts [2][2]. */
    public static final int MV_FR = 580;
    public static final int MV_FR_SIZE = 1;
    /** 7 symbols, contexts [7]. */
    public static final int PALETTE_Y_SIZE = 584;
    public static final int PALETTE_Y_SIZE_SIZE = 2;
    /** 7 symbols, contexts [7]. */
    public static final int PALETTE_UV_SIZE = 598;
    public static final int PALETTE_UV_SIZE_SIZE = 2;
    /** 2 symbols, contexts [5]. */
    public static final int PALETTE_SIZE_2_Y_COLOR = 612;
    public static final int PALETTE_SIZE_2_Y_COLOR_SIZE = 1;
    /** 3 symbols, contexts [5]. */
    public static final int PALETTE_SIZE_3_Y_COLOR = 617;
    public static final int PALETTE_SIZE_3_Y_COLOR_SIZE = 1;
    /** 4 symbols, contexts [5]. */
    public static final int PALETTE_SIZE_4_Y_COLOR = 622;
    public static final int PALETTE_SIZE_4_Y_COLOR_SIZE = 1;
    /** 5 symbols, contexts [5]. */
    public static final int PALETTE_SIZE_5_Y_COLOR = 627;
    public static final int PALETTE_SIZE_5_Y_COLOR_SIZE = 2;
    /** 6 symbols, contexts [5]. */
    public static final int PALETTE_SIZE_6_Y_COLOR = 637;
    public static final int PALETTE_SIZE_6_Y_COLOR_SIZE = 2;
    /** 7 symbols, contexts [5]. */
    public static final int PALETTE_SIZE_7_Y_COLOR = 647;
    public static final int PALETTE_SIZE_7_Y_COLOR_SIZE = 2;
    /** 8 symbols, contexts [5]. */
    public static final int PALETTE_SIZE_8_Y_COLOR = 657;
    public static final int PALETTE_SIZE_8_Y_COLOR_SIZE = 3;
    /** 2 symbols, contexts [5]. */
    public static final int PALETTE_SIZE_2_UV_COLOR = 672;
    public static final int PALETTE_SIZE_2_UV_COLOR_SIZE = 1;
    /** 3 symbols, contexts [5]. */
    public static final int PALETTE_SIZE_3_UV_COLOR = 677;
    public static final int PALETTE_SIZE_3_UV_COLOR_SIZE = 1;
    /** 4 symbols, contexts [5]. */
    public static final int PALETTE_SIZE_4_UV_COLOR = 682;
    public static final int PALETTE_SIZE_4_UV_COLOR_SIZE = 1;
    /** 5 symbols, contexts [5]. */
    public static final int PALETTE_SIZE_5_UV_COLOR = 687;
    public static final int PALETTE_SIZE_5_UV_COLOR_SIZE = 2;
    /** 6 symbols, contexts [5]. */
    public static final int PALETTE_SIZE_6_UV_COLOR = 697;
    public static final int PALETTE_SIZE_6_UV_COLOR_SIZE = 2;
    /** 7 symbols, contexts [5]. */
    public static final int PALETTE_SIZE_7_UV_COLOR = 707;
    public static final int PALETTE_SIZE_7_UV_COLOR_SIZE = 2;
    /** 8 symbols, contexts [5]. */
    public static final int PALETTE_SIZE_8_UV_COLOR = 717;
    public static final int PALETTE_SIZE_8_UV_COLOR_SIZE = 3;
    /** 2 symbols, contexts [7][3]. */
    public static final int PALETTE_Y_MODE = 732;
    public static final int PALETTE_Y_MODE_SIZE = 1;
    /** 2 symbols, contexts [2]. */
    public static final int PALETTE_UV_MODE = 753;
    public static final int PALETTE_UV_MODE_SIZE = 1;
    /** 4 symbols. */
    public static final int DELTA_Q = 755;
    public static final int DELTA_Q_SIZE = 1;
    /** 4 symbols. */
    public static final int DELTA_LF = 756;
    public static final int DELTA_LF_SIZE = 1;
    /** 7 symbols, contexts [2][13]. */
    public static final int INTRA_TX_TYPE_SET1 = 757;
    public static final int INTRA_TX_TYPE_SET1_SIZE = 2;
    /** 5 symbols, contexts [3][13]. */
    public static final int INTRA_TX_TYPE_SET2 = 809;
    public static final int INTRA_TX_TYPE_SET2_SIZE = 2;
    /** 16 symbols, contexts [2]. */
    public static final int INTER_TX_TYPE_SET1 = 887;
    public static final int INTER_TX_TYPE_SET1_SIZE = 5;
    /** 12 symbols. */
    public static final int INTER_TX_TYPE_SET2 = 897;
    public static final int INTER_TX_TYPE_SET2_SIZE = 4;
    /** 2 symbols, contexts [4]. */
    public static final int INTER_TX_TYPE_SET3 = 901;
    public static final int INTER_TX_TYPE_SET3_SIZE = 1;
    /** 2 symbols, contexts [6]. */
    public static final int COMPOUND_IDX = 905;
    public static final int COMPOUND_IDX_SIZE = 1;
    /** 2 symbols, contexts [6]. */
    public static final int COMP_GROUP_IDX = 911;
    public static final int COMP_GROUP_IDX_SIZE = 1;
    /** 2 symbols, contexts [22]. */
    public static final int COMPOUND_TYPE = 917;
    public static final int COMPOUND_TYPE_SIZE = 1;
    /** 2 symbols, contexts [3]. */
    public static final int INTER_INTRA = 939;
    public static final int INTER_INTRA_SIZE = 1;
    /** 4 symbols, contexts [3]. */
    public static final int INTER_INTRA_MODE = 942;
    public static final int INTER_INTRA_MODE_SIZE = 1;
    /** 16 symbols, contexts [22]. */
    public static final int WEDGE_INDEX = 945;
    public static final int WEDGE_INDEX_SIZE = 5;
    /** 2 symbols, contexts [22]. */
    public static final int WEDGE_INTER_INTRA = 1055;
    public static final int WEDGE_INTER_INTRA_SIZE = 1;
    /** 2 symbols, contexts [22]. */
    public static final int USE_OBMC = 1077;
    public static final int USE_OBMC_SIZE = 1;
    /** 2 symbols, contexts [5]. */
    public static final int COMP_REF_TYPE = 1099;
    public static final int COMP_REF_TYPE_SIZE = 1;
    /** 2 symbols, contexts [3][3]. */
    public static final int UNI_COMP_REF = 1104;
    public static final int UNI_COMP_REF_SIZE = 1;
    /** 8 symbols. */
    public static final int CFL_SIGN = 1113;
    public static final int CFL_SIGN_SIZE = 3;
    /** 16 symbols, contexts [6]. */
    public static final int CFL_ALPHA = 1116;
    public static final int CFL_ALPHA_SIZE = 5;
    /** 2 symbols. */
    public static final int USE_WIENER = 1146;
    public static final int USE_WIENER_SIZE = 1;
    /** 2 symbols. */
    public static final int USE_SGRPROJ = 1147;
    public static final int USE_SGRPROJ_SIZE = 1;
    /** 3 symbols. */
    public static final int RESTORATION_TYPE = 1148;
    public static final int RESTORATION_TYPE_SIZE = 1;
    /** 4 symbols, contexts [4]. */
    public static final int DELTA_LF_MULTI = 1149;
    public static final int DELTA_LF_MULTI_SIZE = 1;
    /** 2 symbols, contexts [5][13]. */
    public static final int TXB_SKIP = 1153;
    public static final int TXB_SKIP_SIZE = 1;
    /** 5 symbols, contexts [2][2]. */
    public static final int EOB_PT_16 = 1218;
    public static final int EOB_PT_16_SIZE = 2;
    /** 6 symbols, contexts [2][2]. */
    public static final int EOB_PT_32 = 1226;
    public static final int EOB_PT_32_SIZE = 2;
    /** 7 symbols, contexts [2][2]. */
    public static final int EOB_PT_64 = 1234;
    public static final int EOB_PT_64_SIZE = 2;
    /** 8 symbols, contexts [2][2]. */
    public static final int EOB_PT_128 = 1242;
    public static final int EOB_PT_128_SIZE = 3;
    /** 9 symbols, contexts [2][2]. */
    public static final int EOB_PT_256 = 1254;
    public static final int EOB_PT_256_SIZE = 3;
    /** 10 symbols, contexts [2]. */
    public static final int EOB_PT_512 = 1266;
    public static final int EOB_PT_512_SIZE = 3;
    /** 11 symbols, contexts [2]. */
    public static final int EOB_PT_1024 = 1272;
    public static final int EOB_PT_1024_SIZE = 4;
    /** 2 symbols, contexts [5][2][9]. */
    public static final int EOB_EXTRA = 1280;
    public static final int EOB_EXTRA_SIZE = 1;
    /** 2 symbols, contexts [2][3]. */
    public static final int DC_SIGN = 1370;
    public static final int DC_SIGN_SIZE = 1;
    /** 3 symbols, contexts [5][2][4]. */
    public static final int COEFF_BASE_EOB = 1376;
    public static final int COEFF_BASE_EOB_SIZE = 1;
    /** 4 symbols, contexts [5][2][42]. */
    public static final int COEFF_BASE = 1416;
    public static final int COEFF_BASE_SIZE = 1;
    /** 4 symbols, contexts [5][2][21]. */
    public static final int COEFF_BR = 1836;
    public static final int COEFF_BR_SIZE = 1;

    /** The number of longs before the CDFs of the coefficients, which all come last. */
    public static final int NON_COEFFICIENT_LENGTH = 1153;
    /** The number of longs of a complete CDF context. */
    public static final int LENGTH = 2046;
    /** Has all bits that an index of a CDF can have. */
    static final int INDEX_MASK = 2047;

    private Cdfs() {
    }

}

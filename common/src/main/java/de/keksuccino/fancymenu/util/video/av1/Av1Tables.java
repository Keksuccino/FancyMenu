package de.keksuccino.fancymenu.util.video.av1;

/**
 * Lookup tables of block and transform sizes from the AV1 specification. All of them are read-only.
 */
public final class Av1Tables {

    /** Width of every block size in units of 4 luma pixels. */
    public static final byte[] BLOCK_WIDTH_4 = {
            1, 1, 2, 2, 2, 4, 4, 4, 8, 8, 8, 16, 16, 16, 32, 32, 1, 4, 2, 8, 4, 16
    };

    /** Height of every block size in units of 4 luma pixels. */
    public static final byte[] BLOCK_HEIGHT_4 = {
            1, 2, 1, 2, 4, 2, 4, 8, 4, 8, 16, 8, 16, 32, 16, 32, 4, 1, 8, 2, 16, 4
    };

    /** Base 2 logarithm of {@link #BLOCK_WIDTH_4}. */
    public static final byte[] BLOCK_WIDTH_4_LOG2 = {
            0, 0, 1, 1, 1, 2, 2, 2, 3, 3, 3, 4, 4, 4, 5, 5, 0, 2, 1, 3, 2, 4
    };

    /** Base 2 logarithm of {@link #BLOCK_HEIGHT_4}. */
    public static final byte[] BLOCK_HEIGHT_4_LOG2 = {
            0, 1, 0, 1, 2, 1, 2, 3, 2, 3, 4, 3, 4, 5, 4, 5, 2, 0, 3, 1, 4, 2
    };

    /** Size_Group: context group of every block size. */
    public static final byte[] SIZE_GROUP = {
            0, 0, 0, 1, 1, 1, 2, 2, 2, 3, 3, 3, 3, 3, 3, 3, 0, 0, 1, 1, 2, 2
    };

    /** Max_Tx_Size_Rect: the largest transform size of every block size. */
    public static final byte[] MAX_TX_SIZE_RECT = {
            Av1Constants.TX_4X4, Av1Constants.TX_4X8, Av1Constants.TX_8X4, Av1Constants.TX_8X8,
            Av1Constants.TX_8X16, Av1Constants.TX_16X8, Av1Constants.TX_16X16, Av1Constants.TX_16X32,
            Av1Constants.TX_32X16, Av1Constants.TX_32X32, Av1Constants.TX_32X64, Av1Constants.TX_64X32,
            Av1Constants.TX_64X64, Av1Constants.TX_64X64, Av1Constants.TX_64X64, Av1Constants.TX_64X64,
            Av1Constants.TX_4X16, Av1Constants.TX_16X4, Av1Constants.TX_8X32, Av1Constants.TX_32X8,
            Av1Constants.TX_16X64, Av1Constants.TX_64X16
    };

    /** Max_Tx_Depth: how often the largest transform of every block size can be split until it is 4x4. */
    public static final byte[] MAX_TX_DEPTH = {
            0, 1, 1, 1, 2, 2, 2, 3, 3, 3, 4, 4, 4, 4, 4, 4, 2, 2, 3, 3, 4, 4
    };

    /** Partition_Subsize, flat: {@code [partition * 22 + block size]}. */
    public static final byte[] PARTITION_SUBSIZE = {
            Av1Constants.BLOCK_4X4, Av1Constants.BLOCK_INVALID, Av1Constants.BLOCK_INVALID, Av1Constants.BLOCK_8X8, Av1Constants.BLOCK_INVALID, Av1Constants.BLOCK_INVALID,
            Av1Constants.BLOCK_16X16, Av1Constants.BLOCK_INVALID, Av1Constants.BLOCK_INVALID, Av1Constants.BLOCK_32X32, Av1Constants.BLOCK_INVALID, Av1Constants.BLOCK_INVALID,
            Av1Constants.BLOCK_64X64, Av1Constants.BLOCK_INVALID, Av1Constants.BLOCK_INVALID, Av1Constants.BLOCK_128X128, Av1Constants.BLOCK_INVALID, Av1Constants.BLOCK_INVALID,
            Av1Constants.BLOCK_INVALID, Av1Constants.BLOCK_INVALID, Av1Constants.BLOCK_INVALID, Av1Constants.BLOCK_INVALID, Av1Constants.BLOCK_INVALID, Av1Constants.BLOCK_INVALID,
            Av1Constants.BLOCK_INVALID, Av1Constants.BLOCK_8X4, Av1Constants.BLOCK_INVALID, Av1Constants.BLOCK_INVALID, Av1Constants.BLOCK_16X8, Av1Constants.BLOCK_INVALID,
            Av1Constants.BLOCK_INVALID, Av1Constants.BLOCK_32X16, Av1Constants.BLOCK_INVALID, Av1Constants.BLOCK_INVALID, Av1Constants.BLOCK_64X32, Av1Constants.BLOCK_INVALID,
            Av1Constants.BLOCK_INVALID, Av1Constants.BLOCK_128X64, Av1Constants.BLOCK_INVALID, Av1Constants.BLOCK_INVALID, Av1Constants.BLOCK_INVALID, Av1Constants.BLOCK_INVALID,
            Av1Constants.BLOCK_INVALID, Av1Constants.BLOCK_INVALID, Av1Constants.BLOCK_INVALID, Av1Constants.BLOCK_INVALID, Av1Constants.BLOCK_INVALID, Av1Constants.BLOCK_4X8,
            Av1Constants.BLOCK_INVALID, Av1Constants.BLOCK_INVALID, Av1Constants.BLOCK_8X16, Av1Constants.BLOCK_INVALID, Av1Constants.BLOCK_INVALID, Av1Constants.BLOCK_16X32,
            Av1Constants.BLOCK_INVALID, Av1Constants.BLOCK_INVALID, Av1Constants.BLOCK_32X64, Av1Constants.BLOCK_INVALID, Av1Constants.BLOCK_INVALID, Av1Constants.BLOCK_64X128,
            Av1Constants.BLOCK_INVALID, Av1Constants.BLOCK_INVALID, Av1Constants.BLOCK_INVALID, Av1Constants.BLOCK_INVALID, Av1Constants.BLOCK_INVALID, Av1Constants.BLOCK_INVALID,
            Av1Constants.BLOCK_INVALID, Av1Constants.BLOCK_INVALID, Av1Constants.BLOCK_INVALID, Av1Constants.BLOCK_4X4, Av1Constants.BLOCK_INVALID, Av1Constants.BLOCK_INVALID,
            Av1Constants.BLOCK_8X8, Av1Constants.BLOCK_INVALID, Av1Constants.BLOCK_INVALID, Av1Constants.BLOCK_16X16, Av1Constants.BLOCK_INVALID, Av1Constants.BLOCK_INVALID,
            Av1Constants.BLOCK_32X32, Av1Constants.BLOCK_INVALID, Av1Constants.BLOCK_INVALID, Av1Constants.BLOCK_64X64, Av1Constants.BLOCK_INVALID, Av1Constants.BLOCK_INVALID,
            Av1Constants.BLOCK_INVALID, Av1Constants.BLOCK_INVALID, Av1Constants.BLOCK_INVALID, Av1Constants.BLOCK_INVALID, Av1Constants.BLOCK_INVALID, Av1Constants.BLOCK_INVALID,
            Av1Constants.BLOCK_INVALID, Av1Constants.BLOCK_8X4, Av1Constants.BLOCK_INVALID, Av1Constants.BLOCK_INVALID, Av1Constants.BLOCK_16X8, Av1Constants.BLOCK_INVALID,
            Av1Constants.BLOCK_INVALID, Av1Constants.BLOCK_32X16, Av1Constants.BLOCK_INVALID, Av1Constants.BLOCK_INVALID, Av1Constants.BLOCK_64X32, Av1Constants.BLOCK_INVALID,
            Av1Constants.BLOCK_INVALID, Av1Constants.BLOCK_128X64, Av1Constants.BLOCK_INVALID, Av1Constants.BLOCK_INVALID, Av1Constants.BLOCK_INVALID, Av1Constants.BLOCK_INVALID,
            Av1Constants.BLOCK_INVALID, Av1Constants.BLOCK_INVALID, Av1Constants.BLOCK_INVALID, Av1Constants.BLOCK_INVALID, Av1Constants.BLOCK_INVALID, Av1Constants.BLOCK_8X4,
            Av1Constants.BLOCK_INVALID, Av1Constants.BLOCK_INVALID, Av1Constants.BLOCK_16X8, Av1Constants.BLOCK_INVALID, Av1Constants.BLOCK_INVALID, Av1Constants.BLOCK_32X16,
            Av1Constants.BLOCK_INVALID, Av1Constants.BLOCK_INVALID, Av1Constants.BLOCK_64X32, Av1Constants.BLOCK_INVALID, Av1Constants.BLOCK_INVALID, Av1Constants.BLOCK_128X64,
            Av1Constants.BLOCK_INVALID, Av1Constants.BLOCK_INVALID, Av1Constants.BLOCK_INVALID, Av1Constants.BLOCK_INVALID, Av1Constants.BLOCK_INVALID, Av1Constants.BLOCK_INVALID,
            Av1Constants.BLOCK_INVALID, Av1Constants.BLOCK_INVALID, Av1Constants.BLOCK_INVALID, Av1Constants.BLOCK_4X8, Av1Constants.BLOCK_INVALID, Av1Constants.BLOCK_INVALID,
            Av1Constants.BLOCK_8X16, Av1Constants.BLOCK_INVALID, Av1Constants.BLOCK_INVALID, Av1Constants.BLOCK_16X32, Av1Constants.BLOCK_INVALID, Av1Constants.BLOCK_INVALID,
            Av1Constants.BLOCK_32X64, Av1Constants.BLOCK_INVALID, Av1Constants.BLOCK_INVALID, Av1Constants.BLOCK_64X128, Av1Constants.BLOCK_INVALID, Av1Constants.BLOCK_INVALID,
            Av1Constants.BLOCK_INVALID, Av1Constants.BLOCK_INVALID, Av1Constants.BLOCK_INVALID, Av1Constants.BLOCK_INVALID, Av1Constants.BLOCK_INVALID, Av1Constants.BLOCK_INVALID,
            Av1Constants.BLOCK_INVALID, Av1Constants.BLOCK_4X8, Av1Constants.BLOCK_INVALID, Av1Constants.BLOCK_INVALID, Av1Constants.BLOCK_8X16, Av1Constants.BLOCK_INVALID,
            Av1Constants.BLOCK_INVALID, Av1Constants.BLOCK_16X32, Av1Constants.BLOCK_INVALID, Av1Constants.BLOCK_INVALID, Av1Constants.BLOCK_32X64, Av1Constants.BLOCK_INVALID,
            Av1Constants.BLOCK_INVALID, Av1Constants.BLOCK_64X128, Av1Constants.BLOCK_INVALID, Av1Constants.BLOCK_INVALID, Av1Constants.BLOCK_INVALID, Av1Constants.BLOCK_INVALID,
            Av1Constants.BLOCK_INVALID, Av1Constants.BLOCK_INVALID, Av1Constants.BLOCK_INVALID, Av1Constants.BLOCK_INVALID, Av1Constants.BLOCK_INVALID, Av1Constants.BLOCK_INVALID,
            Av1Constants.BLOCK_INVALID, Av1Constants.BLOCK_INVALID, Av1Constants.BLOCK_16X4, Av1Constants.BLOCK_INVALID, Av1Constants.BLOCK_INVALID, Av1Constants.BLOCK_32X8,
            Av1Constants.BLOCK_INVALID, Av1Constants.BLOCK_INVALID, Av1Constants.BLOCK_64X16, Av1Constants.BLOCK_INVALID, Av1Constants.BLOCK_INVALID, Av1Constants.BLOCK_INVALID,
            Av1Constants.BLOCK_INVALID, Av1Constants.BLOCK_INVALID, Av1Constants.BLOCK_INVALID, Av1Constants.BLOCK_INVALID, Av1Constants.BLOCK_INVALID, Av1Constants.BLOCK_INVALID,
            Av1Constants.BLOCK_INVALID, Av1Constants.BLOCK_INVALID, Av1Constants.BLOCK_INVALID, Av1Constants.BLOCK_INVALID, Av1Constants.BLOCK_INVALID, Av1Constants.BLOCK_INVALID,
            Av1Constants.BLOCK_4X16, Av1Constants.BLOCK_INVALID, Av1Constants.BLOCK_INVALID, Av1Constants.BLOCK_8X32, Av1Constants.BLOCK_INVALID, Av1Constants.BLOCK_INVALID,
            Av1Constants.BLOCK_16X64, Av1Constants.BLOCK_INVALID, Av1Constants.BLOCK_INVALID, Av1Constants.BLOCK_INVALID, Av1Constants.BLOCK_INVALID, Av1Constants.BLOCK_INVALID,
            Av1Constants.BLOCK_INVALID, Av1Constants.BLOCK_INVALID, Av1Constants.BLOCK_INVALID, Av1Constants.BLOCK_INVALID
    };

    /** Split_Tx_Size: the transform size that every transform size gets split into. */
    public static final byte[] SPLIT_TX_SIZE = {
            Av1Constants.TX_4X4, Av1Constants.TX_4X4, Av1Constants.TX_8X8, Av1Constants.TX_16X16, Av1Constants.TX_32X32,
            Av1Constants.TX_4X4, Av1Constants.TX_4X4, Av1Constants.TX_8X8, Av1Constants.TX_8X8, Av1Constants.TX_16X16,
            Av1Constants.TX_16X16, Av1Constants.TX_32X32, Av1Constants.TX_32X32, Av1Constants.TX_4X8, Av1Constants.TX_8X4,
            Av1Constants.TX_8X16, Av1Constants.TX_16X8, Av1Constants.TX_16X32, Av1Constants.TX_32X16
    };

    /** Mode_To_Txfm: the default transform type of every intra mode, including {@link Av1Constants#UV_CFL_PRED}. */
    public static final byte[] MODE_TO_TX_TYPE = {
            Av1Constants.DCT_DCT, Av1Constants.ADST_DCT, Av1Constants.DCT_ADST, Av1Constants.DCT_DCT, Av1Constants.ADST_ADST,
            Av1Constants.ADST_DCT, Av1Constants.DCT_ADST, Av1Constants.DCT_ADST, Av1Constants.ADST_DCT, Av1Constants.ADST_ADST,
            Av1Constants.ADST_DCT, Av1Constants.DCT_ADST, Av1Constants.ADST_ADST, Av1Constants.DCT_DCT
    };

    /** Tx_Size_Sqr: the square transform size with the shorter side of every transform size. */
    public static final byte[] TX_SIZE_SQR = {
            Av1Constants.TX_4X4, Av1Constants.TX_8X8, Av1Constants.TX_16X16, Av1Constants.TX_32X32, Av1Constants.TX_64X64,
            Av1Constants.TX_4X4, Av1Constants.TX_4X4, Av1Constants.TX_8X8, Av1Constants.TX_8X8, Av1Constants.TX_16X16,
            Av1Constants.TX_16X16, Av1Constants.TX_32X32, Av1Constants.TX_32X32, Av1Constants.TX_4X4, Av1Constants.TX_4X4,
            Av1Constants.TX_8X8, Av1Constants.TX_8X8, Av1Constants.TX_16X16, Av1Constants.TX_16X16
    };

    /** Tx_Size_Sqr_Up: the square transform size with the longer side of every transform size. */
    public static final byte[] TX_SIZE_SQR_UP = {
            Av1Constants.TX_4X4, Av1Constants.TX_8X8, Av1Constants.TX_16X16, Av1Constants.TX_32X32, Av1Constants.TX_64X64,
            Av1Constants.TX_8X8, Av1Constants.TX_8X8, Av1Constants.TX_16X16, Av1Constants.TX_16X16, Av1Constants.TX_32X32,
            Av1Constants.TX_32X32, Av1Constants.TX_64X64, Av1Constants.TX_64X64, Av1Constants.TX_16X16, Av1Constants.TX_16X16,
            Av1Constants.TX_32X32, Av1Constants.TX_32X32, Av1Constants.TX_64X64, Av1Constants.TX_64X64
    };

    /** Width of every transform size in pixels. */
    public static final byte[] TX_WIDTH = {
            4, 8, 16, 32, 64, 4, 8, 8, 16, 16, 32, 32, 64, 4, 16, 8, 32, 16, 64
    };

    /** Height of every transform size in pixels. */
    public static final byte[] TX_HEIGHT = {
            4, 8, 16, 32, 64, 8, 4, 16, 8, 32, 16, 64, 32, 16, 4, 32, 8, 64, 16
    };

    /** Base 2 logarithm of {@link #TX_WIDTH}. */
    public static final byte[] TX_WIDTH_LOG2 = {
            2, 3, 4, 5, 6, 2, 3, 3, 4, 4, 5, 5, 6, 2, 4, 3, 5, 4, 6
    };

    /** Base 2 logarithm of {@link #TX_HEIGHT}. */
    public static final byte[] TX_HEIGHT_LOG2 = {
            2, 3, 4, 5, 6, 3, 2, 4, 3, 5, 4, 6, 5, 4, 2, 5, 3, 6, 4
    };

    /** Wedge_Bits: 4 for block sizes that support wedge masks, otherwise 0. */
    public static final byte[] WEDGE_BITS = {
            0, 0, 0, 4, 4, 4, 4, 4, 4, 4, 0, 0, 0, 0, 0, 0, 0, 0, 4, 4, 0, 0
    };

    /** Subsampled_Size for 4:2:0 video: the block size of the chroma planes for every block size. */
    public static final byte[] CHROMA_BLOCK_SIZE = {
            Av1Constants.BLOCK_4X4, Av1Constants.BLOCK_4X4, Av1Constants.BLOCK_4X4, Av1Constants.BLOCK_4X4, Av1Constants.BLOCK_4X8, Av1Constants.BLOCK_8X4,
            Av1Constants.BLOCK_8X8, Av1Constants.BLOCK_8X16, Av1Constants.BLOCK_16X8, Av1Constants.BLOCK_16X16, Av1Constants.BLOCK_16X32, Av1Constants.BLOCK_32X16,
            Av1Constants.BLOCK_32X32, Av1Constants.BLOCK_32X64, Av1Constants.BLOCK_64X32, Av1Constants.BLOCK_64X64, Av1Constants.BLOCK_4X8, Av1Constants.BLOCK_8X4,
            Av1Constants.BLOCK_4X16, Av1Constants.BLOCK_16X4, Av1Constants.BLOCK_8X32, Av1Constants.BLOCK_32X8
    };

    private Av1Tables() {
    }

}

package de.keksuccino.fancymenu.util.video.av1.parse;

/**
 * The format of the int stream between the parser and the reconstruction ({@link RowCommands}). The parser resolves everything that depends on other blocks (contexts,
 * motion vector prediction, neighbors), so the reconstruction only needs the stream and pixels, and superblocks can get reconstructed while others still get parsed.
 * <p>
 * A superblock is a sequence of blocks in decoding order. "Units" are 4 pixels of the plane they belong to. Every block has these ints:
 * <pre>
 * [header]           see the HEADER constants
 * [position]         miRow &lt;&lt; 16 | miCol
 * [deblock levels]   lvlSeg for vertical luma edges | horizontal luma edges &lt;&lt; 8 | U &lt;&lt; 16 | V &lt;&lt; 24
 * </pre>
 * Intra blocks (HEADER_INTER not set) continue with:
 * <pre>
 * [intra]            see the INTRA constants
 * [cfl]              only if the chroma mode is UV_CFL_PRED: CflAlphaU &lt;&lt; 16 | (CflAlphaV &amp; 0xFFFF)
 * [Y palette]        only with INTRA_PALETTE_Y: [size] [2 ints with 8 colors, 8 bits each, the first color in the lowest bits]
 *                    [ColorMapY of the whole block: 4 bits per pixel, first pixel in the lowest bits, every row starts with a new int and has max(1, width / 8) ints]
 * [UV palette]       only with INTRA_PALETTE_UV: [size] [2 ints with the U colors] [2 ints with the V colors] [ColorMapUV in the same format, with the size of the
 *                    chroma block]
 * </pre>
 * Inter blocks (HEADER_INTER set, also for intra block copy) continue with:
 * <pre>
 * [inter]            see the INTER constants
 * [mv 0]             packed motion vector, see {@link #packMv(int, int)}
 * [mv 1]             only if the second reference frame is above INTRA_FRAME
 * [warp]             only with INTER_LOCAL_WARP_VALID: the 6 values of LocalWarpParams
 * [chroma blocks]    only with INTER_CHROMA_FROM_NEIGHBORS: the blocks that chroma gets predicted from (sub8x8 chroma), row by row, the block itself is the last one.
 *                    There are (block width 4 ? 2 : 1) * (block height 4 ? 2 : 1) of them with 2 ints each: [see the NEIGHBOR constants] [mv 0]
 * [obmc]             only with motion mode OBMC: [number of blocks above | number of blocks on the left &lt;&lt; 8], then all blocks above and all blocks on the left with
 *                    2 ints each: [see the NEIGHBOR constants] [mv 0]
 * </pre>
 * Blocks without HEADER_SKIP end with their transform blocks, in the order of the residual syntax of the specification (luma, U and V per 64x64 chunk). That includes
 * transform blocks without coefficients, but none that start outside of the frame:
 * <pre>
 * [count]            number of transform blocks
 * per transform block:
 *   [transform]      see the TX constants
 *   [coefficients]   for every coefficient that isn't 0: position &lt;&lt; 16 | (value &amp; 0xFFFF). The value is dequantized and fits into a short. The position is the one of
 *                    the specification: row * min(width, 32) + column. They are in the scan order.
 * </pre>
 */
public final class BlockCommands {

    // Header
    /** 5 bits: block size. */
    public static final int HEADER_SIZE_MASK = 31;
    public static final int HEADER_INTER = 1 << 5;
    public static final int HEADER_INTRABC = 1 << 6;
    public static final int HEADER_SKIP = 1 << 7;
    /** HasChroma. Not set if a later block has the chroma pixels of this block, and for monochrome video. */
    public static final int HEADER_CHROMA = 1 << 8;
    public static final int HEADER_LOSSLESS = 1 << 9;
    /** 5 bits: TxSize. It's the size of all luma transform blocks, except for inter blocks without HEADER_SKIP: only their transform blocks know their size. */
    public static final int HEADER_TX_SIZE_SHIFT = 10;
    /** 5 bits: the size of all chroma transform blocks. */
    public static final int HEADER_CHROMA_TX_SIZE_SHIFT = 15;
    /** AvailU, AvailL, AvailUChroma and AvailLChroma. */
    public static final int HEADER_AVAILABLE_ABOVE = 1 << 20;
    public static final int HEADER_AVAILABLE_LEFT = 1 << 21;
    public static final int HEADER_AVAILABLE_ABOVE_CHROMA = 1 << 22;
    public static final int HEADER_AVAILABLE_LEFT_CHROMA = 1 << 23;

    // Intra
    /** 4 bits: YMode. */
    public static final int INTRA_MODE_MASK = 15;
    /** 3 bits: AngleDeltaY + 3. */
    public static final int INTRA_ANGLE_SHIFT = 4;
    /** 4 bits: UVMode. */
    public static final int INTRA_CHROMA_MODE_SHIFT = 7;
    /** 3 bits: AngleDeltaUV + 3. */
    public static final int INTRA_CHROMA_ANGLE_SHIFT = 11;
    public static final int INTRA_USE_FILTER = 1 << 14;
    /** 3 bits: filter_intra_mode. */
    public static final int INTRA_FILTER_MODE_SHIFT = 15;
    /** The result of get_filter_type for luma and chroma: if a neighbor block uses a smooth mode. */
    public static final int INTRA_SMOOTH_NEIGHBOR = 1 << 18;
    public static final int INTRA_SMOOTH_NEIGHBOR_CHROMA = 1 << 19;
    public static final int INTRA_PALETTE_Y = 1 << 20;
    public static final int INTRA_PALETTE_UV = 1 << 21;

    // Inter
    /** 3 bits: RefFrame[ 0 ]. It's 0 (INTRA_FRAME) for intra block copy. */
    public static final int INTER_REF0_MASK = 7;
    /** 3 bits: RefFrame[ 1 ], 0 if there is no second reference frame. Inter-intra blocks have 0 here too and set INTER_INTERINTRA. */
    public static final int INTER_REF1_SHIFT = 3;
    /** 3 bits: compound_type. */
    public static final int INTER_COMPOUND_TYPE_SHIFT = 6;
    /** 2 bits: motion_mode. */
    public static final int INTER_MOTION_MODE_SHIFT = 9;
    /** 2 bits: interp_filter[ 0 ], the vertical filter. */
    public static final int INTER_FILTER_Y_SHIFT = 11;
    /** 2 bits: interp_filter[ 1 ], the horizontal filter. */
    public static final int INTER_FILTER_X_SHIFT = 13;
    public static final int INTER_INTERINTRA = 1 << 15;
    /** 2 bits: interintra_mode. */
    public static final int INTER_INTERINTRA_MODE_SHIFT = 16;
    /** 4 bits: wedge_index, for compound and inter-intra. */
    public static final int INTER_WEDGE_INDEX_SHIFT = 18;
    /** 1 bit: wedge_sign. */
    public static final int INTER_WEDGE_SIGN_SHIFT = 22;
    /** 1 bit: mask_type. */
    public static final int INTER_MASK_TYPE_SHIFT = 23;
    /** If YMode is GLOBALMV or GLOBAL_GLOBALMV. */
    public static final int INTER_GLOBAL_MV = 1 << 24;
    /** If the motion mode is LOCALWARP and LocalValid is 1, so the block has warp parameters. */
    public static final int INTER_LOCAL_WARP_VALID = 1 << 25;
    public static final int INTER_CHROMA_FROM_NEIGHBORS = 1 << 26;

    // Neighbor blocks of sub8x8 chroma and overlapped motion compensation
    /** 5 bits: position in units of 4 luma pixels from the left (blocks above) or top (blocks on the left) edge of the block. Not used for sub8x8 chroma. */
    public static final int NEIGHBOR_POSITION_MASK = 31;
    /** 6 bits: size in units of 4 luma pixels along the shared edge, never reaches over the end of the block. Not used for sub8x8 chroma. */
    public static final int NEIGHBOR_LENGTH_SHIFT = 5;
    /** 3 bits: RefFrame[ 0 ]. */
    public static final int NEIGHBOR_REF_SHIFT = 11;
    /** 2 bits: vertical filter. */
    public static final int NEIGHBOR_FILTER_Y_SHIFT = 14;
    /** 2 bits: horizontal filter. */
    public static final int NEIGHBOR_FILTER_X_SHIFT = 16;

    // Transform blocks
    /** 11 bits: number of coefficients that aren't 0, 0 to 1024. */
    public static final int TX_COUNT_MASK = 2047;
    /** 4 bits: transform type. Lossless blocks always use the Walsh-Hadamard transform instead. */
    public static final int TX_TYPE_SHIFT = 11;
    /** 5 bits: transform size. */
    public static final int TX_SIZE_SHIFT = 15;
    /** 5 bits: horizontal position in units from the left edge of the block in its plane. */
    public static final int TX_X_SHIFT = 20;
    /** 5 bits: vertical position in units from the top edge of the block in its plane. */
    public static final int TX_Y_SHIFT = 25;
    /** 2 bits: plane, unsigned shift needed. */
    public static final int TX_PLANE_SHIFT = 30;

    private BlockCommands() {
    }

    /**
     * Packs a motion vector into an int, in units of 1/8 luma pixels.
     */
    public static int packMv(int row, int column) {
        return (row << 16) | (column & 0xFFFF);
    }

    public static int mvRow(int mv) {
        return mv >> 16;
    }

    public static int mvColumn(int mv) {
        return (short) mv;
    }

}

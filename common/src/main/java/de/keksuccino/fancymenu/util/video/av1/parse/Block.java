package de.keksuccino.fancymenu.util.video.av1.parse;

/**
 * The block that a {@link TileParser} is currently reading. There is one object per parser that gets overwritten for every block, and all parts of the parser share it.
 * The names are the ones of the variables and syntax elements of the specification.
 */
public final class Block {

    // Position and size
    public int miRow;
    public int miCol;
    public int size;
    public int width4;
    public int height4;
    public boolean hasChroma;
    public boolean availU;
    public boolean availL;
    public boolean availUChroma;
    public boolean availLChroma;

    // Mode info of all blocks
    public int segmentId;
    public boolean lossless;
    public boolean skip;
    public boolean skipMode;
    /** Also true for intra block copy. */
    public boolean isInter;
    public boolean useIntrabc;
    /** The quantizer index of the block: get_qindex( 0, segment_id ). */
    public int qIndex;
    /** An intra mode for intra blocks, an inter mode (NEARESTMV and above) for inter blocks, DC_PRED for intra block copy. */
    public int yMode;
    /** TxSize. */
    public int txSize;
    /** The size of all chroma transform blocks. */
    public int chromaTxSize;
    /**
     * InterTxSizes of an inter block that reads its transform sizes (not skip, not lossless, TX_MODE_SELECT), one entry per 4x4 luma pixels, relative to the block, 32 entries
     * per row. For all other blocks {@link #txSize} is the size of every luma transform block and this array has old values.
     */
    public final byte[] interTxSizes = new byte[32 * 32];
    public boolean hasInterTxSizes;

    // Intra blocks
    public int angleDeltaY;
    public int uvMode;
    public int angleDeltaUV;
    public int cflAlphaU;
    public int cflAlphaV;
    public boolean useFilterIntra;
    public int filterIntraMode;
    public int paletteSizeY;
    public int paletteSizeUV;

    // Inter blocks
    /** RefFrame[ 0 ] and RefFrame[ 1 ]. The second one is INTRA_FRAME for inter-intra blocks and NONE (-1) for all other blocks without a second reference frame. */
    public int refFrame0;
    public int refFrame1;
    /** Mv[ 0 ] and Mv[ 1 ], packed with {@link BlockCommands#packMv(int, int)}. */
    public int mv0;
    public int mv1;
    public int interpFilterY;
    public int interpFilterX;
    public int motionMode;
    public int compoundType;
    public int compGroupIdx;
    public int compoundIdx;
    public boolean interintra;
    public int interintraMode;
    public int wedgeIndex;
    public int wedgeSign;
    public int maskType;

    public boolean isCompound() {
        return this.refFrame1 > 0;
    }

}

package de.keksuccino.fancymenu.util.video.av1.parse;

import de.keksuccino.fancymenu.util.video.av1.Av1Constants;
import de.keksuccino.fancymenu.util.video.av1.Av1Tables;
import de.keksuccino.fancymenu.util.video.av1.entropy.Cdfs;
import de.keksuccino.fancymenu.util.video.av1.entropy.RangeDecoder;
import de.keksuccino.fancymenu.util.video.av1.header.FrameHeader;
import de.keksuccino.fancymenu.util.video.av1.header.SequenceHeader;
import org.jetbrains.annotations.NotNull;

/**
 * Reads the modes of inter blocks (sections 5.11.23 and 5.11.26 to 5.11.30 of the specification) and of blocks with intra block copy.
 */
final class InterModeParser {

    // The results of get_mode: how a motion vector is coded
    private static final int NEAREST = 0;
    private static final int NEAR = 1;
    private static final int GLOBAL = 2;
    private static final int NEW = 3;
    // YMode - NEARESTMV: get_mode( 0 ) and get_mode( 1 )
    private static final byte[] VECTOR_MODE_0 = {NEAREST, NEAR, GLOBAL, NEW, NEAREST, NEAR, NEAREST, NEW, NEAR, NEW, GLOBAL, NEW};
    private static final byte[] VECTOR_MODE_1 = {NEAREST, NEAREST, NEAREST, NEAREST, NEAREST, NEAR, NEW, NEAREST, NEW, NEAR, GLOBAL, NEW};

    /** Compound_Mode_Ctx_Map, flat: {@code [(RefMvContext >> 1) * 5 + Min( NewMvContext, 4 )]}. */
    private static final byte[] COMPOUND_MODE_CONTEXT = {
            0, 1, 1, 1, 1,
            1, 2, 3, 4, 4,
            4, 4, 5, 6, 7
    };

    private final RangeDecoder decoder;
    private final Block block;
    private final BlockContexts contexts;
    private final MvPredictor predictor;
    private final ReferenceRows referenceRows;
    private final ReferenceFrameParser references;
    private final MotionVectorParser vectors;

    private FrameHeader header;
    private SequenceHeader sequence;
    /** The distance between the frame and each of its reference frames. */
    private final int[] orderDistances = new int[8];

    InterModeParser(@NotNull RangeDecoder decoder, @NotNull Block block, @NotNull BlockContexts contexts, @NotNull MvPredictor predictor, @NotNull ReferenceRows referenceRows) {
        this.decoder = decoder;
        this.block = block;
        this.contexts = contexts;
        this.predictor = predictor;
        this.referenceRows = referenceRows;
        this.references = new ReferenceFrameParser(decoder, block, contexts);
        this.vectors = new MotionVectorParser(decoder, block, predictor);
    }

    void startTile(@NotNull FrameHeader header, int miRowStart, int miRowEnd, int miColStart, int miColEnd) {
        this.header = header;
        this.sequence = header.sequence;
        for (int ref = Av1Constants.LAST_FRAME; ref <= Av1Constants.ALTREF_FRAME; ref++) {
            this.orderDistances[ref] = Math.abs(this.sequence.getRelativeDist(header.orderHints[ref], header.orderHint));
        }
        this.references.startTile(header);
        this.vectors.startTile(header, miRowStart, miRowEnd, miColStart, miColEnd);
    }

    /** The part of intra_frame_mode_info for blocks with intra block copy. */
    void readIntrabc() {
        Block block = this.block;
        this.start();
        block.useIntrabc = true;
        block.refFrame0 = Av1Constants.INTRA_FRAME;
        block.refFrame1 = Av1Constants.NONE;
        block.yMode = Av1Constants.DC_PRED;
        block.compGroupIdx = 0;
        block.compoundIdx = 0;
        block.compoundType = Av1Constants.COMPOUND_AVERAGE;
        block.motionMode = Av1Constants.SIMPLE;
        block.interintra = false;
        block.interpFilterY = Av1Constants.BILINEAR;
        block.interpFilterX = Av1Constants.BILINEAR;
        this.predictor.findMvStack(block);
        this.vectors.readIntrabcMv();
    }

    /** inter_block_mode_info. */
    void read() {
        Block block = this.block;
        this.start();
        block.useIntrabc = false;
        this.references.read();
        this.predictor.findMvStack(block);
        boolean compound = block.isCompound();
        this.readMode(compound);
        this.readVectors(compound);
        this.readInterIntra(compound);
        this.readMotionMode(compound);
        this.readCompoundType(compound);
        this.readFilters();
        if (block.motionMode == Av1Constants.LOCALWARP) this.predictor.estimateLocalWarp(block);
    }

    private void start() {
        Block block = this.block;
        block.isInter = true;
        block.uvMode = Av1Constants.DC_PRED;
        block.angleDeltaY = 0;
        block.angleDeltaUV = 0;
        block.useFilterIntra = false;
        block.paletteSizeY = 0;
        block.paletteSizeUV = 0;
        block.interintraMode = 0;
        block.wedgeIndex = 0;
        block.wedgeSign = 0;
        block.maskType = 0;
    }

    private void readMode(boolean compound) {
        Block block = this.block;
        MvPredictor predictor = this.predictor;
        if (block.skipMode) {
            block.yMode = Av1Constants.NEAREST_NEARESTMV;
        } else if (this.header.segmentationEnabled && (this.header.featureEnabled[block.segmentId][Av1Constants.SEG_LVL_SKIP] || this.header.featureEnabled[block.segmentId][Av1Constants.SEG_LVL_GLOBALMV])) {
            block.yMode = Av1Constants.GLOBALMV;
        } else if (compound) {
            int context = COMPOUND_MODE_CONTEXT[((predictor.refMvContext >> 1) * 5) + Math.min(predictor.newMvContext, 4)];
            block.yMode = Av1Constants.NEAREST_NEARESTMV + this.decoder.symbol(Cdfs.COMPOUND_MODE + (context * Cdfs.COMPOUND_MODE_SIZE), 8);
        } else if (!this.decoder.bool(Cdfs.NEW_MV + (predictor.newMvContext * Cdfs.NEW_MV_SIZE))) {
            block.yMode = Av1Constants.NEWMV;
        } else if (!this.decoder.bool(Cdfs.ZERO_MV + (predictor.zeroMvContext * Cdfs.ZERO_MV_SIZE))) {
            block.yMode = Av1Constants.GLOBALMV;
        } else {
            block.yMode = this.decoder.bool(Cdfs.REF_MV + (predictor.refMvContext * Cdfs.REF_MV_SIZE)) ? Av1Constants.NEARMV : Av1Constants.NEARESTMV;
        }
    }

    /** Reads RefMvIdx and then assign_mv for inter blocks. */
    private void readVectors(boolean compound) {
        Block block = this.block;
        int mode0 = VECTOR_MODE_0[block.yMode - Av1Constants.NEARESTMV];
        int mode1 = compound ? VECTOR_MODE_1[block.yMode - Av1Constants.NEARESTMV] : NEAREST;
        int refMvIdx = 0;
        if ((block.yMode == Av1Constants.NEWMV) || (block.yMode == Av1Constants.NEW_NEWMV)) {
            refMvIdx = this.readRefMvIdx(0);
        } else if ((mode0 == NEAR) || (mode1 == NEAR)) {
            refMvIdx = this.readRefMvIdx(1);
        }
        block.mv0 = this.readVector(mode0, refMvIdx, this.predictor.refStackMv0, this.predictor.globalMv0);
        block.mv1 = compound ? this.readVector(mode1, refMvIdx, this.predictor.refStackMv1, this.predictor.globalMv1) : 0;
    }

    private int readRefMvIdx(int first) {
        int index = first;
        while ((index < (first + 2)) && (this.predictor.numMvFound > (index + 1))) {
            if (!this.decoder.bool(Cdfs.DRL_MODE + (this.predictor.drlContexts[index] * Cdfs.DRL_MODE_SIZE))) break;
            index++;
        }
        return index;
    }

    private int readVector(int mode, int refMvIdx, int[] stack, int global) {
        if (mode == NEW) return this.vectors.readMv(stack[(this.predictor.numMvFound <= 1) ? 0 : refMvIdx], 0);
        if (mode == GLOBAL) return global;
        return stack[(mode == NEAREST) ? 0 : refMvIdx];
    }

    /** read_interintra_mode. */
    private void readInterIntra(boolean compound) {
        Block block = this.block;
        block.interintra = false;
        if (block.skipMode || !this.sequence.enableInterintraCompound || compound || (block.size < Av1Constants.BLOCK_8X8) || (block.size > Av1Constants.BLOCK_32X32)) return;
        int context = Av1Tables.SIZE_GROUP[block.size] - 1;
        if (!this.decoder.bool(Cdfs.INTER_INTRA + (context * Cdfs.INTER_INTRA_SIZE))) return;
        block.interintra = true;
        block.refFrame1 = Av1Constants.INTRA_FRAME;
        block.interintraMode = this.decoder.symbol(Cdfs.INTER_INTRA_MODE + (context * Cdfs.INTER_INTRA_MODE_SIZE), 4);
        if (this.decoder.bool(Cdfs.WEDGE_INTER_INTRA + (block.size * Cdfs.WEDGE_INTER_INTRA_SIZE))) {
            block.compoundType = Av1Constants.COMPOUND_WEDGE;
            block.wedgeIndex = this.decoder.symbol(Cdfs.WEDGE_INDEX + (block.size * Cdfs.WEDGE_INDEX_SIZE), 16);
        } else {
            block.compoundType = Av1Constants.COMPOUND_INTRA;
        }
    }

    /** read_motion_mode. */
    private void readMotionMode(boolean compound) {
        Block block = this.block;
        FrameHeader header = this.header;
        block.motionMode = Av1Constants.SIMPLE;
        if (block.skipMode || !header.isMotionModeSwitchable || compound || block.interintra || (block.width4 < 2) || (block.height4 < 2)) return;
        if (!header.forceIntegerMv && (block.yMode == Av1Constants.GLOBALMV) && (header.gmType[block.refFrame0] > Av1Constants.TRANSLATION)) return;
        if (!this.predictor.hasOverlappableCandidates(block)) return;
        boolean warpAllowed = !header.forceIntegerMv && header.allowWarpedMotion && !this.referenceRows.isScaled(block.refFrame0);
        if (warpAllowed) {
            this.predictor.findWarpSamples(block);
            warpAllowed = this.predictor.numSamples != 0;
        }
        if (warpAllowed) {
            block.motionMode = this.decoder.symbol(Cdfs.MOTION_MODE + (block.size * Cdfs.MOTION_MODE_SIZE), 3);
        } else if (this.decoder.bool(Cdfs.USE_OBMC + (block.size * Cdfs.USE_OBMC_SIZE))) {
            block.motionMode = Av1Constants.OBMC;
        }
    }

    /** read_compound_type. Inter-intra blocks already have their type. */
    private void readCompoundType(boolean compound) {
        Block block = this.block;
        block.compGroupIdx = 0;
        block.compoundIdx = 1;
        if (!block.interintra) block.compoundType = Av1Constants.COMPOUND_AVERAGE;
        if (block.skipMode || !compound) return;
        if (this.sequence.enableMaskedCompound && this.decoder.bool(Cdfs.COMP_GROUP_IDX + (this.compGroupIdxContext() * Cdfs.COMP_GROUP_IDX_SIZE))) {
            block.compGroupIdx = 1;
            this.readMaskedCompound();
        } else if (this.sequence.enableJntComp && !this.decoder.bool(Cdfs.COMPOUND_IDX + (this.compoundIdxContext() * Cdfs.COMPOUND_IDX_SIZE))) {
            block.compoundIdx = 0;
            block.compoundType = Av1Constants.COMPOUND_DISTANCE;
        }
    }

    private void readMaskedCompound() {
        Block block = this.block;
        block.compoundType = Av1Constants.COMPOUND_DIFFWTD;
        if (Av1Tables.WEDGE_BITS[block.size] != 0) block.compoundType = this.decoder.symbol(Cdfs.COMPOUND_TYPE + (block.size * Cdfs.COMPOUND_TYPE_SIZE), 2);
        if (block.compoundType == Av1Constants.COMPOUND_WEDGE) {
            block.wedgeIndex = this.decoder.symbol(Cdfs.WEDGE_INDEX + (block.size * Cdfs.WEDGE_INDEX_SIZE), 16);
            block.wedgeSign = this.decoder.bit();
        } else {
            block.maskType = this.decoder.bit();
        }
    }

    private int compGroupIdxContext() {
        return Math.min(5, compoundContext(this.contexts.above, BlockContexts.COMP_GROUP_IDX_SHIFT, 3) + compoundContext(this.contexts.left, BlockContexts.COMP_GROUP_IDX_SHIFT, 3));
    }

    private int compoundIdxContext() {
        int context = (this.orderDistances[this.block.refFrame0] == this.orderDistances[this.block.refFrame1]) ? 3 : 0;
        return context + compoundContext(this.contexts.above, BlockContexts.COMPOUND_IDX_SHIFT, 1) + compoundContext(this.contexts.left, BlockContexts.COMPOUND_IDX_SHIFT, 1);
    }

    /** What a neighbor adds to a context: its value of the syntax element if it's a compound block, or {@code altrefValue} if ALTREF_FRAME is its only reference frame. */
    private static int compoundContext(int info, int shift, int altrefValue) {
        if (BlockContexts.refFrame1(info) != 0) return (info >>> shift) & 1;
        return (BlockContexts.refFrame0(info) == Av1Constants.ALTREF_FRAME) ? altrefValue : 0;
    }

    private void readFilters() {
        Block block = this.block;
        int filter = this.header.interpolationFilter;
        block.interpFilterY = filter;
        block.interpFilterX = filter;
        if (filter != Av1Constants.SWITCHABLE) return;
        block.interpFilterY = Av1Constants.EIGHTTAP;
        block.interpFilterX = Av1Constants.EIGHTTAP;
        if (!this.needsFilter()) return;
        block.interpFilterY = this.readFilter(0, BlockContexts.FILTER_Y_SHIFT);
        block.interpFilterX = this.sequence.enableDualFilter ? this.readFilter(8, BlockContexts.FILTER_X_SHIFT) : block.interpFilterY;
    }

    /** needs_interp_filter. */
    private boolean needsFilter() {
        Block block = this.block;
        if (block.skipMode || (block.motionMode == Av1Constants.LOCALWARP)) return false;
        if ((block.width4 < 2) || (block.height4 < 2)) return true;
        int[] types = this.header.gmType;
        if (block.yMode == Av1Constants.GLOBALMV) return types[block.refFrame0] == Av1Constants.TRANSLATION;
        if (block.yMode == Av1Constants.GLOBAL_GLOBALMV) return (types[block.refFrame0] == Av1Constants.TRANSLATION) || (types[block.refFrame1] == Av1Constants.TRANSLATION);
        return true;
    }

    /**
     * Reads interp_filter.
     *
     * @param context 0 for the vertical filter, 8 for the horizontal one.
     */
    private int readFilter(int context, int shift) {
        int refFrame = this.block.refFrame0;
        int left = neighborFilter(this.contexts.left, refFrame, shift);
        int above = neighborFilter(this.contexts.above, refFrame, shift);
        if (this.block.isCompound()) context += 4;
        if ((left == above) || (above == 3)) {
            context += left;
        } else {
            context += (left == 3) ? above : 3;
        }
        return this.decoder.symbol(Cdfs.INTERP_FILTER + (context * Cdfs.INTERP_FILTER_SIZE), 3);
    }

    /** The filter of a neighbor if it uses the same reference frame, otherwise 3. */
    private static int neighborFilter(int info, int refFrame, int shift) {
        if ((BlockContexts.refFrame0(info) == refFrame) || (BlockContexts.refFrame1(info) == refFrame)) return (info >>> shift) & 3;
        return 3;
    }

}

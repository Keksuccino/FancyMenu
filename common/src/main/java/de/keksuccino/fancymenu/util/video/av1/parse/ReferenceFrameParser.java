package de.keksuccino.fancymenu.util.video.av1.parse;

import de.keksuccino.fancymenu.util.video.av1.Av1Constants;
import de.keksuccino.fancymenu.util.video.av1.entropy.Cdfs;
import de.keksuccino.fancymenu.util.video.av1.entropy.RangeDecoder;
import de.keksuccino.fancymenu.util.video.av1.header.FrameHeader;
import org.jetbrains.annotations.NotNull;

/**
 * Reads the reference frames of inter blocks (section 5.11.25 of the specification, with the contexts of section 8.3.2).
 */
final class ReferenceFrameParser {

    // Positions of the syntax elements inside of the CDF tables, which have the contexts [ctx][n]
    private static final int SINGLE_REF_COUNT = 6;
    private static final int COMP_REF_COUNT = 3;
    private static final int COMP_BWD_REF_COUNT = 2;
    private static final int UNI_COMP_REF_COUNT = 3;

    private final RangeDecoder decoder;
    private final Block block;
    private final BlockContexts contexts;

    private FrameHeader header;
    /** How often the blocks above and on the left use every reference frame (count_refs), 4 bits per frame. The lowest 4 bits have no meaning. */
    private int counts;

    ReferenceFrameParser(@NotNull RangeDecoder decoder, @NotNull Block block, @NotNull BlockContexts contexts) {
        this.decoder = decoder;
        this.block = block;
        this.contexts = contexts;
    }

    void startTile(@NotNull FrameHeader header) {
        this.header = header;
    }

    /** read_ref_frames. */
    void read() {
        Block block = this.block;
        FrameHeader header = this.header;
        if (block.skipMode) {
            block.refFrame0 = header.skipModeFrame[0];
            block.refFrame1 = header.skipModeFrame[1];
            return;
        }
        block.refFrame1 = Av1Constants.NONE;
        if (header.segmentationEnabled) {
            boolean[] features = header.featureEnabled[block.segmentId];
            if (features[Av1Constants.SEG_LVL_REF_FRAME]) {
                block.refFrame0 = header.featureData[block.segmentId][Av1Constants.SEG_LVL_REF_FRAME];
                return;
            }
            if (features[Av1Constants.SEG_LVL_SKIP] || features[Av1Constants.SEG_LVL_GLOBALMV]) {
                block.refFrame0 = Av1Constants.LAST_FRAME;
                return;
            }
        }
        this.counts = countRefs(this.contexts.above) + countRefs(this.contexts.left);
        if (header.referenceSelect && (Math.min(block.width4, block.height4) >= 2) && this.decoder.bool(Cdfs.COMP_MODE + (this.compModeContext() * Cdfs.COMP_MODE_SIZE))) {
            if (this.decoder.bool(Cdfs.COMP_REF_TYPE + (this.compRefTypeContext() * Cdfs.COMP_REF_TYPE_SIZE))) {
                this.readBidirectional();
            } else {
                this.readUnidirectional();
            }
        } else {
            this.readSingle();
        }
    }

    private static int countRefs(int info) {
        // Reference frame * 4 as shift. Unavailable and intra blocks only change the lowest 4 bits.
        return (1 << ((info >>> (BlockContexts.REF0_SHIFT - 2)) & 28)) + (1 << ((info >>> (BlockContexts.REF1_SHIFT - 2)) & 28));
    }

    private int count(int refFrame) {
        return (this.counts >>> (refFrame * 4)) & 15;
    }

    /** ref_count_ctx. */
    private static int compare(int count0, int count1) {
        return Integer.signum(count0 - count1) + 1;
    }

    private void readSingle() {
        Block block = this.block;
        if (this.readSingleRef(this.forwardBackwardContext(), 0)) {
            if (this.readSingleRef(this.lastBackwardContext(), 1)) {
                block.refFrame0 = Av1Constants.ALTREF_FRAME;
            } else {
                block.refFrame0 = this.readSingleRef(this.compare(Av1Constants.BWDREF_FRAME), 5) ? Av1Constants.ALTREF2_FRAME : Av1Constants.BWDREF_FRAME;
            }
        } else if (this.readSingleRef(this.lastForwardContext(), 2)) {
            block.refFrame0 = this.readSingleRef(this.compare(Av1Constants.LAST3_FRAME), 4) ? Av1Constants.GOLDEN_FRAME : Av1Constants.LAST3_FRAME;
        } else {
            block.refFrame0 = this.readSingleRef(this.compare(Av1Constants.LAST_FRAME), 3) ? Av1Constants.LAST2_FRAME : Av1Constants.LAST_FRAME;
        }
    }

    private void readBidirectional() {
        Block block = this.block;
        if (this.readCompRef(this.lastForwardContext(), 0)) {
            block.refFrame0 = this.readCompRef(this.compare(Av1Constants.LAST3_FRAME), 2) ? Av1Constants.GOLDEN_FRAME : Av1Constants.LAST3_FRAME;
        } else {
            block.refFrame0 = this.readCompRef(this.compare(Av1Constants.LAST_FRAME), 1) ? Av1Constants.LAST2_FRAME : Av1Constants.LAST_FRAME;
        }
        if (this.readCompBwdRef(this.lastBackwardContext(), 0)) {
            block.refFrame1 = Av1Constants.ALTREF_FRAME;
        } else {
            block.refFrame1 = this.readCompBwdRef(this.compare(Av1Constants.BWDREF_FRAME), 1) ? Av1Constants.ALTREF2_FRAME : Av1Constants.BWDREF_FRAME;
        }
    }

    private void readUnidirectional() {
        Block block = this.block;
        if (this.readUniCompRef(this.forwardBackwardContext(), 0)) {
            block.refFrame0 = Av1Constants.BWDREF_FRAME;
            block.refFrame1 = Av1Constants.ALTREF_FRAME;
            return;
        }
        block.refFrame0 = Av1Constants.LAST_FRAME;
        int context = compare(this.count(Av1Constants.LAST2_FRAME), this.count(Av1Constants.LAST3_FRAME) + this.count(Av1Constants.GOLDEN_FRAME));
        if (!this.readUniCompRef(context, 1)) {
            block.refFrame1 = Av1Constants.LAST2_FRAME;
        } else {
            block.refFrame1 = this.readUniCompRef(this.compare(Av1Constants.LAST3_FRAME), 2) ? Av1Constants.GOLDEN_FRAME : Av1Constants.LAST3_FRAME;
        }
    }

    private boolean readSingleRef(int context, int n) {
        return this.decoder.bool(Cdfs.SINGLE_REF + (((context * SINGLE_REF_COUNT) + n) * Cdfs.SINGLE_REF_SIZE));
    }

    private boolean readCompRef(int context, int n) {
        return this.decoder.bool(Cdfs.COMP_REF + (((context * COMP_REF_COUNT) + n) * Cdfs.COMP_REF_SIZE));
    }

    private boolean readCompBwdRef(int context, int n) {
        return this.decoder.bool(Cdfs.COMP_BWD_REF + (((context * COMP_BWD_REF_COUNT) + n) * Cdfs.COMP_BWD_REF_SIZE));
    }

    private boolean readUniCompRef(int context, int n) {
        return this.decoder.bool(Cdfs.UNI_COMP_REF + (((context * UNI_COMP_REF_COUNT) + n) * Cdfs.UNI_COMP_REF_SIZE));
    }

    /** Compares how often a reference frame and the one after it get used. */
    private int compare(int refFrame) {
        return compare(this.count(refFrame), this.count(refFrame + 1));
    }

    /** The context of single_ref_p1 and uni_comp_ref. */
    private int forwardBackwardContext() {
        int forward = this.count(Av1Constants.LAST_FRAME) + this.count(Av1Constants.LAST2_FRAME) + this.count(Av1Constants.LAST3_FRAME) + this.count(Av1Constants.GOLDEN_FRAME);
        int backward = this.count(Av1Constants.BWDREF_FRAME) + this.count(Av1Constants.ALTREF2_FRAME) + this.count(Av1Constants.ALTREF_FRAME);
        return compare(forward, backward);
    }

    /** The context of comp_ref and single_ref_p3. */
    private int lastForwardContext() {
        return compare(this.count(Av1Constants.LAST_FRAME) + this.count(Av1Constants.LAST2_FRAME), this.count(Av1Constants.LAST3_FRAME) + this.count(Av1Constants.GOLDEN_FRAME));
    }

    /** The context of comp_bwdref and single_ref_p2. */
    private int lastBackwardContext() {
        return compare(this.count(Av1Constants.BWDREF_FRAME) + this.count(Av1Constants.ALTREF2_FRAME), this.count(Av1Constants.ALTREF_FRAME));
    }

    private static boolean isBackward(int refFrame) {
        return refFrame >= Av1Constants.BWDREF_FRAME;
    }

    private int compModeContext() {
        int above = this.contexts.above;
        int left = this.contexts.left;
        int above0 = BlockContexts.refFrame0(above);
        int left0 = BlockContexts.refFrame0(left);
        boolean aboveSingle = BlockContexts.refFrame1(above) == 0;
        boolean leftSingle = BlockContexts.refFrame1(left) == 0;
        if (this.block.availU && this.block.availL) {
            if (aboveSingle && leftSingle) return (isBackward(above0) != isBackward(left0)) ? 1 : 0;
            if (aboveSingle) return (isBackward(above0) || (above0 == Av1Constants.INTRA_FRAME)) ? 3 : 2;
            if (leftSingle) return (isBackward(left0) || (left0 == Av1Constants.INTRA_FRAME)) ? 3 : 2;
            return 4;
        }
        if (this.block.availU) return !aboveSingle ? 3 : isBackward(above0) ? 1 : 0;
        if (this.block.availL) return !leftSingle ? 3 : isBackward(left0) ? 1 : 0;
        return 1;
    }

    private int compRefTypeContext() {
        int above = this.contexts.above;
        int left = this.contexts.left;
        int above0 = BlockContexts.refFrame0(above);
        int above1 = BlockContexts.refFrame1(above);
        int left0 = BlockContexts.refFrame0(left);
        int left1 = BlockContexts.refFrame1(left);
        // Unavailable neighbors look like intra blocks here
        boolean aboveCompound = above1 != 0;
        boolean leftCompound = left1 != 0;
        boolean aboveUnidirectional = aboveCompound && (isBackward(above0) == isBackward(above1));
        boolean leftUnidirectional = leftCompound && (isBackward(left0) == isBackward(left1));
        if ((above0 != Av1Constants.INTRA_FRAME) && (left0 != Av1Constants.INTRA_FRAME)) {
            int sameDirection = (isBackward(above0) == isBackward(left0)) ? 1 : 0;
            if (!aboveCompound && !leftCompound) return 1 + (2 * sameDirection);
            if (!aboveCompound) return leftUnidirectional ? (3 + sameDirection) : 1;
            if (!leftCompound) return aboveUnidirectional ? (3 + sameDirection) : 1;
            if (!aboveUnidirectional && !leftUnidirectional) return 0;
            if (!aboveUnidirectional || !leftUnidirectional) return 2;
            return 3 + (((above0 == Av1Constants.BWDREF_FRAME) == (left0 == Av1Constants.BWDREF_FRAME)) ? 1 : 0);
        }
        boolean both = this.block.availU && this.block.availL;
        if (aboveCompound) return both ? (aboveUnidirectional ? 3 : 1) : (aboveUnidirectional ? 4 : 0);
        if (leftCompound) return both ? (leftUnidirectional ? 3 : 1) : (leftUnidirectional ? 4 : 0);
        return 2;
    }

}

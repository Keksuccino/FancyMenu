package de.keksuccino.fancymenu.util.video.av1.header;

import de.keksuccino.fancymenu.util.video.av1.Av1Constants;
import org.jetbrains.annotations.NotNull;

/**
 * The uncompressed header of an AV1 frame (section 5.9 of the specification) and everything that gets derived from it. The fields have the names of the syntax elements and
 * variables. Arrays with one entry per reference frame use the reference frame as index (LAST_FRAME = 1 to ALTREF_FRAME = 7).<br>
 * It doesn't change anymore after it got parsed. Reference frames keep their header, because later frames read a lot of values from it.
 */
public final class FrameHeader {

    @NotNull
    public final SequenceHeader sequence;

    public int temporalId;
    public int spatialId;

    public boolean showExistingFrame;
    public int frameToShowMapIdx;
    public int frameType;
    public boolean frameIsIntra;
    public boolean showFrame;
    public boolean showableFrame;
    public boolean errorResilientMode;
    public boolean disableCdfUpdate;
    public boolean allowScreenContentTools;
    public boolean forceIntegerMv;
    public int currentFrameId;
    public boolean frameSizeOverrideFlag;
    public int orderHint;
    public int primaryRefFrame;
    public int refreshFrameFlags;
    public boolean allowIntrabc;
    /** ref_frame_idx: the reference slot (0 to 7) of every reference frame. The index is the reference frame minus LAST_FRAME (0 to 6). */
    public final int[] refFrameIdx = new int[7];
    public boolean allowHighPrecisionMv;
    public boolean isMotionModeSwitchable;
    public boolean useRefFrameMvs;
    /** OrderHints: the order hint of every reference frame. */
    public final int[] orderHints = new int[8];
    public final boolean[] refFrameSignBias = new boolean[8];
    public boolean disableFrameEndUpdateCdf;
    public boolean allowWarpedMotion;
    public boolean reducedTxSet;
    public boolean referenceSelect;
    public boolean skipModePresent;
    public final int[] skipModeFrame = new int[2];
    /** interpolation_filter, SWITCHABLE if every block has its own filter. */
    public int interpolationFilter;
    public int txMode;

    // Size
    /** Width of the coded frame, before super resolution. */
    public int frameWidth;
    public int frameHeight;
    /** Width of the finished frame, after super resolution. */
    public int upscaledWidth;
    /** If super resolution changes the width of the frame. */
    public boolean useSuperres;
    public int superresDenom;
    /** Width in units of 4 luma pixels, always even. */
    public int miCols;
    /** Height in units of 4 luma pixels, always even. */
    public int miRows;

    // Tiles
    public int tileCols;
    public int tileRows;
    public int tileColsLog2;
    public int tileRowsLog2;
    /** MiColStarts, with miCols after the last tile column. */
    public final int[] miColStarts = new int[65];
    /** MiRowStarts, with miRows after the last tile row. */
    public final int[] miRowStarts = new int[65];
    public int contextUpdateTileId;
    public int tileSizeBytes;

    // Quantization
    public int baseQIdx;
    public int deltaQYDc;
    public int deltaQUDc;
    public int deltaQUAc;
    public int deltaQVDc;
    public int deltaQVAc;
    public boolean usingQmatrix;
    public int qmY;
    public int qmU;
    public int qmV;
    public boolean deltaQPresent;
    public int deltaQRes;
    public boolean deltaLfPresent;
    public int deltaLfRes;
    public boolean deltaLfMulti;
    /** LosslessArray of every segment. */
    public final boolean[] lossless = new boolean[8];
    /** SegQMLevel[ plane ][ segment ], only valid with {@link #usingQmatrix}. */
    public final int[][] segQmLevel = new int[3][8];
    public boolean codedLossless;
    public boolean allLossless;

    // Segmentation
    public boolean segmentationEnabled;
    public boolean segmentationUpdateMap;
    public boolean segmentationTemporalUpdate;
    public boolean segmentationUpdateData;
    public final boolean[][] featureEnabled = new boolean[8][8];
    public final int[][] featureData = new int[8][8];
    public boolean segIdPreSkip;
    public int lastActiveSegId;

    // Loop filter
    public final int[] loopFilterLevel = new int[4];
    public int loopFilterSharpness;
    public boolean loopFilterDeltaEnabled;
    public final int[] loopFilterRefDeltas = new int[8];
    public final int[] loopFilterModeDeltas = new int[2];

    // CDEF
    public int cdefDamping;
    public int cdefBits;
    public final int[] cdefYPriStrength = new int[8];
    public final int[] cdefYSecStrength = new int[8];
    public final int[] cdefUvPriStrength = new int[8];
    public final int[] cdefUvSecStrength = new int[8];

    // Loop restoration
    public boolean usesLr;
    public final int[] frameRestorationType = new int[3];
    public final int[] loopRestorationSize = new int[3];

    // Global motion
    public final int[] gmType = new int[8];
    public final int[][] gmParams = new int[8][6];

    @NotNull
    public FilmGrainParams filmGrain = new FilmGrainParams();

    public FrameHeader(@NotNull SequenceHeader sequence) {
        this.sequence = sequence;
    }

    /**
     * seg_feature_active_idx of the specification.
     */
    public boolean isSegFeatureActive(int segmentId, int feature) {
        return this.segmentationEnabled && this.featureEnabled[segmentId][feature];
    }

    /**
     * get_qindex of the specification.
     *
     * @param currentQIndex CurrentQIndex of the block, or the base quantizer index to ignore the changes that blocks can make.
     */
    public int getQIndex(int segmentId, int currentQIndex) {
        if (this.isSegFeatureActive(segmentId, Av1Constants.SEG_LVL_ALT_Q)) return Math.max(0, Math.min(255, currentQIndex + this.featureData[segmentId][Av1Constants.SEG_LVL_ALT_Q]));
        return currentQIndex;
    }

}

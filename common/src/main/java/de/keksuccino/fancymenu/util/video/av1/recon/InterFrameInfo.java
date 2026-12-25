package de.keksuccino.fancymenu.util.video.av1.recon;

import de.keksuccino.fancymenu.util.video.av1.Av1Constants;
import de.keksuccino.fancymenu.util.video.av1.frame.Av1Frame;
import de.keksuccino.fancymenu.util.video.av1.frame.DecodingFrame;
import de.keksuccino.fancymenu.util.video.av1.header.FrameHeader;
import de.keksuccino.fancymenu.util.video.av1.header.SequenceHeader;
import org.jetbrains.annotations.NotNull;
import java.util.Arrays;

/**
 * Values for inter prediction that are the same for a whole frame: scaling of the reference frames, checked global warp parameters and distance weights.<br>
 * Arrays use the reference frame as index. Index 0 (INTRA_FRAME) is the current frame itself, for intra block copy.
 */
public final class InterFrameInfo {

    /** MAX_FRAME_DISTANCE. */
    private static final int MAX_DISTANCE = 31;
    /** The first 3 rows of Quant_Dist_Weight. */
    private static final int[][] DISTANCE_RATIOS = {{2, 3}, {2, 5}, {2, 7}};
    /** Quant_Dist_Lookup. */
    private static final byte[][] DISTANCE_WEIGHTS = {{9, 7}, {11, 5}, {12, 4}, {13, 3}};

    final Av1Frame[] pictures = new Av1Frame[8];
    /** Position of the last column and the last row that exist, at reference frame * 2 for luma and + 1 for chroma. */
    final int[] lastX = new int[8 * 2];
    final int[] lastY = new int[8 * 2];
    /** If a reference frame has the same size as the current frame. */
    final boolean[] unscaled = new boolean[8];
    /** xScale and yScale: size of the reference frame relative to the current frame, 1 << 14 is the same size. */
    final int[] scaleX = new int[8];
    final int[] scaleY = new int[8];
    /** If blocks with a global motion mode get warped with {@link #globalWarps}, as long as they are large enough. */
    final boolean[] globalWarpUsable = new boolean[8];
    final WarpModel[] globalWarps = new WarpModel[8];
    /** FwdWeight for every pair of reference frames, at first * 8 + second. BckWeight is 16 - FwdWeight. */
    final byte[] forwardWeights = new byte[8 * 8];

    public InterFrameInfo() {
        for (int i = 0; i < 8; i++) {
            this.globalWarps[i] = new WarpModel();
        }
    }

    public void prepare(@NotNull DecodingFrame frame) {
        FrameHeader header = frame.header;
        // Intra block copy can read everything up to the end of the last blocks (step 11 of section 7.11.3.1)
        this.setReference(0, frame.picture, header, header.frameWidth, header.frameHeight);
        this.setSize(0, header.miCols * 4, header.miRows * 4);
        if (header.frameIsIntra) return;
        for (int i = Av1Constants.LAST_FRAME; i <= Av1Constants.ALTREF_FRAME; i++) {
            Av1Frame reference = frame.references[i];
            this.setReference(i, reference, header, reference.header.upscaledWidth, reference.header.frameHeight);
            boolean warped = (header.gmType[i] > Av1Constants.TRANSLATION) && !header.forceIntegerMv && this.unscaled[i];
            this.globalWarpUsable[i] = warped && this.globalWarps[i].set(header.gmParams[i], 0);
        }
        this.setDistanceWeights(header);
    }

    /**
     * Forgets the pictures once the frame is decoded, so this object doesn't keep their memory alive while it waits for its next frame.
     */
    public void clearPictures() {
        Arrays.fill(this.pictures, null);
    }

    /**
     * is_scaled of the specification.
     */
    public boolean isScaled(int reference) {
        return !this.unscaled[reference];
    }

    /**
     * The part of the motion vector scaling process (section 7.11.3.3 of the specification) that doesn't depend on the block.
     */
    private void setReference(int index, @NotNull Av1Frame picture, @NotNull FrameHeader header, int width, int height) {
        this.pictures[index] = picture;
        this.setSize(index, width, height);
        this.scaleX[index] = ((width << 14) + (header.frameWidth / 2)) / header.frameWidth;
        this.scaleY[index] = ((height << 14) + (header.frameHeight / 2)) / header.frameHeight;
        this.unscaled[index] = (this.scaleX[index] == (1 << 14)) && (this.scaleY[index] == (1 << 14));
    }

    private void setSize(int index, int width, int height) {
        this.lastX[index * 2] = width - 1;
        this.lastY[index * 2] = height - 1;
        this.lastX[(index * 2) + 1] = ((width + 1) >> 1) - 1;
        this.lastY[(index * 2) + 1] = ((height + 1) >> 1) - 1;
    }

    /**
     * The distance weights process (section 7.11.3.15 of the specification) for all pairs of reference frames.
     */
    private void setDistanceWeights(@NotNull FrameHeader header) {
        SequenceHeader sequence = header.sequence;
        int[] distances = new int[8];
        for (int i = Av1Constants.LAST_FRAME; i <= Av1Constants.ALTREF_FRAME; i++) {
            distances[i] = Math.min(MAX_DISTANCE, Math.abs(sequence.getRelativeDist(header.orderHints[i], header.orderHint)));
        }
        for (int first = Av1Constants.LAST_FRAME; first <= Av1Constants.ALTREF_FRAME; first++) {
            for (int second = Av1Constants.LAST_FRAME; second <= Av1Constants.ALTREF_FRAME; second++) {
                this.forwardWeights[(first * 8) + second] = forwardWeight(distances[second], distances[first]);
            }
        }
    }

    private static byte forwardWeight(int d0, int d1) {
        int order = (d0 <= d1) ? 1 : 0;
        int row = 3;
        if ((d0 != 0) && (d1 != 0)) {
            for (row = 0; row < 3; row++) {
                int first = d0 * DISTANCE_RATIOS[row][order];
                int second = d1 * DISTANCE_RATIOS[row][1 - order];
                if ((order == 1) ? (first > second) : (first < second)) break;
            }
        }
        return DISTANCE_WEIGHTS[row][order];
    }

}

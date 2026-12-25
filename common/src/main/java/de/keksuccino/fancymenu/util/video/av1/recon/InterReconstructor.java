package de.keksuccino.fancymenu.util.video.av1.recon;

import de.keksuccino.fancymenu.util.video.av1.Av1Constants;
import de.keksuccino.fancymenu.util.video.av1.Av1Tables;
import de.keksuccino.fancymenu.util.video.av1.frame.Av1Frame;
import de.keksuccino.fancymenu.util.video.av1.header.FrameHeader;
import de.keksuccino.fancymenu.util.video.av1.parse.BlockCommands;

import static de.keksuccino.fancymenu.util.video.av1.ByteAccess.INTS;
import static de.keksuccino.fancymenu.util.video.av1.ByteAccess.SHORTS;

/**
 * Predicts inter blocks (section 7.11.3 of the specification). One object per thread, because it has scratch memory.<br><br>
 *
 * Blocks can reach over the right and the bottom edge of the frame. Only the part inside of the frame gets predicted, rounded up to a multiple of 8 pixels in width.
 */
public final class InterReconstructor {

    /** Distance between two rows in {@link #overlay}. */
    private static final int OVERLAY_STRIDE = 64;
    /** Distance between two rows in {@link #narrow}. */
    private static final int NARROW_STRIDE = 8;
    private static final int[] INTER_INTRA_MODES = {Av1Constants.DC_PRED, Av1Constants.V_PRED, Av1Constants.H_PRED, Av1Constants.SMOOTH_PRED};

    private final BlockPredictor predictor = new BlockPredictor();
    private final WarpModel localWarp = new WarpModel();
    /** Both predictions of a compound block, see {@link PixelLanes}. */
    private final long[] firstPrediction = new long[(128 * 128) / 4];
    private final long[] secondPrediction = new long[(128 * 128) / 4];
    /** The pixels that get blended into the block: the intra part of inter-intra prediction, or an overlapped prediction. */
    private final byte[] overlay = new byte[OVERLAY_STRIDE * 64];
    /** The mask of COMPOUND_DIFFWTD for luma and chroma. */
    private final byte[] differenceMask = new byte[(128 * 128) + 8];
    private final byte[] chromaDifferenceMask = new byte[(64 * 64) + 8];
    /** Blocks with a width of 2 or 4 get predicted here with a width of {@link #NARROW_STRIDE} first, because the filters always write 8 pixels at once. */
    private final byte[] narrow = new byte[NARROW_STRIDE * 64];

    // The current block
    private InterFrameInfo info;
    private Av1Frame picture;
    private int inter;
    private int blockSize;
    /** The parameters of the block if it uses a local warp, otherwise NULL. */
    private WarpModel blockWarp;

    /**
     * See {@link ReconstructionContext#clearFrame()}.
     */
    void clearFrame() {
        this.info = null;
        this.picture = null;
    }

    /**
     * Predicts all planes of an inter block, including intra block copy, compound, inter-intra, warped and overlapped prediction.
     *
     * @param position Index of the inter int of the block, see {@link BlockCommands}.
     * @return Index of the first int after the prediction, so of the number of transform blocks if the block has any.
     */
    public int predict(ReconstructionContext context, int[] commands, int position, int header, int miRow, int miCol) {
        FrameHeader frameHeader = context.frame.header;
        this.info = context.frame.inter;
        this.picture = context.picture;
        int size = header & BlockCommands.HEADER_SIZE_MASK;
        this.blockSize = size;
        int width4 = Av1Tables.BLOCK_WIDTH_4[size];
        int height4 = Av1Tables.BLOCK_HEIGHT_4[size];

        int inter = commands[position++];
        this.inter = inter;
        int mv0 = commands[position++];
        int mv1 = 0;
        if (((inter >> BlockCommands.INTER_REF1_SHIFT) & 7) != 0) mv1 = commands[position++];
        this.blockWarp = null;
        if ((inter & BlockCommands.INTER_LOCAL_WARP_VALID) != 0) {
            this.localWarp.set(commands, position);
            this.blockWarp = this.localWarp;
            position += 6;
        }
        int chromaBlocks = position;
        boolean chromaFromNeighbors = (inter & BlockCommands.INTER_CHROMA_FROM_NEIGHBORS) != 0;
        if (chromaFromNeighbors) position += 2 * ((width4 == 1) ? 2 : 1) * ((height4 == 1) ? 2 : 1);
        int overlaps = position;
        boolean overlapped = ((inter >> BlockCommands.INTER_MOTION_MODE_SHIFT) & 3) == Av1Constants.OBMC;
        if (overlapped) position += 1 + (2 * ((commands[position] & 0xFF) + ((commands[position] >> 8) & 0xFF)));

        int planes = ((header & BlockCommands.HEADER_CHROMA) != 0) ? 3 : 1;
        for (int plane = 0; plane < planes; plane++) {
            int subsampling = (plane == 0) ? 0 : 1;
            int x = (miCol >> subsampling) * 4;
            int y = (miRow >> subsampling) * 4;
            // Chroma blocks have at least 4x4 pixels, smaller luma blocks share them
            int width = Math.max(4, (width4 * 4) >> subsampling);
            int height = Math.max(4, (height4 * 4) >> subsampling);
            int visibleWidth = visible(width, ((frameHeader.miCols * 4) >> subsampling) - x);
            int visibleHeight = Math.min(height, ((frameHeader.miRows * 4) >> subsampling) - y);
            if ((plane != 0) && chromaFromNeighbors) {
                this.predictFromNeighbors(commands, chromaBlocks, plane, x, y, (width4 * 4) >> 1, (height4 * 4) >> 1, visibleWidth, visibleHeight);
                continue;
            }
            this.predictPlane(plane, x, y, width, height, visibleWidth, visibleHeight, mv0, mv1);
            if ((inter & BlockCommands.INTER_INTERINTRA) != 0) this.blendIntra(context, header, plane, x, y, width, height, visibleWidth, visibleHeight);
            if (overlapped) this.blendOverlaps(commands, overlaps, plane, x, y, width, height, visibleWidth, visibleHeight);
        }
        return position;
    }

    /**
     * Returns how many pixels of a width need prediction if only {@code available} pixels are inside of the frame.
     */
    private static int visible(int width, int available) {
        return ((width <= 8) || (width <= available)) ? width : ((available + 7) & ~7);
    }

    private void predictPlane(int plane, int x, int y, int width, int height, int visibleWidth, int visibleHeight, int mv0, int mv1) {
        byte[] pixels = this.picture.planes[plane];
        int stride = this.picture.strides[plane];
        int offset = Av1Frame.ORIGIN + (y * stride) + x;
        if (visibleWidth >= 8) {
            this.predictPlane(plane, x, y, width, height, visibleWidth, visibleHeight, mv0, mv1, pixels, offset, stride);
        } else {
            this.predictPlane(plane, x, y, width, height, visibleWidth, visibleHeight, mv0, mv1, this.narrow, 0, NARROW_STRIDE);
            copyNarrow(this.narrow, pixels, offset, stride, visibleWidth, visibleHeight);
        }
    }

    /**
     * Copies a block with a width of 2 or 4 to its place in the picture.
     */
    private static void copyNarrow(byte[] narrow, byte[] target, int offset, int stride, int width, int height) {
        for (int y = 0; y < height; y++) {
            if (width == 4) {
                INTS.set(target, offset, (int) INTS.get(narrow, y * NARROW_STRIDE));
            } else {
                SHORTS.set(target, offset, (short) SHORTS.get(narrow, y * NARROW_STRIDE));
            }
            offset += stride;
        }
    }

    private void predictPlane(int plane, int x, int y, int width, int height, int visibleWidth, int visibleHeight, int mv0, int mv1, byte[] target, int offset, int stride) {
        int inter = this.inter;
        int reference0 = inter & BlockCommands.INTER_REF0_MASK;
        int reference1 = (inter >> BlockCommands.INTER_REF1_SHIFT) & 7;
        int filterY = (inter >> BlockCommands.INTER_FILTER_Y_SHIFT) & 3;
        int filterX = (inter >> BlockCommands.INTER_FILTER_X_SHIFT) & 3;
        if (reference1 == 0) {
            this.predictor.predict(this.info, reference0, plane, x, y, width, height, visibleWidth, visibleHeight, mv0, filterX, filterY, this.warp(reference0, width, height), target, offset, stride, null);
            return;
        }
        int compoundType = (inter >> BlockCommands.INTER_COMPOUND_TYPE_SHIFT) & 7;
        if ((compoundType == Av1Constants.COMPOUND_AVERAGE) && this.averageWholePixels(reference0, reference1, plane, x, y, width, height, visibleWidth, visibleHeight, mv0, mv1, target, offset, stride)) return;
        long[] first = this.firstPrediction;
        long[] second = this.secondPrediction;
        this.predictor.predict(this.info, reference0, plane, x, y, width, height, visibleWidth, visibleHeight, mv0, filterX, filterY, this.warp(reference0, width, height), null, 0, 0, first);
        WarpModel secondWarp = this.warp(reference1, width, height);
        if ((compoundType == Av1Constants.COMPOUND_AVERAGE) && (secondWarp == null) && this.info.unscaled[reference1]) {
            this.predictor.predict(this.info, reference1, plane, x, y, width, height, visibleWidth, visibleHeight, mv1, filterX, filterY, null, target, offset, stride, first);
            return;
        }
        this.predictor.predict(this.info, reference1, plane, x, y, width, height, visibleWidth, visibleHeight, mv1, filterX, filterY, secondWarp, null, 0, 0, second);
        switch (compoundType) {
            case Av1Constants.COMPOUND_AVERAGE -> CompoundBlender.average(first, second, target, offset, stride, visibleWidth, visibleHeight);
            case Av1Constants.COMPOUND_DISTANCE -> CompoundBlender.weighted(first, second, this.info.forwardWeights[(reference0 * 8) + reference1], target, offset, stride, visibleWidth, visibleHeight);
            case Av1Constants.COMPOUND_WEDGE -> CompoundBlender.masked(first, second, this.wedge(plane), width, target, offset, stride, visibleWidth, visibleHeight);
            case Av1Constants.COMPOUND_DIFFWTD -> {
                if (plane == 0) {
                    CompoundBlender.createDifferenceMask(first, second, ((inter >> BlockCommands.INTER_MASK_TYPE_SHIFT) & 1) != 0, this.differenceMask, 128, visibleWidth, visibleHeight);
                    CompoundBlender.masked(first, second, this.differenceMask, 128, target, offset, stride, visibleWidth, visibleHeight);
                } else {
                    if (plane == 1) InterMasks.subsample(this.differenceMask, 128, this.chromaDifferenceMask, 64, visibleWidth, visibleHeight);
                    CompoundBlender.masked(first, second, this.chromaDifferenceMask, 64, target, offset, stride, visibleWidth, visibleHeight);
                }
            }
            default -> throw new IllegalStateException("Invalid AV1 compound type");
        }
    }

    /**
     * Averages the pixels of two reference frames directly, without the detour over predictions. That's the usual case for areas without motion.
     *
     * @return If it was possible: both motion vectors point to whole pixels inside of reference frames with the same size as the current frame, and there is no warp.
     */
    private boolean averageWholePixels(int reference0, int reference1, int plane, int x, int y, int width, int height, int visibleWidth, int visibleHeight, int mv0, int mv1, byte[] target, int offset, int stride) {
        InterFrameInfo info = this.info;
        int subsampling = (plane == 0) ? 0 : 1;
        int fraction = (8 << subsampling) - 1;
        if ((((mv0 | mv1) & ((fraction << 16) | fraction)) != 0) || !info.unscaled[reference0] || !info.unscaled[reference1]) return false;
        if ((this.warp(reference0, width, height) != null) || (this.warp(reference1, width, height) != null)) return false;
        int shift = 3 + subsampling;
        int x0 = x + (BlockCommands.mvColumn(mv0) >> shift);
        int y0 = y + (BlockCommands.mvRow(mv0) >> shift);
        int x1 = x + (BlockCommands.mvColumn(mv1) >> shift);
        int y1 = y + (BlockCommands.mvRow(mv1) >> shift);
        // Both reference frames have the same size
        int lastX = info.lastX[(reference0 * 2) + subsampling];
        int lastY = info.lastY[(reference0 * 2) + subsampling];
        if (!ReferenceWindow.isInside(lastX, lastY, x0, y0, visibleWidth, visibleHeight) || !ReferenceWindow.isInside(lastX, lastY, x1, y1, visibleWidth, visibleHeight)) return false;
        Av1Frame first = info.pictures[reference0];
        Av1Frame second = info.pictures[reference1];
        int stride0 = first.strides[plane];
        int stride1 = second.strides[plane];
        CompoundBlender.averagePixels(first.planes[plane], Av1Frame.ORIGIN + (y0 * stride0) + x0, stride0, second.planes[plane], Av1Frame.ORIGIN + (y1 * stride1) + x1, stride1, target, offset, stride, visibleWidth, visibleHeight);
        return true;
    }

    private byte[] wedge(int plane) {
        return InterMasks.wedge(this.blockSize, (this.inter >> BlockCommands.INTER_WEDGE_SIGN_SHIFT) & 1, (this.inter >> BlockCommands.INTER_WEDGE_INDEX_SHIFT) & 15, plane != 0);
    }

    /**
     * Returns the motion model that a block uses for a reference frame (useWarp, step 7 of section 7.11.3.1), or NULL if it doesn't get warped.
     */
    private WarpModel warp(int reference, int width, int height) {
        if ((width < 8) || (height < 8)) return null;
        if (this.blockWarp != null) return this.blockWarp;
        return (((this.inter & BlockCommands.INTER_GLOBAL_MV) != 0) && this.info.globalWarpUsable[reference]) ? this.info.globalWarps[reference] : null;
    }

    /**
     * Predicts a chroma block that belongs to several luma blocks. Every part of it uses the motion vector of its own luma block.
     *
     * @param width Size of one part.
     */
    private void predictFromNeighbors(int[] commands, int position, int plane, int x, int y, int width, int height, int visibleWidth, int visibleHeight) {
        byte[] pixels = this.picture.planes[plane];
        int stride = this.picture.strides[plane];
        for (int partY = 0; partY < Math.max(4, height); partY += height) {
            for (int partX = 0; partX < Math.max(4, width); partX += width) {
                int neighbor = commands[position];
                int offset = Av1Frame.ORIGIN + ((y + partY) * stride) + x + partX;
                boolean direct = width >= 8;
                this.predictor.predict(this.info, (neighbor >> BlockCommands.NEIGHBOR_REF_SHIFT) & 7, plane, x + partX, y + partY, width, height, Math.min(width, visibleWidth), Math.min(height, visibleHeight), commands[position + 1], (neighbor >> BlockCommands.NEIGHBOR_FILTER_X_SHIFT) & 3, (neighbor >> BlockCommands.NEIGHBOR_FILTER_Y_SHIFT) & 3, null, direct ? pixels : this.narrow, direct ? offset : 0, direct ? stride : NARROW_STRIDE, null);
                if (!direct) copyNarrow(this.narrow, pixels, offset, stride, width, height);
                position += 2;
            }
        }
    }

    /**
     * Blends the intra part of an inter-intra block into its inter prediction (section 7.11.3.14 of the specification).
     */
    private void blendIntra(ReconstructionContext context, int header, int plane, int x, int y, int width, int height, int visibleWidth, int visibleHeight) {
        boolean haveLeft = (header & ((plane == 0) ? BlockCommands.HEADER_AVAILABLE_LEFT : BlockCommands.HEADER_AVAILABLE_LEFT_CHROMA)) != 0;
        boolean haveAbove = (header & ((plane == 0) ? BlockCommands.HEADER_AVAILABLE_ABOVE : BlockCommands.HEADER_AVAILABLE_ABOVE_CHROMA)) != 0;
        int mode = (this.inter >> BlockCommands.INTER_INTERINTRA_MODE_SHIFT) & 3;
        context.intra.predictInterIntra(context, plane, x, y, width, height, INTER_INTRA_MODES[mode], haveLeft, haveAbove, this.overlay, 0, OVERLAY_STRIDE);
        boolean wedge = ((this.inter >> BlockCommands.INTER_COMPOUND_TYPE_SHIFT) & 7) == Av1Constants.COMPOUND_WEDGE;
        int size = Math.max(width, height);
        byte[] mask = wedge ? this.wedge(plane) : InterMasks.interIntra(mode, size);
        int stride = this.picture.strides[plane];
        PixelBlender.blend(this.picture.planes[plane], Av1Frame.ORIGIN + (y * stride) + x, stride, this.overlay, OVERLAY_STRIDE, mask, wedge ? width : size, visibleWidth, visibleHeight);
    }

    /**
     * Overlapped motion compensation (section 7.11.3.9 of the specification): predicts the first half of the block with the motion vectors of the blocks above, and blends it into
     * the prediction. Then the same with the blocks on the left.
     */
    private void blendOverlaps(int[] commands, int position, int plane, int x, int y, int width, int height, int visibleWidth, int visibleHeight) {
        int subsampling = (plane == 0) ? 0 : 1;
        byte[] pixels = this.picture.planes[plane];
        int stride = this.picture.strides[plane];
        int offset = Av1Frame.ORIGIN + (y * stride) + x;
        int above = commands[position] & 0xFF;
        int left = (commands[position] >> 8) & 0xFF;
        position++;
        if ((plane == 0) || (Av1Tables.CHROMA_BLOCK_SIZE[this.blockSize] >= Av1Constants.BLOCK_8X8)) {
            int overlap = Math.min(height >> 1, 32 >> subsampling);
            // The last quarter has no weight
            int rows = Math.min(overlap - (overlap >> 2), visibleHeight);
            byte[] weights = InterMasks.overlap(overlap);
            for (int i = 0; i < above; i++) {
                int neighbor = commands[position + (2 * i)];
                int start = ((neighbor & BlockCommands.NEIGHBOR_POSITION_MASK) * 4) >> subsampling;
                int length = (((neighbor >> BlockCommands.NEIGHBOR_LENGTH_SHIFT) & 63) * 4) >> subsampling;
                int columns = visible(length, visibleWidth - start);
                this.predictOverlap(neighbor, commands[position + (2 * i) + 1], plane, x + start, y, length, overlap, columns, rows);
                PixelBlender.blendRows(pixels, offset + start, stride, this.overlay, OVERLAY_STRIDE, weights, columns, rows);
            }
        }
        position += 2 * above;
        int overlap = Math.min(width >> 1, 32 >> subsampling);
        int columns = visible(overlap, overlap - (overlap >> 2));
        byte[] weights = InterMasks.overlap(overlap);
        for (int i = 0; i < left; i++) {
            int neighbor = commands[position + (2 * i)];
            int start = ((neighbor & BlockCommands.NEIGHBOR_POSITION_MASK) * 4) >> subsampling;
            int length = (((neighbor >> BlockCommands.NEIGHBOR_LENGTH_SHIFT) & 63) * 4) >> subsampling;
            int rows = Math.min(length, visibleHeight - start);
            this.predictOverlap(neighbor, commands[position + (2 * i) + 1], plane, x, y + start, overlap, length, columns, rows);
            PixelBlender.blend(pixels, offset + (start * stride), stride, this.overlay, OVERLAY_STRIDE, weights, 0, columns, rows);
        }
    }

    private void predictOverlap(int neighbor, int mv, int plane, int x, int y, int width, int height, int visibleWidth, int visibleHeight) {
        int filterY = (neighbor >> BlockCommands.NEIGHBOR_FILTER_Y_SHIFT) & 3;
        int filterX = (neighbor >> BlockCommands.NEIGHBOR_FILTER_X_SHIFT) & 3;
        this.predictor.predict(this.info, (neighbor >> BlockCommands.NEIGHBOR_REF_SHIFT) & 7, plane, x, y, width, height, visibleWidth, visibleHeight, mv, filterX, filterY, null, this.overlay, 0, OVERLAY_STRIDE, null);
    }

}

package de.keksuccino.fancymenu.util.video.av1.recon;

import de.keksuccino.fancymenu.util.video.av1.Av1Constants;
import de.keksuccino.fancymenu.util.video.av1.Av1Tables;
import de.keksuccino.fancymenu.util.video.av1.frame.Av1Frame;
import de.keksuccino.fancymenu.util.video.av1.frame.DecodingFrame;
import de.keksuccino.fancymenu.util.video.av1.parse.BlockCommands;

/**
 * Reconstructs intra blocks: predicts every transform block and adds its residual. One object per thread, because it has scratch memory.
 */
public final class IntraReconstructor {

    /** Mode_To_Angle for the directional modes. */
    private static final short[] MODE_TO_ANGLE = {0, 90, 180, 45, 135, 113, 157, 203, 67};
    private static final int ANGLE_STEP = 3;
    /** Values of {@link #mode} for blocks that don't use their normal mode. */
    private static final int MODE_FILTER = Av1Constants.UV_CFL_PRED + 1;
    private static final int MODE_PALETTE = Av1Constants.UV_CFL_PRED + 2;
    /** Index of the first pixel of the scratch edges. The pixel in front of the row above is the one at the top left of the block. */
    private static final int EDGE_START = 8;

    private final DirectionalIntraPredictor directional = new DirectionalIntraPredictor();
    private final ChromaFromLumaPredictor chromaFromLuma = new ChromaFromLumaPredictor();
    // Edges of blocks that don't have all of their neighbor pixels
    private final byte[] aboveScratch = new byte[EDGE_START + 64 + 8];
    private final byte[] leftScratch = new byte[EDGE_START + 64 + 8];

    // The current block in the current plane, positions and sizes are in units of 4 pixels of the plane
    private int startX4;
    private int startY4;
    /** Position in the superblock. */
    private int superblockX4;
    private int superblockY4;
    private boolean availableAbove;
    private boolean availableLeft;
    private int frameWidth4;
    private int frameHeight4;
    /** An intra mode, {@link #MODE_FILTER} or {@link #MODE_PALETTE}. All directional modes with other angles than 90 and 180 are D45_PRED here. */
    private int mode;
    /** pAngle of directional modes. */
    private int angle;
    private int filterMode;
    private boolean smoothNeighbor;
    /** Index of the two ints with the colors of the plane. */
    private int paletteColors;
    /** Index of the first int of the color map. */
    private int paletteMap;
    /** Number of ints in every row of the color map. */
    private int paletteStride;
    private int cflAlpha;

    /**
     * Reconstructs an intra block.
     *
     * @param position Index of the first int of the block after its three common ints, so of the intra int, see {@link de.keksuccino.fancymenu.util.video.av1.parse.BlockCommands}.
     * @return Index of the first int after the block.
     */
    public int reconstruct(ReconstructionContext context, int[] commands, int position, int header, int miRow, int miCol) {
        int blockSize = header & BlockCommands.HEADER_SIZE_MASK;
        int width4 = Av1Tables.BLOCK_WIDTH_4[blockSize];
        int height4 = Av1Tables.BLOCK_HEIGHT_4[blockSize];
        int chromaWidth4 = (width4 + 1) >> 1;
        int chromaHeight4 = (height4 + 1) >> 1;
        int intra = commands[position++];
        int cflAlphas = 0;
        if (((intra >> BlockCommands.INTRA_CHROMA_MODE_SHIFT) & 15) == Av1Constants.UV_CFL_PRED) cflAlphas = commands[position++];
        int lumaPalette = position;
        if ((intra & BlockCommands.INTRA_PALETTE_Y) != 0) position += 3 + ((height4 << 2) * ((width4 + 1) >> 1));
        int chromaPalette = position;
        if ((intra & BlockCommands.INTRA_PALETTE_UV) != 0) position += 5 + ((chromaHeight4 << 2) * ((chromaWidth4 + 1) >> 1));
        boolean residual = (header & BlockCommands.HEADER_SKIP) == 0;
        // The number of transform blocks isn't needed, it follows from the sizes
        if (residual) position++;

        // Blocks larger than 64x64 are split into chunks of that size
        for (int chunkY4 = 0; chunkY4 < height4; chunkY4 += 16) {
            for (int chunkX4 = 0; chunkX4 < width4; chunkX4 += 16) {
                this.startLuma(context, intra, header, miRow, miCol, width4, lumaPalette);
                int txSize = (header >> BlockCommands.HEADER_TX_SIZE_SHIFT) & 31;
                position = this.reconstructChunk(context, commands, position, header, residual, 0, txSize, chunkX4, chunkY4, Math.min(chunkX4 + 16, width4), Math.min(chunkY4 + 16, height4));
                if ((header & BlockCommands.HEADER_CHROMA) == 0) continue;
                txSize = (header >> BlockCommands.HEADER_CHROMA_TX_SIZE_SHIFT) & 31;
                this.startChroma(context, intra, header, miRow, miCol, chromaWidth4, chromaPalette);
                if (this.mode == Av1Constants.UV_CFL_PRED) this.loadCflLuma(context, header, miRow, miCol, width4, height4, txSize);
                for (int plane = 1; plane < 3; plane++) {
                    this.cflAlpha = (plane == 1) ? (cflAlphas >> 16) : (short) cflAlphas;
                    this.paletteColors = chromaPalette + (plane << 1) - 1;
                    position = this.reconstructChunk(context, commands, position, header, residual, plane, txSize, chunkX4 >> 1, chunkY4 >> 1, Math.min((chunkX4 >> 1) + 8, chromaWidth4), Math.min((chunkY4 >> 1) + 8, chromaHeight4));
                }
            }
        }
        return position;
    }

    private void startLuma(ReconstructionContext context, int intra, int header, int miRow, int miCol, int width4, int palette) {
        this.startX4 = miCol;
        this.startY4 = miRow;
        this.superblockX4 = miCol - context.superblockMiCol;
        this.superblockY4 = miRow - context.superblockMiRow;
        this.availableAbove = (header & BlockCommands.HEADER_AVAILABLE_ABOVE) != 0;
        this.availableLeft = (header & BlockCommands.HEADER_AVAILABLE_LEFT) != 0;
        this.frameWidth4 = context.frame.header.miCols;
        this.frameHeight4 = context.frame.header.miRows;
        this.smoothNeighbor = (intra & BlockCommands.INTRA_SMOOTH_NEIGHBOR) != 0;
        if ((intra & BlockCommands.INTRA_PALETTE_Y) != 0) {
            this.mode = MODE_PALETTE;
            this.paletteColors = palette + 1;
            this.paletteMap = palette + 3;
            this.paletteStride = (width4 + 1) >> 1;
        } else if ((intra & BlockCommands.INTRA_USE_FILTER) != 0) {
            this.mode = MODE_FILTER;
            this.filterMode = (intra >> BlockCommands.INTRA_FILTER_MODE_SHIFT) & 7;
        } else {
            this.setMode(intra & BlockCommands.INTRA_MODE_MASK, (intra >> BlockCommands.INTRA_ANGLE_SHIFT) & 7);
        }
    }

    /**
     * Prepares both chroma planes, except for the colors of their palettes and the alpha of UV_CFL_PRED.
     */
    private void startChroma(ReconstructionContext context, int intra, int header, int miRow, int miCol, int chromaWidth4, int palette) {
        this.startX4 = miCol >> 1;
        this.startY4 = miRow >> 1;
        this.superblockX4 = (miCol - context.superblockMiCol) >> 1;
        this.superblockY4 = (miRow - context.superblockMiRow) >> 1;
        this.availableAbove = (header & BlockCommands.HEADER_AVAILABLE_ABOVE_CHROMA) != 0;
        this.availableLeft = (header & BlockCommands.HEADER_AVAILABLE_LEFT_CHROMA) != 0;
        this.frameWidth4 = context.frame.header.miCols >> 1;
        this.frameHeight4 = context.frame.header.miRows >> 1;
        this.smoothNeighbor = (intra & BlockCommands.INTRA_SMOOTH_NEIGHBOR_CHROMA) != 0;
        if ((intra & BlockCommands.INTRA_PALETTE_UV) != 0) {
            this.mode = MODE_PALETTE;
            this.paletteMap = palette + 5;
            this.paletteStride = (chromaWidth4 + 1) >> 1;
        } else {
            this.setMode((intra >> BlockCommands.INTRA_CHROMA_MODE_SHIFT) & 15, (intra >> BlockCommands.INTRA_CHROMA_ANGLE_SHIFT) & 7);
        }
    }

    private void setMode(int mode, int angleDelta) {
        this.mode = mode;
        if ((mode < Av1Constants.V_PRED) || (mode > Av1Constants.D67_PRED)) return;
        this.angle = MODE_TO_ANGLE[mode] + ((angleDelta - 3) * ANGLE_STEP);
        // The modes for exactly 90 and 180 degrees are simple copies, all other angles need the directional prediction
        if (this.angle == 90) {
            this.mode = Av1Constants.V_PRED;
        } else if (this.angle == 180) {
            this.mode = Av1Constants.H_PRED;
        } else {
            this.mode = Av1Constants.D45_PRED;
        }
    }

    /**
     * Reads the luma pixels for UV_CFL_PRED. Only the area up to MaxLumaW and MaxLumaH has pixels, that's the end of the last luma transform block that starts inside of the frame.
     */
    private void loadCflLuma(ReconstructionContext context, int header, int miRow, int miCol, int width4, int height4, int chromaTxSize) {
        Av1Frame picture = context.picture;
        int txSize = (header >> BlockCommands.HEADER_TX_SIZE_SHIFT) & 31;
        int txWidth4 = Av1Tables.TX_WIDTH[txSize] >> 2;
        int txHeight4 = Av1Tables.TX_HEIGHT[txSize] >> 2;
        // The sizes of transform blocks are powers of two, so this rounds up to the end of the last one
        int endX4 = miCol + ((Math.min(width4, context.frame.header.miCols - miCol) + txWidth4 - 1) & -txWidth4);
        int endY4 = miRow + ((Math.min(height4, context.frame.header.miRows - miRow) + txHeight4 - 1) & -txHeight4);
        // Chroma of blocks with a width or height of 4 also belongs to the luma blocks in front of them
        int lumaX4 = miCol & ~1;
        int lumaY4 = miRow & ~1;
        int stride = picture.strides[0];
        int offset = Av1Frame.ORIGIN + ((lumaY4 << 2) * stride) + (lumaX4 << 2);
        this.chromaFromLuma.load(picture.planes[0], offset, stride, Av1Tables.TX_WIDTH[chromaTxSize], Av1Tables.TX_HEIGHT[chromaTxSize], (endX4 - lumaX4) << 1, (endY4 - lumaY4) << 1);
    }

    /**
     * Reconstructs the transform blocks of one plane in a chunk of 64x64 luma pixels. The area is relative to the start of the block.
     */
    private int reconstructChunk(ReconstructionContext context, int[] commands, int position, int header, boolean residual, int plane, int txSize, int fromX4, int fromY4, int toX4, int toY4) {
        byte[] pixels = context.picture.planes[plane];
        int stride = context.picture.strides[plane];
        int width = Av1Tables.TX_WIDTH[txSize];
        int height = Av1Tables.TX_HEIGHT[txSize];
        int width4 = width >> 2;
        int height4 = height >> 2;
        // Transform blocks that start outside of the frame don't exist
        toX4 = Math.min(toX4, this.frameWidth4 - this.startX4);
        toY4 = Math.min(toY4, this.frameHeight4 - this.startY4);
        int row = Av1Frame.ORIGIN + ((this.startY4 + fromY4) * (stride << 2)) + (this.startX4 << 2);
        for (int y4 = fromY4; y4 < toY4; y4 += height4, row += stride * height) {
            for (int x4 = fromX4; x4 < toX4; x4 += width4) {
                int offset = row + (x4 << 2);
                if (this.mode == MODE_PALETTE) {
                    int map = this.paletteMap + ((y4 << 2) * this.paletteStride) + (x4 >> 1);
                    PaletteIntraPredictor.predict(pixels, offset, stride, width, height, commands, this.paletteColors, map, this.paletteStride, (x4 & 1) != 0);
                } else {
                    this.predict(context, plane, pixels, offset, stride, x4, y4, width, height);
                }
                if (residual) {
                    int command = commands[position++];
                    int count = command & BlockCommands.TX_COUNT_MASK;
                    if (count > 0) {
                        context.transform.add(commands, position, count, txSize, (command >> BlockCommands.TX_TYPE_SHIFT) & 15, (header & BlockCommands.HEADER_LOSSLESS) != 0, pixels, offset, stride);
                        position += count;
                    }
                }
                context.decoded.mark(plane, this.superblockX4 + x4, this.superblockY4 + y4, width4, height4);
            }
        }
        return position;
    }

    /**
     * The intra prediction process (section 7.11.2 of the specification) for one transform block.
     *
     * @param x4 Position of the transform block, relative to the start of the block.
     */
    private void predict(ReconstructionContext context, int plane, byte[] pixels, int offset, int stride, int x4, int y4, int width, int height) {
        boolean haveAbove = this.availableAbove || (y4 > 0);
        boolean haveLeft = this.availableLeft || (x4 > 0);
        int superblockX4 = this.superblockX4 + x4;
        int superblockY4 = this.superblockY4 + y4;
        byte[] above = pixels;
        int aboveOffset = offset - stride;
        if ((superblockY4 == 0) && haveAbove) {
            above = context.frame.bottomLines[plane];
            aboveOffset = bottomLineOffset(context, plane) + ((this.startX4 + x4) << 2);
        }
        // Number of pixels up to the end of the frame
        int leftoverWidth = (this.frameWidth4 - this.startX4 - x4) << 2;
        int leftoverHeight = (this.frameHeight4 - this.startY4 - y4) << 2;
        int mode = this.mode;
        if (mode == Av1Constants.D45_PRED) {
            int angle = this.angle;
            int aboveCount = width;
            int leftCount = height;
            if (angle < 90) {
                if (context.decoded.hasAboveRight(plane, superblockX4, superblockY4, width >> 2)) aboveCount += Math.min(width, height);
            } else if (angle > 180) {
                if (context.decoded.hasBelowLeft(plane, superblockX4, superblockY4, height >> 2)) leftCount += Math.min(width, height);
            }
            aboveCount = Math.min(aboveCount, leftoverWidth);
            leftCount = Math.min(leftCount, leftoverHeight);
            this.directional.predict(pixels, offset, stride, width, height, angle, above, aboveOffset, aboveCount, leftCount, haveAbove, haveLeft, context.frame.sequence.enableIntraEdgeFilter, this.smoothNeighbor);
            return;
        }
        byte[] left = pixels;
        int leftOffset = offset - 1;
        int leftStep = stride;
        if (!haveAbove || !haveLeft || (leftoverWidth < width) || (leftoverHeight < height)) {
            this.completeEdges(above, aboveOffset, pixels, leftOffset, stride, width, height, haveAbove, haveLeft, leftoverWidth, leftoverHeight);
            above = this.aboveScratch;
            left = this.leftScratch;
            aboveOffset = EDGE_START;
            leftOffset = EDGE_START;
            leftStep = 1;
        }
        if (mode == Av1Constants.UV_CFL_PRED) {
            int dc = BasicIntraPredictor.dc(width, height, above, aboveOffset, left, leftOffset, leftStep, haveAbove, haveLeft);
            this.chromaFromLuma.predict(pixels, offset, stride, width, height, this.cflAlpha, dc);
        } else if (mode == MODE_FILTER) {
            RecursiveIntraPredictor.predict(pixels, offset, stride, width, height, this.filterMode, above, aboveOffset, left, leftOffset, leftStep);
        } else {
            predictSimple(pixels, offset, stride, width, height, mode, above, aboveOffset, left, leftOffset, leftStep, haveAbove, haveLeft);
        }
    }

    /**
     * Predicts a block with one of the modes that only need the pixels directly above and on the left of the block.
     */
    private static void predictSimple(byte[] target, int offset, int stride, int width, int height, int mode, byte[] above, int aboveOffset, byte[] left, int leftOffset, int leftStep, boolean haveAbove, boolean haveLeft) {
        switch (mode) {
            case Av1Constants.DC_PRED -> BasicIntraPredictor.fill(target, offset, stride, width, height, BasicIntraPredictor.dc(width, height, above, aboveOffset, left, leftOffset, leftStep, haveAbove, haveLeft));
            case Av1Constants.V_PRED -> BasicIntraPredictor.vertical(target, offset, stride, width, height, above, aboveOffset);
            case Av1Constants.H_PRED -> BasicIntraPredictor.horizontal(target, offset, stride, width, height, left, leftOffset, leftStep);
            case Av1Constants.SMOOTH_PRED -> SmoothIntraPredictor.smooth(target, offset, stride, width, height, above, aboveOffset, left, leftOffset, leftStep);
            case Av1Constants.SMOOTH_V_PRED -> SmoothIntraPredictor.smoothVertical(target, offset, stride, width, height, above, aboveOffset, left, leftOffset, leftStep);
            case Av1Constants.SMOOTH_H_PRED -> SmoothIntraPredictor.smoothHorizontal(target, offset, stride, width, height, above, aboveOffset, left, leftOffset, leftStep);
            default -> BasicIntraPredictor.paeth(target, offset, stride, width, height, above, aboveOffset, left, leftOffset, leftStep);
        }
    }

    /**
     * Index of the pixels above the superblock in the bottom lines, see {@link DecodingFrame#bottomLines}. The pixels in the picture may already be changed by the loop filters.
     */
    private static int bottomLineOffset(ReconstructionContext context, int plane) {
        return context.frame.bottomLineOffset(plane, (context.superblockMiRow / context.frame.superblockSize4) - 1);
    }

    /**
     * Writes AboveRow and LeftCol of the specification into the scratch edges, for blocks at the edges of the frame or tile. Pixels that don't exist get replaced with others.
     *
     * @param availableWidth Number of pixels up to the end of the frame, may be larger than the width.
     */
    private void completeEdges(byte[] above, int aboveOffset, byte[] left, int leftOffset, int leftStep, int width, int height, boolean haveAbove, boolean haveLeft, int availableWidth, int availableHeight) {
        byte[] aboveScratch = this.aboveScratch;
        byte[] leftScratch = this.leftScratch;
        int corner = 128;
        if (haveAbove) {
            corner = above[haveLeft ? (aboveOffset - 1) : aboveOffset];
            for (int x = 0; x < width; x++) {
                aboveScratch[EDGE_START + x] = above[aboveOffset + Math.min(x, availableWidth - 1)];
            }
        }
        if (haveLeft) {
            if (!haveAbove) corner = left[leftOffset];
            for (int y = 0; y < height; y++) {
                leftScratch[EDGE_START + y] = left[leftOffset + (Math.min(y, availableHeight - 1) * leftStep)];
            }
        }
        if (!haveAbove) BasicIntraPredictor.fill(aboveScratch, EDGE_START, 0, width, 1, haveLeft ? (corner & 255) : 127);
        if (!haveLeft) BasicIntraPredictor.fill(leftScratch, EDGE_START, 0, height, 1, haveAbove ? (corner & 255) : 129);
        aboveScratch[EDGE_START - 1] = (byte) corner;
    }

    /**
     * Predicts the intra part of an inter-intra block.
     *
     * @param mode DC_PRED, V_PRED, H_PRED or SMOOTH_PRED.
     * @param x Position of the block in its plane.
     */
    public void predictInterIntra(ReconstructionContext context, int plane, int x, int y, int width, int height, int mode, boolean haveLeft, boolean haveAbove, byte[] target, int offset, int stride) {
        DecodingFrame frame = context.frame;
        int shift = (plane == 0) ? 2 : 1;
        int leftStep = context.picture.strides[plane];
        byte[] left = context.picture.planes[plane];
        int leftOffset = Av1Frame.ORIGIN + (y * leftStep) + x - 1;
        byte[] above = left;
        int aboveOffset = leftOffset + 1 - leftStep;
        if (haveAbove && (y == (context.superblockMiRow << shift))) {
            above = frame.bottomLines[plane];
            aboveOffset = bottomLineOffset(context, plane) + x;
        }
        int leftoverWidth = (frame.header.miCols << shift) - x;
        int leftoverHeight = (frame.header.miRows << shift) - y;
        if (!haveAbove || !haveLeft || (leftoverWidth < width) || (leftoverHeight < height)) {
            this.completeEdges(above, aboveOffset, left, leftOffset, leftStep, width, height, haveAbove, haveLeft, leftoverWidth, leftoverHeight);
            above = this.aboveScratch;
            left = this.leftScratch;
            aboveOffset = EDGE_START;
            leftOffset = EDGE_START;
            leftStep = 1;
        }
        predictSimple(target, offset, stride, width, height, mode, above, aboveOffset, left, leftOffset, leftStep, haveAbove, haveLeft);
    }

}

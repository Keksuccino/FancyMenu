package de.keksuccino.fancymenu.util.video.av1.recon;

import de.keksuccino.fancymenu.util.video.av1.Av1Tables;
import de.keksuccino.fancymenu.util.video.av1.filter.DeblockInfo;
import de.keksuccino.fancymenu.util.video.av1.frame.Av1Frame;
import de.keksuccino.fancymenu.util.video.av1.frame.DecodingFrame;
import de.keksuccino.fancymenu.util.video.av1.header.FrameHeader;
import de.keksuccino.fancymenu.util.video.av1.parse.BlockCommands;
import de.keksuccino.fancymenu.util.video.av1.parse.RowCommands;
import org.jetbrains.annotations.NotNull;

/**
 * Turns the command stream of a superblock into pixels, and tells the loop filters about its blocks.
 */
public final class SuperblockReconstructor {

    private SuperblockReconstructor() {
    }

    /**
     * Reconstructs one superblock. The position of the superblock and the tile have to be set in the context.
     *
     * @param superblock Number of the superblock in its tile row.
     */
    public static void reconstruct(@NotNull ReconstructionContext context, @NotNull RowCommands commands, int superblock) {
        DecodingFrame frame = context.frame;
        context.decoded.startSuperblock(context.superblockMiRow, context.superblockMiCol, frame.superblockSize4, context.tileMiRowEnd, context.tileMiColEnd);
        int[] data = commands.data;
        int position = commands.superblockStarts[superblock];
        int end = commands.superblockStarts[superblock + 1];
        while (position < end) {
            position = reconstructBlock(context, frame, data, position);
        }
        saveBottomLine(frame, context.superblockMiRow, context.superblockMiCol);
    }

    private static int reconstructBlock(ReconstructionContext context, DecodingFrame frame, int[] data, int position) {
        int header = data[position];
        int miRow = data[position + 1] >>> 16;
        int miCol = data[position + 1] & 0xFFFF;
        int levels = data[position + 2];
        int blockSize = header & BlockCommands.HEADER_SIZE_MASK;
        boolean skip = (header & BlockCommands.HEADER_SKIP) != 0;
        boolean chroma = (header & BlockCommands.HEADER_CHROMA) != 0;
        int txSize = (header >> BlockCommands.HEADER_TX_SIZE_SHIFT) & 31;
        int chromaTxSize = (header >> BlockCommands.HEADER_CHROMA_TX_SIZE_SHIFT) & 31;
        position += 3;
        if ((header & BlockCommands.HEADER_INTER) != 0) {
            frame.deblock.addBlock(miRow, miCol, blockSize, levels, chroma, txSize, chromaTxSize, !skip, !skip);
            position = context.inter.predict(context, data, position, header, miRow, miCol);
            markInterBlock(context, frame.header, miRow, miCol, blockSize, chroma, skip, txSize, chromaTxSize);
            if (!skip) position = addResidual(context, frame, data, position, header, miRow, miCol, levels);
        } else {
            frame.deblock.addBlock(miRow, miCol, blockSize, levels, chroma, txSize, chromaTxSize, true, false);
            position = context.intra.reconstruct(context, data, position, header, miRow, miCol);
        }
        if (!skip) frame.cdef.markCoded(miRow, miCol, Av1Tables.BLOCK_WIDTH_4[blockSize], Av1Tables.BLOCK_HEIGHT_4[blockSize]);
        return position;
    }

    private static int addResidual(ReconstructionContext context, DecodingFrame frame, int[] data, int position, int header, int miRow, int miCol, int levels) {
        Av1Frame picture = context.picture;
        InverseTransform transform = context.transform;
        DeblockInfo deblock = frame.deblock;
        boolean lossless = (header & BlockCommands.HEADER_LOSSLESS) != 0;
        boolean onEdge = isOnFrameEdge(frame.header, miRow, miCol, header & BlockCommands.HEADER_SIZE_MASK);
        int count = data[position++];
        for (int i = 0; i < count; i++) {
            int command = data[position++];
            int coefficients = command & BlockCommands.TX_COUNT_MASK;
            int txSize = (command >> BlockCommands.TX_SIZE_SHIFT) & 31;
            int x4 = (command >> BlockCommands.TX_X_SHIFT) & 31;
            int y4 = (command >> BlockCommands.TX_Y_SHIFT) & 31;
            int plane = command >>> BlockCommands.TX_PLANE_SHIFT;
            if (plane == 0) {
                deblock.addLumaTransform(miRow + y4, miCol + x4, txSize, levels);
                if (onEdge) markTransform(context, false, miCol + x4, miRow + y4, txSize);
            }
            if (coefficients > 0) {
                int shift = (plane == 0) ? 0 : 1;
                int stride = picture.strides[plane];
                int offset = Av1Frame.ORIGIN + ((((miRow >> shift) + y4) << 2) * stride) + (((miCol >> shift) + x4) << 2);
                int txType = (command >> BlockCommands.TX_TYPE_SHIFT) & 15;
                transform.add(data, position, coefficients, txSize, txType, lossless, picture.planes[plane], offset, stride);
                position += coefficients;
            }
        }
        return position;
    }

    private static boolean isOnFrameEdge(FrameHeader header, int miRow, int miCol, int blockSize) {
        return ((miRow + Av1Tables.BLOCK_HEIGHT_4[blockSize]) > header.miRows) || ((miCol + Av1Tables.BLOCK_WIDTH_4[blockSize]) > header.miCols);
    }

    /**
     * Marks the transform blocks of an inter block as decoded, like transform_block of the specification does it. Transform blocks that start outside of the frame don't get marked,
     * so blocks at the edges of the frame can't get marked as a whole. The luma transform blocks of blocks that aren't skip get marked while their residual gets added.
     */
    private static void markInterBlock(ReconstructionContext context, FrameHeader header, int miRow, int miCol, int blockSize, boolean chroma, boolean skip, int txSize, int chromaTxSize) {
        int width4 = Av1Tables.BLOCK_WIDTH_4[blockSize];
        int height4 = Av1Tables.BLOCK_HEIGHT_4[blockSize];
        int x4 = miCol - context.superblockMiCol;
        int y4 = miRow - context.superblockMiRow;
        if (!isOnFrameEdge(header, miRow, miCol, blockSize)) {
            context.decoded.mark(false, x4, y4, width4, height4);
            if (chroma) context.decoded.mark(true, x4 >> 1, y4 >> 1, (width4 + 1) >> 1, (height4 + 1) >> 1);
            return;
        }
        if (skip) markTransforms(context, false, miCol, miRow, width4, height4, header.miCols, header.miRows, txSize);
        if (chroma) markTransforms(context, true, miCol >> 1, miRow >> 1, (width4 + 1) >> 1, (height4 + 1) >> 1, header.miCols >> 1, header.miRows >> 1, chromaTxSize);
    }

    private static void markTransforms(ReconstructionContext context, boolean chroma, int startX4, int startY4, int width4, int height4, int frameWidth4, int frameHeight4, int txSize) {
        int stepX = Av1Tables.TX_WIDTH[txSize] >> 2;
        int stepY = Av1Tables.TX_HEIGHT[txSize] >> 2;
        for (int y4 = startY4; y4 < Math.min(startY4 + height4, frameHeight4); y4 += stepY) {
            for (int x4 = startX4; x4 < Math.min(startX4 + width4, frameWidth4); x4 += stepX) {
                markTransform(context, chroma, x4, y4, txSize);
            }
        }
    }

    private static void markTransform(ReconstructionContext context, boolean chroma, int x4, int y4, int txSize) {
        int shift = chroma ? 1 : 0;
        context.decoded.mark(chroma, x4 - (context.superblockMiCol >> shift), y4 - (context.superblockMiRow >> shift), Av1Tables.TX_WIDTH[txSize] >> 2, Av1Tables.TX_HEIGHT[txSize] >> 2);
    }

    /**
     * Copies the last row of pixels of a superblock, see {@link DecodingFrame#bottomLines}.
     */
    private static void saveBottomLine(DecodingFrame frame, int miRow, int miCol) {
        int size4 = frame.superblockSize4;
        if ((miRow + size4) >= frame.header.miRows) return;
        Av1Frame picture = frame.picture;
        for (int plane = 0; plane < picture.numPlanes; plane++) {
            int shift = (plane == 0) ? 2 : 1;
            int stride = picture.strides[plane];
            int x = miCol << shift;
            int source = Av1Frame.ORIGIN + ((((miRow + size4) << shift) - 1) * stride) + x;
            System.arraycopy(picture.planes[plane], source, frame.bottomLines[plane], frame.bottomLineOffset(plane, miRow / size4) + x, size4 << shift);
        }
    }

}

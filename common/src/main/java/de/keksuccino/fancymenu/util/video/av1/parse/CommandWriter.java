package de.keksuccino.fancymenu.util.video.av1.parse;

import de.keksuccino.fancymenu.util.video.av1.Av1Constants;
import de.keksuccino.fancymenu.util.video.av1.Av1Tables;
import de.keksuccino.fancymenu.util.video.av1.filter.DeblockLevels;
import de.keksuccino.fancymenu.util.video.av1.frame.DecodingFrame;
import de.keksuccino.fancymenu.util.video.av1.header.FrameHeader;
import org.jetbrains.annotations.NotNull;

/**
 * Writes blocks into the command stream, in the format of {@link BlockCommands}, and looks up everything the reconstruction needs from their neighbors. Also adds up which
 * rows of the reference frames the blocks need. The transform blocks at the end of a block come from the {@link ResidualParser}.
 */
final class CommandWriter {

    // The palettes are by far the largest optional part of a block, the rest never has more than 64 ints
    private static final int MAX_BLOCK_INTS = 64 + PaletteParser.MAX_INTS;

    private final Block block;
    private final BlockContexts contexts;
    private final PaletteParser palette;
    private final MvPredictor predictor;
    private final ReferenceRows referenceRows;
    private final DeblockLevels deblockLevels = new DeblockLevels();

    private FrameHeader header;
    private ModeInfoMap modeInfo;

    CommandWriter(@NotNull Block block, @NotNull BlockContexts contexts, @NotNull PaletteParser palette, @NotNull MvPredictor predictor, @NotNull ReferenceRows referenceRows) {
        this.block = block;
        this.contexts = contexts;
        this.palette = palette;
        this.predictor = predictor;
        this.referenceRows = referenceRows;
    }

    void startTile(@NotNull DecodingFrame frame) {
        this.header = frame.header;
        this.modeInfo = frame.modeInfo;
        this.deblockLevels.startFrame(frame);
    }

    /**
     * Writes everything of a block except for its transform blocks.
     *
     * @param deltaLf DeltaLF.
     */
    void write(@NotNull RowCommands output, int[] deltaLf) {
        Block block = this.block;
        int[] data = output.ensure(MAX_BLOCK_INTS);
        int position = output.size;
        data[position++] = this.packHeader();
        data[position++] = (block.miRow << 16) | block.miCol;
        data[position++] = this.deblockLevels.get(block.segmentId, block.refFrame0, block.yMode, deltaLf);
        output.size = block.isInter ? this.writeInter(data, position) : this.writeIntra(data, position);
    }

    private int packHeader() {
        Block block = this.block;
        int header = block.size | (block.txSize << BlockCommands.HEADER_TX_SIZE_SHIFT) | (block.chromaTxSize << BlockCommands.HEADER_CHROMA_TX_SIZE_SHIFT);
        if (block.isInter) header |= BlockCommands.HEADER_INTER;
        if (block.useIntrabc) header |= BlockCommands.HEADER_INTRABC;
        if (block.skip) header |= BlockCommands.HEADER_SKIP;
        if (block.hasChroma) header |= BlockCommands.HEADER_CHROMA;
        if (block.lossless) header |= BlockCommands.HEADER_LOSSLESS;
        if (block.availU) header |= BlockCommands.HEADER_AVAILABLE_ABOVE;
        if (block.availL) header |= BlockCommands.HEADER_AVAILABLE_LEFT;
        if (block.availUChroma) header |= BlockCommands.HEADER_AVAILABLE_ABOVE_CHROMA;
        if (block.availLChroma) header |= BlockCommands.HEADER_AVAILABLE_LEFT_CHROMA;
        return header;
    }

    private int writeIntra(int[] data, int position) {
        Block block = this.block;
        int intra = block.yMode | ((block.angleDeltaY + 3) << BlockCommands.INTRA_ANGLE_SHIFT) | (block.uvMode << BlockCommands.INTRA_CHROMA_MODE_SHIFT)
                | ((block.angleDeltaUV + 3) << BlockCommands.INTRA_CHROMA_ANGLE_SHIFT) | (block.filterIntraMode << BlockCommands.INTRA_FILTER_MODE_SHIFT);
        if (block.useFilterIntra) intra |= BlockCommands.INTRA_USE_FILTER;
        if (this.contexts.hasSmoothNeighbor()) intra |= BlockCommands.INTRA_SMOOTH_NEIGHBOR;
        if (block.hasChroma && this.contexts.hasSmoothNeighborChroma(block)) intra |= BlockCommands.INTRA_SMOOTH_NEIGHBOR_CHROMA;
        if (block.paletteSizeY != 0) intra |= BlockCommands.INTRA_PALETTE_Y;
        if (block.paletteSizeUV != 0) intra |= BlockCommands.INTRA_PALETTE_UV;
        data[position++] = intra;
        if (block.uvMode == Av1Constants.UV_CFL_PRED) data[position++] = (block.cflAlphaU << 16) | (block.cflAlphaV & 0xFFFF);
        if (block.paletteSizeY != 0) position = this.palette.writeLuma(data, position);
        if (block.paletteSizeUV != 0) position = this.palette.writeChroma(data, position);
        return position;
    }

    private int writeInter(int[] data, int position) {
        Block block = this.block;
        int interPosition = position++;
        int inter = block.refFrame0 | (Math.max(block.refFrame1, 0) << BlockCommands.INTER_REF1_SHIFT) | (block.compoundType << BlockCommands.INTER_COMPOUND_TYPE_SHIFT)
                | (block.motionMode << BlockCommands.INTER_MOTION_MODE_SHIFT) | (block.interpFilterY << BlockCommands.INTER_FILTER_Y_SHIFT) | (block.interpFilterX << BlockCommands.INTER_FILTER_X_SHIFT)
                | (block.interintraMode << BlockCommands.INTER_INTERINTRA_MODE_SHIFT) | (block.wedgeIndex << BlockCommands.INTER_WEDGE_INDEX_SHIFT)
                | (block.wedgeSign << BlockCommands.INTER_WEDGE_SIGN_SHIFT) | (block.maskType << BlockCommands.INTER_MASK_TYPE_SHIFT);
        if (block.interintra) inter |= BlockCommands.INTER_INTERINTRA;
        data[position++] = block.mv0;
        if (block.isCompound()) data[position++] = block.mv1;
        if (!block.useIntrabc) {
            this.addReferenceRows();
            if ((block.yMode == Av1Constants.GLOBALMV) || (block.yMode == Av1Constants.GLOBAL_GLOBALMV)) {
                inter |= BlockCommands.INTER_GLOBAL_MV;
                this.addGlobalWarpRows(block.refFrame0);
                if (block.isCompound()) this.addGlobalWarpRows(block.refFrame1);
            }
            if (block.motionMode == Av1Constants.LOCALWARP) {
                if (this.predictor.localValid) {
                    inter |= BlockCommands.INTER_LOCAL_WARP_VALID;
                    System.arraycopy(this.predictor.localWarpParams, 0, data, position, 6);
                    position += 6;
                    this.referenceRows.addWarped(block.refFrame0, this.predictor.localWarpParams, block);
                }
            } else if (block.motionMode == Av1Constants.OBMC) {
                position = this.writeOverlappedNeighbors(data, position);
            }
            if (block.hasChroma && ((block.width4 == 1) || (block.height4 == 1)) && this.isChromaFromNeighbors()) {
                inter |= BlockCommands.INTER_CHROMA_FROM_NEIGHBORS;
                position = this.writeChromaNeighbors(data, position);
            }
        }
        data[interPosition] = inter;
        return position;
    }

    private void addReferenceRows() {
        Block block = this.block;
        int endRow = (block.miRow + block.height4) * 4;
        this.referenceRows.add(block.refFrame0, endRow, block.mv0);
        if (block.isCompound()) this.referenceRows.add(block.refFrame1, endRow, block.mv1);
    }

    private void addGlobalWarpRows(int refFrame) {
        if (this.header.gmType[refFrame] > Av1Constants.TRANSLATION) this.referenceRows.addWarped(refFrame, this.header.gmParams[refFrame], this.block);
    }

    /**
     * If chroma of a block with a width or height of 4 gets predicted from all luma blocks that it covers (compute_prediction). That's only the case if all of them are inter blocks.
     */
    private boolean isChromaFromNeighbors() {
        Block block = this.block;
        ModeInfoMap modeInfo = this.modeInfo;
        boolean narrow = block.width4 == 1;
        boolean low = block.height4 == 1;
        if (narrow && (modeInfo.refFrame0(block.miRow, block.miCol - 1) == Av1Constants.INTRA_FRAME)) return false;
        if (low && (modeInfo.refFrame0(block.miRow - 1, block.miCol) == Av1Constants.INTRA_FRAME)) return false;
        return !narrow || !low || (modeInfo.refFrame0(block.miRow - 1, block.miCol - 1) != Av1Constants.INTRA_FRAME);
    }

    private int writeChromaNeighbors(int[] data, int position) {
        Block block = this.block;
        int endRow = (block.miRow + block.height4) * 4;
        boolean narrow = block.width4 == 1;
        if (block.height4 == 1) {
            if (narrow) position = this.writeNeighbor(data, position, block.miRow - 1, block.miCol - 1, 0, endRow);
            position = this.writeNeighbor(data, position, block.miRow - 1, block.miCol, 0, endRow);
        }
        if (narrow) position = this.writeNeighbor(data, position, block.miRow, block.miCol - 1, 0, endRow);
        data[position++] = (block.refFrame0 << BlockCommands.NEIGHBOR_REF_SHIFT) | (block.interpFilterY << BlockCommands.NEIGHBOR_FILTER_Y_SHIFT) | (block.interpFilterX << BlockCommands.NEIGHBOR_FILTER_X_SHIFT);
        data[position++] = block.mv0;
        return position;
    }

    /**
     * The neighbors for overlapped motion compensation, see section 7.11.3.9 of the specification.
     */
    private int writeOverlappedNeighbors(int[] data, int position) {
        Block block = this.block;
        ModeInfoMap modeInfo = this.modeInfo;
        int countPosition = position++;
        int above = 0;
        int left = 0;
        if (block.availU) {
            int limit = Math.min(4, Av1Tables.BLOCK_WIDTH_4_LOG2[block.size]);
            int width4 = Math.min(block.width4, this.header.miCols - block.miCol);
            int endRow = (block.miRow * 4) + Math.min(block.height4 * 2, 32);
            for (int x = 0; (x < width4) && (above < limit); ) {
                int column = (block.miCol + x) | 1;
                int step = Math.max(2, Math.min(16, Av1Tables.BLOCK_WIDTH_4[modeInfo.blockSize(block.miRow - 1, column)]));
                if (modeInfo.refFrame0(block.miRow - 1, column) > Av1Constants.INTRA_FRAME) {
                    position = this.writeNeighbor(data, position, block.miRow - 1, column, x | (Math.min(step, block.width4 - x) << BlockCommands.NEIGHBOR_LENGTH_SHIFT), endRow);
                    above++;
                }
                x += step;
            }
        }
        if (block.availL) {
            int limit = Math.min(4, Av1Tables.BLOCK_HEIGHT_4_LOG2[block.size]);
            int height4 = Math.min(block.height4, this.header.miRows - block.miRow);
            for (int y = 0; (y < height4) && (left < limit); ) {
                int row = (block.miRow + y) | 1;
                int step = Math.max(2, Math.min(16, Av1Tables.BLOCK_HEIGHT_4[modeInfo.blockSize(row, block.miCol - 1)]));
                if (modeInfo.refFrame0(row, block.miCol - 1) > Av1Constants.INTRA_FRAME) {
                    int length = Math.min(step, block.height4 - y);
                    position = this.writeNeighbor(data, position, row, block.miCol - 1, y | (length << BlockCommands.NEIGHBOR_LENGTH_SHIFT), (block.miRow + y + length) * 4);
                    left++;
                }
                y += step;
            }
        }
        data[countPosition] = above | (left << 8);
        return position;
    }

    /**
     * Writes a neighbor block and adds the rows of its reference frame that get read.
     *
     * @param place Its position and length, already in the format of the command stream.
     * @param endRow The luma row after the last one that gets predicted from the neighbor.
     */
    private int writeNeighbor(int[] data, int position, int miRow, int miCol, int place, int endRow) {
        ModeInfoMap modeInfo = this.modeInfo;
        int refFrame = modeInfo.refFrame0(miRow, miCol);
        int mv = modeInfo.mv0(miRow, miCol);
        data[position] = place | (refFrame << BlockCommands.NEIGHBOR_REF_SHIFT) | (modeInfo.interpFilterY(miRow, miCol) << BlockCommands.NEIGHBOR_FILTER_Y_SHIFT) | (modeInfo.interpFilterX(miRow, miCol) << BlockCommands.NEIGHBOR_FILTER_X_SHIFT);
        data[position + 1] = mv;
        this.referenceRows.add(refFrame, endRow, mv);
        return position + 2;
    }

}

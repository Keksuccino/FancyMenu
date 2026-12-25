package de.keksuccino.fancymenu.util.video.av1.parse;

import de.keksuccino.fancymenu.util.video.av1.Av1Constants;
import de.keksuccino.fancymenu.util.video.av1.Av1Tables;
import de.keksuccino.fancymenu.util.video.av1.entropy.CdfContext;
import de.keksuccino.fancymenu.util.video.av1.entropy.Cdfs;
import de.keksuccino.fancymenu.util.video.av1.entropy.RangeDecoder;
import de.keksuccino.fancymenu.util.video.av1.frame.DecodingFrame;
import de.keksuccino.fancymenu.util.video.av1.header.FrameHeader;
import de.keksuccino.fancymenu.util.video.av1.header.SequenceHeader;
import org.jetbrains.annotations.NotNull;
import java.util.Arrays;

/**
 * Reads the symbols of one tile, superblock row by superblock row (section 5.11 of the specification). A parser gets reused for other tiles.<br>
 * This class goes through the partitions and reads what all blocks have in common. The other parsers of this package read the rest of the block, all of them share one
 * {@link Block} object.
 */
public final class TileParser {

    // Base 2 logarithm of the block size in units of 4 luma pixels: the CDFs for context 0, the distance between the CDFs of two contexts and the number of symbols
    private static final int[] PARTITION_CDFS = {0, Cdfs.PARTITION_W8, Cdfs.PARTITION_W16, Cdfs.PARTITION_W32, Cdfs.PARTITION_W64, Cdfs.PARTITION_W128};
    private static final int[] PARTITION_CDF_SIZES = {0, Cdfs.PARTITION_W8_SIZE, Cdfs.PARTITION_W16_SIZE, Cdfs.PARTITION_W32_SIZE, Cdfs.PARTITION_W64_SIZE, Cdfs.PARTITION_W128_SIZE};
    private static final int[] PARTITION_SYMBOLS = {0, 4, 10, 10, 10, 8};
    /** DELTA_Q_SMALL and DELTA_LF_SMALL. */
    private static final int DELTA_SMALL = 3;

    /** The CDFs of the tile, with the adapted values after the last row got parsed. */
    @NotNull
    public final CdfContext cdfs = new CdfContext();

    private final RangeDecoder decoder = new RangeDecoder();
    private final Block block = new Block();
    private final BlockContexts contexts = new BlockContexts();
    private final MvPredictor predictor = new MvPredictor();
    private final ResidualParser residual = new ResidualParser();
    private final ReferenceRows referenceRows = new ReferenceRows();
    private final SegmentIdParser segmentIds = new SegmentIdParser(this.decoder, this.block);
    private final PaletteParser palette = new PaletteParser(this.decoder, this.block);
    private final IntraModeParser intraModes = new IntraModeParser(this.decoder, this.block, this.contexts, this.palette);
    private final InterModeParser interModes = new InterModeParser(this.decoder, this.block, this.contexts, this.predictor, this.referenceRows);
    private final TransformSizeParser transformSizes = new TransformSizeParser(this.decoder, this.block, this.contexts);
    private final LoopRestorationParser restoration = new LoopRestorationParser(this.decoder);
    private final CommandWriter writer = new CommandWriter(this.block, this.contexts, this.palette, this.predictor, this.referenceRows);

    private DecodingFrame frame;
    private FrameHeader header;
    private RowCommands output;
    private int miRows;
    private int miCols;
    private int miRowStart;
    private int miRowEnd;
    private int miColStart;
    private int miColEnd;
    /** MiRow of the next superblock row. */
    private int nextMiRow;
    private int superblockSize;
    private int superblockSize4;
    private boolean usesReferences;
    private boolean usesCdef;
    private boolean usesRestoration;
    private boolean usesPalette;

    /** ReadDeltas. */
    private boolean readDeltas;
    /** CurrentQIndex. */
    private int currentQIndex;
    private final int[] deltaLf = new int[Av1Constants.FRAME_LF_COUNT];
    /** For the four 64x64 blocks of the superblock (only one with small superblocks), if cdef_idx got read already. */
    private final boolean[] cdefKnown = new boolean[4];

    /** Starts a tile with the CDFs of the frame. */
    public void startTile(@NotNull DecodingFrame frame, int tileRow, int tileCol, byte @NotNull [] data, int offset, int size) {
        FrameHeader header = frame.header;
        SequenceHeader sequence = frame.sequence;
        this.frame = frame;
        this.header = header;
        this.miRows = header.miRows;
        this.miCols = header.miCols;
        this.miRowStart = header.miRowStarts[tileRow];
        this.miRowEnd = header.miRowStarts[tileRow + 1];
        this.miColStart = header.miColStarts[tileCol];
        this.miColEnd = header.miColStarts[tileCol + 1];
        this.nextMiRow = this.miRowStart;
        this.superblockSize = sequence.use128x128Superblock ? Av1Constants.BLOCK_128X128 : Av1Constants.BLOCK_64X64;
        this.superblockSize4 = frame.superblockSize4;
        this.usesReferences = !header.frameIsIntra;
        this.usesCdef = sequence.enableCdef && !header.codedLossless && !header.allowIntrabc;
        this.usesRestoration = header.usesLr;
        this.usesPalette = header.allowScreenContentTools;
        this.currentQIndex = header.baseQIdx;
        Arrays.fill(this.deltaLf, 0);
        this.cdfs.copyFrom(frame.cdfs);
        this.decoder.start(data, offset, size, this.cdfs, !header.disableCdfUpdate);
        this.contexts.startTile(header, this.miColStart, this.miColEnd);
        if (header.segmentationEnabled) this.segmentIds.startTile(frame, this.miColStart, this.miColEnd);
        if (this.usesPalette) this.palette.startTile(header, this.miColStart, this.miColEnd);
        this.intraModes.startTile(header);
        if (this.usesReferences) this.referenceRows.startTile(frame);
        if (this.usesReferences || header.allowIntrabc) {
            this.interModes.startTile(header, this.miRowStart, this.miRowEnd, this.miColStart, this.miColEnd);
            this.predictor.startTile(frame, this.miRowStart, this.miRowEnd, this.miColStart, this.miColEnd);
        }
        this.transformSizes.startTile(header);
        if (this.usesRestoration) this.restoration.startTile(frame);
        this.writer.startTile(frame);
        this.residual.startTile(frame, this.decoder, this.miRowStart, this.miRowEnd, this.miColStart, this.miColEnd);
    }

    /**
     * Parses the next superblock row of the tile.
     */
    public void parseRow(@NotNull RowCommands output) {
        int miRow = this.nextMiRow;
        this.output = output;
        output.start((this.miColEnd - this.miColStart + this.superblockSize4 - 1) / this.superblockSize4);
        this.contexts.startSuperblockRow();
        if (this.header.segmentationEnabled) this.segmentIds.startSuperblockRow();
        if (this.usesPalette) this.palette.startSuperblockRow();
        this.residual.startSuperblockRow();
        if (this.header.useRefFrameMvs) {
            // Temporal motion vector candidates never come from outside of the 64x64 block
            for (int row64 = miRow >> 4; row64 < Math.min(this.frame.rows64, (miRow + this.superblockSize4) >> 4); row64++) {
                this.frame.motionField.ensureRow(row64);
            }
        }
        int superblock = 0;
        for (int miCol = this.miColStart; miCol < this.miColEnd; miCol += this.superblockSize4) {
            output.superblockStarts[superblock] = output.size;
            this.parseSuperblock(miRow, miCol, superblock);
            superblock++;
        }
        output.superblockStarts[superblock] = output.size;
        this.nextMiRow = miRow + this.superblockSize4;
    }

    private void parseSuperblock(int miRow, int miCol, int superblock) {
        this.readDeltas = this.header.deltaQPresent;
        // clear_cdef. The frame already starts with -1 for all blocks.
        Arrays.fill(this.cdefKnown, false);
        if (this.usesReferences) this.referenceRows.startSuperblock(this.output, superblock);
        if (this.usesRestoration) this.restoration.readSuperblock(miRow, miCol);
        this.parsePartition(miRow, miCol, this.superblockSize);
    }

    /** decode_partition. */
    private void parsePartition(int miRow, int miCol, int size) {
        if ((miRow >= this.miRows) || (miCol >= this.miCols)) return;
        int log2 = Av1Tables.BLOCK_WIDTH_4_LOG2[size];
        int half = (1 << log2) >> 1;
        boolean hasRows = (miRow + half) < this.miRows;
        boolean hasCols = (miCol + half) < this.miCols;
        int partition = Av1Constants.PARTITION_SPLIT;
        if (hasRows || hasCols) {
            int cdf = PARTITION_CDFS[log2] + (this.partitionContext(miRow, miCol, log2) * PARTITION_CDF_SIZES[log2]);
            if (hasRows && hasCols) {
                partition = this.decoder.symbol(cdf, PARTITION_SYMBOLS[log2]);
            } else if (hasCols) {
                if (!this.decoder.splitOrHorz(cdf, size == Av1Constants.BLOCK_128X128)) partition = Av1Constants.PARTITION_HORZ;
            } else {
                if (!this.decoder.splitOrVert(cdf, size == Av1Constants.BLOCK_128X128)) partition = Av1Constants.PARTITION_VERT;
            }
        }
        int subSize = Av1Tables.PARTITION_SUBSIZE[(partition * Av1Constants.BLOCK_SIZES) + size];
        if (partition == Av1Constants.PARTITION_NONE) {
            this.parseBlock(miRow, miCol, subSize);
        } else if ((partition == Av1Constants.PARTITION_SPLIT) && (size > Av1Constants.BLOCK_8X8)) {
            this.parsePartition(miRow, miCol, subSize);
            this.parsePartition(miRow, miCol + half, subSize);
            this.parsePartition(miRow + half, miCol, subSize);
            this.parsePartition(miRow + half, miCol + half, subSize);
        } else {
            this.parsePartitionBlocks(miRow, miCol, partition, subSize, Av1Tables.PARTITION_SUBSIZE[(Av1Constants.PARTITION_SPLIT * Av1Constants.BLOCK_SIZES) + size], half, hasRows, hasCols);
        }
    }

    private int partitionContext(int miRow, int miCol, int log2) {
        int above = Av1Tables.BLOCK_WIDTH_4_LOG2[this.contexts.aboveInfo[miCol] & BlockContexts.SIZE_MASK];
        int left = Av1Tables.BLOCK_HEIGHT_4_LOG2[this.contexts.leftInfo[miRow & 31] & BlockContexts.SIZE_MASK];
        return ((left < log2) ? 2 : 0) + ((above < log2) ? 1 : 0);
    }

    /** All partitions that consist of several blocks which don't get split any further. */
    private void parsePartitionBlocks(int miRow, int miCol, int partition, int subSize, int splitSize, int half, boolean hasRows, boolean hasCols) {
        int quarter = half >> 1;
        switch (partition) {
            case Av1Constants.PARTITION_HORZ -> {
                this.parseBlock(miRow, miCol, subSize);
                if (hasRows) this.parseBlock(miRow + half, miCol, subSize);
            }
            case Av1Constants.PARTITION_VERT -> {
                this.parseBlock(miRow, miCol, subSize);
                if (hasCols) this.parseBlock(miRow, miCol + half, subSize);
            }
            case Av1Constants.PARTITION_SPLIT -> {
                // 8x8 into 4x4
                this.parseBlock(miRow, miCol, subSize);
                this.parseBlock(miRow, miCol + half, subSize);
                this.parseBlock(miRow + half, miCol, subSize);
                this.parseBlock(miRow + half, miCol + half, subSize);
            }
            case Av1Constants.PARTITION_HORZ_A -> {
                this.parseBlock(miRow, miCol, splitSize);
                this.parseBlock(miRow, miCol + half, splitSize);
                this.parseBlock(miRow + half, miCol, subSize);
            }
            case Av1Constants.PARTITION_HORZ_B -> {
                this.parseBlock(miRow, miCol, subSize);
                this.parseBlock(miRow + half, miCol, splitSize);
                this.parseBlock(miRow + half, miCol + half, splitSize);
            }
            case Av1Constants.PARTITION_VERT_A -> {
                this.parseBlock(miRow, miCol, splitSize);
                this.parseBlock(miRow + half, miCol, splitSize);
                this.parseBlock(miRow, miCol + half, subSize);
            }
            case Av1Constants.PARTITION_VERT_B -> {
                this.parseBlock(miRow, miCol, subSize);
                this.parseBlock(miRow, miCol + half, splitSize);
                this.parseBlock(miRow + half, miCol + half, splitSize);
            }
            case Av1Constants.PARTITION_HORZ_4 -> {
                for (int row = miRow; (row < (miRow + (4 * quarter))) && (row < this.miRows); row += quarter) {
                    this.parseBlock(row, miCol, subSize);
                }
            }
            default -> {
                for (int column = miCol; (column < (miCol + (4 * quarter))) && (column < this.miCols); column += quarter) {
                    this.parseBlock(miRow, column, subSize);
                }
            }
        }
    }

    /** decode_block. */
    private void parseBlock(int miRow, int miCol, int size) {
        Block block = this.block;
        this.startBlock(miRow, miCol, size);
        this.contexts.startBlock(miRow, miCol);
        if (this.usesReferences) {
            this.readInterFrameModeInfo();
        } else {
            this.readIntraFrameModeInfo();
        }
        if ((block.paletteSizeY | block.paletteSizeUV) != 0) this.palette.readColorMaps();
        this.transformSizes.read();
        this.writer.write(this.output, this.deltaLf);
        if (block.skip) {
            this.residual.skip(block);
        } else {
            this.residual.parse(block, this.output);
        }
        this.contexts.finishBlock(block);
        if (this.usesPalette) this.palette.finishBlock();
        this.frame.modeInfo.store(block);
    }

    private void startBlock(int miRow, int miCol, int size) {
        Block block = this.block;
        int width4 = Av1Tables.BLOCK_WIDTH_4[size];
        int height4 = Av1Tables.BLOCK_HEIGHT_4[size];
        block.miRow = miRow;
        block.miCol = miCol;
        block.size = size;
        block.width4 = width4;
        block.height4 = height4;
        // Blocks with a width or height of 4 share their chroma block, it belongs to the last one of them
        block.hasChroma = (this.frame.sequence.numPlanes > 1) && ((height4 > 1) || ((miRow & 1) != 0)) && ((width4 > 1) || ((miCol & 1) != 0));
        block.availU = miRow > this.miRowStart;
        block.availL = miCol > this.miColStart;
        block.availUChroma = block.hasChroma && ((miRow - ((height4 == 1) ? 1 : 0)) > this.miRowStart);
        block.availLChroma = block.hasChroma && ((miCol - ((width4 == 1) ? 1 : 0)) > this.miColStart);
    }

    /** intra_frame_mode_info. */
    private void readIntraFrameModeInfo() {
        Block block = this.block;
        boolean segmentation = this.header.segmentationEnabled;
        block.skipMode = false;
        block.skip = false;
        block.segmentId = 0;
        if (segmentation && this.header.segIdPreSkip) this.segmentIds.readIntra();
        block.skip = this.readSkip();
        if (segmentation && !this.header.segIdPreSkip) this.segmentIds.readIntra();
        this.readBlockParameters();
        if (this.header.allowIntrabc && this.decoder.bool(Cdfs.INTRABC)) {
            this.interModes.readIntrabc();
        } else {
            this.intraModes.readIntraFrame();
        }
    }

    /** inter_frame_mode_info. */
    private void readInterFrameModeInfo() {
        Block block = this.block;
        boolean segmentation = this.header.segmentationEnabled;
        block.skip = false;
        block.segmentId = 0;
        if (segmentation) this.segmentIds.readInterBeforeSkip();
        block.skipMode = this.readSkipMode();
        block.skip = block.skipMode || this.readSkip();
        if (segmentation) this.segmentIds.readInterAfterSkip();
        this.readBlockParameters();
        if (this.readIsInter()) {
            this.interModes.read();
        } else {
            this.intraModes.readInterFrame();
        }
    }

    /** read_skip_mode. */
    private boolean readSkipMode() {
        Block block = this.block;
        if (!this.header.skipModePresent || (block.width4 < 2) || (block.height4 < 2)) return false;
        if (this.header.segmentationEnabled) {
            boolean[] features = this.header.featureEnabled[block.segmentId];
            if (features[Av1Constants.SEG_LVL_SKIP] || features[Av1Constants.SEG_LVL_REF_FRAME] || features[Av1Constants.SEG_LVL_GLOBALMV]) return false;
        }
        int context = ((this.contexts.above >>> BlockContexts.SKIP_MODE_SHIFT) & 1) + ((this.contexts.left >>> BlockContexts.SKIP_MODE_SHIFT) & 1);
        return this.decoder.bool(Cdfs.SKIP_MODE + (context * Cdfs.SKIP_MODE_SIZE));
    }

    /** read_skip. */
    private boolean readSkip() {
        if (this.header.segIdPreSkip && this.header.isSegFeatureActive(this.block.segmentId, Av1Constants.SEG_LVL_SKIP)) return true;
        int context = ((this.contexts.above >>> BlockContexts.SKIP_SHIFT) & 1) + ((this.contexts.left >>> BlockContexts.SKIP_SHIFT) & 1);
        return this.decoder.bool(Cdfs.SKIP + (context * Cdfs.SKIP_SIZE));
    }

    /** read_is_inter. */
    private boolean readIsInter() {
        Block block = this.block;
        if (block.skipMode) return true;
        if (this.header.segmentationEnabled) {
            boolean[] features = this.header.featureEnabled[block.segmentId];
            if (features[Av1Constants.SEG_LVL_REF_FRAME]) return this.header.featureData[block.segmentId][Av1Constants.SEG_LVL_REF_FRAME] != Av1Constants.INTRA_FRAME;
            if (features[Av1Constants.SEG_LVL_GLOBALMV]) return true;
        }
        // LeftIntra and AboveIntra. Unavailable neighbors count as intra blocks.
        boolean aboveIntra = BlockContexts.refFrame0(this.contexts.above) == Av1Constants.INTRA_FRAME;
        boolean leftIntra = BlockContexts.refFrame0(this.contexts.left) == Av1Constants.INTRA_FRAME;
        int context;
        if (block.availU && block.availL) {
            context = (aboveIntra && leftIntra) ? 3 : (aboveIntra || leftIntra) ? 1 : 0;
        } else if (block.availU || block.availL) {
            context = (aboveIntra && leftIntra) ? 2 : 0;
        } else {
            context = 0;
        }
        return this.decoder.bool(Cdfs.IS_INTER + (context * Cdfs.IS_INTER_SIZE));
    }

    /** Lossless, read_cdef, read_delta_qindex and read_delta_lf. */
    private void readBlockParameters() {
        Block block = this.block;
        block.lossless = this.header.lossless[block.segmentId];
        if (this.usesCdef && !block.skip) this.readCdef();
        if (this.readDeltas) {
            this.readDeltas = false;
            if (!block.skip || (block.size != this.superblockSize)) {
                this.readDeltaQIndex();
                if (this.header.deltaLfPresent) this.readDeltaLf();
            }
        }
        block.qIndex = this.header.getQIndex(block.segmentId, this.currentQIndex);
    }

    /** read_cdef. */
    private void readCdef() {
        Block block = this.block;
        int miRow = block.miRow & ~15;
        int miCol = block.miCol & ~15;
        if (this.cdefKnown[cdefSlot(miRow, miCol)]) return;
        int index = this.decoder.literal(this.header.cdefBits);
        for (int row = miRow; row < (miRow + block.height4); row += 16) {
            for (int column = miCol; column < (miCol + block.width4); column += 16) {
                this.cdefKnown[cdefSlot(row, column)] = true;
                this.frame.cdef.setIndex(row, column, index);
            }
        }
    }

    private static int cdefSlot(int miRow, int miCol) {
        return ((miRow >> 3) & 2) | ((miCol >> 4) & 1);
    }

    /** read_delta_qindex. */
    private void readDeltaQIndex() {
        int delta = this.readDelta(Cdfs.DELTA_Q);
        if (delta != 0) this.currentQIndex = Math.max(1, Math.min(255, this.currentQIndex + (delta << this.header.deltaQRes)));
    }

    /** read_delta_lf. */
    private void readDeltaLf() {
        int count = !this.header.deltaLfMulti ? 1 : (this.frame.sequence.numPlanes > 1) ? Av1Constants.FRAME_LF_COUNT : (Av1Constants.FRAME_LF_COUNT - 2);
        for (int i = 0; i < count; i++) {
            int delta = this.readDelta(this.header.deltaLfMulti ? (Cdfs.DELTA_LF_MULTI + (i * Cdfs.DELTA_LF_MULTI_SIZE)) : Cdfs.DELTA_LF);
            this.deltaLf[i] = Math.max(-Av1Constants.MAX_LOOP_FILTER, Math.min(Av1Constants.MAX_LOOP_FILTER, this.deltaLf[i] + (delta << this.header.deltaLfRes)));
        }
    }

    /** Reads delta_q_abs or delta_lf_abs with everything that follows them, and returns the signed value. */
    private int readDelta(int cdf) {
        int value = this.decoder.symbol(cdf, DELTA_SMALL + 1);
        if (value == DELTA_SMALL) {
            int bits = this.decoder.literal(3) + 1;
            value = this.decoder.literal(bits) + (1 << bits) + 1;
        }
        if (value == 0) return 0;
        return (this.decoder.bit() != 0) ? -value : value;
    }

}

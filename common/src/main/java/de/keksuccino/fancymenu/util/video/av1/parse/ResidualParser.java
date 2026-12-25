package de.keksuccino.fancymenu.util.video.av1.parse;

import de.keksuccino.fancymenu.util.video.av1.Av1Constants;
import de.keksuccino.fancymenu.util.video.av1.Av1Tables;
import de.keksuccino.fancymenu.util.video.av1.entropy.Cdfs;
import de.keksuccino.fancymenu.util.video.av1.entropy.CoefficientReader;
import de.keksuccino.fancymenu.util.video.av1.entropy.RangeDecoder;
import de.keksuccino.fancymenu.util.video.av1.frame.DecodingFrame;
import de.keksuccino.fancymenu.util.video.av1.header.FrameHeader;
import org.jetbrains.annotations.NotNull;
import java.util.Arrays;

import static de.keksuccino.fancymenu.util.video.av1.ByteAccess.INTS;
import static de.keksuccino.fancymenu.util.video.av1.ByteAccess.LONGS;
import static de.keksuccino.fancymenu.util.video.av1.ByteAccess.SHORTS;

/**
 * Reads the coefficients of blocks (sections 5.11.34 to 5.11.47 of the specification), dequantizes them and writes the transform blocks of the command stream.
 */
public final class ResidualParser {

    /** Bits of the contexts, see {@link #above}, in all 8 bytes of a long. */
    private static final long LEVELS = 0x3F3F3F3F3F3F3F3FL;
    private static final long LEVELS_ABOVE_3 = 0x3C3C3C3C3C3C3C3CL;
    private static final long NEGATIVE_DC = 0x4040404040404040L;
    private static final long POSITIVE_DC = 0x8080808080808080L;

    /** Context of all_zero for luma blocks with several transforms, at {@code above * 3 + left}, with 0 for no levels, 1 for levels up to 3 and 2 for higher ones. */
    private static final byte[] LUMA_ALL_ZERO_CONTEXTS = {1, 2, 3, 2, 4, 5, 3, 5, 6};

    /**
     * AboveLevelContext and AboveDcContext of every plane in one byte per unit of 4 pixels: level | dc category &lt;&lt; 6. Units outside of the frame never get written
     * and stay 0, so the contexts can be calculated without looking at the edges of the frame.
     */
    private final byte[][] above = {new byte[0], new byte[0], new byte[0]};
    /** LeftLevelContext and LeftDcContext, in the same format. The index is the vertical position modulo 32. */
    private final byte[][] left = new byte[3][32];
    private final TransformTypeParser types = new TransformTypeParser();
    private final CoefficientReader coefficients = new CoefficientReader();

    private FrameHeader header;
    private RangeDecoder decoder;
    private Block block;
    private RowCommands output;
    private int transformBlocks;
    /** The quantizer index that the quantizers below are for. */
    private int qIndex;
    /** Quantizers of the current block, per plane. */
    private final int[] dcQuantizers = new int[3];
    private final int[] acQuantizers = new int[3];

    public void startTile(@NotNull DecodingFrame frame, @NotNull RangeDecoder decoder, int miRowStart, int miRowEnd, int miColStart, int miColEnd) {
        this.header = frame.header;
        this.decoder = decoder;
        this.qIndex = -1;
        this.types.startTile(this.header, decoder);
        for (int plane = 0; plane < 3; plane++) {
            // Blocks can reach over the right edge of the frame
            int length = this.header.miCols + 32;
            if (this.above[plane].length < length) this.above[plane] = new byte[length];
            Arrays.fill(this.above[plane], (byte) 0);
        }
        this.coefficients.reset();
    }

    /** Clears the contexts on the left, at the start of every superblock row of a tile. */
    public void startSuperblockRow() {
        for (byte[] contexts : this.left) {
            Arrays.fill(contexts, (byte) 0);
        }
    }

    /** reset_block_context, for blocks that are skip. */
    public void skip(@NotNull Block block) {
        int planes = block.hasChroma ? 3 : 1;
        for (int plane = 0; plane < planes; plane++) {
            int shift = (plane == 0) ? 0 : 1;
            int x4 = block.miCol >> shift;
            int y4 = (block.miRow >> shift) & 31;
            Arrays.fill(this.above[plane], x4, x4 + Math.max(1, block.width4 >> shift), (byte) 0);
            Arrays.fill(this.left[plane], y4, y4 + Math.max(1, block.height4 >> shift), (byte) 0);
        }
    }

    /** Reads the residual of a block that isn't skip and writes its transform blocks (see {@link BlockCommands}), starting with their number. */
    public void parse(@NotNull Block block, @NotNull RowCommands output) {
        this.block = block;
        this.output = output;
        this.transformBlocks = 0;
        output.ensure(1);
        int countIndex = output.size++;
        if (block.qIndex != this.qIndex) this.updateQuantizers(block.qIndex);
        // The residual of blocks above 64x64 is split into 64x64 chunks
        int width4 = Math.min(block.width4, 16);
        int height4 = Math.min(block.height4, 16);
        for (int y4 = 0; y4 < block.height4; y4 += 16) {
            for (int x4 = 0; x4 < block.width4; x4 += 16) {
                this.parseLuma(block.miCol + x4, block.miRow + y4, width4, height4);
                if (block.hasChroma) {
                    int chromaX4 = (block.miCol + x4) >> 1;
                    int chromaY4 = (block.miRow + y4) >> 1;
                    int txSize = block.lossless ? Av1Constants.TX_4X4 : block.chromaTxSize;
                    this.parseUniform(1, chromaX4, chromaY4, Math.max(1, width4 >> 1), Math.max(1, height4 >> 1), txSize);
                    this.parseUniform(2, chromaX4, chromaY4, Math.max(1, width4 >> 1), Math.max(1, height4 >> 1), txSize);
                }
            }
        }
        output.data[countIndex] = this.transformBlocks;
    }

    /**
     * get_dc_quant and get_ac_quant of all planes.
     */
    private void updateQuantizers(int qIndex) {
        FrameHeader header = this.header;
        this.qIndex = qIndex;
        this.dcQuantizers[0] = Quantizers.dc(qIndex + header.deltaQYDc);
        this.dcQuantizers[1] = Quantizers.dc(qIndex + header.deltaQUDc);
        this.dcQuantizers[2] = Quantizers.dc(qIndex + header.deltaQVDc);
        this.acQuantizers[0] = Quantizers.ac(qIndex);
        this.acQuantizers[1] = Quantizers.ac(qIndex + header.deltaQUAc);
        this.acQuantizers[2] = Quantizers.ac(qIndex + header.deltaQVAc);
    }

    private void parseLuma(int x4, int y4, int width4, int height4) {
        if (this.block.lossless) {
            this.parseUniform(0, x4, y4, width4, height4, Av1Constants.TX_4X4);
        } else if (this.block.isInter) {
            this.parseTree(x4, y4, width4, height4);
        } else {
            this.parseUniform(0, x4, y4, width4, height4, this.block.txSize);
        }
    }

    /**
     * Reads a part of a plane that has transform blocks with the same size.
     */
    private void parseUniform(int plane, int x4, int y4, int width4, int height4, int txSize) {
        int stepX = Av1Tables.TX_WIDTH[txSize] >> 2;
        int stepY = Av1Tables.TX_HEIGHT[txSize] >> 2;
        for (int y = 0; y < height4; y += stepY) {
            for (int x = 0; x < width4; x += stepX) {
                this.parseTransformBlock(plane, x4 + x, y4 + y, txSize);
            }
        }
    }

    /**
     * transform_tree: reads the luma transform blocks of an inter block.
     */
    private void parseTree(int x4, int y4, int width4, int height4) {
        if ((x4 >= this.header.miCols) || (y4 >= this.header.miRows)) return;
        Block block = this.block;
        int txSize = block.hasInterTxSizes ? block.interTxSizes[((y4 - block.miRow) << 5) + (x4 - block.miCol)] : block.txSize;
        if ((width4 <= (Av1Tables.TX_WIDTH[txSize] >> 2)) && (height4 <= (Av1Tables.TX_HEIGHT[txSize] >> 2))) {
            this.parseTransformBlock(0, x4, y4, findTxSize(width4 << 2, height4 << 2));
            return;
        }
        int stepX = (width4 >= height4) ? (width4 >> 1) : width4;
        int stepY = (height4 >= width4) ? (height4 >> 1) : height4;
        for (int y = 0; y < height4; y += stepY) {
            for (int x = 0; x < width4; x += stepX) {
                this.parseTree(x4 + x, y4 + y, stepX, stepY);
            }
        }
    }

    private static int findTxSize(int width, int height) {
        int txSize = 0;
        while ((Av1Tables.TX_WIDTH[txSize] != width) || (Av1Tables.TX_HEIGHT[txSize] != height)) {
            txSize++;
        }
        return txSize;
    }

    /**
     * The parsing part of transform_block, and coeffs without the coefficients themselves.
     *
     * @param x4 Position in the plane, in units of 4 pixels.
     */
    private void parseTransformBlock(int plane, int x4, int y4, int txSize) {
        Block block = this.block;
        int shift = (plane == 0) ? 0 : 1;
        int maxX4 = this.header.miCols >> shift;
        int maxY4 = this.header.miRows >> shift;
        if ((x4 >= maxX4) || (y4 >= maxY4)) return;
        RangeDecoder decoder = this.decoder;
        byte[] above = this.above[plane];
        byte[] left = this.left[plane];
        int leftIndex = y4 & 31;
        int width4 = Av1Tables.TX_WIDTH[txSize] >> 2;
        int height4 = Av1Tables.TX_HEIGHT[txSize] >> 2;
        int sizeContext = (Av1Tables.TX_SIZE_SQR[txSize] + Av1Tables.TX_SIZE_SQR_UP[txSize] + 1) >> 1;
        int relativeX4 = x4 - (block.miCol >> shift);
        int relativeY4 = y4 - (block.miRow >> shift);

        // Only transform blocks with 64 pixels have edges with 16 units
        long aboveContexts = loadContexts(above, x4, width4);
        long aboveContexts2 = (width4 == 16) ? (long) LONGS.get(above, x4 + 8) : 0L;
        long leftContexts = loadContexts(left, leftIndex, height4);
        long leftContexts2 = (height4 == 16) ? (long) LONGS.get(left, leftIndex + 8) : 0L;
        int allZeroContext = (plane == 0) ? this.lumaAllZeroContext(aboveContexts | aboveContexts2, leftContexts | leftContexts2, width4, height4) : this.chromaAllZeroContext(aboveContexts | aboveContexts2, leftContexts | leftContexts2, width4, height4);
        boolean allZero = decoder.bool(Cdfs.TXB_SKIP + (((sizeContext * 13) + allZeroContext) * Cdfs.TXB_SKIP_SIZE));

        int[] data = this.output.ensure(1);
        int headerIndex = this.output.size++;
        int count = 0;
        int txType = Av1Constants.DCT_DCT;
        int context = 0;
        if (!allZero) txType = (plane == 0) ? this.types.readLuma(block, txSize) : this.types.getChroma(block, txSize, relativeX4, relativeY4);
        if ((plane == 0) && block.isInter && block.hasChroma) this.types.storeLuma(relativeX4, relativeY4, width4, height4, txType);
        if (!allZero) {
            int planeType = (plane == 0) ? 0 : 1;
            int endOfBlock = this.coefficients.readEndOfBlock(decoder, planeType, txSize, sizeContext, txType);
            int signContext = dcSignContext(dcSum(aboveContexts) + dcSum(aboveContexts2) + dcSum(leftContexts) + dcSum(leftContexts2));
            byte[] matrices = null;
            int matrix = 0;
            if (this.header.usingQmatrix && (txType < Av1Constants.IDTX) && (this.header.segQmLevel[plane][block.segmentId] < 15)) {
                matrices = QuantizerMatrices.values();
                matrix = QuantizerMatrices.offset(this.header.segQmLevel[plane][block.segmentId], plane > 0, txSize);
            }
            data = this.output.ensure(endOfBlock);
            context = this.coefficients.read(decoder, planeType, txSize, sizeContext, txType, endOfBlock, signContext, this.dcQuantizers[plane], this.acQuantizers[plane], matrices, matrix, data, this.output.size);
            count = this.coefficients.getCount();
            this.output.size += count;
        }
        data[headerIndex] = count | (txType << BlockCommands.TX_TYPE_SHIFT) | (txSize << BlockCommands.TX_SIZE_SHIFT) | (relativeX4 << BlockCommands.TX_X_SHIFT)
                | (relativeY4 << BlockCommands.TX_Y_SHIFT) | (plane << BlockCommands.TX_PLANE_SHIFT);
        this.transformBlocks++;

        storeContext(above, x4, width4, maxX4 - x4, context);
        storeContext(left, leftIndex, height4, maxY4 - y4, context);
    }

    private int lumaAllZeroContext(long aboveContexts, long leftContexts, int width4, int height4) {
        if ((this.block.width4 == width4) && (this.block.height4 == height4)) return 0;
        return LUMA_ALL_ZERO_CONTEXTS[(levelCategory(aboveContexts) * 3) + levelCategory(leftContexts)];
    }

    private int chromaAllZeroContext(long aboveContexts, long leftContexts, int width4, int height4) {
        int context = 7 + ((aboveContexts != 0L) ? 1 : 0) + ((leftContexts != 0L) ? 1 : 0);
        int blockSize = Math.max(1, this.block.width4 >> 1) * Math.max(1, this.block.height4 >> 1);
        return (blockSize > (width4 * height4)) ? (context + 3) : context;
    }

    /**
     * @param contexts All context bytes along an edge, combined with OR.
     * @return 0 if all levels are 0, 1 if the highest one is 1 to 3, 2 if it's higher.
     */
    private static int levelCategory(long contexts) {
        return ((contexts & LEVELS_ABOVE_3) != 0L) ? 2 : ((contexts & LEVELS) != 0L) ? 1 : 0;
    }

    /**
     * The number of positive DC coefficients minus the number of negative ones.
     */
    private static int dcSum(long contexts) {
        return Long.bitCount(contexts & POSITIVE_DC) - Long.bitCount(contexts & NEGATIVE_DC);
    }

    private static int dcSignContext(int sum) {
        return (sum < 0) ? 1 : (sum > 0) ? 2 : 0;
    }

    /**
     * Reads the contexts of the first 8 units (or less) of an edge. It never reads more bytes than needed, because reading bytes that were just written with separate stores is
     * slow on many processors.
     */
    private static long loadContexts(byte[] contexts, int index, int length) {
        return switch (length) {
            case 1 -> contexts[index] & 0xFF;
            case 2 -> (short) SHORTS.get(contexts, index) & 0xFFFF;
            case 4 -> (int) INTS.get(contexts, index) & 0xFFFFFFFFL;
            default -> (long) LONGS.get(contexts, index);
        };
    }

    /**
     * Stores the context of a transform block along one of its edges, but only inside of the frame.
     */
    private static void storeContext(byte[] contexts, int index, int length, int lengthInFrame, int context) {
        if (length > lengthInFrame) {
            Arrays.fill(contexts, index, index + lengthInFrame, (byte) context);
            return;
        }
        long repeated = context * 0x0101010101010101L;
        switch (length) {
            case 1 -> contexts[index] = (byte) context;
            case 2 -> SHORTS.set(contexts, index, (short) repeated);
            case 4 -> INTS.set(contexts, index, (int) repeated);
            case 8 -> LONGS.set(contexts, index, repeated);
            default -> {
                LONGS.set(contexts, index, repeated);
                LONGS.set(contexts, index + 8, repeated);
            }
        }
    }

}

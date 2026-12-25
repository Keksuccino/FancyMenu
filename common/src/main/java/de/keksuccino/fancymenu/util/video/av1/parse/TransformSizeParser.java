package de.keksuccino.fancymenu.util.video.av1.parse;

import de.keksuccino.fancymenu.util.video.av1.Av1Constants;
import de.keksuccino.fancymenu.util.video.av1.Av1Tables;
import de.keksuccino.fancymenu.util.video.av1.entropy.Cdfs;
import de.keksuccino.fancymenu.util.video.av1.entropy.RangeDecoder;
import de.keksuccino.fancymenu.util.video.av1.header.FrameHeader;
import org.jetbrains.annotations.NotNull;
import java.util.Arrays;

/**
 * Reads the transform sizes of blocks (sections 5.11.15 to 5.11.17 of the specification).
 */
final class TransformSizeParser {

    private static final int MAX_VARTX_DEPTH = 2;
    // Every block size: get_tx_size for the chroma planes
    private static final byte[] CHROMA_TX_SIZE = new byte[Av1Constants.BLOCK_SIZES];
    // Every block size: the part of the txfm_split context that depends on maxTxSz, and maxTxSz itself
    private static final byte[] SPLIT_CONTEXT = new byte[Av1Constants.BLOCK_SIZES];
    private static final byte[] MAX_SQUARE_TX_SIZE = new byte[Av1Constants.BLOCK_SIZES];

    static {
        for (int size = 0; size < Av1Constants.BLOCK_SIZES; size++) {
            byte chroma = Av1Tables.MAX_TX_SIZE_RECT[Av1Tables.CHROMA_BLOCK_SIZE[size]];
            CHROMA_TX_SIZE[size] = switch (chroma) {
                // These are all sizes with 64 pixels that chroma blocks of 4:2:0 video can have
                case Av1Constants.TX_64X64, Av1Constants.TX_64X32, Av1Constants.TX_32X64 -> Av1Constants.TX_32X32;
                default -> chroma;
            };
            int log2 = Math.min(4, Math.max(Av1Tables.BLOCK_WIDTH_4_LOG2[size], Av1Tables.BLOCK_HEIGHT_4_LOG2[size]));
            // The square transform sizes are in ascending order, starting with TX_4X4 = 0
            MAX_SQUARE_TX_SIZE[size] = (byte) log2;
            SPLIT_CONTEXT[size] = (byte) ((Av1Constants.TX_64X64 - log2) * 6);
        }
    }

    private final RangeDecoder decoder;
    private final Block block;
    private final BlockContexts contexts;

    private boolean select;
    private int miRows;
    private int miCols;

    TransformSizeParser(@NotNull RangeDecoder decoder, @NotNull Block block, @NotNull BlockContexts contexts) {
        this.decoder = decoder;
        this.block = block;
        this.contexts = contexts;
    }

    void startTile(@NotNull FrameHeader header) {
        this.select = header.txMode == Av1Constants.TX_MODE_SELECT;
        this.miRows = header.miRows;
        this.miCols = header.miCols;
    }

    /** read_block_tx_size. */
    void read() {
        Block block = this.block;
        block.hasInterTxSizes = false;
        if (block.lossless) {
            block.txSize = Av1Constants.TX_4X4;
            block.chromaTxSize = Av1Constants.TX_4X4;
            return;
        }
        int size = block.size;
        int maxTxSize = Av1Tables.MAX_TX_SIZE_RECT[size];
        block.txSize = maxTxSize;
        block.chromaTxSize = CHROMA_TX_SIZE[size];
        if (!this.select || (size == Av1Constants.BLOCK_4X4)) return;
        if (!block.isInter) {
            block.txSize = this.readDepth(size, maxTxSize);
        } else if (!block.skip) {
            this.readTree(maxTxSize);
        }
    }

    /** The part of read_tx_size that reads tx_depth. */
    private int readDepth(int size, int txSize) {
        Block block = this.block;
        int context = 0;
        if (block.availU) {
            int above = this.contexts.above;
            boolean inter = ((above >>> BlockContexts.INTER_SHIFT) & 1) != 0;
            int width4 = inter ? Av1Tables.BLOCK_WIDTH_4[above & BlockContexts.SIZE_MASK] : this.contexts.aboveTx[block.miCol];
            if (width4 >= (Av1Tables.TX_WIDTH[txSize] >> 2)) context++;
        }
        if (block.availL) {
            int left = this.contexts.left;
            boolean inter = ((left >>> BlockContexts.INTER_SHIFT) & 1) != 0;
            int height4 = inter ? Av1Tables.BLOCK_HEIGHT_4[left & BlockContexts.SIZE_MASK] : this.contexts.leftTx[block.miRow & 31];
            if (height4 >= (Av1Tables.TX_HEIGHT[txSize] >> 2)) context++;
        }
        int depth = switch (Av1Tables.MAX_TX_DEPTH[size]) {
            case 4 -> this.decoder.symbol(Cdfs.TX_64X64 + (context * Cdfs.TX_64X64_SIZE), 3);
            case 3 -> this.decoder.symbol(Cdfs.TX_32X32 + (context * Cdfs.TX_32X32_SIZE), 3);
            case 2 -> this.decoder.symbol(Cdfs.TX_16X16 + (context * Cdfs.TX_16X16_SIZE), 3);
            default -> this.decoder.symbol(Cdfs.TX_8X8 + (context * Cdfs.TX_8X8_SIZE), 2);
        };
        for (int i = 0; i < depth; i++) {
            txSize = Av1Tables.SPLIT_TX_SIZE[txSize];
        }
        return txSize;
    }

    private void readTree(int maxTxSize) {
        Block block = this.block;
        block.hasInterTxSizes = true;
        int stepX = Av1Tables.TX_WIDTH[maxTxSize] >> 2;
        int stepY = Av1Tables.TX_HEIGHT[maxTxSize] >> 2;
        for (int y = 0; y < block.height4; y += stepY) {
            for (int x = 0; x < block.width4; x += stepX) {
                this.readTree(x, y, maxTxSize, 0);
            }
        }
    }

    /** read_var_tx_size, with the position relative to the block. */
    private void readTree(int x, int y, int txSize, int depth) {
        Block block = this.block;
        int column = block.miCol + x;
        int row = block.miRow + y;
        if ((row >= this.miRows) || (column >= this.miCols)) return;
        int width4 = Av1Tables.TX_WIDTH[txSize] >> 2;
        int height4 = Av1Tables.TX_HEIGHT[txSize] >> 2;
        if ((txSize != Av1Constants.TX_4X4) && (depth < MAX_VARTX_DEPTH) && this.readSplit(row, column, txSize, width4, height4)) {
            int split = Av1Tables.SPLIT_TX_SIZE[txSize];
            int stepX = Av1Tables.TX_WIDTH[split] >> 2;
            int stepY = Av1Tables.TX_HEIGHT[split] >> 2;
            for (int i = 0; i < height4; i += stepY) {
                for (int j = 0; j < width4; j += stepX) {
                    this.readTree(x + j, y + i, split, depth + 1);
                }
            }
            return;
        }
        block.txSize = txSize;
        BlockContexts.fill(this.contexts.aboveTx, column, width4, width4);
        BlockContexts.fill(this.contexts.leftTx, row & 31, height4, height4);
        for (int position = (y * 32) + x; position < ((y + height4) * 32); position += 32) {
            Arrays.fill(block.interTxSizes, position, position + width4, (byte) txSize);
        }
    }

    private boolean readSplit(int row, int column, int txSize, int width4, int height4) {
        int size = this.block.size;
        int context = SPLIT_CONTEXT[size];
        if (Av1Tables.TX_SIZE_SQR_UP[txSize] != MAX_SQUARE_TX_SIZE[size]) context += 3;
        if (this.contexts.aboveTx[column] < width4) context++;
        if (this.contexts.leftTx[row & 31] < height4) context++;
        return this.decoder.bool(Cdfs.TXFM_SPLIT + (context * Cdfs.TXFM_SPLIT_SIZE));
    }

}

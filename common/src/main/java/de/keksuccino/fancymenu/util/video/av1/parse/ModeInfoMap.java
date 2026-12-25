package de.keksuccino.fancymenu.util.video.av1.parse;

import de.keksuccino.fancymenu.util.video.av1.Av1Constants;
import de.keksuccino.fancymenu.util.video.av1.Av1Tables;
import de.keksuccino.fancymenu.util.video.av1.frame.DecodingFrame;
import de.keksuccino.fancymenu.util.video.av1.header.FrameHeader;
import org.jetbrains.annotations.NotNull;

/**
 * The mode info of all blocks of a frame that motion vector prediction and other blocks need. Every tile only accesses its own part.<br><br>
 *
 * There is a map with one int ("cell") per 4x4 luma pixels, and a list with a record per block for everything that doesn't fit into a cell. All cells of a block have the
 * same value, and two blocks never have the same value as long as somebody can read them. Only the last two superblock rows of every tile are kept, so the arrays stay
 * small enough for the CPU caches.<br><br>
 *
 * <b>Not all cells of a block get written</b>, only the ones that later blocks can read:
 * <ul>
 *     <li>The last row and the last column, for direct neighbors.</li>
 *     <li>Cells with an odd row and an odd column in the last 5 rows or the last 5 columns. The scans of section 7.10.2 that look further away only use those.</li>
 * </ul>
 */
public final class ModeInfoMap {

    /** Lowest 16 bits of a cell: index of the record of the block, relative to the first record of the tile. */
    static final int CELL_RECORD_MASK = 0xFFFF;
    /**
     * 8 bits: bit n is set if the block uses reference frame n. Bit 0 (INTRA_FRAME) is only set for intra block copy and inter-intra blocks, so intra blocks have no bit at
     * all. The first reference frame of compound blocks is always the one with the lower number.
     */
    static final int CELL_REFERENCES_SHIFT = 16;
    static final int CELL_REFERENCES_MASK = 0xFF << CELL_REFERENCES_SHIFT;
    static final int CELL_INTER_REFERENCES_MASK = 0xFE << CELL_REFERENCES_SHIFT;
    /** 3 bits: base 2 logarithm of the width in units of 4 pixels. */
    static final int CELL_WIDTH_SHIFT = 24;
    /** 3 bits: base 2 logarithm of the height in units of 4 pixels. */
    static final int CELL_HEIGHT_SHIFT = 27;
    /** has_newmv. */
    static final int CELL_NEW_MV = 1 << 30;
    /** If the block uses the global motion vector and is at least 8x8 pixels large. It's the sign bit. */
    static final int CELL_GLOBAL_MV = 1 << 31;

    /** The size bits of a cell for every block size, and all flags that a block with this size can have. */
    private static final int[] SIZE_BITS = new int[Av1Constants.BLOCK_SIZES];
    /** Mask for every mode that removes the flags from {@link #SIZE_BITS} that it doesn't have. */
    private static final int[] MODE_MASKS = new int[Av1Constants.NEW_NEWMV + 1];
    /** The block size for the 6 size bits of a cell. */
    private static final byte[] SIZES = new byte[64];

    // The state of a tile. Tiles run on different threads, so the states are far enough apart to never share a cache line.
    private static final int TILE_STATE_SIZE = 32;
    /** Index of the next record, relative to the first record of the tile. */
    private static final int TILE_NEXT_RECORD = 0;
    /** The superblock row that currently gets written. */
    private static final int TILE_SUPERBLOCK_ROW = 1;
    /** Index of the first record of the tile. */
    private static final int TILE_FIRST_RECORD = 2;
    /** Maximum number of blocks in a superblock row of the tile. */
    private static final int TILE_RECORDS_PER_ROW = 3;

    static {
        for (int size = 0; size < Av1Constants.BLOCK_SIZES; size++) {
            int bits = (Av1Tables.BLOCK_WIDTH_4_LOG2[size] << CELL_WIDTH_SHIFT) | (Av1Tables.BLOCK_HEIGHT_4_LOG2[size] << CELL_HEIGHT_SHIFT);
            SIZES[bits >> CELL_WIDTH_SHIFT] = (byte) size;
            boolean large = Math.min(Av1Tables.BLOCK_WIDTH_4[size], Av1Tables.BLOCK_HEIGHT_4[size]) >= 2;
            SIZE_BITS[size] = bits | CELL_NEW_MV | (large ? CELL_GLOBAL_MV : 0);
        }
        for (int mode = 0; mode < MODE_MASKS.length; mode++) {
            boolean newMv = (mode == Av1Constants.NEWMV) || (mode == Av1Constants.NEW_NEWMV) || (mode == Av1Constants.NEAR_NEWMV) || (mode == Av1Constants.NEW_NEARMV) || (mode == Av1Constants.NEAREST_NEWMV) || (mode == Av1Constants.NEW_NEARESTMV);
            boolean globalMv = (mode == Av1Constants.GLOBALMV) || (mode == Av1Constants.GLOBAL_GLOBALMV);
            MODE_MASKS[mode] = ~((newMv ? 0 : CELL_NEW_MV) | (globalMv ? 0 : CELL_GLOBAL_MV));
        }
    }

    int @NotNull [] cells = new int[0];
    /** Width of {@link #cells}: MiCols, rounded up to a multiple of the superblock size, because blocks can reach over the edge of the frame. */
    int stride;
    /** Index of the first cell of every row of the frame in {@link #cells}. Rows of the same superblock row are always directly behind each other. */
    int @NotNull [] rowOffsets = new int[0];
    /** Mv[ 0 ] of every record in the lower half, Mv[ 1 ] in the upper half. */
    long @NotNull [] mvs = new long[0];
    /** interp_filter[ 0 ] | interp_filter[ 1 ] &lt;&lt; 2 of every record. */
    private byte @NotNull [] filters = new byte[0];

    /** The cells that {@link #store(Block)} writes, relative to the first cell of the block. The ones of a block size start at {@link #writtenOffsetStarts}. */
    private final int[] writtenOffsets = new int[1024];
    private final int[] writtenOffsetStarts = new int[Av1Constants.BLOCK_SIZES + 1];

    private int superblockShift;
    private int @NotNull [] tileStates = new int[0];
    /** Index of the state of a tile in {@link #tileStates}: the sum of the values for its row and its column, both in units of 64 pixels. */
    private int @NotNull [] tileRowOffsets = new int[0];
    private int @NotNull [] tileColumnOffsets = new int[0];
    private MotionField motionField;

    public void prepare(@NotNull DecodingFrame frame) {
        FrameHeader header = frame.header;
        int superblockSize = frame.superblockSize4;
        this.superblockShift = Integer.numberOfTrailingZeros(superblockSize);
        this.motionField = frame.motionField;
        int stride = (header.miCols + superblockSize - 1) & -superblockSize;
        if (this.stride != stride) {
            this.stride = stride;
            this.prepareWrittenOffsets();
        }
        int rows = (header.miRows + superblockSize - 1) & -superblockSize;
        int keptRows = 2 * superblockSize;
        int size = header.tileRows * keptRows * this.stride;
        if (this.cells.length < size) {
            this.cells = new int[size];
            this.mvs = new long[size];
            this.filters = new byte[size];
        }
        if (this.rowOffsets.length < rows) this.rowOffsets = new int[rows];
        if (this.tileRowOffsets.length < (rows >> 4)) this.tileRowOffsets = new int[rows >> 4];
        if (this.tileColumnOffsets.length < (this.stride >> 4)) this.tileColumnOffsets = new int[this.stride >> 4];
        int states = header.tileRows * header.tileCols * TILE_STATE_SIZE;
        if (this.tileStates.length < states) this.tileStates = new int[states];

        for (int tileCol = 0; tileCol < header.tileCols; tileCol++) {
            int end = (tileCol == (header.tileCols - 1)) ? this.stride : header.miColStarts[tileCol + 1];
            for (int column = header.miColStarts[tileCol]; column < end; column += 16) {
                this.tileColumnOffsets[column >> 4] = tileCol * TILE_STATE_SIZE;
            }
        }
        for (int tileRow = 0; tileRow < header.tileRows; tileRow++) {
            int firstCell = tileRow * keptRows * this.stride;
            int end = (tileRow == (header.tileRows - 1)) ? rows : header.miRowStarts[tileRow + 1];
            for (int row = header.miRowStarts[tileRow]; row < end; row++) {
                this.rowOffsets[row] = firstCell + ((row & (keptRows - 1)) * this.stride);
                this.tileRowOffsets[row >> 4] = tileRow * header.tileCols * TILE_STATE_SIZE;
            }
            for (int tileCol = 0; tileCol < header.tileCols; tileCol++) {
                int start = header.miColStarts[tileCol];
                int width = ((tileCol == (header.tileCols - 1)) ? this.stride : header.miColStarts[tileCol + 1]) - start;
                int state = this.tileState(header.miRowStarts[tileRow], start);
                this.tileStates[state + TILE_SUPERBLOCK_ROW] = -1;
                this.tileStates[state + TILE_FIRST_RECORD] = firstCell + (start * keptRows);
                this.tileStates[state + TILE_RECORDS_PER_ROW] = superblockSize * width;
            }
        }
    }

    private int tileState(int miRow, int miCol) {
        return this.tileRowOffsets[miRow >> 4] + this.tileColumnOffsets[miCol >> 4];
    }

    /** Index of the first record of the tile at the position. */
    int firstRecord(int miRow, int miCol) {
        return this.tileStates[this.tileState(miRow, miCol) + TILE_FIRST_RECORD];
    }

    /** The record of the block that got stored last in the tile at the position, in the format of {@link #CELL_RECORD_MASK}. */
    int lastRecord(int miRow, int miCol) {
        return this.tileStates[this.tileState(miRow, miCol) + TILE_NEXT_RECORD] - 1;
    }

    /** Stores the mode info of a block after all of it got read. */
    public void store(@NotNull Block block) {
        int miRow = block.miRow;
        int miCol = block.miCol;
        int[] states = this.tileStates;
        int state = this.tileState(miRow, miCol);
        int superblockRow = miRow >> this.superblockShift;
        int record = states[state + TILE_NEXT_RECORD];
        if (states[state + TILE_SUPERBLOCK_ROW] != superblockRow) {
            // Every second superblock row uses the same records, so the ones of the row above are still there
            states[state + TILE_SUPERBLOCK_ROW] = superblockRow;
            record = (superblockRow & 1) * states[state + TILE_RECORDS_PER_ROW];
        }
        states[state + TILE_NEXT_RECORD] = record + 1;

        int cell = record | (SIZE_BITS[block.size] & MODE_MASKS[block.yMode]);
        if (block.isInter) {
            // A shift by NONE (-1) sets bit 31, which the mask removes
            cell |= (((1 << block.refFrame0) | (1 << block.refFrame1)) & 0xFF) << CELL_REFERENCES_SHIFT;
            int index = states[state + TILE_FIRST_RECORD] + record;
            this.mvs[index] = (block.mv0 & 0xFFFFFFFFL) | ((long) block.mv1 << 32);
            this.filters[index] = (byte) (block.interpFilterY | (block.interpFilterX << 2));
        }
        int[] cells = this.cells;
        int[] offsets = this.writtenOffsets;
        int position = this.rowOffsets[miRow] + miCol;
        int end = this.writtenOffsetStarts[block.size + 1];
        for (int i = this.writtenOffsetStarts[block.size]; i < end; i++) {
            cells[position + offsets[i]] = cell;
        }
        this.motionField.save(block);
    }

    /**
     * Prepares the list of cells that {@link #store(Block)} writes for every block size, see the Javadoc of the class.
     */
    private void prepareWrittenOffsets() {
        int count = 0;
        for (int size = 0; size < Av1Constants.BLOCK_SIZES; size++) {
            this.writtenOffsetStarts[size] = count;
            int width = Av1Tables.BLOCK_WIDTH_4[size];
            int height = Av1Tables.BLOCK_HEIGHT_4[size];
            for (int y = 0; y < height; y++) {
                for (int x = 0; x < width; x++) {
                    boolean neighbor = (y == (height - 1)) || (x == (width - 1));
                    boolean odd = ((x & y & 1) != 0) && ((y >= (height - 5)) || (x >= (width - 5)));
                    if (neighbor || odd) this.writtenOffsets[count++] = (y * this.stride) + x;
                }
            }
        }
        this.writtenOffsetStarts[Av1Constants.BLOCK_SIZES] = count;
    }

    private int cell(int miRow, int miCol) {
        return this.cells[this.rowOffsets[miRow] + miCol];
    }

    private int record(int miRow, int miCol) {
        return this.firstRecord(miRow, miCol) + (this.cell(miRow, miCol) & CELL_RECORD_MASK);
    }

    /** RefFrames[ miRow ][ miCol ][ 0 ]. */
    public int refFrame0(int miRow, int miCol) {
        int references = this.cell(miRow, miCol) & CELL_INTER_REFERENCES_MASK;
        return (references != 0) ? (Integer.numberOfTrailingZeros(references) - CELL_REFERENCES_SHIFT) : Av1Constants.INTRA_FRAME;
    }

    /** Mvs[ miRow ][ miCol ][ 0 ], packed. Undefined for intra blocks. */
    public int mv0(int miRow, int miCol) {
        return (int) this.mvs[this.record(miRow, miCol)];
    }

    /** InterpFilters[ miRow ][ miCol ][ 0 ]. Undefined for intra blocks. */
    public int interpFilterY(int miRow, int miCol) {
        return this.filters[this.record(miRow, miCol)] & 3;
    }

    /** InterpFilters[ miRow ][ miCol ][ 1 ]. Undefined for intra blocks. */
    public int interpFilterX(int miRow, int miCol) {
        return this.filters[this.record(miRow, miCol)] >> 2;
    }

    /** MiSizes[ miRow ][ miCol ]. */
    public int blockSize(int miRow, int miCol) {
        return SIZES[(this.cell(miRow, miCol) >> CELL_WIDTH_SHIFT) & 63];
    }

}

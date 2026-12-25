package de.keksuccino.fancymenu.util.video.av1.filter;

import de.keksuccino.fancymenu.util.video.av1.frame.DecodingFrame;
import de.keksuccino.fancymenu.util.video.av1.header.FrameHeader;
import org.jetbrains.annotations.NotNull;
import java.util.Arrays;

/**
 * The constrained directional enhancement filter (section 7.15 of the specification). One object per thread, because it has scratch memory.<br><br>
 *
 * It works on a copy of the unfiltered stripe ({@link CdefSource}) and writes into the frame, so the order of the blocks doesn't matter. There are several ways to filter a
 * block, and all of them have the same result:
 * <ul>
 *     <li>Without a primary strength all blocks have the same direction, so {@link CdefCrossFilter} filters whole rows of blocks at once.</li>
 *     <li>Smooth blocks only need a weighted sum of pixels ({@link CdefSmoothFilter}).</li>
 *     <li>All others get collected and filtered together with others that have similar strengths ({@link CdefBatch}).</li>
 * </ul>
 */
public final class CdefFilter {

    // A block of the stripe as an int: column | row << 16 | cdef_idx << 19, in units of 8x8 luma pixels
    private static final int COLUMN_MASK = 0xFFFF;
    private static final int ROW_SHIFT = 16;
    private static final int INDEX_SHIFT = 19;

    private final CdefPlaneFilter luma = new CdefPlaneFilter(false);
    private final CdefPlaneFilter chroma = new CdefPlaneFilter(true);
    private final CdefDirection direction = new CdefDirection();

    private int[] blocks = new int[0];
    private int blockCount;

    // First and last (exclusive) row of 8x8 luma blocks of the stripe
    private int startRow;
    private int endRow;
    // For every column of 64x64 blocks if any of its blocks in the stripe need the pixels of luma or chroma
    private boolean[] lumaColumns = new boolean[0];
    private boolean[] chromaColumns = new boolean[0];
    private boolean needsLuma;
    private boolean needsChroma;

    // The blocks that need their direction: positions in the source, and the results of CdefDirection
    private int[] directionPositions = new int[0];
    private int[] directions = new int[0];

    /**
     * Filters one stripe in place. The horizontal edges up to the end of the stripe have to be deblocked and {@link StripeBoundaries} has to have the rows around it.
     */
    public void filterStripe(@NotNull DecodingFrame frame, int stripe) {
        if (!frame.cdef.isUsed()) return;
        this.startRow = Math.max(0, (stripe * 8) - 1);
        this.endRow = Math.min(frame.header.miRows >> 1, (stripe * 8) + 7);
        this.findBlocks(frame);
        if (this.blockCount == 0) return;
        FrameHeader header = frame.header;
        if (this.needsLuma) this.luma.start(frame, stripe, this.startRow, this.endRow, this.lumaColumns, header.cdefDamping);
        if (this.needsChroma) this.chroma.start(frame, stripe, this.startRow, this.endRow, this.chromaColumns, header.cdefDamping - 1);
        this.findDirections(header);
        int nextDirection = 0;
        for (int start = 0; start < this.blockCount;) {
            int row = (this.blocks[start] >> ROW_SHIFT) & 7;
            int end = start + 1;
            while ((end < this.blockCount) && (((this.blocks[end] >> ROW_SHIFT) & 7) == row)) {
                end++;
            }
            nextDirection = this.filterRow(header, row, start, end, nextDirection);
            start = end;
        }
        if (this.needsLuma) this.luma.finish();
        if (this.needsChroma) this.chroma.finish();
    }

    /** Fills the list with all blocks of the stripe that aren't skip and have strengths, row by row. */
    private void findBlocks(@NotNull DecodingFrame frame) {
        FrameHeader header = frame.header;
        int columns = header.miCols >> 1;
        if (this.blocks.length < (columns * 8)) {
            this.blocks = new int[columns * 8];
            this.directionPositions = new int[columns * 8];
            this.directions = new int[columns * 8];
        }
        int columns64 = (columns + 7) >> 3;
        if (this.lumaColumns.length < columns64) {
            this.lumaColumns = new boolean[columns64];
            this.chromaColumns = new boolean[columns64];
        }
        Arrays.fill(this.lumaColumns, 0, columns64, false);
        Arrays.fill(this.chromaColumns, 0, columns64, false);
        this.needsLuma = false;
        this.needsChroma = false;
        int count = 0;
        for (int row = this.startRow; row < this.endRow; row++) {
            for (int column64 = 0; column64 < columns64; column64++) {
                int coded = (int) (frame.cdef.getCoded(row >> 3, column64) >>> ((row & 7) * 8)) & 255;
                if (coded == 0) continue;
                int index = frame.cdef.getIndex(row >> 3, column64);
                if (index < 0) continue;
                // The direction of chroma blocks is the one of the luma blocks
                boolean luma = (header.cdefYPriStrength[index] | header.cdefYSecStrength[index] | header.cdefUvPriStrength[index]) != 0;
                boolean chroma = (header.cdefUvPriStrength[index] | header.cdefUvSecStrength[index]) != 0;
                if (!luma && !chroma) continue;
                this.lumaColumns[column64] |= luma;
                this.chromaColumns[column64] |= chroma;
                this.needsLuma |= luma;
                this.needsChroma |= chroma;
                int block = (column64 * 8) | ((row - this.startRow) << ROW_SHIFT) | (index << INDEX_SHIFT);
                for (; coded != 0; coded &= coded - 1) {
                    this.blocks[count++] = block + Integer.numberOfTrailingZeros(coded);
                }
            }
        }
        this.blockCount = count;
    }

    /** Finds the directions of all blocks with a primary strength. */
    private void findDirections(@NotNull FrameHeader header) {
        int count = 0;
        for (int i = 0; i < this.blockCount; i++) {
            int block = this.blocks[i];
            int index = block >> INDEX_SHIFT;
            if ((header.cdefYPriStrength[index] | header.cdefUvPriStrength[index]) != 0) {
                this.directionPositions[count++] = CdefSource.position(((block >> ROW_SHIFT) & 7) * 8) + ((block & COLUMN_MASK) * 8);
            }
        }
        if (count != 0) this.direction.find(this.luma.source.pixels, this.directionPositions, count, this.directions);
    }

    /**
     * Filters the blocks of a row of blocks.
     *
     * @param nextDirection Index of the next entry of {@link #directions}. The return value is the one for the row after this one.
     */
    private int filterRow(@NotNull FrameHeader header, int row, int start, int end, int nextDirection) {
        if (this.needsLuma) this.luma.startRow(row);
        if (this.needsChroma) this.chroma.startRow(row);
        for (int i = start; i < end; i++) {
            int column = this.blocks[i] & COLUMN_MASK;
            int index = this.blocks[i] >> INDEX_SHIFT;
            int lumaStrength = header.cdefYPriStrength[index];
            int chromaStrength = header.cdefUvPriStrength[index];
            int found = ((lumaStrength | chromaStrength) != 0) ? this.directions[nextDirection++] : 0;
            // Cdef_Uv_Dir doesn't change the direction for 4:2:0 video
            int direction = found & 7;
            if (lumaStrength != 0) {
                this.luma.filter(column, direction, adjustStrength(lumaStrength, found >>> 3), header.cdefYSecStrength[index]);
            } else if (header.cdefYSecStrength[index] != 0) {
                this.luma.addCrossBlock(column, header.cdefYSecStrength[index]);
            }
            if (chromaStrength != 0) {
                this.chroma.filter(column, direction, chromaStrength, header.cdefUvSecStrength[index]);
            } else if (header.cdefUvSecStrength[index] != 0) {
                this.chroma.addCrossBlock(column, header.cdefUvSecStrength[index]);
            }
        }
        this.luma.filterCrossBlocks();
        this.chroma.filterCrossBlocks();
        return nextDirection;
    }

    /** Steps 4 and 5 of the CDEF block process (section 7.15.1): luma blocks with a clear direction get filtered more. */
    private static int adjustStrength(int strength, int variance) {
        if (variance == 0) return 0;
        int varianceStrength = ((variance >> 6) != 0) ? Math.min(31 - Integer.numberOfLeadingZeros(variance >> 6), 12) : 0;
        return ((strength * (4 + varianceStrength)) + 8) >> 4;
    }

}

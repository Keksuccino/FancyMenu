package de.keksuccino.fancymenu.util.video.av1.filter;

import de.keksuccino.fancymenu.util.video.av1.Av1Tables;
import de.keksuccino.fancymenu.util.video.av1.frame.DecodingFrame;
import de.keksuccino.fancymenu.util.video.av1.header.FrameHeader;
import org.jetbrains.annotations.NotNull;

/**
 * Which edges of a frame the deblocking filter has to filter, and how. The reconstruction fills it, several superblock rows at the same time.
 */
public final class DeblockInfo {

    private final DeblockEdges lumaVertical = new DeblockEdges(true, false);
    private final DeblockEdges lumaHorizontal = new DeblockEdges(false, false);
    private final DeblockEdges chromaVertical = new DeblockEdges(true, true);
    private final DeblockEdges chromaHorizontal = new DeblockEdges(false, true);
    private boolean enabled;

    /** If anything of a frame gets deblocked (section 7.4). The chroma levels don't matter for that. */
    static boolean isEnabled(@NotNull FrameHeader header) {
        return (header.loopFilterLevel[0] != 0) || (header.loopFilterLevel[1] != 0);
    }

    public void prepare(@NotNull DecodingFrame frame) {
        this.enabled = isEnabled(frame.header);
        if (!this.enabled) return;
        // Blocks can reach over the edge of the frame, but never over the edge of their superblock
        int columns = (frame.header.miCols + 31) & ~31;
        int rows = (frame.header.miRows + 31) & ~31;
        this.lumaVertical.prepare(columns, rows);
        this.lumaHorizontal.prepare(columns, rows);
        if (frame.sequence.numPlanes > 1) {
            this.chromaVertical.prepare(columns >> 1, rows >> 1);
            this.chromaHorizontal.prepare(columns >> 1, rows >> 1);
        }
    }

    boolean isEnabled() {
        return this.enabled;
    }

    @NotNull
    DeblockEdges getEdges(boolean vertical, boolean chroma) {
        if (chroma) return vertical ? this.chromaVertical : this.chromaHorizontal;
        return vertical ? this.lumaVertical : this.lumaHorizontal;
    }

    /**
     * Adds a block. Has to get called for every block. For inter blocks that aren't skip, only the chroma transform size is valid, and {@link #addLumaTransform} gets called for
     * all of their luma transform blocks afterwards.
     *
     * @param levels The levels of the block in the format of the command stream.
     * @param innerEdges False if only the edges of the block itself get filtered, but not the transform edges inside of it (skip inter blocks).
     * @param variableTransforms If the luma transform blocks get added with {@link #addLumaTransform}, so the luma transform size of the block gets ignored.
     */
    public void addBlock(int miRow, int miCol, int blockSize, int levels, boolean hasChroma, int txSize, int chromaTxSize, boolean innerEdges, boolean variableTransforms) {
        if (!this.enabled) return;
        if (!variableTransforms) {
            int width = Av1Tables.BLOCK_WIDTH_4[blockSize];
            int height = Av1Tables.BLOCK_HEIGHT_4[blockSize];
            add(this.lumaVertical, this.lumaHorizontal, miRow, miCol, width, height, txSize, innerEdges, levels & 0xFF, 0, (levels >>> 8) & 0xFF, 0);
        }
        if (hasChroma) {
            int chromaSize = Av1Tables.CHROMA_BLOCK_SIZE[blockSize];
            int width = Av1Tables.BLOCK_WIDTH_4[chromaSize];
            int height = Av1Tables.BLOCK_HEIGHT_4[chromaSize];
            int levelU = (levels >>> 16) & 0xFF;
            int levelV = levels >>> 24;
            add(this.chromaVertical, this.chromaHorizontal, miRow >> 1, miCol >> 1, width, height, chromaTxSize, innerEdges, levelU, levelV, levelU, levelV);
        }
    }

    /** Adds a luma transform block of an inter block that isn't skip. */
    public void addLumaTransform(int miRow, int miCol, int txSize, int levels) {
        if (!this.enabled) return;
        int width = Av1Tables.TX_WIDTH[txSize] >> 2;
        int height = Av1Tables.TX_HEIGHT[txSize] >> 2;
        add(this.lumaVertical, this.lumaHorizontal, miRow, miCol, width, height, txSize, false, levels & 0xFF, 0, (levels >>> 8) & 0xFF, 0);
    }

    private static void add(DeblockEdges vertical, DeblockEdges horizontal, int row, int column, int width, int height, int txSize, boolean innerEdges, int verticalLevel0, int verticalLevel1, int horizontalLevel0, int horizontalLevel1) {
        int txWidthLog2 = Av1Tables.TX_WIDTH_LOG2[txSize] - 2;
        int txHeightLog2 = Av1Tables.TX_HEIGHT_LOG2[txSize] - 2;
        vertical.add(column, row, width, height, innerEdges ? (1 << txWidthLog2) : width, txWidthLog2, verticalLevel0, verticalLevel1);
        horizontal.add(row, column, height, width, innerEdges ? (1 << txHeightLog2) : height, txHeightLog2, horizontalLevel0, horizontalLevel1);
    }

}

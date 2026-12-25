package de.keksuccino.fancymenu.util.video.av1.header;

import de.keksuccino.fancymenu.util.video.VideoFormatException;
import org.jetbrains.annotations.NotNull;

/**
 * Parses how a frame is split into tiles (tile_info, section 5.9.15 of the specification).
 */
final class TileInfoParser {

    private static final int MAX_TILE_WIDTH = 4096;
    private static final int MAX_TILE_AREA = 4096 * 2304;
    private static final int MAX_TILE_COLS = 64;
    private static final int MAX_TILE_ROWS = 64;

    private TileInfoParser() {
    }

    static void parse(@NotNull BitReader bits, @NotNull FrameHeader header) throws VideoFormatException {
        int sbShift = header.sequence.use128x128Superblock ? 5 : 4;
        int sbCols = (header.miCols + (1 << sbShift) - 1) >> sbShift;
        int sbRows = (header.miRows + (1 << sbShift) - 1) >> sbShift;
        int sbSizeLog2 = sbShift + 2;
        int maxTileWidthSb = MAX_TILE_WIDTH >> sbSizeLog2;
        int maxTileAreaSb = MAX_TILE_AREA >> (2 * sbSizeLog2);
        int minLog2TileCols = tileLog2(maxTileWidthSb, sbCols);
        int minLog2Tiles = Math.max(minLog2TileCols, tileLog2(maxTileAreaSb, sbRows * sbCols));
        boolean uniformTileSpacing = bits.readFlag();
        if (uniformTileSpacing) {
            header.tileColsLog2 = readIncrements(bits, minLog2TileCols, tileLog2(1, Math.min(sbCols, MAX_TILE_COLS)));
            header.tileCols = setUniformStarts(header.miColStarts, sbCols, header.tileColsLog2, sbShift);
            header.tileRowsLog2 = readIncrements(bits, Math.max(minLog2Tiles - header.tileColsLog2, 0), tileLog2(1, Math.min(sbRows, MAX_TILE_ROWS)));
            header.tileRows = setUniformStarts(header.miRowStarts, sbRows, header.tileRowsLog2, sbShift);
        } else {
            header.tileCols = readStarts(bits, header.miColStarts, sbCols, maxTileWidthSb, sbShift);
            header.tileColsLog2 = tileLog2(1, header.tileCols);
            int widestTileMi = 0;
            for (int i = 0; i < header.tileCols; i++) {
                widestTileMi = Math.max(widestTileMi, header.miColStarts[i + 1] - header.miColStarts[i]);
            }
            int maxAreaSb = (minLog2Tiles > 0) ? ((sbRows * sbCols) >> (minLog2Tiles + 1)) : (sbRows * sbCols);
            int maxTileHeightSb = Math.max(maxAreaSb / (widestTileMi >> sbShift), 1);
            header.tileRows = readStarts(bits, header.miRowStarts, sbRows, maxTileHeightSb, sbShift);
            header.tileRowsLog2 = tileLog2(1, header.tileRows);
        }
        // The last tiles end at the edge of the frame, not at the edge of a superblock
        header.miColStarts[header.tileCols] = header.miCols;
        header.miRowStarts[header.tileRows] = header.miRows;
        if ((header.tileColsLog2 > 0) || (header.tileRowsLog2 > 0)) {
            header.contextUpdateTileId = bits.readBits(header.tileRowsLog2 + header.tileColsLog2);
            if (header.contextUpdateTileId >= (header.tileCols * header.tileRows)) throw FrameHeaderParser.broken("AV1 context tile doesn't exist");
            header.tileSizeBytes = bits.readBits(2) + 1;
        }
    }

    /**
     * tile_log2 of the specification: the smallest k for which {@code size << k} is at least {@code target}.
     */
    private static int tileLog2(int size, int target) {
        int k = 0;
        while ((size << k) < target) {
            k++;
        }
        return k;
    }

    private static int readIncrements(@NotNull BitReader bits, int min, int max) throws VideoFormatException {
        int value = min;
        while ((value < max) && bits.readFlag()) {
            value++;
        }
        return value;
    }

    /**
     * Sets the starts of tiles that all have the same size, only the last one can be smaller. The sizes are in superblocks, the starts in units of 4 pixels.
     *
     * @return The number of tiles.
     */
    private static int setUniformStarts(int @NotNull [] starts, int sizeSb, int tilesLog2, int sbShift) {
        int tileSizeSb = (sizeSb + (1 << tilesLog2) - 1) >> tilesLog2;
        int tiles = 0;
        for (int startSb = 0; startSb < sizeSb; startSb += tileSizeSb) {
            starts[tiles++] = startSb << sbShift;
        }
        return tiles;
    }

    /**
     * Reads the size of every tile and sets their starts, and also the end of the last one.
     *
     * @return The number of tiles.
     */
    private static int readStarts(@NotNull BitReader bits, int @NotNull [] starts, int sizeSb, int maxTileSizeSb, int sbShift) throws VideoFormatException {
        int tiles = 0;
        int startSb = 0;
        while (startSb < sizeSb) {
            if (tiles == starts.length - 1) throw FrameHeaderParser.broken("AV1 frame has too many tiles");
            starts[tiles++] = startSb << sbShift;
            startSb += bits.readNonSymmetric(Math.min(sizeSb - startSb, maxTileSizeSb)) + 1;
        }
        starts[tiles] = sizeSb << sbShift;
        return tiles;
    }

}

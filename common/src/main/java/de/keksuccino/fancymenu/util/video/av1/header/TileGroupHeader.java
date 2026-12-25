package de.keksuccino.fancymenu.util.video.av1.header;

import de.keksuccino.fancymenu.util.video.VideoFormatException;
import org.jetbrains.annotations.NotNull;

/**
 * The start of a tile group and the position of its tiles (section 5.11.1 of the specification). The object can get reused for later tile groups.
 */
public final class TileGroupHeader {

    /** Number of the first tile of the group. Tiles are counted row by row. */
    public int tgStart;
    /** Number of the last tile of the group. The frame is complete if it's the last tile of the frame. */
    public int tgEnd;
    /** Array index of the first byte of every tile. The index is the number of the tile in the frame, only the ones from {@link #tgStart} to {@link #tgEnd} are valid. */
    public int[] tileOffsets = new int[0];
    /** Number of bytes of every tile, never 0. Same index as {@link #tileOffsets}. */
    public int[] tileSizes = new int[0];

    /**
     * Parses the payload of a tile group OBU, or the rest of a frame OBU after its frame header.
     *
     * @param nextTile TileNum of the specification: how many tiles the earlier tile groups of the frame had, 0 for the first one.
     * @throws VideoFormatException If the data is broken, or if the group doesn't start with the next tile.
     */
    public void parse(byte @NotNull [] data, int offset, int size, @NotNull FrameHeader frame, int nextTile) throws VideoFormatException {
        BitReader bits = new BitReader(data, offset, size);
        int numTiles = frame.tileCols * frame.tileRows;
        this.tgStart = 0;
        this.tgEnd = numTiles - 1;
        boolean startAndEndPresent = (numTiles > 1) && bits.readFlag();
        if (startAndEndPresent) {
            this.tgStart = bits.readBits(frame.tileColsLog2 + frame.tileRowsLog2);
            this.tgEnd = bits.readBits(frame.tileColsLog2 + frame.tileRowsLog2);
        }
        if ((this.tgStart != nextTile) || (this.tgEnd < this.tgStart) || (this.tgEnd >= numTiles)) throw FrameHeaderParser.broken("AV1 tile group has the wrong tiles");
        bits.alignToByte();
        if (this.tileOffsets.length < numTiles) {
            this.tileOffsets = new int[numTiles];
            this.tileSizes = new int[numTiles];
        }
        int position = bits.getByteOffset();
        int end = offset + size;
        for (int tile = this.tgStart; tile <= this.tgEnd; tile++) {
            long tileSize = end - position;
            // Every tile except for the last one has its size in front of it
            if (tile < this.tgEnd) {
                tileSize = new BitReader(data, position, end - position).readLittleEndian(frame.tileSizeBytes) + 1;
                position += frame.tileSizeBytes;
            }
            if ((tileSize <= 0) || (tileSize > (end - position))) throw FrameHeaderParser.broken("AV1 tile is larger than the data");
            this.tileOffsets[tile] = position;
            this.tileSizes[tile] = (int) tileSize;
            position += (int) tileSize;
        }
    }

}

package de.keksuccino.fancymenu.util.video.av1.parse;

import de.keksuccino.fancymenu.util.video.av1.Av1Constants;
import de.keksuccino.fancymenu.util.video.av1.Av1Tables;
import de.keksuccino.fancymenu.util.video.av1.entropy.Cdfs;
import de.keksuccino.fancymenu.util.video.av1.entropy.RangeDecoder;
import de.keksuccino.fancymenu.util.video.av1.header.FrameHeader;
import org.jetbrains.annotations.NotNull;
import java.util.Arrays;

import static de.keksuccino.fancymenu.util.video.av1.ByteAccess.LONGS;

/**
 * Reads the palettes and color maps of blocks (sections 5.11.46, 5.11.49 and 5.11.50 of the specification) and writes them into the command stream. Only used for frames that
 * allow screen content tools.
 */
final class PaletteParser {

    /** The most ints that {@link #writeLuma} and {@link #writeChroma} write together. */
    static final int MAX_INTS = 3 + (64 * 8) + 5 + (32 * 4);

    private static final int MAP_STRIDE = 64;
    // Palette size - 2: the CDFs of the color indices for context 0
    private static final int[] LUMA_COLOR_CDFS = {
            Cdfs.PALETTE_SIZE_2_Y_COLOR, Cdfs.PALETTE_SIZE_3_Y_COLOR, Cdfs.PALETTE_SIZE_4_Y_COLOR, Cdfs.PALETTE_SIZE_5_Y_COLOR,
            Cdfs.PALETTE_SIZE_6_Y_COLOR, Cdfs.PALETTE_SIZE_7_Y_COLOR, Cdfs.PALETTE_SIZE_8_Y_COLOR
    };
    private static final int[] CHROMA_COLOR_CDFS = {
            Cdfs.PALETTE_SIZE_2_UV_COLOR, Cdfs.PALETTE_SIZE_3_UV_COLOR, Cdfs.PALETTE_SIZE_4_UV_COLOR, Cdfs.PALETTE_SIZE_5_UV_COLOR,
            Cdfs.PALETTE_SIZE_6_UV_COLOR, Cdfs.PALETTE_SIZE_7_UV_COLOR, Cdfs.PALETTE_SIZE_8_UV_COLOR
    };
    // Palette size - 2: the distance between the CDFs of two contexts, the same for luma and chroma
    private static final int[] COLOR_CDF_SIZES = {
            Cdfs.PALETTE_SIZE_2_Y_COLOR_SIZE, Cdfs.PALETTE_SIZE_3_Y_COLOR_SIZE, Cdfs.PALETTE_SIZE_4_Y_COLOR_SIZE, Cdfs.PALETTE_SIZE_5_Y_COLOR_SIZE,
            Cdfs.PALETTE_SIZE_6_Y_COLOR_SIZE, Cdfs.PALETTE_SIZE_7_Y_COLOR_SIZE, Cdfs.PALETTE_SIZE_8_Y_COLOR_SIZE
    };

    private final RangeDecoder decoder;
    private final Block block;

    private int miRows;
    private int miCols;

    // Palettes of the blocks above and on the left, one entry per 4 luma pixels: 4 bits PaletteSizeY and 4 bits PaletteSizeUV, and 8 colors with 8 bits each, the first one
    // in the lowest bits. The colors are only valid if the size isn't 0.
    private byte[] aboveSizes = new byte[0];
    private long[] aboveLuma = new long[0];
    private long[] aboveChroma = new long[0];
    private final byte[] leftSizes = new byte[32];
    private final long[] leftLuma = new long[32];
    private final long[] leftChroma = new long[32];

    private final int[] cache = new int[16];
    private final int[] colorsY = new int[8];
    private final int[] colorsU = new int[8];
    private final int[] colorsV = new int[8];
    // ColorMapY and ColorMapUV. Packing them reads 8 pixels at once, so there are a few more bytes at the end.
    private final byte[] mapY = new byte[(64 * MAP_STRIDE) + 8];
    private final byte[] mapUV = new byte[(32 * MAP_STRIDE) + 8];

    PaletteParser(@NotNull RangeDecoder decoder, @NotNull Block block) {
        this.decoder = decoder;
        this.block = block;
    }

    void startTile(@NotNull FrameHeader header, int miColStart, int miColEnd) {
        this.miRows = header.miRows;
        this.miCols = header.miCols;
        int length = header.miCols + 32;
        if (this.aboveSizes.length < length) {
            this.aboveSizes = new byte[length];
            this.aboveLuma = new long[length];
            this.aboveChroma = new long[length];
        }
        Arrays.fill(this.aboveSizes, miColStart, miColEnd, (byte) 0);
    }

    void startSuperblockRow() {
        Arrays.fill(this.leftSizes, (byte) 0);
    }

    /**
     * Stores the palette sizes and palettes of a block for its neighbors. Has to get called for every block, also for those without palettes.
     */
    void finishBlock() {
        Block block = this.block;
        int row = block.miRow & 31;
        int sizes = block.paletteSizeY | (block.paletteSizeUV << 4);
        BlockContexts.fill(this.aboveSizes, block.miCol, block.width4, sizes);
        BlockContexts.fill(this.leftSizes, row, block.height4, sizes);
        if (block.paletteSizeY != 0) {
            long colors = packColors(this.colorsY);
            Arrays.fill(this.aboveLuma, block.miCol, block.miCol + block.width4, colors);
            Arrays.fill(this.leftLuma, row, row + block.height4, colors);
        }
        if (block.paletteSizeUV != 0) {
            long colors = packColors(this.colorsU);
            Arrays.fill(this.aboveChroma, block.miCol, block.miCol + block.width4, colors);
            Arrays.fill(this.leftChroma, row, row + block.height4, colors);
        }
    }

    private static long packColors(int[] colors) {
        long packed = 0L;
        for (int i = 7; i >= 0; i--) {
            packed = (packed << 8) | colors[i];
        }
        return packed;
    }

    /** palette_mode_info. */
    void readModeInfo() {
        Block block = this.block;
        int sizeContext = Av1Tables.BLOCK_WIDTH_4_LOG2[block.size] + Av1Tables.BLOCK_HEIGHT_4_LOG2[block.size] - 2;
        if (block.yMode == Av1Constants.DC_PRED) {
            int context = 0;
            if ((this.aboveSizes[block.miCol] & 15) != 0) context++;
            if ((this.leftSizes[block.miRow & 31] & 15) != 0) context++;
            if (this.decoder.bool(Cdfs.PALETTE_Y_MODE + (((sizeContext * 3) + context) * Cdfs.PALETTE_Y_MODE_SIZE))) {
                block.paletteSizeY = this.decoder.symbol(Cdfs.PALETTE_Y_SIZE + (sizeContext * Cdfs.PALETTE_Y_SIZE_SIZE), 7) + 2;
                this.readAscendingColors(this.colorsY, block.paletteSizeY, this.fillCache(0, this.aboveLuma, this.leftLuma), 1);
            }
        }
        if (block.hasChroma && (block.uvMode == Av1Constants.DC_PRED)) {
            int context = (block.paletteSizeY > 0) ? 1 : 0;
            if (this.decoder.bool(Cdfs.PALETTE_UV_MODE + (context * Cdfs.PALETTE_UV_MODE_SIZE))) {
                block.paletteSizeUV = this.decoder.symbol(Cdfs.PALETTE_UV_SIZE + (sizeContext * Cdfs.PALETTE_UV_SIZE_SIZE), 7) + 2;
                this.readAscendingColors(this.colorsU, block.paletteSizeUV, this.fillCache(4, this.aboveChroma, this.leftChroma), 0);
                this.readColorsV(block.paletteSizeUV);
            }
        }
    }

    /**
     * get_palette_cache: merges the palettes from above and from the left, sorted and without duplicates.
     *
     * @param sizeShift Position of the size of the plane in the entries of the size arrays.
     * @return The number of colors.
     */
    private int fillCache(int sizeShift, long[] aboveColors, long[] leftColors) {
        Block block = this.block;
        int row = block.miRow & 31;
        // Palettes from above don't get used across the borders of 64x64 blocks
        int aboveCount = ((block.miRow & 15) != 0) ? ((this.aboveSizes[block.miCol] >> sizeShift) & 15) : 0;
        int leftCount = (this.leftSizes[row] >> sizeShift) & 15;
        long above = aboveColors[block.miCol];
        long left = leftColors[row];
        int[] cache = this.cache;
        int count = 0;
        int last = -1;
        while ((aboveCount > 0) || (leftCount > 0)) {
            int color;
            if ((leftCount == 0) || ((aboveCount > 0) && ((above & 255L) <= (left & 255L)))) {
                color = (int) above & 255;
                above >>>= 8;
                aboveCount--;
            } else {
                color = (int) left & 255;
                left >>>= 8;
                leftCount--;
            }
            if (color != last) cache[count++] = color;
            last = color;
        }
        return count;
    }

    /**
     * Reads the colors of the Y or U palette: some of them come from the cache, the other ones are coded as differences.
     *
     * @param minDifference The smallest possible difference between two coded colors.
     */
    private void readAscendingColors(int[] colors, int size, int cacheSize, int minDifference) {
        RangeDecoder decoder = this.decoder;
        int index = 0;
        for (int i = 0; (i < cacheSize) && (index < size); i++) {
            if (decoder.bit() != 0) colors[index++] = this.cache[i];
        }
        if (index < size) {
            colors[index++] = decoder.literal(8);
            int bits = (index < size) ? (5 + decoder.literal(2)) : 0;
            while (index < size) {
                int color = Math.min(255, colors[index - 1] + decoder.literal(bits) + minDifference);
                colors[index++] = color;
                bits = Math.min(bits, ceilLog2(256 - color - minDifference));
            }
        }
        // The cached and the coded colors are ascending on their own, so only a few colors have to move
        for (int i = 1; i < size; i++) {
            int color = colors[i];
            int j = i - 1;
            for (; (j >= 0) && (colors[j] > color); j--) {
                colors[j + 1] = colors[j];
            }
            colors[j + 1] = color;
        }
        Arrays.fill(colors, size, 8, 0);
    }

    private void readColorsV(int size) {
        RangeDecoder decoder = this.decoder;
        int[] colors = this.colorsV;
        Arrays.fill(colors, size, 8, 0);
        if (decoder.bit() == 0) {
            for (int i = 0; i < size; i++) {
                colors[i] = decoder.literal(8);
            }
            return;
        }
        int bits = 4 + decoder.literal(2);
        colors[0] = decoder.literal(8);
        for (int i = 1; i < size; i++) {
            int difference = decoder.literal(bits);
            if ((difference != 0) && (decoder.bit() != 0)) difference = -difference;
            // Differences have up to 7 bits, so this is the wrap around of the specification
            colors[i] = (colors[i - 1] + difference) & 255;
        }
    }

    private static int ceilLog2(int value) {
        return (value < 2) ? 0 : (32 - Integer.numberOfLeadingZeros(value - 1));
    }

    /** palette_tokens. */
    void readColorMaps() {
        Block block = this.block;
        int width = block.width4 * 4;
        int height = block.height4 * 4;
        int visibleWidth = Math.min(width, (this.miCols - block.miCol) * 4);
        int visibleHeight = Math.min(height, (this.miRows - block.miRow) * 4);
        if (block.paletteSizeY != 0) this.readColorMap(this.mapY, block.paletteSizeY, LUMA_COLOR_CDFS, width, height, visibleWidth, visibleHeight);
        if (block.paletteSizeUV != 0) {
            // Chroma blocks are never smaller than 4 pixels
            int extraWidth = (width < 8) ? 2 : 0;
            int extraHeight = (height < 8) ? 2 : 0;
            this.readColorMap(this.mapUV, block.paletteSizeUV, CHROMA_COLOR_CDFS, (width >> 1) + extraWidth, (height >> 1) + extraHeight, (visibleWidth >> 1) + extraWidth, (visibleHeight >> 1) + extraHeight);
        }
    }

    private void readColorMap(byte[] map, int colors, int[] cdfs, int width, int height, int visibleWidth, int visibleHeight) {
        int cdf = cdfs[colors - 2];
        int cdfSize = COLOR_CDF_SIZES[colors - 2];
        map[0] = (byte) this.decoder.uniform(colors);
        // The colors come in diagonals that go from the top right to the bottom left
        for (int diagonal = 1; diagonal < visibleHeight + visibleWidth - 1; diagonal++) {
            this.readDiagonal(map, colors, cdf, cdfSize, diagonal, Math.min(diagonal, visibleWidth - 1), Math.max(0, diagonal - visibleHeight + 1));
        }
        for (int y = 0; y < visibleHeight; y++) {
            int row = y * MAP_STRIDE;
            if (visibleWidth < width) Arrays.fill(map, row + visibleWidth, row + width, map[row + visibleWidth - 1]);
        }
        for (int y = visibleHeight; y < height; y++) {
            System.arraycopy(map, (visibleHeight - 1) * MAP_STRIDE, map, y * MAP_STRIDE, width);
        }
    }

    private void readDiagonal(byte[] map, int colors, int cdf, int cdfSize, int diagonal, int firstX, int lastX) {
        RangeDecoder decoder = this.decoder;
        int position = ((diagonal - firstX) * MAP_STRIDE) + firstX;
        for (int x = firstX; x >= lastX; x--) {
            int color;
            if (x == 0) {
                color = singleNeighborColor(map[position - MAP_STRIDE], decoder.symbol(cdf, colors));
            } else if (x == diagonal) {
                color = singleNeighborColor(map[position - 1], decoder.symbol(cdf, colors));
            } else {
                color = this.readColor(map[position - 1], map[position - MAP_STRIDE - 1], map[position - MAP_STRIDE], colors, cdf, cdfSize);
            }
            map[position] = (byte) color;
            position += MAP_STRIDE - 1;
        }
    }

    /** The color of a pixel in the first row or column: ColorOrder has the color of the neighbor first, then all others in ascending order. The context is always 0. */
    private static int singleNeighborColor(int neighbor, int symbol) {
        if (symbol == 0) return neighbor;
        return (symbol <= neighbor) ? (symbol - 1) : symbol;
    }

    /**
     * Reads the color of a pixel with all three neighbors. get_palette_color_context sorts the colors by their score: 2 points for the left and the upper neighbor, 1 point for the
     * one between them, and colors with the same score in ascending order. There are only five possible results, which are also the five contexts.
     */
    private int readColor(int left, int aboveLeft, int above, int colors, int cdf, int cdfSize) {
        RangeDecoder decoder = this.decoder;
        int first;
        int second;
        if (left == above) {
            if (left == aboveLeft) return singleNeighborColor(left, decoder.symbol(cdf + (4 * cdfSize), colors));
            first = left;
            second = aboveLeft;
            cdf += 3 * cdfSize;
        } else if (left == aboveLeft) {
            first = left;
            second = above;
            cdf += 2 * cdfSize;
        } else if (above == aboveLeft) {
            first = above;
            second = left;
            cdf += 2 * cdfSize;
        } else {
            return threeNeighborsColor(Math.min(left, above), Math.max(left, above), aboveLeft, decoder.symbol(cdf + cdfSize, colors));
        }
        int symbol = decoder.symbol(cdf, colors);
        if (symbol == 0) return first;
        if (symbol == 1) return second;
        int color = symbol - 2;
        if (color >= Math.min(first, second)) color++;
        if (color >= Math.max(first, second)) color++;
        return color;
    }

    private static int threeNeighborsColor(int low, int high, int third, int symbol) {
        if (symbol == 0) return low;
        if (symbol == 1) return high;
        if (symbol == 2) return third;
        // Skips the three colors, which has to happen in ascending order
        int color = symbol - 3;
        if (color >= Math.min(low, third)) color++;
        if (color >= Math.max(low, Math.min(high, third))) color++;
        if (color >= Math.max(high, third)) color++;
        return color;
    }

    /**
     * Writes the Y palette and its color map.
     *
     * @return Index of the next free int.
     */
    int writeLuma(int[] data, int position) {
        data[position] = this.block.paletteSizeY;
        position = writeColors(this.colorsY, data, position + 1);
        return writeMap(this.mapY, this.block.width4 * 4, this.block.height4 * 4, data, position);
    }

    /**
     * Writes the U and V palettes and their color map.
     *
     * @return Index of the next free int.
     */
    int writeChroma(int[] data, int position) {
        data[position] = this.block.paletteSizeUV;
        position = writeColors(this.colorsU, data, position + 1);
        position = writeColors(this.colorsV, data, position);
        return writeMap(this.mapUV, Math.max(4, this.block.width4 * 2), Math.max(4, this.block.height4 * 2), data, position);
    }

    private static int writeColors(int[] colors, int[] data, int position) {
        long packed = packColors(colors);
        data[position] = (int) packed;
        data[position + 1] = (int) (packed >>> 32);
        return position + 2;
    }

    private static int writeMap(byte[] map, int width, int height, int[] data, int position) {
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x += 8) {
                long pixels = (long) LONGS.get(map, (y * MAP_STRIDE) + x);
                if (width == 4) pixels &= 0xFFFFFFFFL;
                // Moves the 4 used bits of 8 bytes together
                pixels = (pixels | (pixels >>> 4)) & 0x00FF00FF00FF00FFL;
                pixels = (pixels | (pixels >>> 8)) & 0x0000FFFF0000FFFFL;
                data[position++] = (int) (pixels | (pixels >>> 16));
            }
        }
        return position;
    }

}

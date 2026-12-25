package de.keksuccino.fancymenu.util.video.av1.grain;

import static de.keksuccino.fancymenu.util.video.av1.ByteAccess.LONGS;

/**
 * Cuts blocks out of the grain templates and blends their borders, which makes the noise stripes and the noise image of the specification (section 7.18.3.5), one row at a
 * time. The longs hold 8 pixels, or 4 of them in lanes with 16 bits: the even pixels are {@code x & EVEN}, the odd ones {@code (x >>> 8) & EVEN}.
 */
final class GrainRows {

    /** Multiplied with a value, it puts the value into all four lanes. */
    static final long LANES = 0x0001000100010001L;
    static final long EVEN = 0x00FF00FF00FF00FFL;
    static final long TOP_BITS = 0x8000800080008000L;
    /** 128 in all 8 bytes. */
    static final long BYTES_128 = 0x8080808080808080L;

    private GrainRows() {
    }

    /**
     * Subtracts {@code low} from every lane. Lanes that would get negative become 0. The lanes have to stay below 32768.
     */
    private static long subtractToZero(long lanes, long low) {
        // The top bit of a lane survives the subtraction if the result isn't negative
        long difference = (lanes | TOP_BITS) - low;
        long keep = difference & TOP_BITS;
        return difference & (keep - (keep >>> 15));
    }

    /**
     * Clamps four lanes to a range inside of 0 to 255. The lanes can have a bias.
     *
     * @param lanes The values plus the bias, never negative. The values have to stay below {@code 257 + max}.
     * @param low {@code min + bias} in all lanes.
     * @param offset {@code min + 255 - max} in all lanes.
     * @param headroom {@code 255 - max} in all lanes.
     */
    static long clamp(long lanes, long low, long offset, long headroom) {
        // The offset moves max to 255, so bit 8 is set for everything above it
        long clamped = subtractToZero(lanes, low) + offset;
        long over = clamped & (LANES << 8);
        return ((clamped | (over - (over >>> 8))) & EVEN) - headroom;
    }

    /**
     * Clamps four lanes to 0 to 255 after subtracting {@code low}. Works for all values below 32768.
     */
    static long clampToByte(long lanes, long low) {
        long clamped = subtractToZero(lanes, low);
        long over = (clamped + (LANES * 0x7F00)) & TOP_BITS;
        return (clamped | (over - (over >>> 15))) & EVEN;
    }

    /**
     * The start value of the random numbers for a row of blocks. Every row has its own, so they don't depend on each other.
     */
    private static int rowSeed(int seed, int blockRow) {
        return seed ^ ((((blockRow * 37) + 178) & 255) << 8) ^ (((blockRow * 173) + 105) & 255);
    }

    /**
     * One step of the random number process (section 7.18.3.2). The result has 16 bits, and the upper 8 of them are the random number.
     */
    private static int nextRandom(int register) {
        return (register >> 1) | (((register ^ (register >> 1) ^ (register >> 3) ^ (register >> 12)) & 1) << 15);
    }

    private static int blend(int old, int oldWeight, int current, int currentWeight) {
        return Math.max(-128, Math.min(127, ((old * oldWeight) + (current * currentWeight) + 16) >> 5));
    }

    /**
     * Writes the noise of a row of luma pixels. It can write up to 31 bytes more than the width.
     *
     * @param target Its next row gets overwritten too if blocks overlap at this row.
     * @param line The row inside of the row of blocks.
     */
    static void writeLuma(byte[] grain, int seed, int blockRow, int line, byte[] target, int position, int stride, int width, boolean overlap) {
        if (overlap && (blockRow > 0) && (line < 2)) {
            // The end of the block row above reaches into the first two rows. The next row of the target is free for a moment, because it gets its own noise later
            cutLuma(grain, rowSeed(seed, blockRow - 1), line + 32, target, position, width, true);
            cutLuma(grain, rowSeed(seed, blockRow), line, target, position + stride, width, true);
            blendRows(target, position, (line == 0) ? 27 : 17, position + stride, (line == 0) ? 17 : 27, width);
        } else {
            cutLuma(grain, rowSeed(seed, blockRow), line, target, position, width, overlap);
        }
    }

    /**
     * Like {@link #writeLuma} for a row of chroma pixels. It can write up to 15 bytes more than the width.
     */
    static void writeChroma(byte[] grain, int seed, int blockRow, int line, byte[] target, int position, int stride, int width, boolean overlap) {
        if (overlap && (blockRow > 0) && (line == 0)) {
            cutChroma(grain, rowSeed(seed, blockRow - 1), 16, target, position, width, true);
            cutChroma(grain, rowSeed(seed, blockRow), 0, target, position + stride, width, true);
            blendRows(target, position, 23, position + stride, 22, width);
        } else {
            cutChroma(grain, rowSeed(seed, blockRow), line, target, position, width, overlap);
        }
    }

    private static void cutLuma(byte[] grain, int register, int line, byte[] target, int position, int width, boolean overlap) {
        int base = ((9 + line) * GrainTemplate.LUMA_WIDTH) + 9;
        int last = 0;
        for (int x = 0; x < width; x += 32) {
            register = nextRandom(register);
            int from = base + (((register >> 8) & 15) * (2 * GrainTemplate.LUMA_WIDTH)) + ((register >> 12) * 2);
            long start = (long) LONGS.get(grain, from);
            if (overlap && (x > 0)) {
                int first = blend(grain[last + 32], 27, grain[from], 17);
                int second = blend(grain[last + 33], 17, grain[from + 1], 27);
                start = (start & ~0xFFFFL) | ((second & 255) << 8) | (first & 255);
            }
            int to = position + x;
            LONGS.set(target, to, start);
            LONGS.set(target, to + 8, (long) LONGS.get(grain, from + 8));
            LONGS.set(target, to + 16, (long) LONGS.get(grain, from + 16));
            LONGS.set(target, to + 24, (long) LONGS.get(grain, from + 24));
            last = from;
        }
    }

    private static void cutChroma(byte[] grain, int register, int line, byte[] target, int position, int width, boolean overlap) {
        int base = ((6 + line) * GrainTemplate.CHROMA_WIDTH) + 6;
        int last = 0;
        for (int x = 0; x < width; x += 16) {
            register = nextRandom(register);
            int from = base + (((register >> 8) & 15) * GrainTemplate.CHROMA_WIDTH) + (register >> 12);
            long start = (long) LONGS.get(grain, from);
            if (overlap && (x > 0)) start = (start & ~0xFFL) | (blend(grain[last + 16], 23, grain[from], 22) & 255);
            LONGS.set(target, position + x, start);
            LONGS.set(target, position + x + 8, (long) LONGS.get(grain, from + 8));
            last = from;
        }
    }

    /**
     * Blends two rows of noise and writes the result into the first one. Adding 128 makes the samples unsigned. That adds {@code 128 * (oldWeight +
     * currentWeight)} to the sum, which is a multiple of 32, so the rounding stays exact.
     */
    private static void blendRows(byte[] rows, int old, int oldWeight, int current, int currentWeight, int width) {
        long low = LANES * (((oldWeight + currentWeight) * 4) - 128);
        for (int x = 0; x < width; x += 8) {
            long a = (long) LONGS.get(rows, old + x) ^ BYTES_128;
            long b = (long) LONGS.get(rows, current + x) ^ BYTES_128;
            long even = ((a & EVEN) * oldWeight) + ((b & EVEN) * currentWeight) + (LANES * 16);
            long odd = (((a >>> 8) & EVEN) * oldWeight) + (((b >>> 8) & EVEN) * currentWeight) + (LANES * 16);
            even = clampToByte((even >>> 5) & (LANES * 0x07FF), low);
            odd = clampToByte((odd >>> 5) & (LANES * 0x07FF), low);
            LONGS.set(rows, old + x, (even | (odd << 8)) ^ BYTES_128);
        }
    }

}

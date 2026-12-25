package de.keksuccino.fancymenu.util.video.av1.filter;

import java.util.Arrays;

import static de.keksuccino.fancymenu.util.video.av1.ByteAccess.LONGS;

/**
 * The CDEF direction process (section 7.15.2 of the specification). One object per thread, because it has scratch memory.<br><br>
 *
 * It handles many blocks at once: every array has one int per block, and all loops go over the blocks. That's a lot faster than one block after the other, because the JIT
 * compiler turns such loops into vector instructions, as long as they use very few arrays. Every int holds two pixels or sums with 16 bits each.<br>
 * The specification subtracts 128 from all pixels. That changes the costs of all directions by the same amount, and only differences between costs matter, so this class
 * leaves it out. Every cost still fits into 32 bits then (without a sign), and all sums of pixels into 16 bits.
 */
final class CdefDirection {

    /** Number of blocks that get handled at once. */
    private static final int CAPACITY = 256;
    private static final int LOW_HALF = 0xFFFF;
    private static final int PIXELS = 0x00FF00FF;

    /** The first columns of the ints in {@link #pixels}. The other pixel is 2 columns further. */
    private static final int[] PIXEL_COLUMNS = {0, 1, 4, 5};
    /** The same for {@link #pairs}, in units of 2 columns. The other pair is the next one. */
    private static final int[] PAIR_COLUMNS = {0, 2};
    // Div_Table for the lines of a direction: from the first line, which is the shortest one, to the longest line in the middle. After that it's the same backwards.
    private static final int[] DIAGONAL_WEIGHTS = {840, 420, 280, 210, 168, 140, 120, 105};
    private static final int[] FLAT_WEIGHTS = {420, 210, 140, 105, 105, 105};
    private static final int FULL_WEIGHT = 105;

    private final int[] low = new int[CAPACITY];
    private final int[] high = new int[CAPACITY];
    /** All pixels, for every entry of {@link #PIXEL_COLUMNS} and every row. */
    private final int[][][] pixels = new int[4][8][CAPACITY];
    /** Sums of 2 pixels next to each other, for every entry of {@link #PAIR_COLUMNS} and every row. */
    private final int[][][] pairs = new int[2][8][CAPACITY];
    /** Sums of 2 pixels above each other, with the same columns as {@link #pixels}. */
    private final int[][][] columnPairs = new int[4][4][CAPACITY];
    private final int[][] partialLines = new int[13][];
    private final int[][] partialSums = new int[13][CAPACITY];
    private final int[][] parts = new int[4][];
    private final int[] zeros = new int[CAPACITY];
    private final int[][] costs = new int[8][CAPACITY];

    /**
     * Finds {@code var << 3 | yDir} of 8x8 blocks.
     *
     * @param source The pixels, with {@link CdefSource#STRIDE} bytes between two rows.
     * @param positions Index of the first pixel of every block.
     */
    void find(byte[] source, int[] positions, int count, int[] results) {
        for (int start = 0; start < count; start += CAPACITY) {
            int size = Math.min(CAPACITY, count - start);
            this.load(source, positions, start, size);
            this.addLines(this.pixels, PIXEL_COLUMNS, 2, false, DIAGONAL_WEIGHTS, this.costs[0], size);
            this.addLines(this.pairs, PAIR_COLUMNS, 1, false, FLAT_WEIGHTS, this.costs[1], size);
            this.addRows(this.costs[2], size);
            this.addLines(this.pairs, PAIR_COLUMNS, 1, true, FLAT_WEIGHTS, this.costs[3], size);
            this.addLines(this.pixels, PIXEL_COLUMNS, 2, true, DIAGONAL_WEIGHTS, this.costs[4], size);
            this.addLines(this.columnPairs, PIXEL_COLUMNS, 2, true, FLAT_WEIGHTS, this.costs[5], size);
            this.addColumns(this.costs[6], size);
            this.addLines(this.columnPairs, PIXEL_COLUMNS, 2, false, FLAT_WEIGHTS, this.costs[7], size);
            chooseDirections(this.costs, results, start, size);
        }
    }

    private void load(byte[] source, int[] positions, int start, int count) {
        for (int row = 0; row < 8; row++) {
            loadRow(source, positions, start, row * CdefSource.STRIDE, this.low, this.high, count);
            split(this.low, this.pixels[0][row], this.pixels[1][row], this.pairs[0][row], count);
            split(this.high, this.pixels[2][row], this.pixels[3][row], this.pairs[1][row], count);
        }
        for (int part = 0; part < 4; part++) {
            for (int row = 0; row < 4; row++) {
                add(this.pixels[part][row * 2], this.pixels[part][(row * 2) + 1], this.columnPairs[part][row], count);
            }
        }
    }

    private static void loadRow(byte[] source, int[] positions, int start, int offset, int[] low, int[] high, int count) {
        for (int i = 0; i < count; i++) {
            long row = (long) LONGS.get(source, positions[start + i] + offset);
            low[i] = (int) row;
            high[i] = (int) (row >>> 32);
        }
    }

    private static void split(int[] bytes, int[] even, int[] odd, int[] pairs, int count) {
        for (int i = 0; i < count; i++) {
            int first = bytes[i] & PIXELS;
            int second = (bytes[i] >>> 8) & PIXELS;
            even[i] = first;
            odd[i] = second;
            pairs[i] = first + second;
        }
    }

    /**
     * Calculates the cost of a direction where every row moves one step further to the right than the row above it. So the pixel in a column belongs to the line
     * {@code row + column}.
     *
     * @param input Ints with the pixels of two columns, for every entry of {@code columns} and every row.
     * @param distance Columns from the first to the second pixel of an int.
     * @param flipped Uses the rows upside down, for the direction that goes the other way.
     */
    private void addLines(int[][][] input, int[] columns, int distance, boolean flipped, int[] weights, int[] cost, int count) {
        int lastRow = input[0].length - 1;
        int lastLine = (weights.length - 1) * 2;
        // Adds up all ints with the same first line. Their second pixels belong to a later line.
        for (int line = 0; line <= (lastLine - distance); line++) {
            int partCount = 0;
            for (int i = 0; i < columns.length; i++) {
                int row = line - columns[i];
                if ((row >= 0) && (row <= lastRow)) this.parts[partCount++] = input[i][flipped ? (lastRow - row) : row];
            }
            this.partialLines[line] = this.addParts(partCount, this.partialSums[line], count);
        }
        Arrays.fill(cost, 0, count, 0);
        for (int line = 0; line < weights.length; line++) {
            int opposite = lastLine - line;
            int[] second = (line >= distance) ? this.partialLines[line - distance] : this.zeros;
            if (line == opposite) {
                addLine(this.partialLines[line], second, cost, weights[line], count);
            } else {
                int[] oppositeFirst = (opposite <= (lastLine - distance)) ? this.partialLines[opposite] : this.zeros;
                addLinePair(this.partialLines[line], second, oppositeFirst, this.partialLines[opposite - distance], cost, weights[line], count);
            }
        }
    }

    /** Returns the sums of some of the arrays in {@link #parts}. */
    private int[] addParts(int partCount, int[] target, int count) {
        int[][] parts = this.parts;
        switch (partCount) {
            case 1 -> {
                return parts[0];
            }
            case 2 -> add(parts[0], parts[1], target, count);
            case 3 -> add(parts[0], parts[1], parts[2], target, count);
            default -> add(parts[0], parts[1], parts[2], parts[3], target, count);
        }
        return target;
    }

    private void addRows(int[] cost, int count) {
        Arrays.fill(cost, 0, count, 0);
        int[] sums = this.partialSums[0];
        int[] nextSums = this.partialSums[1];
        for (int row = 0; row < 8; row += 2) {
            add(this.pairs[0][row], this.pairs[1][row], sums, count);
            add(this.pairs[0][row + 1], this.pairs[1][row + 1], nextSums, count);
            // The sum of both halves is the sum of the row
            addLinePair(sums, sums, nextSums, nextSums, cost, FULL_WEIGHT, count);
        }
    }

    private void addColumns(int[] cost, int count) {
        Arrays.fill(cost, 0, count, 0);
        int[] sums = this.partialSums[0];
        for (int[][] rows : this.columnPairs) {
            add(rows[0], rows[1], rows[2], rows[3], sums, count);
            addHalves(sums, cost, FULL_WEIGHT, count);
        }
    }

    private static void add(int[] a, int[] b, int[] target, int count) {
        for (int i = 0; i < count; i++) {
            target[i] = a[i] + b[i];
        }
    }

    private static void add(int[] a, int[] b, int[] c, int[] target, int count) {
        for (int i = 0; i < count; i++) {
            target[i] = a[i] + b[i] + c[i];
        }
    }

    private static void add(int[] a, int[] b, int[] c, int[] d, int[] target, int count) {
        for (int i = 0; i < count; i++) {
            target[i] = a[i] + b[i] + c[i] + d[i];
        }
    }

    /** {@code cost += line * line * weight} for the line with the first pixels of one array and the second pixels of the other one. */
    private static void addLine(int[] first, int[] second, int[] cost, int weight, int count) {
        for (int i = 0; i < count; i++) {
            int line = (first[i] & LOW_HALF) + (second[i] >>> 16);
            cost[i] += line * line * weight;
        }
    }

    /** {@link #addLine} for two lines with the same length. */
    private static void addLinePair(int[] first, int[] second, int[] oppositeFirst, int[] oppositeSecond, int[] cost, int weight, int count) {
        for (int i = 0; i < count; i++) {
            int line = (first[i] & LOW_HALF) + (second[i] >>> 16);
            int opposite = (oppositeFirst[i] & LOW_HALF) + (oppositeSecond[i] >>> 16);
            cost[i] += ((line * line) + (opposite * opposite)) * weight;
        }
    }

    /** The same for two lines that are complete in the two halves of an int. */
    private static void addHalves(int[] lines, int[] cost, int weight, int count) {
        for (int i = 0; i < count; i++) {
            int first = lines[i] & LOW_HALF;
            int second = lines[i] >>> 16;
            cost[i] += ((first * first) + (second * second)) * weight;
        }
    }

    private static void chooseDirections(int[][] costs, int[] results, int start, int count) {
        int[] costs0 = costs[0], costs1 = costs[1], costs2 = costs[2], costs3 = costs[3], costs4 = costs[4], costs5 = costs[5], costs6 = costs[6], costs7 = costs[7];
        for (int i = 0; i < count; i++) {
            long best = Math.max(rank(costs0[i], 0), rank(costs1[i], 1));
            best = Math.max(best, rank(costs2[i], 2));
            best = Math.max(best, rank(costs3[i], 3));
            best = Math.max(best, rank(costs4[i], 4));
            best = Math.max(best, rank(costs5[i], 5));
            best = Math.max(best, rank(costs6[i], 6));
            best = Math.max(best, rank(costs7[i], 7));
            int direction = 7 - (int) (best & 7L);
            long orthogonal = costs[(direction + 4) & 7][i] & 0xFFFFFFFFL;
            results[start + i] = ((int) (((best >>> 3) - orthogonal) >> 10) << 3) | direction;
        }
    }

    /** The highest rank belongs to the first one of the highest costs. */
    private static long rank(int cost, int direction) {
        return ((cost & 0xFFFFFFFFL) << 3) | (7 - direction);
    }

}

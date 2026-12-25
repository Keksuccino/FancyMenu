package de.keksuccino.fancymenu.util.video.av1.entropy;

import de.keksuccino.fancymenu.util.video.av1.Av1Constants;
import de.keksuccino.fancymenu.util.video.av1.Av1Tables;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.Arrays;

/**
 * Reads the coefficients of transform blocks that aren't all 0 (the second part of the coeffs syntax in section 5.11.39 of the AV1 specification) and dequantizes them. One
 * object per thread.<br><br>
 *
 * Most of the time of the whole parser goes into the loops here, so they work on local copies of the state of the {@link RangeDecoder}. They must not call any method that
 * the JIT compiler doesn't inline, not even in rare cases: a call inside of a loop makes it keep all these variables in memory instead of registers, which costs up to 25%.
 */
public final class CoefficientReader {

    /** The CDFs of eob_pt_16 to eob_pt_1024. Every table has the contexts [plane type][transform class], except for the last two, which only have the plane type. */
    private static final int[] EOB_CDFS = {
            Cdfs.EOB_PT_16, Cdfs.EOB_PT_32, Cdfs.EOB_PT_64, Cdfs.EOB_PT_128, Cdfs.EOB_PT_256, Cdfs.EOB_PT_512, Cdfs.EOB_PT_1024
    };
    private static final int[] EOB_CDF_SIZES = {
            Cdfs.EOB_PT_16_SIZE, Cdfs.EOB_PT_32_SIZE, Cdfs.EOB_PT_64_SIZE, Cdfs.EOB_PT_128_SIZE, Cdfs.EOB_PT_256_SIZE, Cdfs.EOB_PT_512_SIZE, Cdfs.EOB_PT_1024_SIZE
    };
    /** The highest level that coeff_base and coeff_br can have. Coefficients with this level are followed by a Golomb code. */
    private static final int MAX_LEVEL = 15;
    /** Golomb codes have to end after 20 length bits. Broken videos could have an endless one. */
    private static final int MAX_GOLOMB_ZEROS = 19;
    private static final int STRIDE = ScanTables.STRIDE;
    /** Position of the level in {@link #levels}. */
    private static final int LEVEL_SHIFT = 8;
    /** Min( ( mag + 1 ) >> 1, 4 ) for every sum of 5 neighbors: 4 bits per result, mag is the index. */
    private static final long BASE_CONTEXTS = 0x4444444443322110L;

    /**
     * The levels of the coefficients that were already read, in the order of {@link ScanTables}: min(level, 3) &lt;&lt; 2 | level &lt;&lt; 8. So one sum of neighbors has the sums
     * for the contexts of coeff_base (lowest 8 bits, 5 neighbors) and coeff_br (the bits above them, 3 neighbors). Always all 0 between two transform blocks.
     */
    private final char[] levels = new char[STRIDE * 36];
    /** Scan table entry of every coefficient that isn't 0, in reading order. */
    private final int[] entries = new int[1024];
    /** The number of coefficients that the last {@link #read} call wrote. */
    private int count;

    public int getCount() {
        return this.count;
    }

    /**
     * Has to get called before a tile, because an exception in the middle of a transform block could have left something behind.
     */
    public void reset() {
        Arrays.fill(this.levels, (char) 0);
    }

    /**
     * Reads eob, the number of coefficients up to the last one that isn't 0.
     *
     * @param planeType 0 for luma, 1 for chroma.
     * @param sizeContext txSzCtx of the specification.
     */
    public int readEndOfBlock(@NotNull RangeDecoder decoder, int planeType, int txSize, int sizeContext, int txType) {
        int multiSize = Math.min(Av1Tables.TX_WIDTH_LOG2[txSize], 5) + Math.min(Av1Tables.TX_HEIGHT_LOG2[txSize], 5) - 4;
        int context = (multiSize >= 5) ? planeType : ((planeType * 2) + ((txType < Av1Constants.V_DCT) ? 0 : 1));
        int eobPt = decoder.symbol(EOB_CDFS[multiSize] + (context * EOB_CDF_SIZES[multiSize]), 5 + multiSize) + 1;
        if (eobPt < 3) return eobPt;
        int bits = eobPt - 2;
        int endOfBlock = (1 << bits) + 1;
        if (decoder.bool(Cdfs.EOB_EXTRA + ((((((sizeContext * 2) + planeType) * 9) + eobPt - 3)) * Cdfs.EOB_EXTRA_SIZE))) endOfBlock += 1 << (bits - 1);
        return endOfBlock + decoder.literal(bits - 1);
    }

    /**
     * Reads all coefficients of a transform block and writes them in the format of the command stream: position &lt;&lt; 16 | (value &amp; 0xFFFF).
     *
     * @param endOfBlock The result of {@link #readEndOfBlock}.
     * @param dcSignContext Context of dc_sign.
     * @param matrices Quantizer matrices, or NULL if the block doesn't use one.
     * @param matrix Index of the first value of the matrix.
     * @param output Needs room for {@code endOfBlock} coefficients. {@link #getCount()} tells how many it got.
     * @return culLevel | dcCategory &lt;&lt; 6.
     */
    public int read(@NotNull RangeDecoder decoder, int planeType, int txSize, int sizeContext, int txType, int endOfBlock, int dcSignContext, int dcQuantizer, int acQuantizer, byte @Nullable [] matrices, int matrix, int @NotNull [] output, int index) {
        boolean is2D = txType < Av1Constants.V_DCT;
        int[] scan = ScanTables.get(txSize, is2D ? ScanTables.CLASS_2D : ((txType & 1) == 0) ? ScanTables.CLASS_VERTICAL : ScanTables.CLASS_HORIZONTAL);
        int tableContext = (sizeContext * 2) + planeType;
        int baseCdfs = Cdfs.COEFF_BASE + (tableContext * 42 * Cdfs.COEFF_BASE_SIZE);
        int rangeCdfs = Cdfs.COEFF_BR + (((Math.min(sizeContext, 3) * 2) + planeType) * 21 * Cdfs.COEFF_BR_SIZE);
        int last = endOfBlock - 1;
        int entry = scan[last];
        int lastContext = (last == 0) ? 0 : (last <= (scan.length >> 3)) ? 1 : (last <= (scan.length >> 2)) ? 2 : 3;
        int level = decoder.symbol(Cdfs.COEFF_BASE_EOB + (((tableContext * 4) + lastContext) * Cdfs.COEFF_BASE_EOB_SIZE), 3) + 1;
        if (level == 3) level = readRange(decoder, rangeCdfs + rangeOffset(entry));
        int dcLevel = level;
        int count = 0;
        if (last > 0) {
            this.levels[entry & ScanTables.LEVEL_INDEX_MASK] = encodeLevel(level);
            this.entries[0] = entry;
            count = 1;
            if (last > 1) count = (is2D && decoder.adapt) ? this.readLevels2D(decoder, scan, last - 1, baseCdfs, rangeCdfs) : this.readLevels(decoder, scan, last - 1, is2D, baseCdfs, rangeCdfs);
            dcLevel = this.readDcLevel(decoder, scan[0], is2D, baseCdfs, rangeCdfs);
        }
        // dqDenom: 2 above 256 pixels, 4 above 1024 pixels
        int sizeLog2 = Av1Tables.TX_WIDTH_LOG2[txSize] + Av1Tables.TX_HEIGHT_LOG2[txSize];
        int shift = (sizeLog2 > 10) ? 2 : (sizeLog2 > 8) ? 1 : 0;
        int levelSum = 0;
        int dcCategory = 0;
        this.count = count;
        if (dcLevel != 0) {
            boolean negative = decoder.bool(Cdfs.DC_SIGN + (((planeType * 3) + dcSignContext) * Cdfs.DC_SIGN_SIZE));
            dcCategory = negative ? 1 : 2;
            if (dcLevel == MAX_LEVEL) dcLevel = readGolomb(decoder);
            levelSum = dcLevel;
            if (matrices != null) dcQuantizer = ((dcQuantizer * (matrices[matrix] & 0xFF)) + 16) >> 5;
            int value = ((dcLevel * dcQuantizer) & 0xFFFFFF) >> shift;
            output[index++] = (negative ? Math.max(-value, Short.MIN_VALUE) : Math.min(value, Short.MAX_VALUE)) & 0xFFFF;
            this.count++;
        }
        if (count > 0) levelSum += this.readSigns(decoder, count, shift, acQuantizer, matrices, matrix, output, index);
        return Math.min(levelSum, 63) | (dcCategory << 6);
    }

    private int readDcLevel(RangeDecoder decoder, int entry, boolean is2D, int baseCdfs, int rangeCdfs) {
        char[] levels = this.levels;
        int sum = levels[1] + levels[STRIDE] + levels[is2D ? (STRIDE + 1) : (2 * STRIDE)];
        int context = 0;
        if (!is2D) context = baseContext(entry, sum + levels[3 * STRIDE] + levels[4 * STRIDE]);
        int level = decoder.symbol(baseCdfs + context, 4);
        return (level == 3) ? readRange(decoder, rangeCdfs + rangeContext(entry, sum)) : level;
    }

    /**
     * Reads coeff_br.
     *
     * @return The level, 3 to 15.
     */
    private static int readRange(RangeDecoder decoder, int cdf) {
        int level = 3;
        int range;
        do {
            range = decoder.symbol(cdf, 4);
            level += range;
        } while ((range == 3) && (level < MAX_LEVEL));
        return level;
    }

    /**
     * Reads golomb_length_bit and golomb_data_bit.
     *
     * @return The level.
     */
    private static int readGolomb(RangeDecoder decoder) {
        int zeros = 0;
        while ((decoder.bit() == 0) && (zeros < MAX_GOLOMB_ZEROS)) {
            zeros++;
        }
        return ((1 << zeros) + decoder.literal(zeros) + MAX_LEVEL - 1) & 0xFFFFF;
    }

    private static char encodeLevel(int level) {
        return (char) ((Math.min(level, 3) << 2) | (level << LEVEL_SHIFT));
    }

    private static int rangeOffset(int entry) {
        return (entry >> ScanTables.RANGE_OFFSET_SHIFT) & ScanTables.RANGE_OFFSET_MASK;
    }

    /**
     * @param sum The sum of 3 neighbors in {@link #levels}.
     */
    private static int rangeContext(int entry, int sum) {
        return rangeOffset(entry) + Math.min(((sum >> LEVEL_SHIFT) + 1) >> 1, 6);
    }

    /**
     * @param sum The sum of 5 neighbors in {@link #levels}.
     */
    private static int baseContext(int entry, int sum) {
        // Shifts of longs only use the lowest 6 bits of the distance, which are mag * 4
        return (entry >>> ScanTables.BASE_OFFSET_SHIFT) + ((int) (BASE_CONTEXTS >>> sum) & 7);
    }

    /**
     * Reads coeff_base and coeff_br of the coefficients {@code first} to 1 for the class TX_CLASS_2D, and adapts the CDFs.
     *
     * @return The number of coefficients that aren't 0, including the last coefficient of the block. Their entries are in {@link #entries}.
     */
    private int readLevels2D(RangeDecoder decoder, int[] scan, int first, int baseCdfs, int rangeCdfs) {
        char[] levels = this.levels;
        int[] entries = this.entries;
        long[] cdfs = decoder.cdfs;
        byte[] data = decoder.data;
        int end = decoder.end;
        int position = decoder.position;
        long range = decoder.range;
        long window = decoder.window;
        int count = 1;
        for (int c = first; c > 0; c--) {
            int entry = scan[c];
            int index = entry & ScanTables.LEVEL_INDEX_MASK;
            int sum = levels[index + 1] + levels[index + STRIDE] + levels[index + STRIDE + 1];
            // The mask changes nothing, but without it the JIT compiler calculates the index twice, as int and as long
            int cdf = (baseCdfs + baseContext(entry, sum + levels[index + 2] + levels[index + (2 * STRIDE)])) & Cdfs.INDEX_MASK;
            long values = cdfs[cdf];
            int rate = (int) (values >>> 61);
            long products = RangeDecoder.multiply(values, range, RangeDecoder.MINIMUMS_4);
            long cur = (products << RangeDecoder.CUR_0_SHIFT) & RangeDecoder.VALUE_MASK;
            if (rate != RangeDecoder.LAST_RATE) values += RangeDecoder.COUNT;
            if (window >= cur) {
                // More than half of all coefficients are 0
                cdfs[cdf] = RangeDecoder.adaptDown(values, rate);
                window -= cur;
                range -= cur;
                int shift = Long.numberOfLeadingZeros(range) - 1;
                window <<= shift;
                range <<= shift;
                if ((int) window == 0) {
                    int marker = Long.numberOfTrailingZeros(window);
                    window = (window & (window - 1L)) | ((((long) ~(int) RangeDecoder.INTS.get(data, position) << 32) | RangeDecoder.MARKER) >>> (63 - marker));
                    position = Math.min(position + 4, end);
                }
                continue;
            }
            int level;
            long next = (products << RangeDecoder.CUR_1_SHIFT) & RangeDecoder.VALUE_MASK;
            if (window >= next) {
                cdfs[cdf] = RangeDecoder.adapt(values, 0x7FFFL, rate);
                window -= next;
                range = cur - next;
                level = 1;
            } else {
                cur = (products << RangeDecoder.CUR_2_SHIFT) & RangeDecoder.VALUE_MASK;
                if (window >= cur) {
                    cdfs[cdf] = RangeDecoder.adapt(values, 0x7FFFL | (0x7FFFL << 19), rate);
                    window -= cur;
                    range = next - cur;
                    level = 2;
                } else {
                    cdfs[cdf] = RangeDecoder.adapt(values, RangeDecoder.VALUES, rate);
                    range = cur;
                    level = 3;
                }
            }
            int shift = Long.numberOfLeadingZeros(range) - 1;
            window <<= shift;
            range <<= shift;
            if ((int) window == 0) {
                int marker = Long.numberOfTrailingZeros(window);
                window = (window & (window - 1L)) | ((((long) ~(int) RangeDecoder.INTS.get(data, position) << 32) | RangeDecoder.MARKER) >>> (63 - marker));
                position = Math.min(position + 4, end);
            }
            if (level == 3) {
                cdf = (rangeCdfs + rangeContext(entry, sum)) & Cdfs.INDEX_MASK;
                int symbol;
                do {
                    values = cdfs[cdf];
                    rate = (int) (values >>> 61);
                    products = RangeDecoder.multiply(values, range, RangeDecoder.MINIMUMS_4);
                    cur = (products << RangeDecoder.CUR_0_SHIFT) & RangeDecoder.VALUE_MASK;
                    if (rate != RangeDecoder.LAST_RATE) values += RangeDecoder.COUNT;
                    if (window >= cur) {
                        cdfs[cdf] = RangeDecoder.adaptDown(values, rate);
                        window -= cur;
                        range -= cur;
                        symbol = 0;
                    } else {
                        next = (products << RangeDecoder.CUR_1_SHIFT) & RangeDecoder.VALUE_MASK;
                        if (window >= next) {
                            cdfs[cdf] = RangeDecoder.adapt(values, 0x7FFFL, rate);
                            window -= next;
                            range = cur - next;
                            symbol = 1;
                        } else {
                            cur = (products << RangeDecoder.CUR_2_SHIFT) & RangeDecoder.VALUE_MASK;
                            if (window >= cur) {
                                cdfs[cdf] = RangeDecoder.adapt(values, 0x7FFFL | (0x7FFFL << 19), rate);
                                window -= cur;
                                range = next - cur;
                                symbol = 2;
                            } else {
                                cdfs[cdf] = RangeDecoder.adapt(values, RangeDecoder.VALUES, rate);
                                range = cur;
                                symbol = 3;
                            }
                        }
                    }
                    shift = Long.numberOfLeadingZeros(range) - 1;
                    window <<= shift;
                    range <<= shift;
                    if ((int) window == 0) {
                        int marker = Long.numberOfTrailingZeros(window);
                        window = (window & (window - 1L)) | ((((long) ~(int) RangeDecoder.INTS.get(data, position) << 32) | RangeDecoder.MARKER) >>> (63 - marker));
                        position = Math.min(position + 4, end);
                    }
                    level += symbol;
                } while ((symbol == 3) && (level < MAX_LEVEL));
            }
            levels[index] = encodeLevel(level);
            entries[count++] = entry;
        }
        decoder.position = position;
        decoder.range = range;
        decoder.window = window;
        return count;
    }

    /**
     * Does the same as {@link #readLevels2D}, but for all transform classes, and also if the CDFs must not change. It's slower, but rarely needed.
     */
    private int readLevels(RangeDecoder decoder, int[] scan, int first, boolean is2D, int baseCdfs, int rangeCdfs) {
        char[] levels = this.levels;
        // Sig_Ref_Diff_Offset and Mag_Ref_Offset_With_Tx_Class of the specification. The first two neighbors are the same for all classes.
        int neighbor3 = is2D ? (STRIDE + 1) : (2 * STRIDE);
        int neighbor4 = is2D ? 2 : (3 * STRIDE);
        int neighbor5 = is2D ? (2 * STRIDE) : (4 * STRIDE);
        int count = 1;
        for (int c = first; c > 0; c--) {
            int entry = scan[c];
            int index = entry & ScanTables.LEVEL_INDEX_MASK;
            int sum = levels[index + 1] + levels[index + STRIDE] + levels[index + neighbor3];
            int context = baseContext(entry, sum + levels[index + neighbor4] + levels[index + neighbor5]);
            int level = decoder.symbol(baseCdfs + context, 4);
            if (level == 0) continue;
            if (level == 3) level = readRange(decoder, rangeCdfs + rangeContext(entry, sum));
            levels[index] = encodeLevel(level);
            this.entries[count++] = entry;
        }
        return count;
    }

    /**
     * Reads the signs and the Golomb codes of all coefficients except for the first one, dequantizes them (section 7.12.3 of the specification) and writes them.
     *
     * @return The sum of the levels.
     */
    private int readSigns(RangeDecoder decoder, int count, int denominatorShift, int quantizer, byte[] matrices, int matrix, int[] output, int index) {
        char[] levels = this.levels;
        int[] entries = this.entries;
        byte[] data = decoder.data;
        int end = decoder.end;
        int position = decoder.position;
        long range = decoder.range;
        long window = decoder.window;
        int levelSum = 0;
        for (int i = count - 1; i >= 0; i--) {
            int entry = entries[i];
            int levelIndex = entry & ScanTables.LEVEL_INDEX_MASK;
            int level = levels[levelIndex] >> LEVEL_SHIFT;
            levels[levelIndex] = 0;
            int coefficient = (entry >> ScanTables.POSITION_SHIFT) & ScanTables.POSITION_MASK;
            // sign_bit without branches, because nobody can predict it: mask is -1 if the bit is 1
            long cur = ((range >>> 1) & RangeDecoder.HALF_MASK) + RangeDecoder.HALF_MINIMUM;
            window -= cur;
            long mask = window >> 63;
            window += cur & mask;
            range = (range - cur) + (((cur << 1) - range) & mask);
            int sign = (int) mask;
            int shift = Long.numberOfLeadingZeros(range) - 1;
            range <<= shift;
            window <<= shift;
            if ((int) window == 0) {
                int marker = Long.numberOfTrailingZeros(window);
                window = (window & (window - 1L)) | ((((long) ~(int) RangeDecoder.INTS.get(data, position) << 32) | RangeDecoder.MARKER) >>> (63 - marker));
                position = Math.min(position + 4, end);
            }
            if (level == MAX_LEVEL) {
                // golomb_length_bit until the first 1, afterwards as many golomb_data_bit as there were zeros
                int zeros = 0;
                int x = 0;
                do {
                    cur = ((range >>> 1) & RangeDecoder.HALF_MASK) + RangeDecoder.HALF_MINIMUM;
                    window -= cur;
                    mask = window >> 63;
                    window += cur & mask;
                    range = (range - cur) + (((cur << 1) - range) & mask);
                    int bit = (int) mask;
                    shift = Long.numberOfLeadingZeros(range) - 1;
                    range <<= shift;
                    window <<= shift;
                    if ((int) window == 0) {
                        int marker = Long.numberOfTrailingZeros(window);
                        window = (window & (window - 1L)) | ((((long) ~(int) RangeDecoder.INTS.get(data, position) << 32) | RangeDecoder.MARKER) >>> (63 - marker));
                        position = Math.min(position + 4, end);
                    }
                    if (x != 0) {
                        x = (x << 1) - bit;
                        zeros--;
                    } else if ((bit != 0) || (zeros == MAX_GOLOMB_ZEROS)) {
                        x = 1;
                    } else {
                        zeros++;
                    }
                } while ((x == 0) || (zeros > 0));
                level = (x + MAX_LEVEL - 1) & 0xFFFFF;
            }
            levelSum += level;
            int coefficientQuantizer = (matrices != null) ? (((quantizer * (matrices[matrix + coefficient] & 0xFF)) + 16) >> 5) : quantizer;
            // The product can overflow, but only its lowest 24 bits are used. Negative values can be one larger than positive ones
            int value = Math.min(((level * coefficientQuantizer) & 0xFFFFFF) >> denominatorShift, Short.MAX_VALUE - sign);
            output[index++] = (coefficient << 16) | (((value ^ sign) - sign) & 0xFFFF);
        }
        decoder.position = position;
        decoder.range = range;
        decoder.window = window;
        return levelSum;
    }

}

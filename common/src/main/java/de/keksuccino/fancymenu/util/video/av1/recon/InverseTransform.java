package de.keksuccino.fancymenu.util.video.av1.recon;

import de.keksuccino.fancymenu.util.video.av1.Av1Constants;
import de.keksuccino.fancymenu.util.video.av1.Av1Tables;
import java.util.Arrays;

/**
 * The inverse transforms of AV1 (section 7.13 of the specification) for 8-bit video. One object per thread, because it has scratch memory.<br><br>
 *
 * Most blocks have few coefficients, all of them near the top left corner. So everything here depends on the last row and column with coefficients: rows without any
 * coefficient get skipped, and the 1D transforms have shorter versions for inputs that end with zeros.<br><br>
 *
 * The specification clamps to 16 bits in the middle of the transforms. The fast code can't do that, but the sum of the absolute coefficients is an upper limit for every
 * value in there, so it shows if clamping could ever make a difference. The few blocks where it could go to {@link ClampingInverseTransform}.
 */
public final class InverseTransform {

    static final int DCT = 0;
    static final int ADST = 1;
    static final int IDENTITY = 2;
    private static final long LOW = 0xFFFFFFFFL;
    /** Larger than the sum of the row and the column of all coefficients in the largest block. */
    private static final int NO_DIAGONALS = 128;

    /** The kind of the row transform for every transform type. */
    private static final int[] HORIZONTAL = {DCT, DCT, ADST, ADST, DCT, ADST, ADST, ADST, ADST, IDENTITY, IDENTITY, DCT, IDENTITY, ADST, IDENTITY, ADST};
    /** The kind of the column transform for every transform type. */
    private static final int[] VERTICAL = {DCT, ADST, DCT, ADST, ADST, DCT, ADST, ADST, ADST, IDENTITY, DCT, IDENTITY, ADST, IDENTITY, ADST, IDENTITY};
    /** Bit masks of the transform types with FLIPADST. */
    private static final int FLIPPED_ROWS = (1 << Av1Constants.FLIPADST_DCT) | (1 << Av1Constants.FLIPADST_ADST) | (1 << Av1Constants.V_FLIPADST) | (1 << Av1Constants.FLIPADST_FLIPADST);
    private static final int FLIPPED_COLUMNS = (1 << Av1Constants.DCT_FLIPADST) | (1 << Av1Constants.ADST_FLIPADST) | (1 << Av1Constants.H_FLIPADST) | (1 << Av1Constants.FLIPADST_FLIPADST);
    /** Transform_Row_Shift */
    private static final int[] ROW_SHIFT = {0, 1, 2, 2, 2, 0, 0, 1, 1, 1, 1, 1, 1, 1, 1, 2, 2, 2, 2};
    /** The factors of the identity transforms with 12 fractional bits, by log2 of the size. */
    private static final int[] IDENTITY_SCALE = {0, 0, 5793, 8192, 11586, 16384};

    /**
     * No value inside of a DCT or ADST can get larger than the sum of the absolute inputs plus the rounding errors, which are 1046 at most for both passes together (with
     * 64x32). So this limit keeps everything below 32759, which {@link ResidualAdder} needs.
     */
    private static final int LIMIT = 31500;
    /** Identity transforms make values larger, both passes together at most by a factor of 2. */
    private static final int LIMIT_IDENTITY = LIMIT / 2;

    /** The coefficients in the order of the command stream. Always zero between two blocks. */
    private final int[] coefficients = new int[32 * 32];
    /** Input of the transforms of up to 8 rows in the format of {@link Lanes}: long {@code n} of a column has the rows {@code 2n} and {@code 2n + 1}. */
    private final long[] packed = new long[4 * 64];
    /** Output of a 1D transform. */
    private final long[] transformed = new long[4 * 64];
    /**
     * Input of the column transforms: 8 columns after each other, long {@code n} of a row has the columns {@code n} and {@code n + 4}. Blocks with a width of 4 only use two
     * longs per row, with the columns {@code n} and {@code n + 2}.
     */
    private final long[] intermediate = new long[8 * 4 * 64];
    private final int[] lossless = new int[16];
    private final ClampingInverseTransform clamping = new ClampingInverseTransform();

    /**
     * Reads the coefficients of a transform block from the command stream, transforms them and adds the result to the prediction.
     *
     * @param commands The command stream, with coefficients in the format of {@link de.keksuccino.fancymenu.util.video.av1.parse.BlockCommands}.
     * @param position Index of the first coefficient.
     * @param count Number of coefficients, at least 1.
     * @param lossless True to use the Walsh-Hadamard transform instead of {@code txType}.
     */
    public void add(int[] commands, int position, int count, int txSize, int txType, boolean lossless, byte[] pixels, int offset, int stride) {
        if (lossless) {
            InverseWalshHadamard.add(this.lossless, commands, position, count, pixels, offset, stride);
            return;
        }
        int widthLog2 = Av1Tables.TX_WIDTH_LOG2[txSize];
        int heightLog2 = Av1Tables.TX_HEIGHT_LOG2[txSize];
        int rowShift = ROW_SHIFT[txSize];
        if (txType == Av1Constants.IDTX) {
            addIdentity(commands, position, count, widthLog2, heightLog2, rowShift, pixels, offset, stride);
        } else if ((count == 1) && (txType == Av1Constants.DCT_DCT) && ((commands[position] >>> 16) == 0)) {
            int value = scaleInput((short) commands[position], widthLog2, heightLog2);
            value = (round(value * 2896, 12) + ((1 << rowShift) >> 1)) >> rowShift;
            value = round(round(value * 2896, 12), 4);
            ResidualAdder.addConstant(value, pixels, offset, stride, 1 << widthLog2, 1 << heightLog2);
        } else {
            this.addTransformed(commands, position, count, widthLog2, heightLog2, rowShift, txType, pixels, offset, stride);
        }
    }

    /** Round2 */
    static int round(int value, int bits) {
        return (value + (1 << (bits - 1))) >> bits;
    }

    /** Blocks that are twice as wide as high, or the other way around, scale their coefficients with 1 / sqrt(2). */
    static int scaleInput(int coefficient, int widthLog2, int heightLog2) {
        return (Math.abs(widthLog2 - heightLog2) == 1) ? round(coefficient * 2896, 12) : coefficient;
    }

    /** The inverse identity transforms (sections 7.13.2.11 to 7.13.2.14) for a single value. */
    static int scaleIdentity(int value, int sizeLog2) {
        return round(value * IDENTITY_SCALE[sizeLog2], 12);
    }

    /**
     * IDTX: every coefficient only changes a single pixel.
     */
    private static void addIdentity(int[] commands, int position, int count, int widthLog2, int heightLog2, int rowShift, byte[] pixels, int offset, int stride) {
        int columnMask = (1 << widthLog2) - 1;
        int rowRound = (1 << rowShift) >> 1;
        for (int n = position; n < (position + count); n++) {
            int command = commands[n];
            int value = scaleIdentity(scaleInput((short) command, widthLog2, heightLog2), widthLog2);
            value = Math.max(Short.MIN_VALUE, Math.min((value + rowRound) >> rowShift, Short.MAX_VALUE));
            value = round(scaleIdentity(value, heightLog2), 4);
            int index = command >>> 16;
            int pixel = offset + ((index >> widthLog2) * stride) + (index & columnMask);
            pixels[pixel] = (byte) Math.max(0, Math.min((pixels[pixel] & 0xFF) + value, 255));
        }
    }

    private void addTransformed(int[] commands, int position, int count, int widthLog2, int heightLog2, int rowShift, int txType, byte[] pixels, int offset, int stride) {
        int[] coefficients = this.coefficients;
        boolean scale = Math.abs(widthLog2 - heightLog2) == 1;
        int sum = 0;
        int lastIndex = 0;
        int usedBits = 0;
        for (int n = position, end = position + count; n < end; n++) {
            int command = commands[n];
            int value = (short) command;
            if (scale) value = round(value * 2896, 12);
            int index = command >>> 16;
            coefficients[index] = value;
            sum += Math.abs(value);
            lastIndex = Math.max(lastIndex, index);
            usedBits |= index;
        }
        int horizontal = HORIZONTAL[txType];
        int vertical = VERTICAL[txType];
        boolean flipRows = ((FLIPPED_ROWS >> txType) & 1) != 0;
        boolean flipColumns = ((FLIPPED_COLUMNS >> txType) & 1) != 0;
        boolean identity = (horizontal == IDENTITY) || (vertical == IDENTITY);
        int limit = identity ? LIMIT_IDENTITY : LIMIT;
        if (((widthLog2 + heightLog2) == 4) && (sum <= limit)) {
            InverseTransform4x4.add(coefficients, this.transformed, horizontal, vertical, flipRows, flipColumns, pixels, offset, stride);
            return;
        }
        // Only the first 32 columns can have coefficients
        int columnBits = Math.min(widthLog2, 5);
        int rows = (lastIndex >> columnBits) + 1;
        // Both are powers of two that are high enough for all coefficients
        int horizontalInputs = powerAbove(usedBits & ((1 << columnBits) - 1));
        int verticalInputs = powerAbove(rows - 1);
        if ((sum > limit) && (identity || (sum > (LIMIT << rowShift)) || !this.areRowsBelowLimit(rows, columnBits))) {
            Arrays.fill(coefficients, 0, rows << columnBits, 0);
            this.clamping.add(commands, position, count, widthLog2, heightLog2, rowShift, horizontal, vertical, flipRows, flipColumns, pixels, offset, stride);
        } else if ((horizontalInputs == 1) && (horizontal == DCT) && (widthLog2 > 2)) {
            this.addEqualColumns(rows, verticalInputs, widthLog2, heightLog2, rowShift, vertical, flipRows, pixels, offset, stride);
        } else {
            // The columns after the last coefficient stay empty with an identity transform
            int columns = (horizontal == IDENTITY) ? horizontalInputs : (1 << widthLog2);
            // The scan order of the 2D types goes from one diagonal to the next, so none of the coefficients is on a later one than the last coefficient
            int last = commands[position + count - 1] >>> 16;
            int diagonals = identity ? NO_DIAGONALS : ((last >> columnBits) + (last & ((1 << columnBits) - 1)) + 1);
            this.transformRows(rows, verticalInputs, widthLog2, heightLog2, rowShift, horizontal, horizontalInputs, columns, flipColumns, diagonals);
            this.transformColumns(rows, verticalInputs, widthLog2, heightLog2, vertical, columns, flipRows, pixels, offset, stride);
        }
    }

    /** The lowest power of two that is higher than the value. */
    private static int powerAbove(int value) {
        return (value == 0) ? 1 : (Integer.highestOneBit(value) << 1);
    }

    /**
     * The row transforms only add up the coefficients of one row, and the shift after them makes the values smaller. So blocks above {@link #LIMIT} still can't overflow if
     * every row is below the limit, and the sum of all rows is below it after the shift.
     */
    private boolean areRowsBelowLimit(int rows, int columnBits) {
        int highest = 0;
        for (int row = 0; row < rows; row++) {
            int sum = 0;
            for (int n = row << columnBits, end = n + (1 << columnBits); n < end; n++) sum += Math.abs(this.coefficients[n]);
            highest = Math.max(highest, sum);
        }
        return highest <= LIMIT;
    }

    /** How many inputs the transforms read. Their shortest versions have 4 inputs, or 8 for DCT64. */
    private static int readInputs(int inputs, int sizeLog2) {
        return Math.max(inputs, (sizeLog2 == 6) ? 8 : 4);
    }

    private static void transform(int kind, long[] in, int i, long[] out, int pairs, int sizeLog2, int inputs) {
        if (kind == DCT) {
            InverseDct.transform(in, i, out, 0, pairs, sizeLog2, inputs);
        } else if (kind == ADST) {
            InverseAdst.transform(in, i, out, 0, pairs, sizeLog2, inputs);
        } else {
            int scale = IDENTITY_SCALE[sizeLog2];
            for (int n = 0; n < (4 << sizeLog2); n += 4) {
                for (int pair = 0; pair < pairs; pair++) out[n + pair] = (n < (4 * inputs)) ? Lanes.round(in[i + n + pair] * scale) : 0L;
            }
        }
    }

    /**
     * Only the first column has coefficients, so all columns of the result are the same. Blocks with a width of 4 are too small to win something with this.
     */
    private void addEqualColumns(int rows, int inputs, int widthLog2, int heightLog2, int rowShift, int kind, boolean flip, byte[] pixels, int offset, int stride) {
        int[] rowPositions = Lanes.INPUT_POSITIONS[heightLog2];
        int columnBits = Math.min(widthLog2, 5);
        for (int row = 0; row < readInputs(inputs, heightLog2); row++) {
            int value = (row < rows) ? this.coefficients[row << columnBits] : 0;
            this.intermediate[rowPositions[row]] = (round(value * 2896, 12) + ((1 << rowShift) >> 1)) >> rowShift;
            if (row < rows) this.coefficients[row << columnBits] = 0;
        }
        transform(kind, this.intermediate, 0, this.transformed, 1, heightLog2, inputs);
        int height = 1 << heightLog2;
        for (int y = 0; y < height; y++) {
            int value = round((int) this.transformed[(flip ? (height - 1 - y) : y) * 4], 4);
            ResidualAdder.addToRow(value, pixels, offset + (y * stride), 1 << widthLog2);
        }
    }

    /**
     * Transforms the rows and stores the results as input of the column transforms.
     *
     * @param diagonals The sum of the row and the column of a coefficient is always lower than this.
     */
    private void transformRows(int rows, int verticalInputs, int widthLog2, int heightLog2, int rowShift, int kind, int inputs, int columns, boolean flip, int diagonals) {
        int[] rowPositions = Lanes.INPUT_POSITIONS[heightLog2];
        for (int group = 0; group < rows; group += 8) {
            int pairs = Math.min((rows - group + 1) >> 1, 4);
            // The coefficients of lower rows end earlier
            int groupInputs = Math.min(inputs, powerAbove(Math.max(0, diagonals - 1 - group)));
            for (int pair = 0; pair < pairs; pair++) this.packRows(group + (2 * pair), pair, widthLog2, readInputs(groupInputs, widthLog2));
            transform(kind, this.packed, 0, this.transformed, pairs, widthLog2, groupInputs);
            if (flip) reverse(this.transformed, pairs, 1 << widthLog2);
            for (int pair = 0; pair < pairs; pair++) {
                int row = group + (2 * pair);
                if (widthLog2 == 2) {
                    this.storeRows4(pair, rowPositions[row], rowPositions[row + 1], rowShift);
                } else {
                    this.storeRows(pair, rowPositions[row], rowPositions[row + 1], heightLog2, columns, rowShift);
                }
            }
        }
        long[] intermediate = this.intermediate;
        for (int row = (rows + 1) & ~1, end = readInputs(verticalInputs, heightLog2); row < end; row++) {
            for (int column = 0, index = rowPositions[row]; column < columns; column += 8, index += 4 << heightLog2) {
                intermediate[index] = 0L;
                intermediate[index + 1] = 0L;
                intermediate[index + 2] = 0L;
                intermediate[index + 3] = 0L;
            }
        }
    }

    /** Reverses the order of the outputs of a 1D transform, for the FLIPADST types. */
    private static void reverse(long[] transformed, int pairs, int size) {
        for (int pair = 0; pair < pairs; pair++) {
            for (int first = pair, last = pair + ((size - 1) * 4); first < last; first += 4, last -= 4) {
                long value = transformed[first];
                transformed[first] = transformed[last];
                transformed[last] = value;
            }
        }
    }

    /**
     * Moves the coefficients of two rows to the input of the row transforms.
     */
    private void packRows(int row, int pair, int widthLog2, int inputs) {
        int[] coefficients = this.coefficients;
        long[] packed = this.packed;
        int[] columnPositions = Lanes.INPUT_POSITIONS[widthLog2];
        int columnBits = Math.min(widthLog2, 5);
        int first = row << columnBits;
        int second = first + (1 << columnBits);
        for (int column = 0; column < inputs; column++) {
            packed[columnPositions[column] + pair] = coefficients[first + column] + ((long) coefficients[second + column] << 32);
            coefficients[first + column] = 0;
            coefficients[second + column] = 0;
        }
    }

    /**
     * Rounds two transformed rows and stores them as input of the column transforms, which need two columns in every long instead of two rows.
     *
     * @param target0 Where the first row belongs in the first 8 columns of {@link #intermediate}.
     * @param target1 The same for the second row.
     */
    private void storeRows(int pair, int target0, int target1, int heightLog2, int columns, int rowShift) {
        long[] transformed = this.transformed;
        long[] intermediate = this.intermediate;
        long round = Lanes.BIAS + (((1 << rowShift) >> 1) * Lanes.ONE);
        long mask = (LOW >>> rowShift) * Lanes.ONE;
        long bias = Lanes.BIAS >>> rowShift;
        int targetStep = 4 << heightLog2;
        for (int source = pair, end = pair + (4 * columns); source < end; source += 32, target0 += targetStep, target1 += targetStep) {
            long left = transformed[source] + round;
            long right = transformed[source + 16] + round;
            intermediate[target0] = ((((left & LOW) | (right << 32)) >>> rowShift) & mask) - bias;
            intermediate[target1] = ((((left >>> 32) | (right & ~LOW)) >>> rowShift) & mask) - bias;
            left = transformed[source + 4] + round;
            right = transformed[source + 20] + round;
            intermediate[target0 + 1] = ((((left & LOW) | (right << 32)) >>> rowShift) & mask) - bias;
            intermediate[target1 + 1] = ((((left >>> 32) | (right & ~LOW)) >>> rowShift) & mask) - bias;
            left = transformed[source + 8] + round;
            right = transformed[source + 24] + round;
            intermediate[target0 + 2] = ((((left & LOW) | (right << 32)) >>> rowShift) & mask) - bias;
            intermediate[target1 + 2] = ((((left >>> 32) | (right & ~LOW)) >>> rowShift) & mask) - bias;
            left = transformed[source + 12] + round;
            right = transformed[source + 28] + round;
            intermediate[target0 + 3] = ((((left & LOW) | (right << 32)) >>> rowShift) & mask) - bias;
            intermediate[target1 + 3] = ((((left >>> 32) | (right & ~LOW)) >>> rowShift) & mask) - bias;
        }
    }

    /** The same as {@link #storeRows} for blocks with a width of 4. */
    private void storeRows4(int pair, int target0, int target1, int rowShift) {
        long[] transformed = this.transformed;
        long[] intermediate = this.intermediate;
        long round = Lanes.BIAS + (((1 << rowShift) >> 1) * Lanes.ONE);
        long mask = (LOW >>> rowShift) * Lanes.ONE;
        long bias = Lanes.BIAS >>> rowShift;
        for (int n = 0, source = pair; n < 2; n++, source += 4) {
            long left = transformed[source] + round;
            long right = transformed[source + 8] + round;
            intermediate[target0 + n] = ((((left & LOW) | (right << 32)) >>> rowShift) & mask) - bias;
            intermediate[target1 + n] = ((((left >>> 32) | (right & ~LOW)) >>> rowShift) & mask) - bias;
        }
    }

    private void transformColumns(int rows, int inputs, int widthLog2, int heightLog2, int kind, int columns, boolean flip, byte[] pixels, int offset, int stride) {
        long[] transformed = this.transformed;
        // The rows after the last coefficient stay empty with an identity transform. The residual gets added in steps of 4 rows.
        int height = (kind == IDENTITY) ? ((rows + 3) & ~3) : (1 << heightLog2);
        // With only one input, all rows of the result are the same, so a single one is enough
        boolean equalRows = (inputs == 1) && (kind == DCT);
        int transformLog2 = equalRows ? 0 : heightLog2;
        if (widthLog2 == 2) {
            transform(kind, this.intermediate, 0, transformed, 2, transformLog2, inputs);
            ResidualAdder.add4(transformed, flip ? ((height - 1) * 4) : 0, equalRows ? 0 : flip ? -4 : 4, pixels, offset, stride, height);
            return;
        }
        for (int column = 0; column < columns; column += 8) {
            transform(kind, this.intermediate, column << (heightLog2 - 1), transformed, 4, transformLog2, inputs);
            if (equalRows) {
                ResidualAdder.addEqualRows8(transformed, pixels, offset + column, stride, height);
            } else {
                if (flip) reverse(transformed, 4, height);
                ResidualAdder.add8(transformed, pixels, offset + column, stride, height);
            }
        }
    }

}

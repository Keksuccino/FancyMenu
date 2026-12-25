package de.keksuccino.fancymenu.util.video.av1.recon;

/**
 * The inverse transforms of 4x4 blocks. They are so small that the calls and loops of the general code would take longer than the math, so this always transforms the whole
 * block, no matter how many coefficients it has. The values are in the format of {@link Lanes}.
 */
final class InverseTransform4x4 {

    /** Where the input of the column transforms starts in the scratch memory. It has 4 longs per row like {@link ResidualAdder#add4} needs it, but only uses two of them. */
    private static final int COLUMNS = 8;

    private InverseTransform4x4() {
    }

    /**
     * Transforms a block and adds it to the prediction.
     *
     * @param coefficients All 16 coefficients, row by row. They are zero afterwards.
     * @param lanes Scratch memory with at least 24 values.
     */
    static void add(int[] coefficients, long[] lanes, int horizontal, int vertical, boolean flipRows, boolean flipColumns, byte[] pixels, int offset, int stride) {
        for (int n = 0; n < 4; n++) {
            lanes[n] = coefficients[n] + ((long) coefficients[n + 4] << 32);
            lanes[n + 4] = coefficients[n + 8] + ((long) coefficients[n + 12] << 32);
            coefficients[n] = 0;
            coefficients[n + 4] = 0;
            coefficients[n + 8] = 0;
            coefficients[n + 12] = 0;
        }
        transform(horizontal, lanes, 0, 1);
        transform(horizontal, lanes, 4, 1);
        int flip = flipColumns ? 3 : 0;
        for (int pair = 0; pair < 2; pair++) {
            transpose(lanes[pair ^ flip], lanes[(pair + 2) ^ flip], lanes, COLUMNS + pair);
            transpose(lanes[4 + (pair ^ flip)], lanes[4 + ((pair + 2) ^ flip)], lanes, COLUMNS + 8 + pair);
        }
        transform(vertical, lanes, COLUMNS, 4);
        transform(vertical, lanes, COLUMNS + 1, 4);
        ResidualAdder.add4(lanes, flipRows ? (COLUMNS + 12) : COLUMNS, flipRows ? -4 : 4, pixels, offset, stride, 4);
    }

    /**
     * Turns two columns with two rows each into two rows with two columns each.
     */
    private static void transpose(long left, long right, long[] rows, int target) {
        // Subtracting the signed low value also gives back what it borrowed from the high one
        long leftLow = (int) left;
        long rightLow = (int) right;
        rows[target] = leftLow + (right << 32);
        rows[target + 4] = ((left - leftLow) >> 32) + (right - rightLow);
    }

    private static void transform(int kind, long[] lanes, int first, int step) {
        int second = first + step;
        int third = second + step;
        int fourth = third + step;
        long t0 = lanes[first];
        long t1 = lanes[second];
        long t2 = lanes[third];
        long t3 = lanes[fourth];
        if (kind == InverseTransform.DCT) {
            long sum = Lanes.round((t0 + t2) * 2896);
            long difference = Lanes.round((t0 - t2) * 2896);
            long odd0 = Lanes.round((t1 * 1567) - (t3 * 3784));
            long odd1 = Lanes.round((t1 * 3784) + (t3 * 1567));
            lanes[first] = sum + odd1;
            lanes[second] = difference + odd0;
            lanes[third] = difference - odd0;
            lanes[fourth] = sum - odd1;
        } else if (kind == InverseTransform.ADST) {
            long s0 = (t0 * 1321) + (t2 * 3803) + (t3 * 2482);
            long s1 = (t0 * 2482) - (t2 * 1321) - (t3 * 3803);
            long s3 = t1 * 3344;
            lanes[first] = Lanes.round(s0 + s3);
            lanes[second] = Lanes.round(s1 + s3);
            lanes[third] = Lanes.round((t0 - t2 + t3) * 3344);
            lanes[fourth] = Lanes.round(s0 + s1 - s3);
        } else {
            lanes[first] = Lanes.round(t0 * 5793);
            lanes[second] = Lanes.round(t1 * 5793);
            lanes[third] = Lanes.round(t2 * 5793);
            lanes[fourth] = Lanes.round(t3 * 5793);
        }
    }

}

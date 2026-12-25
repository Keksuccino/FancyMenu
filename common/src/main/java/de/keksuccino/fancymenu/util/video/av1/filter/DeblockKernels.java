package de.keksuccino.fancymenu.util.video.av1.filter;

/**
 * The sample filtering process of the deblocking filter (section 7.14.6 of the specification) for 8 neighbor pixels of an edge at once. It works with the rows of pixels on
 * both sides of a horizontal edge, {@link DeblockRows} and {@link DeblockColumns} load and store them.<br><br>
 *
 * Every row of 8 pixels is one long with 8 bits per pixel ("lane"). The names of the rows are the ones of the specification: p0 is the row above the edge, p1 the one above
 * p0, q0 the row below the edge and so on. The filters read and write them in an array with the rows p7 to p0 and q0 to q7, {@link #P0} and {@link #Q0} are the indexes of the
 * two rows at the edge. Sets of pixels are longs too, and have the highest bit of the lane of every pixel in the set ({@link #LANES}).<br><br>
 *
 * <b>Measuring:</b> Differences of pixels need 9 bits, so every row gets split into its even and its odd pixels with 16 bits per lane. Limits are lanes with
 * {@link #PASS} + limit. {@code limit + difference} and {@code limit - difference} both have the PASS bit exactly if the absolute difference isn't above the limit. The
 * lanes of a difference can be negative and then borrow from the next lane, but that's fine as long as the final sum of every lane isn't negative.<br><br>
 *
 * <b>Filtering:</b> All sums get calculated relative to p0 or q0, which makes them small enough for lanes with 8 bits: {@code (sum + 4) >> 3} is
 * {@code p0 + ((sum - 8 * p0 + 128 + 4) >> 3) - 16}. The value in front of the shift has to be 0 to 255 in all lanes, otherwise it destroys the lanes next to it. That's
 * true as long as the step between p0 and q0 isn't too large. The few pixels with a larger step get filtered by {@link DeblockScalarFilter}, and pixels that don't get
 * filtered are 0 in all rows while a sum is calculated.<br><br>
 *
 * The limits of all methods:
 * <ul>
 *     <li>{@code limit}: limit of the differences between neighbor rows, plus PASS.</li>
 *     <li>{@code edgeLimit}: limit of 4 * |p0 - q0| + |p1 - q1|, plus PASS. That's the same as comparing |p0 - q0| * 2 + |p1 - q1| / 2 with blimit if it's
 *     2 * blimit + 1. Pixels that never get filtered have a value that is too small for the PASS bit.</li>
 *     <li>{@code varianceLimit}: limit above which a pixel has a high edge variance (thresh), plus PASS.</li>
 * </ul>
 */
final class DeblockKernels {

    static final long LANES = 0x8080808080808080L;
    /** Number of rows in the arrays of the filters. */
    static final int ROWS = 16;
    static final int P0 = 7;
    static final int Q0 = 8;

    /** The bit of a limit that is still there after adding or subtracting a difference that isn't above the limit. */
    static final int PASS = 0x4000;
    private static final long PASS_LANES = 0x4000400040004000L;
    private static final long EVEN = 0x00FF00FF00FF00FFL;
    private static final long FLAT_LIMIT = PASS_LANES | 0x0001000100010001L;
    /** The results of the measure methods contain the set of pixels to filter, and the flat ones of them shifted to the right by this value. */
    private static final int FLAT_SHIFT = 1;

    /** The largest 4 * |p0 - q0| + |p1 - q1| that the narrow filter can calculate with lanes of 8 bits. */
    private static final int MAX_NARROW = 123;
    /** The largest |p0 - q0| that the wide filters can calculate with lanes of 8 bits. */
    private static final int MAX_STEP_8 = 39;
    private static final int MAX_STEP_14 = 15;

    private DeblockKernels() {
    }

    /**
     * The filter mask process (section 7.14.6.2) for edges with a filter size of 4.
     *
     * @return The set of pixels to filter.
     */
    static long measure4(long p1, long p0, long q0, long q1, long limit, long edgeLimit) {
        return checkEdge(p1, p0, q0, q1, limit, edgeLimit);
    }

    // The two methods below are intentionally not split into smaller ones. With more than 325 bytes of bytecode, HotSpot doesn't inline them, and that's what makes them fast:
    // as a part of larger methods they would need a lot more registers than there are, and half of the machine code would only move values from and to the stack. The branches
    // between the checks have the same purpose, every check only needs a few values.

    /**
     * The filter mask process and the flat mask process (section 7.14.6.2) for chroma edges with a filter size of 8.
     *
     * @return The set of pixels to filter, and the flat ones of them (see {@link #getFlat}).
     */
    static long measure6(long p2, long p1, long p0, long q0, long q1, long q2, long limit, long edgeLimit) {
        long even = checkEdgeLanes(p1 & EVEN, p0 & EVEN, q0 & EVEN, q1 & EVEN, limit, edgeLimit);
        long odd = checkEdgeLanes((p1 >>> 8) & EVEN, (p0 >>> 8) & EVEN, (q0 >>> 8) & EVEN, (q1 >>> 8) & EVEN, limit, edgeLimit);
        long lanes = merge(even, odd);
        if (lanes == 0L) return 0L;
        // There is no p3 and q3 for chroma, so p2 and q2 take their place
        lanes &= merge(within((p2 & EVEN) - (p1 & EVEN), limit), within(((p2 >>> 8) & EVEN) - ((p1 >>> 8) & EVEN), limit));
        if (lanes == 0L) return 0L;
        lanes &= merge(within((q2 & EVEN) - (q1 & EVEN), limit), within(((q2 >>> 8) & EVEN) - ((q1 >>> 8) & EVEN), limit));
        long flat = lanes & merge(checkFlatLanes(p2 & EVEN, p1 & EVEN, p0 & EVEN), checkFlatLanes((p2 >>> 8) & EVEN, (p1 >>> 8) & EVEN, (p0 >>> 8) & EVEN));
        if (flat != 0L) flat &= merge(checkFlatLanes(q2 & EVEN, q1 & EVEN, q0 & EVEN), checkFlatLanes((q2 >>> 8) & EVEN, (q1 >>> 8) & EVEN, (q0 >>> 8) & EVEN));
        return lanes | (flat >>> FLAT_SHIFT);
    }

    /** The same as {@link #measure6} for luma edges with a filter size of 8 or 16. */
    static long measure8(long p3, long p2, long p1, long p0, long q0, long q1, long q2, long q3, long limit, long edgeLimit) {
        long even = checkEdgeLanes(p1 & EVEN, p0 & EVEN, q0 & EVEN, q1 & EVEN, limit, edgeLimit);
        long odd = checkEdgeLanes((p1 >>> 8) & EVEN, (p0 >>> 8) & EVEN, (q0 >>> 8) & EVEN, (q1 >>> 8) & EVEN, limit, edgeLimit);
        long lanes = merge(even, odd);
        if (lanes == 0L) return 0L;
        long flat = lanes & checkFlat(p3, p2, p1, p0);
        if (flat != 0L) flat &= checkFlat(q3, q2, q1, q0);
        // Neighbor rows of flat pixels differ by 2 at most, so the other limits can't matter if all of them allow that
        if ((flat == lanes) && (((limit - 0x0002000200020002L) & PASS_LANES) == PASS_LANES)) return lanes | (flat >>> FLAT_SHIFT);
        even = within((p3 & EVEN) - (p2 & EVEN), limit) & within((p2 & EVEN) - (p1 & EVEN), limit);
        odd = within(((p3 >>> 8) & EVEN) - ((p2 >>> 8) & EVEN), limit) & within(((p2 >>> 8) & EVEN) - ((p1 >>> 8) & EVEN), limit);
        lanes &= merge(even, odd);
        if (lanes == 0L) return 0L;
        even = within((q3 & EVEN) - (q2 & EVEN), limit) & within((q2 & EVEN) - (q1 & EVEN), limit);
        odd = within(((q3 >>> 8) & EVEN) - ((q2 >>> 8) & EVEN), limit) & within(((q2 >>> 8) & EVEN) - ((q1 >>> 8) & EVEN), limit);
        lanes &= merge(even, odd);
        return lanes | ((flat & lanes) >>> FLAT_SHIFT);
    }

    /** The flat pixels in the result of {@link #measure6} or {@link #measure8}. */
    static long getFlat(long measured) {
        return (measured << FLAT_SHIFT) & LANES;
    }

    /** flatMask2 (section 7.14.6.2) for luma edges with a filter size of 16. Only valid for pixels that are flat in the result of {@link #measure8}. */
    static long measureOuter(long[] rows) {
        long p0 = rows[P0];
        long q0 = rows[Q0];
        return checkFlat(rows[P0 - 6], rows[P0 - 5], rows[P0 - 4], p0) & checkFlat(rows[Q0 + 6], rows[Q0 + 5], rows[Q0 + 4], q0);
    }

    /** The part of filterMask (section 7.14.6.2) that all filter sizes need. */
    private static long checkEdge(long p1, long p0, long q0, long q1, long limit, long edgeLimit) {
        long even = checkEdgeLanes(p1 & EVEN, p0 & EVEN, q0 & EVEN, q1 & EVEN, limit, edgeLimit);
        long odd = checkEdgeLanes((p1 >>> 8) & EVEN, (p0 >>> 8) & EVEN, (q0 >>> 8) & EVEN, (q1 >>> 8) & EVEN, limit, edgeLimit);
        return merge(even, odd);
    }

    private static long checkEdgeLanes(long p1, long p0, long q0, long q1, long limit, long edgeLimit) {
        long step = (p0 - q0) << 2;
        long outerStep = p1 - q1;
        return within(step + outerStep, edgeLimit) & within(step - outerStep, edgeLimit) & within(p1 - p0, limit) & within(q1 - q0, limit);
    }

    /** One side of flatMask and flatMask2 (section 7.14.6.2): the pixels of three rows that differ from the reference row by 1 at most. */
    private static long checkFlat(long row0, long row1, long row2, long reference) {
        long even = checkFlatLanes(row0 & EVEN, row1 & EVEN, row2 & EVEN, reference & EVEN);
        long odd = checkFlatLanes((row0 >>> 8) & EVEN, (row1 >>> 8) & EVEN, (row2 >>> 8) & EVEN, (reference >>> 8) & EVEN);
        return merge(even, odd);
    }

    private static long checkFlatLanes(long row0, long row1, long row2, long reference) {
        long high = FLAT_LIMIT + reference;
        long low = FLAT_LIMIT - reference;
        return (high - row0) & (low + row0) & (high - row1) & (low + row1) & (high - row2) & (low + row2);
    }

    /** The same for two rows. */
    private static long checkFlatLanes(long row0, long row1, long reference) {
        long high = FLAT_LIMIT + reference;
        long low = FLAT_LIMIT - reference;
        return (high - row0) & (low + row0) & (high - row1) & (low + row1);
    }

    /** hevMask (section 7.14.6.2) of the given pixels. */
    private static long findHighVariance(long p1, long p0, long q0, long q1, long varianceLimit, long lanes) {
        long even = within((p1 & EVEN) - (p0 & EVEN), varianceLimit) & within((q1 & EVEN) - (q0 & EVEN), varianceLimit);
        long odd = within(((p1 >>> 8) & EVEN) - ((p0 >>> 8) & EVEN), varianceLimit) & within(((q1 >>> 8) & EVEN) - ((q0 >>> 8) & EVEN), varianceLimit);
        return lanes & ~merge(even, odd);
    }

    private static long within(long difference, long limit) {
        return (limit + difference) & (limit - difference);
    }

    /** Combines the PASS bits of the even and the odd pixels to a set of pixels. */
    private static long merge(long even, long odd) {
        return ((even & PASS_LANES) >>> 7) | ((odd & PASS_LANES) << 1);
    }

    /** Turns a set of pixels into a mask with all bits of their lanes. */
    private static long spread(long lanes) {
        return (lanes << 1) - (lanes >>> 7);
    }

    /** If {@code edgeLimit} allows a value of 4 * |p0 - q0| + |p1 - q1| above {@code value} for any pixel. Works for values from 1 to 511. */
    private static boolean allowsAbove(long edgeLimit, int value) {
        return ((edgeLimit + ((511 - value) * 0x0001000100010001L)) & 0x0200020002000200L) != 0L;
    }

    /** If {@code edgeLimit} allows a larger |p0 - q0| than the given one. Only for flat pixels: their |p1 - q1| is at least |p0 - q0| - 2. */
    private static boolean allowsLargeStep(long edgeLimit, int maxStep) {
        return allowsAbove(edgeLimit, (5 * maxStep) + 2);
    }

    private static long findSmallSteps(long p0, long q0, int maxStep) {
        long limit = PASS_LANES + (maxStep * 0x0001000100010001L);
        return merge(within((p0 & EVEN) - (q0 & EVEN), limit), within(((p0 >>> 8) & EVEN) - ((q0 >>> 8) & EVEN), limit));
    }

    /**
     * The narrow filter process (section 7.14.6.3). Writes the rows p1 to q1 and only reads the parameters, so the array doesn't need to have these rows already.
     *
     * @param lanes The pixels to filter. All others keep their values.
     */
    static void filterNarrow(long[] rows, long p1, long p0, long q0, long q1, long lanes, long varianceLimit, long edgeLimit) {
        if (allowsAbove(edgeLimit, MAX_NARROW)) {
            // The limit of neighbor rows is one that all differences pass
            long small = lanes & checkEdge(p1, p0, q0, q1, PASS_LANES | EVEN, PASS_LANES + (MAX_NARROW * 0x0001000100010001L));
            filterSteps(rows, p1, p0, q0, q1, lanes, small, varianceLimit);
        } else {
            filterSteps(rows, p1, p0, q0, q1, lanes, lanes, varianceLimit);
        }
    }

    /** @param small The pixels to filter whose step is small enough for lanes of 8 bits. */
    private static void filterSteps(long[] rows, long p1, long p0, long q0, long q1, long lanes, long small, long varianceLimit) {
        long variance = findHighVariance(p1, p0, q0, q1, varianceLimit, lanes);
        long mask = spread(small);
        long varianceMask = spread(variance & small);
        // filter + 128, which is 5 to 251 here, so none of the clamps of the specification has an effect. It's 128 for pixels that don't get filtered, so they don't change.
        long step = (q0 & mask) - (p0 & mask);
        long filter = LANES + step + (step << 1) + ((p1 & varianceMask) - (q1 & varianceMask));
        // filter1 + 16, filter2 + 16 and Round2( filter1, 1 ) + 8
        long filter1 = ((filter + 0x0404040404040404L) >>> 3) & 0x1F1F1F1F1F1F1F1FL;
        long filter2 = ((filter + 0x0303030303030303L) >>> 3) & 0x1F1F1F1F1F1F1F1FL;
        long filter3 = ((filter1 + 0x0101010101010101L) >>> 1) & 0x1F1F1F1F1F1F1F1FL;
        // Pixels with a high edge variance keep p1 and q1
        long change = (filter3 & ~varianceMask) - (0x0808080808080808L & ~varianceMask);
        long newP1 = p1 + change;
        long newP0 = p0 + filter2 - 0x1010101010101010L;
        long newQ0 = q0 - filter1 + 0x1010101010101010L;
        long newQ1 = q1 - change;
        if (((wrapped(p1, newP1) | wrapped(p0, newP0) | wrapped(q0, newQ0) | wrapped(q1, newQ1)) & LANES) != 0L) {
            // Very dark and very bright pixels need the clamp to 0..255
            newP1 = p1;
            newP0 = p0;
            newQ0 = q0;
            newQ1 = q1;
            small = 0L;
        }
        rows[P0 - 1] = newP1;
        rows[P0] = newP0;
        rows[Q0] = newQ0;
        rows[Q0 + 1] = newQ1;
        if (small != lanes) DeblockScalarFilter.filterNarrow(rows, lanes ^ small, variance);
    }

    /**
     * Sets the highest bit of lanes that left 0..255. All changes are at most 16, so that's the case when the highest bit changed and the two highest bits are the same. Lanes
     * above a wrapped one can be wrong, because it borrowed from them, but the lowest wrapped one always gets found.
     */
    private static long wrapped(long before, long after) {
        return (before ^ after) & ~(after ^ (after << 1));
    }

    /** The wide filter process (section 7.14.6.4) for chroma, which changes 2 pixels on each side. */
    static void filterWide6(long[] rows, long lanes, long edgeLimit) {
        if (allowsLargeStep(edgeLimit, MAX_STEP_8)) lanes = filterLargeSteps(rows, lanes, 2, MAX_STEP_8);
        long mask = spread(lanes);
        long p2 = rows[P0 - 2] & mask;
        long p1 = rows[P0 - 1] & mask;
        long p0 = rows[P0] & mask;
        long q0 = rows[Q0] & mask;
        long q1 = rows[Q0 + 1] & mask;
        long q2 = rows[Q0 + 2] & mask;
        // 3 * p2 + 2 * p1 + 2 * p0 + q0, relative to p0
        long sum = p2 + ((p2 + p1) << 1) - (p0 << 2) - (p0 << 1) + q0 + 0x8484848484848484L;
        rows[P0 - 1] = average8(sum, p0) | (rows[P0 - 1] & ~mask);
        rows[P0] = average8(sum + q0 + q1 - (p2 << 1), p0) | (rows[P0] & ~mask);
        // The same for the other side
        sum = q2 + ((q2 + q1) << 1) - (q0 << 2) - (q0 << 1) + p0 + 0x8484848484848484L;
        rows[Q0 + 1] = average8(sum, q0) | (rows[Q0 + 1] & ~mask);
        rows[Q0] = average8(sum + p0 + p1 - (q2 << 1), q0) | (rows[Q0] & ~mask);
    }

    /** The wide filter process (section 7.14.6.4) for luma with a log2Size of 3, which changes 3 pixels on each side. */
    static void filterWide8(long[] rows, long lanes, long edgeLimit) {
        if (allowsLargeStep(edgeLimit, MAX_STEP_8)) lanes = filterLargeSteps(rows, lanes, 3, MAX_STEP_8);
        long mask = spread(lanes);
        long p3 = rows[P0 - 3] & mask;
        long p2 = rows[P0 - 2] & mask;
        long p1 = rows[P0 - 1] & mask;
        long p0 = rows[P0] & mask;
        long q0 = rows[Q0] & mask;
        long q1 = rows[Q0 + 1] & mask;
        long q2 = rows[Q0 + 2] & mask;
        long q3 = rows[Q0 + 3] & mask;
        // 3 * p3 + 2 * p2 + p1 + p0 + q0, relative to p0. The next sums are the previous one plus the pixels that enter the filter minus the ones that leave it.
        long sum = p3 + ((p3 + p2) << 1) + p1 + p0 - (p0 << 3) + q0 + 0x8484848484848484L;
        rows[P0 - 2] = average8(sum, p0) | (rows[P0 - 2] & ~mask);
        sum += p1 + q1 - p3 - p2;
        rows[P0 - 1] = average8(sum, p0) | (rows[P0 - 1] & ~mask);
        sum += p0 + q2 - p3 - p1;
        rows[P0] = average8(sum, p0) | (rows[P0] & ~mask);
        // The same for the other side
        sum = q3 + ((q3 + q2) << 1) + q1 + q0 - (q0 << 3) + p0 + 0x8484848484848484L;
        rows[Q0 + 2] = average8(sum, q0) | (rows[Q0 + 2] & ~mask);
        sum += q1 + p1 - q3 - q2;
        rows[Q0 + 1] = average8(sum, q0) | (rows[Q0 + 1] & ~mask);
        sum += q0 + p2 - q3 - q1;
        rows[Q0] = average8(sum, q0) | (rows[Q0] & ~mask);
    }

    /** The wide filter process (section 7.14.6.4) with a log2Size of 4, which changes 6 pixels on each side. */
    static void filterWide14(long[] rows, long lanes, long edgeLimit) {
        if (allowsLargeStep(edgeLimit, MAX_STEP_14)) lanes = filterLargeSteps(rows, lanes, 6, MAX_STEP_14);
        long mask = spread(lanes);
        long p6 = rows[P0 - 6] & mask;
        long p5 = rows[P0 - 5] & mask;
        long p4 = rows[P0 - 4] & mask;
        long p3 = rows[P0 - 3] & mask;
        long p2 = rows[P0 - 2] & mask;
        long p1 = rows[P0 - 1] & mask;
        long p0 = rows[P0] & mask;
        long q0 = rows[Q0] & mask;
        long q1 = rows[Q0 + 1] & mask;
        long q2 = rows[Q0 + 2] & mask;
        long q3 = rows[Q0 + 3] & mask;
        long q4 = rows[Q0 + 4] & mask;
        long q5 = rows[Q0 + 5] & mask;
        long q6 = rows[Q0 + 6] & mask;
        // 7 * p6 + 2 * p5 + 2 * p4 + p3 + p2 + p1 + p0 + q0, relative to p0
        long sum = (p6 << 3) - p6 + ((p5 + p4) << 1) + p3 + p2 + p1 + p0 + q0 - (p0 << 4) + 0x8888888888888888L;
        rows[P0 - 5] = average16(sum, p0) | (rows[P0 - 5] & ~mask);
        sum += p3 + q1 - (p6 << 1);
        rows[P0 - 4] = average16(sum, p0) | (rows[P0 - 4] & ~mask);
        sum += p2 + q2 - p6 - p5;
        rows[P0 - 3] = average16(sum, p0) | (rows[P0 - 3] & ~mask);
        sum += p1 + q3 - p6 - p4;
        rows[P0 - 2] = average16(sum, p0) | (rows[P0 - 2] & ~mask);
        sum += p0 + q4 - p6 - p3;
        rows[P0 - 1] = average16(sum, p0) | (rows[P0 - 1] & ~mask);
        sum += q0 + q5 - p6 - p2;
        rows[P0] = average16(sum, p0) | (rows[P0] & ~mask);
        // The same for the other side
        sum = (q6 << 3) - q6 + ((q5 + q4) << 1) + q3 + q2 + q1 + q0 + p0 - (q0 << 4) + 0x8888888888888888L;
        rows[Q0 + 5] = average16(sum, q0) | (rows[Q0 + 5] & ~mask);
        sum += q3 + p1 - (q6 << 1);
        rows[Q0 + 4] = average16(sum, q0) | (rows[Q0 + 4] & ~mask);
        sum += q2 + p2 - q6 - q5;
        rows[Q0 + 3] = average16(sum, q0) | (rows[Q0 + 3] & ~mask);
        sum += q1 + p3 - q6 - q4;
        rows[Q0 + 2] = average16(sum, q0) | (rows[Q0 + 2] & ~mask);
        sum += q0 + p4 - q6 - q3;
        rows[Q0 + 1] = average16(sum, q0) | (rows[Q0 + 1] & ~mask);
        sum += p0 + p5 - q6 - q2;
        rows[Q0] = average16(sum, q0) | (rows[Q0] & ~mask);
    }

    /**
     * Filters the pixels with a step between p0 and q0 that is too large for lanes of 8 bits.
     *
     * @param size Number of rows that the filter changes on each side of the edge.
     * @return The pixels that still have to get filtered.
     */
    private static long filterLargeSteps(long[] rows, long lanes, int size, int maxStep) {
        long small = lanes & findSmallSteps(rows[P0], rows[Q0], maxStep);
        if (small != lanes) DeblockScalarFilter.filterWide(rows, lanes ^ small, size);
        return small;
    }

    /** Pixels that don't get filtered have a sum of 0x84 and a base of 0, so their result is 0. */
    private static long average8(long sum, long base) {
        return base + ((sum >>> 3) & 0x1F1F1F1F1F1F1F1FL) - 0x1010101010101010L;
    }

    /** The same as {@link #average8} for sums with a weight of 16, where the sum of the other pixels is 0x88. */
    private static long average16(long sum, long base) {
        return base + ((sum >>> 4) & 0x0F0F0F0F0F0F0F0FL) - 0x0808080808080808L;
    }

}

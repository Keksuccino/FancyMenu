package de.keksuccino.fancymenu.util.video.av1.filter;

import static de.keksuccino.fancymenu.util.video.av1.filter.CdefLanes.*;

/**
 * The constrain function of CDEF (section 7.15.3 of the specification) for long rows of pixels:
 * {@code min(|difference|, max(0, strength - (|difference| >> shift)))} with the sign of the difference.<br><br>
 *
 * The JIT compiler turns these loops into vector instructions, like all other loops over long arrays in the CDEF classes. That only works while the loops are long enough,
 * don't get much larger than they are, use few arrays, and the same index for all of them. Even {@code array[i + 1]} or a second tap in the same loop stops it, and every
 * Java version gives up at another point. So check the machine code of Java 17, 21 and 25 on x86 and ARM after changing any of them.<br>
 * Differences are {@code neighbor - pixel + 127}, so the highest bit of a lane tells if the neighbor is higher.
 */
final class CdefTaps {

    private CdefTaps() {
    }

    /** dampingAdj of the specification. */
    static int shift(int strength, int damping) {
        return Math.max(0, damping - (31 - Integer.numberOfLeadingZeros(strength)));
    }

    /** What the loops need to know about the strength, in all lanes. */
    static long bias(int strength, int shift) {
        return ONES * (128 + strength - (255 >> shift));
    }

    /**
     * {@code target = constrain(differences) + offset}. The results are signed lanes, so the offset has to be large enough if anything else than + and - happens to them
     * afterwards.
     *
     * @param biases {@link #bias} for every long.
     */
    static void constrain(long[] differences, long[] biases, long[] target, int start, int end, int shift, long offset) {
        long shiftMask = ONES * (255 >> shift);
        for (int i = start; i < end; i++) {
            long difference = differences[i];
            long positive = (difference >>> 7) & ONES;
            // 127 in lanes with a positive difference, otherwise 128
            long side = HIGH - positive;
            // 255 - |difference|
            long inverted = (difference ^ side) - positive;
            // max(0, strength - (|difference| >> shift))
            long limit = above128(biases[i] + ((inverted >>> shift) & shiftMask));
            // The smaller one of |difference| and limit
            long result = limit - above128(limit + inverted - LOW);
            // With the sign of the difference
            target[i] = offset + side - (result ^ side);
        }
    }

    /** {@code sums += constrain(differences)}, the same as {@link #constrain} for the other taps of a sum. */
    static void add(long[] differences, long[] biases, long[] sums, int start, int end, int shift) {
        long shiftMask = ONES * (255 >> shift);
        for (int i = start; i < end; i++) {
            long difference = differences[i];
            long positive = (difference >>> 7) & ONES;
            long side = HIGH - positive;
            long inverted = (difference ^ side) - positive;
            long limit = above128(biases[i] + ((inverted >>> shift) & shiftMask));
            long result = limit - above128(limit + inverted - LOW);
            sums[i] += side - (result ^ side);
        }
    }

    /**
     * Calculates the differences between any two rows of pixels. Differences that don't fit into 8 bits become 0 or 128. That's fine, because constrain is 0 for all
     * differences above 120.
     */
    static void subtract(long[] neighbors, long[] pixels, long[] target, int start, int end) {
        for (int i = start; i < end; i++) {
            long neighbor = neighbors[i];
            long pixel = pixels[i];
            long differentHighBits = (neighbor ^ pixel) & HIGH;
            long difference = ((neighbor & LOW) + (LOW - (pixel & LOW))) ^ differentHighBits;
            // If the highest bits differ, the one of the neighbor tells the sign. The difference is too large if it has the wrong sign.
            long tooLarge = differentHighBits & (difference ^ neighbor);
            target[i] = difference | (tooLarge - (tooLarge >>> 7));
        }
    }

}

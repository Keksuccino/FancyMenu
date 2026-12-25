package de.keksuccino.fancymenu.util.video.av1.grain;

import org.jetbrains.annotations.NotNull;
import java.util.Arrays;

import static de.keksuccino.fancymenu.util.video.av1.ByteAccess.LONGS;

/**
 * The noise for every pair of an 8-bit value and a grain sample, already scaled, rounded and added to a base (section 7.18.3.5 of the specification). With it, all of that
 * takes one lookup per pixel. The index is {@code value * 256 + (sample & 255)}.
 */
final class NoiseTable {

    static final int LENGTH = 1 << 16;

    final byte[] entries = new byte[LENGTH];
    /** The scaling every value got its current entries with, -1 for none. */
    private final int[] scaling = new int[256];
    private int shift;
    private int min;
    private int max;

    NoiseTable() {
        Arrays.fill(this.scaling, -1);
    }

    /**
     * Fills the table, but skips all values that have the right entries already. Videos often change the grain only a bit from frame to frame.
     *
     * @param scaling The scaling of every value.
     * @param shift ScalingShift.
     * @param addValue True to add the value to its noise, false to add 128 instead. The same table always has to use the same.
     * @param min Smallest entry.
     * @param max Largest entry.
     */
    void update(int @NotNull [] scaling, int shift, boolean addValue, int min, int max) {
        if ((this.shift != shift) || (this.min != min) || (this.max != max)) {
            Arrays.fill(this.scaling, -1);
            this.shift = shift;
            this.min = min;
            this.max = max;
        }
        for (int value = 0; value < 256; value++) {
            if (this.scaling[value] == scaling[value]) continue;
            this.scaling[value] = scaling[value];
            int base = addValue ? value : 128;
            // Products of negative samples need a bias to fit into unsigned lanes. The positive ones would not fit together with it
            this.fill(value << 8, 0, scaling[value], base, 0);
            this.fill((value << 8) + 128, -128, scaling[value], base, 32768);
        }
    }

    /**
     * If the table has the entries for this scaling. Then another plane can use it too.
     */
    boolean matches(int @NotNull [] scaling) {
        return Arrays.equals(this.scaling, scaling);
    }

    /**
     * Writes the entries of 128 samples. One long has the products of four samples, and two of them make 8 entries.
     */
    private void fill(int position, int firstSample, int scale, int base, int bias) {
        byte[] entries = this.entries;
        int shift = this.shift;
        long even = (GrainRows.LANES * ((firstSample * scale) + bias + (1 << (shift - 1)))) + (scale * 0x0006000400020000L);
        long odd = even + (GrainRows.LANES * scale);
        long step = GrainRows.LANES * (8 * scale);
        long mask = GrainRows.LANES * (0xFFFF >> shift);
        long bases = GrainRows.LANES * base;
        long low = GrainRows.LANES * (this.min + (bias >> shift));
        long offset = GrainRows.LANES * (this.min + 255 - this.max);
        long headroom = GrainRows.LANES * (255 - this.max);
        for (int i = position; i < position + 128; i += 8) {
            long evenEntries = GrainRows.clamp(((even >>> shift) & mask) + bases, low, offset, headroom);
            long oddEntries = GrainRows.clamp(((odd >>> shift) & mask) + bases, low, offset, headroom);
            LONGS.set(entries, i, evenEntries | (oddEntries << 8));
            even += step;
            odd += step;
        }
    }

    /**
     * Looks up four entries. Every lane has the index of an entry, and gets the entry as an unsigned value.
     */
    static long lookup(byte @NotNull [] entries, long indices) {
        // The mask changes nothing, but with it the JIT compiler knows that the indices are always inside of the array
        int mask = entries.length - 1;
        long lanes = entries[(int) indices & mask] & 0xFFL;
        lanes |= (entries[(int) (indices >>> 16) & mask] & 0xFFL) << 16;
        lanes |= (entries[(int) (indices >>> 32) & mask] & 0xFFL) << 32;
        return lanes | ((entries[(int) (indices >>> 48) & mask] & 0xFFL) << 48);
    }

}

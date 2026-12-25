package de.keksuccino.fancymenu.util.video.av1.recon;

import java.util.Arrays;

/**
 * The inverse transforms with all clamping steps of the specification (sections 7.13.2 and 7.13.3), for the rare blocks with such large coefficients that the fast code of
 * {@link InverseTransform} could overflow. It works with one value after the other, but does every step for all rows or columns before the next one, so finding out what to
 * do costs less.
 */
final class ClampingInverseTransform {

    /** Cos128_Lookup */
    private static final int[] COS = {
            4096, 4095, 4091, 4085, 4076, 4065, 4052, 4036, 4017, 3996, 3973, 3948, 3920, 3889, 3857, 3822, 3784, 3745, 3703, 3659, 3612, 3564, 3513, 3461, 3406, 3349, 3290,
            3229, 3166, 3102, 3035, 2967, 2896, 2824, 2751, 2675, 2598, 2520, 2440, 2359, 2276, 2191, 2106, 2019, 1931, 1842, 1751, 1660, 1567, 1474, 1380, 1285, 1189, 1092,
            995, 897, 799, 700, 601, 501, 401, 301, 201, 101, 0
    };
    /** Distance between the values n and n + 1 of a transform in {@link #values}. */
    private static final int STEP = 64;

    /** The coefficients, and later the output of the row transforms: 64 values per row. */
    private final int[] block = new int[64 * 64];
    /** The array T of the specification for up to 64 transforms at once: value n of transform m is at n * 64 + m. */
    private final int[] values = new int[64 * STEP];
    private final int[] adstOutput = new int[16];
    /** Number of transforms at once. */
    private int transforms;

    void add(int[] commands, int position, int count, int widthLog2, int heightLog2, int rowShift, int horizontal, int vertical, boolean flipRows, boolean flipColumns, byte[] pixels, int offset, int stride) {
        int width = 1 << widthLog2;
        int height = 1 << heightLog2;
        int[] block = this.block;
        Arrays.fill(block, 0, height * 64, 0);
        int columnBits = Math.min(widthLog2, 5);
        for (int n = position; n < (position + count); n++) {
            int index = commands[n] >>> 16;
            block[((index >> columnBits) * 64) + (index & ((1 << columnBits) - 1))] = InverseTransform.scaleInput((short) commands[n], widthLog2, heightLog2);
        }
        this.transform(horizontal, widthLog2, Math.min(height, 32), 1, 64);
        for (int y = 0; y < Math.min(height, 32); y++) {
            for (int x = 0; x < width; x++) block[(y * 64) + x] = clamp((this.values[(x * STEP) + y] + ((1 << rowShift) >> 1)) >> rowShift);
        }
        this.transform(vertical, heightLog2, width, 64, 1);
        for (int y = 0; y < height; y++) {
            int row = offset + ((flipRows ? (height - 1 - y) : y) * stride);
            for (int x = 0; x < width; x++) {
                int pixel = row + (flipColumns ? (width - 1 - x) : x);
                pixels[pixel] = (byte) Math.max(0, Math.min((pixels[pixel] & 0xFF) + InverseTransform.round(this.values[(y * STEP) + x], 4), 255));
            }
        }
    }

    /**
     * Transforms rows or columns of {@link #block} and leaves the result in {@link #values}.
     *
     * @param step Distance between two inputs of a transform in the block.
     * @param transformStep Distance between two transforms in the block.
     */
    private void transform(int kind, int sizeLog2, int transforms, int step, int transformStep) {
        this.transforms = transforms;
        int size = 1 << sizeLog2;
        for (int n = 0; n < size; n++) {
            int input = n;
            if (kind == InverseTransform.DCT) {
                input = reverseBits(sizeLog2, n);
            } else if ((kind == InverseTransform.ADST) && (sizeLog2 > 2)) {
                input = ((n & 1) != 0) ? (n - 1) : (size - n - 1);
            }
            for (int m = 0; m < transforms; m++) this.values[(n * STEP) + m] = this.block[(input * step) + (m * transformStep)];
        }
        if (kind == InverseTransform.DCT) {
            this.dct(sizeLog2);
        } else if (kind == InverseTransform.ADST) {
            if (sizeLog2 == 2) this.adst4(); else this.adst(sizeLog2);
        } else {
            this.identity(sizeLog2);
        }
    }

    /** The function brev. */
    private static int reverseBits(int bits, int value) {
        return Integer.reverse(value) >>> (32 - bits);
    }

    private static int clamp(int value) {
        return Math.max(Short.MIN_VALUE, Math.min(value, Short.MAX_VALUE));
    }

    private static int cos128(int angle) {
        int half = angle & 127;
        int cos = (half <= 64) ? COS[half] : -COS[128 - half];
        return ((angle & 128) != 0) ? -cos : cos;
    }

    /** The function B. */
    private void rotate(int a, int b, int angle, boolean flip) {
        int[] values = this.values;
        int cos = cos128(angle);
        int sin = cos128(angle - 64);
        int targetX = (flip ? b : a) * STEP;
        int targetY = (flip ? a : b) * STEP;
        a *= STEP;
        b *= STEP;
        for (int m = 0; m < this.transforms; m++) {
            int x = values[a + m];
            int y = values[b + m];
            values[targetX + m] = InverseTransform.round((x * cos) - (y * sin), 12);
            values[targetY + m] = InverseTransform.round((x * sin) + (y * cos), 12);
        }
    }

    /** The function H. */
    private void add(int a, int b, boolean flip) {
        int[] values = this.values;
        int sum = (flip ? b : a) * STEP;
        int difference = (flip ? a : b) * STEP;
        for (int m = 0; m < this.transforms; m++) {
            int x = values[sum + m];
            int y = values[difference + m];
            values[sum + m] = clamp(x + y);
            values[difference + m] = clamp(x - y);
        }
    }

    /** The steps 2 to 31 of the inverse DCT process (section 7.13.2.3). */
    private void dct(int n) {
        if (n == 6) for (int i = 0; i < 16; i++) this.rotate(32 + i, 63 - i, 63 - (4 * reverseBits(4, i)), false);
        if (n >= 5) for (int i = 0; i < 8; i++) this.rotate(16 + i, 31 - i, 6 + (reverseBits(3, 7 - i) << 3), false);
        if (n == 6) for (int i = 0; i < 16; i++) this.add(32 + (i * 2), 33 + (i * 2), (i & 1) != 0);
        if (n >= 4) for (int i = 0; i < 4; i++) this.rotate(8 + i, 15 - i, 12 + (reverseBits(2, 3 - i) << 4), false);
        if (n >= 5) for (int i = 0; i < 8; i++) this.add(16 + (2 * i), 17 + (2 * i), (i & 1) != 0);
        if (n == 6) for (int i = 0; i < 8; i++) this.rotate(62 - (i >> 1) * 4 - (i & 1), 33 + ((i >> 1) * 4) + (i & 1), 60 - (16 * reverseBits(2, i >> 1)) + (64 * (i & 1)), true);
        if (n >= 3) for (int i = 0; i < 2; i++) this.rotate(4 + i, 7 - i, 56 - (32 * i), false);
        if (n >= 4) for (int i = 0; i < 4; i++) this.add(8 + (2 * i), 9 + (2 * i), (i & 1) != 0);
        if (n >= 5) for (int i = 0; i < 4; i++) this.rotate(30 - ((i >> 1) * 4) - (i & 1), 17 + ((i >> 1) * 4) + (i & 1), 24 + ((i & 1) << 6) + ((1 - (i >> 1)) << 5), true);
        if (n == 6) this.addMirrored(32, 4, 8);
        for (int i = 0; i < 2; i++) this.rotate(2 * i, (2 * i) + 1, 32 + (16 * i), i == 0);
        if (n >= 3) for (int i = 0; i < 2; i++) this.add(4 + (2 * i), 5 + (2 * i), i != 0);
        if (n >= 4) for (int i = 0; i < 2; i++) this.rotate(14 - i, 9 + i, 48 + (64 * i), true);
        if (n >= 5) this.addMirrored(16, 4, 4);
        if (n == 6) for (int i = 0; i < 8; i++) this.rotate(61 - ((i >> 2) * 8) - (i & 3), 34 + ((i >> 2) * 8) + (i & 3), 56 - ((i >> 2) * 32) + (((i & 3) >> 1) * 64), true);
        this.addMirrored(0, 4, 1);
        if (n >= 3) this.rotate(6, 5, 32, true);
        if (n >= 4) this.addMirrored(8, 4, 2);
        if (n >= 5) for (int i = 0; i < 4; i++) this.rotate(29 - i, 18 + i, 48 + ((i >> 1) * 64), true);
        if (n == 6) this.addMirrored(32, 8, 4);
        if (n >= 3) this.addMirrored(0, 8, 1);
        if (n >= 4) for (int i = 0; i < 2; i++) this.rotate(13 - i, 10 + i, 32, true);
        if (n >= 5) this.addMirrored(16, 8, 2);
        if (n == 6) for (int i = 0; i < 8; i++) this.rotate(59 - i, 36 + i, (i < 4) ? 48 : 112, true);
        if (n >= 4) this.addMirrored(0, 16, 1);
        if (n >= 5) for (int i = 0; i < 4; i++) this.rotate(27 - i, 20 + i, 32, true);
        if (n == 6) this.addMirrored(32, 16, 2);
        if (n >= 5) this.addMirrored(0, 32, 1);
        if (n == 6) for (int i = 0; i < 8; i++) this.rotate(55 - i, 40 + i, 32, true);
        if (n == 6) this.addMirrored(0, 64, 1);
    }

    /** Calls H for the first and last value of a group, then for the second and second last value, and so on. Every second group is flipped. */
    private void addMirrored(int first, int size, int groups) {
        for (int group = 0; group < groups; group++) {
            for (int i = 0; i < (size >> 1); i++) this.add(first + (group * size) + i, first + (group * size) + size - 1 - i, (group & 1) != 0);
        }
    }

    /** The inverse ADST8 and ADST16 processes (sections 7.13.2.7 and 7.13.2.8). */
    private void adst(int n) {
        int size = 1 << n;
        for (int i = 0; i < size; i += 2) this.rotate(i, i + 1, (n == 3) ? (60 - (8 * i)) : (62 - (4 * i)), true);
        for (int i = 0; i < (size >> 1); i++) this.add(i, (size >> 1) + i, false);
        if (n == 4) {
            for (int i = 0; i < 2; i++) {
                this.rotate(8 + (2 * i), 9 + (2 * i), 56 - (32 * i), true);
                this.rotate(13 + (2 * i), 12 + (2 * i), 8 + (32 * i), true);
            }
            for (int i = 0; i < 8; i++) this.add((i & 3) + ((i >> 2) * 8), 4 + (i & 3) + ((i >> 2) * 8), false);
        }
        for (int group = 0; group < size; group += 8) {
            this.rotate(group + 4, group + 5, 48, true);
            this.rotate(group + 7, group + 6, 16, true);
        }
        for (int i = 0; i < size; i += 4) {
            this.add(i, i + 2, false);
            this.add(i + 1, i + 3, false);
        }
        for (int i = 2; i < size; i += 4) this.rotate(i, i + 1, 32, true);
        this.permuteAdstOutput(n);
    }

    /** The inverse ADST output array permutation process (section 7.13.2.5). */
    private void permuteAdstOutput(int n) {
        int size = 1 << n;
        int[] copy = this.adstOutput;
        for (int m = 0; m < this.transforms; m++) {
            for (int i = 0; i < size; i++) copy[i] = this.values[(i * STEP) + m];
            for (int i = 0; i < size; i++) {
                // The bits of the index are the bits of the Gray code of i in reversed order
                int value = copy[reverseBits(n, i ^ (i >> 1))];
                this.values[(i * STEP) + m] = ((i & 1) != 0) ? -value : value;
            }
        }
    }

    /** The inverse ADST4 process (section 7.13.2.6). */
    private void adst4() {
        int[] values = this.values;
        for (int m = 0; m < this.transforms; m++) {
            int t0 = values[m];
            int t1 = values[STEP + m] * 3344;
            int t2 = values[(2 * STEP) + m];
            int t3 = values[(3 * STEP) + m];
            int s0 = (t0 * 1321) + (t2 * 3803) + (t3 * 2482);
            int s1 = (t0 * 2482) - (t2 * 1321) - (t3 * 3803);
            values[m] = InverseTransform.round(s0 + t1, 12);
            values[STEP + m] = InverseTransform.round(s1 + t1, 12);
            values[(2 * STEP) + m] = InverseTransform.round((t0 - t2 + t3) * 3344, 12);
            values[(3 * STEP) + m] = InverseTransform.round(s0 + s1 - t1, 12);
        }
    }

    private void identity(int sizeLog2) {
        for (int n = 0; n < (1 << sizeLog2); n++) {
            for (int m = 0; m < this.transforms; m++) this.values[(n * STEP) + m] = InverseTransform.scaleIdentity(this.values[(n * STEP) + m], sizeLog2);
        }
    }

}

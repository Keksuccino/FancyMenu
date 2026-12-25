package de.keksuccino.fancymenu.util.video.av1.recon;

/**
 * The inverse DCT (section 7.13.2.3 of the specification), two rows or columns at once in the format of {@link Lanes}.<br><br>
 *
 * The variables have the names of the array T in the specification after its permutation, and the rotations (B) and additions (H) happen in the same order. H never clamps
 * here, so the caller has to make sure that no value can leave the range of 16 bits. There are several versions for most sizes, because the high frequencies are zero most
 * of the time and everything that depends on them can be left out.
 */
final class InverseDct {

    private InverseDct() {
    }

    /**
     * Transforms up to four pairs of rows or columns.
     *
     * @param inputs Number of inputs that can be something else than zero, a power of two. The shortest versions always read 4 of them, or 8 for DCT64. Nothing reads the
     * inputs after that.
     */
    static void transform(long[] in, int i, long[] out, int o, int pairs, int sizeLog2, int inputs) {
        if (inputs == 1) {
            constant(in, i, out, o, pairs, sizeLog2);
            return;
        }
        switch (sizeLog2) {
            case 2 -> {
                for (int pair = 0; pair < pairs; pair++) dct4(in, i + pair, out, o + pair);
            }
            case 3 -> {
                if (inputs == 2) {
                    for (int pair = 0; pair < pairs; pair++) dct8With2(in, i + pair, out, o + pair);
                } else if (inputs == 4) {
                    for (int pair = 0; pair < pairs; pair++) dct8With4(in, i + pair, out, o + pair);
                } else {
                    for (int pair = 0; pair < pairs; pair++) dct8(in, i + pair, out, o + pair);
                }
            }
            case 4 -> {
                if (inputs == 2) {
                    for (int pair = 0; pair < pairs; pair++) dct16With2(in, i + pair, out, o + pair);
                } else if (inputs == 4) {
                    for (int pair = 0; pair < pairs; pair++) dct16With4(in, i + pair, out, o + pair);
                } else if (inputs == 8) {
                    for (int pair = 0; pair < pairs; pair++) dct16With8(in, i + pair, out, o + pair);
                } else {
                    for (int pair = 0; pair < pairs; pair++) dct16(in, i + pair, out, o + pair);
                }
            }
            case 5 -> {
                transform(in, i, out, o, pairs, 4, inputs >> 1);
                InverseDct32.addOddHalf(in, i, out, o, pairs, inputs >> 1);
            }
            default -> {
                transform(in, i, out, o, pairs, 5, inputs >> 1);
                InverseDct64.addOddHalf(in, i, out, o, pairs, inputs >> 1);
            }
        }
    }

    /** Only the first input isn't zero, so all outputs are the same. */
    private static void constant(long[] in, int i, long[] out, int o, int pairs, int sizeLog2) {
        for (int pair = 0; pair < pairs; pair++) {
            long value = Lanes.round(in[i + pair] * 2896);
            for (int n = o + pair, end = n + (4 << sizeLog2); n < end; n += 4) out[n] = value;
        }
    }

    /** DCT4 with all 4 inputs. */
    private static void dct4(long[] in, int i, long[] out, int o) {
        long x;
        long t0 = in[i];
        long t1 = in[i + 8];
        long t2 = in[i + 4];
        long t3 = in[i + 12];

        x = t0; t0 = Lanes.round((x + t1) * 2896); t1 = Lanes.round((x - t1) * 2896);
        x = t2; t2 = Lanes.round(x * 1567 - t3 * 3784); t3 = Lanes.round(x * 3784 + t3 * 1567);

        x = t0; t0 = x + t3; t3 = x - t3;
        x = t1; t1 = x + t2; t2 = x - t2;

        out[o] = t0;
        out[o + 4] = t1;
        out[o + 8] = t2;
        out[o + 12] = t3;
    }

    /** DCT8 with all 8 inputs. */
    private static void dct8(long[] in, int i, long[] out, int o) {
        long x;
        long t0 = in[i];
        long t1 = in[i + 16];
        long t2 = in[i + 8];
        long t3 = in[i + 24];
        long t4 = in[i + 4];
        long t5 = in[i + 20];
        long t6 = in[i + 12];
        long t7 = in[i + 28];

        x = t4; t4 = Lanes.round(x * 799 - t7 * 4017); t7 = Lanes.round(x * 4017 + t7 * 799);
        x = t5; t5 = Lanes.round(x * 3406 - t6 * 2276); t6 = Lanes.round(x * 2276 + t6 * 3406);
        x = t0; t0 = Lanes.round((x + t1) * 2896); t1 = Lanes.round((x - t1) * 2896);
        x = t2; t2 = Lanes.round(x * 1567 - t3 * 3784); t3 = Lanes.round(x * 3784 + t3 * 1567);

        x = t4; t4 = x + t5; t5 = x - t5;
        x = t7; t7 = x + t6; t6 = x - t6;
        x = t0; t0 = x + t3; t3 = x - t3;
        x = t1; t1 = x + t2; t2 = x - t2;

        x = t6; t6 = Lanes.round((x + t5) * 2896); t5 = Lanes.round((x - t5) * 2896);

        x = t0; t0 = x + t7; t7 = x - t7;
        x = t1; t1 = x + t6; t6 = x - t6;
        x = t2; t2 = x + t5; t5 = x - t5;
        x = t3; t3 = x + t4; t4 = x - t4;

        out[o] = t0;
        out[o + 4] = t1;
        out[o + 8] = t2;
        out[o + 12] = t3;
        out[o + 16] = t4;
        out[o + 20] = t5;
        out[o + 24] = t6;
        out[o + 28] = t7;
    }

    /** DCT8 with the first 4 inputs, the others are 0. */
    private static void dct8With4(long[] in, int i, long[] out, int o) {
        long x;
        long t0 = in[i];
        long t2 = in[i + 8];
        long t4 = in[i + 4];
        long t6 = in[i + 12];

        long t7 = Lanes.round(t4 * 4017); t4 = Lanes.round(t4 * 799);
        long t5 = Lanes.round(t6 * -2276); t6 = Lanes.round(t6 * 3406);
        t0 = Lanes.round(t0 * 2896); long t1 = t0;
        long t3 = Lanes.round(t2 * 3784); t2 = Lanes.round(t2 * 1567);

        x = t4; t4 = x + t5; t5 = x - t5;
        x = t7; t7 = x + t6; t6 = x - t6;
        x = t0; t0 = x + t3; t3 = x - t3;
        x = t1; t1 = x + t2; t2 = x - t2;

        x = t6; t6 = Lanes.round((x + t5) * 2896); t5 = Lanes.round((x - t5) * 2896);

        x = t0; t0 = x + t7; t7 = x - t7;
        x = t1; t1 = x + t6; t6 = x - t6;
        x = t2; t2 = x + t5; t5 = x - t5;
        x = t3; t3 = x + t4; t4 = x - t4;

        out[o] = t0;
        out[o + 4] = t1;
        out[o + 8] = t2;
        out[o + 12] = t3;
        out[o + 16] = t4;
        out[o + 20] = t5;
        out[o + 24] = t6;
        out[o + 28] = t7;
    }

    /** DCT8 with the first 2 inputs, the others are 0. */
    private static void dct8With2(long[] in, int i, long[] out, int o) {
        long x;
        long t0 = in[i];
        long t4 = in[i + 4];

        long t7 = Lanes.round(t4 * 4017); t4 = Lanes.round(t4 * 799);
        t0 = Lanes.round(t0 * 2896); long t1 = t0;

        long t5 = t4;
        long t6 = t7;
        long t3 = t0;
        long t2 = t1;

        x = t6; t6 = Lanes.round((x + t5) * 2896); t5 = Lanes.round((x - t5) * 2896);

        x = t0; t0 = x + t7; t7 = x - t7;
        x = t1; t1 = x + t6; t6 = x - t6;
        x = t2; t2 = x + t5; t5 = x - t5;
        x = t3; t3 = x + t4; t4 = x - t4;

        out[o] = t0;
        out[o + 4] = t1;
        out[o + 8] = t2;
        out[o + 12] = t3;
        out[o + 16] = t4;
        out[o + 20] = t5;
        out[o + 24] = t6;
        out[o + 28] = t7;
    }

    /** DCT16 with all 16 inputs. */
    private static void dct16(long[] in, int i, long[] out, int o) {
        long x;
        long t0 = in[i];
        long t1 = in[i + 32];
        long t2 = in[i + 16];
        long t3 = in[i + 48];
        long t4 = in[i + 8];
        long t5 = in[i + 40];
        long t6 = in[i + 24];
        long t7 = in[i + 56];
        long t8 = in[i + 4];
        long t9 = in[i + 36];
        long t10 = in[i + 20];
        long t11 = in[i + 52];
        long t12 = in[i + 12];
        long t13 = in[i + 44];
        long t14 = in[i + 28];
        long t15 = in[i + 60];

        x = t8; t8 = Lanes.round(x * 401 - t15 * 4076); t15 = Lanes.round(x * 4076 + t15 * 401);
        x = t9; t9 = Lanes.round(x * 3166 - t14 * 2598); t14 = Lanes.round(x * 2598 + t14 * 3166);
        x = t10; t10 = Lanes.round(x * 1931 - t13 * 3612); t13 = Lanes.round(x * 3612 + t13 * 1931);
        x = t11; t11 = Lanes.round(x * 3920 - t12 * 1189); t12 = Lanes.round(x * 1189 + t12 * 3920);
        x = t4; t4 = Lanes.round(x * 799 - t7 * 4017); t7 = Lanes.round(x * 4017 + t7 * 799);
        x = t5; t5 = Lanes.round(x * 3406 - t6 * 2276); t6 = Lanes.round(x * 2276 + t6 * 3406);

        x = t8; t8 = x + t9; t9 = x - t9;
        x = t11; t11 = x + t10; t10 = x - t10;
        x = t12; t12 = x + t13; t13 = x - t13;
        x = t15; t15 = x + t14; t14 = x - t14;

        x = t0; t0 = Lanes.round((x + t1) * 2896); t1 = Lanes.round((x - t1) * 2896);
        x = t2; t2 = Lanes.round(x * 1567 - t3 * 3784); t3 = Lanes.round(x * 3784 + t3 * 1567);

        x = t4; t4 = x + t5; t5 = x - t5;
        x = t7; t7 = x + t6; t6 = x - t6;

        x = t14; t14 = Lanes.round(x * 3784 + t9 * 1567); t9 = Lanes.round(x * 1567 - t9 * 3784);
        x = t13; t13 = Lanes.round(x * 1567 - t10 * 3784); t10 = Lanes.round(x * -3784 - t10 * 1567);

        x = t0; t0 = x + t3; t3 = x - t3;
        x = t1; t1 = x + t2; t2 = x - t2;

        x = t6; t6 = Lanes.round((x + t5) * 2896); t5 = Lanes.round((x - t5) * 2896);

        x = t8; t8 = x + t11; t11 = x - t11;
        x = t9; t9 = x + t10; t10 = x - t10;
        x = t15; t15 = x + t12; t12 = x - t12;
        x = t14; t14 = x + t13; t13 = x - t13;
        x = t0; t0 = x + t7; t7 = x - t7;
        x = t1; t1 = x + t6; t6 = x - t6;
        x = t2; t2 = x + t5; t5 = x - t5;
        x = t3; t3 = x + t4; t4 = x - t4;

        x = t13; t13 = Lanes.round((x + t10) * 2896); t10 = Lanes.round((x - t10) * 2896);
        x = t12; t12 = Lanes.round((x + t11) * 2896); t11 = Lanes.round((x - t11) * 2896);

        x = t0; t0 = x + t15; t15 = x - t15;
        x = t1; t1 = x + t14; t14 = x - t14;
        x = t2; t2 = x + t13; t13 = x - t13;
        x = t3; t3 = x + t12; t12 = x - t12;
        x = t4; t4 = x + t11; t11 = x - t11;
        x = t5; t5 = x + t10; t10 = x - t10;
        x = t6; t6 = x + t9; t9 = x - t9;
        x = t7; t7 = x + t8; t8 = x - t8;

        out[o] = t0;
        out[o + 4] = t1;
        out[o + 8] = t2;
        out[o + 12] = t3;
        out[o + 16] = t4;
        out[o + 20] = t5;
        out[o + 24] = t6;
        out[o + 28] = t7;
        out[o + 32] = t8;
        out[o + 36] = t9;
        out[o + 40] = t10;
        out[o + 44] = t11;
        out[o + 48] = t12;
        out[o + 52] = t13;
        out[o + 56] = t14;
        out[o + 60] = t15;
    }

    /** DCT16 with the first 8 inputs, the others are 0. */
    private static void dct16With8(long[] in, int i, long[] out, int o) {
        long x;
        long t0 = in[i];
        long t2 = in[i + 16];
        long t4 = in[i + 8];
        long t6 = in[i + 24];
        long t8 = in[i + 4];
        long t10 = in[i + 20];
        long t12 = in[i + 12];
        long t14 = in[i + 28];

        long t15 = Lanes.round(t8 * 4076); t8 = Lanes.round(t8 * 401);
        long t9 = Lanes.round(t14 * -2598); t14 = Lanes.round(t14 * 3166);
        long t13 = Lanes.round(t10 * 3612); t10 = Lanes.round(t10 * 1931);
        long t11 = Lanes.round(t12 * -1189); t12 = Lanes.round(t12 * 3920);
        long t7 = Lanes.round(t4 * 4017); t4 = Lanes.round(t4 * 799);
        long t5 = Lanes.round(t6 * -2276); t6 = Lanes.round(t6 * 3406);

        x = t8; t8 = x + t9; t9 = x - t9;
        x = t11; t11 = x + t10; t10 = x - t10;
        x = t12; t12 = x + t13; t13 = x - t13;
        x = t15; t15 = x + t14; t14 = x - t14;

        t0 = Lanes.round(t0 * 2896); long t1 = t0;
        long t3 = Lanes.round(t2 * 3784); t2 = Lanes.round(t2 * 1567);

        x = t4; t4 = x + t5; t5 = x - t5;
        x = t7; t7 = x + t6; t6 = x - t6;

        x = t14; t14 = Lanes.round(x * 3784 + t9 * 1567); t9 = Lanes.round(x * 1567 - t9 * 3784);
        x = t13; t13 = Lanes.round(x * 1567 - t10 * 3784); t10 = Lanes.round(x * -3784 - t10 * 1567);

        x = t0; t0 = x + t3; t3 = x - t3;
        x = t1; t1 = x + t2; t2 = x - t2;

        x = t6; t6 = Lanes.round((x + t5) * 2896); t5 = Lanes.round((x - t5) * 2896);

        x = t8; t8 = x + t11; t11 = x - t11;
        x = t9; t9 = x + t10; t10 = x - t10;
        x = t15; t15 = x + t12; t12 = x - t12;
        x = t14; t14 = x + t13; t13 = x - t13;
        x = t0; t0 = x + t7; t7 = x - t7;
        x = t1; t1 = x + t6; t6 = x - t6;
        x = t2; t2 = x + t5; t5 = x - t5;
        x = t3; t3 = x + t4; t4 = x - t4;

        x = t13; t13 = Lanes.round((x + t10) * 2896); t10 = Lanes.round((x - t10) * 2896);
        x = t12; t12 = Lanes.round((x + t11) * 2896); t11 = Lanes.round((x - t11) * 2896);

        x = t0; t0 = x + t15; t15 = x - t15;
        x = t1; t1 = x + t14; t14 = x - t14;
        x = t2; t2 = x + t13; t13 = x - t13;
        x = t3; t3 = x + t12; t12 = x - t12;
        x = t4; t4 = x + t11; t11 = x - t11;
        x = t5; t5 = x + t10; t10 = x - t10;
        x = t6; t6 = x + t9; t9 = x - t9;
        x = t7; t7 = x + t8; t8 = x - t8;

        out[o] = t0;
        out[o + 4] = t1;
        out[o + 8] = t2;
        out[o + 12] = t3;
        out[o + 16] = t4;
        out[o + 20] = t5;
        out[o + 24] = t6;
        out[o + 28] = t7;
        out[o + 32] = t8;
        out[o + 36] = t9;
        out[o + 40] = t10;
        out[o + 44] = t11;
        out[o + 48] = t12;
        out[o + 52] = t13;
        out[o + 56] = t14;
        out[o + 60] = t15;
    }

    /** DCT16 with the first 4 inputs, the others are 0. */
    private static void dct16With4(long[] in, int i, long[] out, int o) {
        long x;
        long t0 = in[i];
        long t4 = in[i + 8];
        long t8 = in[i + 4];
        long t12 = in[i + 12];

        long t15 = Lanes.round(t8 * 4076); t8 = Lanes.round(t8 * 401);
        long t11 = Lanes.round(t12 * -1189); t12 = Lanes.round(t12 * 3920);
        long t7 = Lanes.round(t4 * 4017); t4 = Lanes.round(t4 * 799);

        long t9 = t8;
        long t10 = t11;
        long t13 = t12;
        long t14 = t15;

        t0 = Lanes.round(t0 * 2896); long t1 = t0;

        long t5 = t4;
        long t6 = t7;

        x = t14; t14 = Lanes.round(x * 3784 + t9 * 1567); t9 = Lanes.round(x * 1567 - t9 * 3784);
        x = t13; t13 = Lanes.round(x * 1567 - t10 * 3784); t10 = Lanes.round(x * -3784 - t10 * 1567);

        long t3 = t0;
        long t2 = t1;

        x = t6; t6 = Lanes.round((x + t5) * 2896); t5 = Lanes.round((x - t5) * 2896);

        x = t8; t8 = x + t11; t11 = x - t11;
        x = t9; t9 = x + t10; t10 = x - t10;
        x = t15; t15 = x + t12; t12 = x - t12;
        x = t14; t14 = x + t13; t13 = x - t13;
        x = t0; t0 = x + t7; t7 = x - t7;
        x = t1; t1 = x + t6; t6 = x - t6;
        x = t2; t2 = x + t5; t5 = x - t5;
        x = t3; t3 = x + t4; t4 = x - t4;

        x = t13; t13 = Lanes.round((x + t10) * 2896); t10 = Lanes.round((x - t10) * 2896);
        x = t12; t12 = Lanes.round((x + t11) * 2896); t11 = Lanes.round((x - t11) * 2896);

        x = t0; t0 = x + t15; t15 = x - t15;
        x = t1; t1 = x + t14; t14 = x - t14;
        x = t2; t2 = x + t13; t13 = x - t13;
        x = t3; t3 = x + t12; t12 = x - t12;
        x = t4; t4 = x + t11; t11 = x - t11;
        x = t5; t5 = x + t10; t10 = x - t10;
        x = t6; t6 = x + t9; t9 = x - t9;
        x = t7; t7 = x + t8; t8 = x - t8;

        out[o] = t0;
        out[o + 4] = t1;
        out[o + 8] = t2;
        out[o + 12] = t3;
        out[o + 16] = t4;
        out[o + 20] = t5;
        out[o + 24] = t6;
        out[o + 28] = t7;
        out[o + 32] = t8;
        out[o + 36] = t9;
        out[o + 40] = t10;
        out[o + 44] = t11;
        out[o + 48] = t12;
        out[o + 52] = t13;
        out[o + 56] = t14;
        out[o + 60] = t15;
    }

    /** DCT16 with the first 2 inputs, the others are 0. */
    private static void dct16With2(long[] in, int i, long[] out, int o) {
        long x;
        long t0 = in[i];
        long t8 = in[i + 4];

        long t15 = Lanes.round(t8 * 4076); t8 = Lanes.round(t8 * 401);

        long t9 = t8;
        long t14 = t15;

        t0 = Lanes.round(t0 * 2896); long t1 = t0;
        x = t14; t14 = Lanes.round(x * 3784 + t9 * 1567); t9 = Lanes.round(x * 1567 - t9 * 3784);

        long t3 = t0;
        long t2 = t1;
        long t11 = t8;
        long t10 = t9;
        long t12 = t15;
        long t13 = t14;
        long t7 = t0;
        long t6 = t1;
        long t5 = t2;
        long t4 = t3;

        x = t13; t13 = Lanes.round((x + t10) * 2896); t10 = Lanes.round((x - t10) * 2896);
        x = t12; t12 = Lanes.round((x + t11) * 2896); t11 = Lanes.round((x - t11) * 2896);

        x = t0; t0 = x + t15; t15 = x - t15;
        x = t1; t1 = x + t14; t14 = x - t14;
        x = t2; t2 = x + t13; t13 = x - t13;
        x = t3; t3 = x + t12; t12 = x - t12;
        x = t4; t4 = x + t11; t11 = x - t11;
        x = t5; t5 = x + t10; t10 = x - t10;
        x = t6; t6 = x + t9; t9 = x - t9;
        x = t7; t7 = x + t8; t8 = x - t8;

        out[o] = t0;
        out[o + 4] = t1;
        out[o + 8] = t2;
        out[o + 12] = t3;
        out[o + 16] = t4;
        out[o + 20] = t5;
        out[o + 24] = t6;
        out[o + 28] = t7;
        out[o + 32] = t8;
        out[o + 36] = t9;
        out[o + 40] = t10;
        out[o + 44] = t11;
        out[o + 48] = t12;
        out[o + 52] = t13;
        out[o + 56] = t14;
        out[o + 60] = t15;
    }

}

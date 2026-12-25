package de.keksuccino.fancymenu.util.video.av1.recon;

/**
 * The inverse ADST (sections 7.13.2.4 to 7.13.2.9 of the specification), two rows or columns at once in the format of {@link Lanes}. {@link InverseDct} explains how the
 * code works, the same rules apply here.
 */
final class InverseAdst {

    private InverseAdst() {
    }

    /**
     * Transforms up to four pairs of rows or columns.
     *
     * @param inputs Number of inputs that can be something else than zero, a power of two. The shortest versions always read 4 of them. Nothing reads the inputs after that.
     */
    static void transform(long[] in, int i, long[] out, int o, int pairs, int sizeLog2, int inputs) {
        if (sizeLog2 == 2) {
            for (int pair = 0; pair < pairs; pair++) adst4(in, i + pair, out, o + pair);
        } else if (sizeLog2 == 3) {
            if (inputs <= 4) {
                for (int pair = 0; pair < pairs; pair++) adst8With4(in, i + pair, out, o + pair);
            } else {
                for (int pair = 0; pair < pairs; pair++) adst8(in, i + pair, out, o + pair);
            }
        } else if (inputs <= 4) {
            for (int pair = 0; pair < pairs; pair++) adst16With4(in, i + pair, out, o + pair);
        } else if (inputs == 8) {
            for (int pair = 0; pair < pairs; pair++) adst16With8(in, i + pair, out, o + pair);
        } else {
            for (int pair = 0; pair < pairs; pair++) adst16(in, i + pair, out, o + pair);
        }
    }

    private static void adst4(long[] in, int i, long[] out, int o) {
        long t0 = in[i];
        long t1 = in[i + 4] * 3344;
        long t2 = in[i + 8];
        long t3 = in[i + 12];
        long s0 = (t0 * 1321) + (t2 * 3803) + (t3 * 2482);
        long s1 = (t0 * 2482) - (t2 * 1321) - (t3 * 3803);
        out[o] = Lanes.round(s0 + t1);
        out[o + 4] = Lanes.round(s1 + t1);
        out[o + 8] = Lanes.round((t0 - t2 + t3) * 3344);
        out[o + 12] = Lanes.round(s0 + s1 - t1);
    }

    /** ADST8 with all 8 inputs. */
    private static void adst8(long[] in, int i, long[] out, int o) {
        long x;
        long t0 = in[i + 28];
        long t1 = in[i];
        long t2 = in[i + 20];
        long t3 = in[i + 8];
        long t4 = in[i + 12];
        long t5 = in[i + 16];
        long t6 = in[i + 4];
        long t7 = in[i + 24];

        x = t0; t0 = Lanes.round(x * 4076 + t1 * 401); t1 = Lanes.round(x * 401 - t1 * 4076);
        x = t2; t2 = Lanes.round(x * 3612 + t3 * 1931); t3 = Lanes.round(x * 1931 - t3 * 3612);
        x = t4; t4 = Lanes.round(x * 2598 + t5 * 3166); t5 = Lanes.round(x * 3166 - t5 * 2598);
        x = t6; t6 = Lanes.round(x * 1189 + t7 * 3920); t7 = Lanes.round(x * 3920 - t7 * 1189);

        x = t0; t0 = x + t4; t4 = x - t4;
        x = t1; t1 = x + t5; t5 = x - t5;
        x = t2; t2 = x + t6; t6 = x - t6;
        x = t3; t3 = x + t7; t7 = x - t7;

        x = t4; t4 = Lanes.round(x * 3784 + t5 * 1567); t5 = Lanes.round(x * 1567 - t5 * 3784);
        x = t7; t7 = Lanes.round(x * 1567 + t6 * 3784); t6 = Lanes.round(x * 3784 - t6 * 1567);

        x = t0; t0 = x + t2; t2 = x - t2;
        x = t4; t4 = x + t6; t6 = x - t6;
        x = t1; t1 = x + t3; t3 = x - t3;
        x = t5; t5 = x + t7; t7 = x - t7;

        x = t2; t2 = Lanes.round((x + t3) * 2896); t3 = Lanes.round((x - t3) * 2896);
        x = t6; t6 = Lanes.round((x + t7) * 2896); t7 = Lanes.round((x - t7) * 2896);

        out[o] = t0;
        out[o + 4] = -t4;
        out[o + 8] = t6;
        out[o + 12] = -t2;
        out[o + 16] = t3;
        out[o + 20] = -t7;
        out[o + 24] = t5;
        out[o + 28] = -t1;
    }

    /** ADST8 with the first 4 inputs, the others are 0. */
    private static void adst8With4(long[] in, int i, long[] out, int o) {
        long x;
        long t1 = in[i];
        long t3 = in[i + 8];
        long t4 = in[i + 12];
        long t6 = in[i + 4];

        long t0 = Lanes.round(t1 * 401); t1 = Lanes.round(t1 * -4076);
        long t2 = Lanes.round(t3 * 1931); t3 = Lanes.round(t3 * -3612);
        long t5 = Lanes.round(t4 * 3166); t4 = Lanes.round(t4 * 2598);
        long t7 = Lanes.round(t6 * 3920); t6 = Lanes.round(t6 * 1189);

        x = t0; t0 = x + t4; t4 = x - t4;
        x = t1; t1 = x + t5; t5 = x - t5;
        x = t2; t2 = x + t6; t6 = x - t6;
        x = t3; t3 = x + t7; t7 = x - t7;

        x = t4; t4 = Lanes.round(x * 3784 + t5 * 1567); t5 = Lanes.round(x * 1567 - t5 * 3784);
        x = t7; t7 = Lanes.round(x * 1567 + t6 * 3784); t6 = Lanes.round(x * 3784 - t6 * 1567);

        x = t0; t0 = x + t2; t2 = x - t2;
        x = t4; t4 = x + t6; t6 = x - t6;
        x = t1; t1 = x + t3; t3 = x - t3;
        x = t5; t5 = x + t7; t7 = x - t7;

        x = t2; t2 = Lanes.round((x + t3) * 2896); t3 = Lanes.round((x - t3) * 2896);
        x = t6; t6 = Lanes.round((x + t7) * 2896); t7 = Lanes.round((x - t7) * 2896);

        out[o] = t0;
        out[o + 4] = -t4;
        out[o + 8] = t6;
        out[o + 12] = -t2;
        out[o + 16] = t3;
        out[o + 20] = -t7;
        out[o + 24] = t5;
        out[o + 28] = -t1;
    }

    /** ADST16 with all 16 inputs. */
    private static void adst16(long[] in, int i, long[] out, int o) {
        long x;
        long t0 = in[i + 60];
        long t1 = in[i];
        long t2 = in[i + 52];
        long t3 = in[i + 8];
        long t4 = in[i + 44];
        long t5 = in[i + 16];
        long t6 = in[i + 36];
        long t7 = in[i + 24];
        long t8 = in[i + 28];
        long t9 = in[i + 32];
        long t10 = in[i + 20];
        long t11 = in[i + 40];
        long t12 = in[i + 12];
        long t13 = in[i + 48];
        long t14 = in[i + 4];
        long t15 = in[i + 56];

        x = t0; t0 = Lanes.round(x * 4091 + t1 * 201); t1 = Lanes.round(x * 201 - t1 * 4091);
        x = t2; t2 = Lanes.round(x * 3973 + t3 * 995); t3 = Lanes.round(x * 995 - t3 * 3973);
        x = t4; t4 = Lanes.round(x * 3703 + t5 * 1751); t5 = Lanes.round(x * 1751 - t5 * 3703);
        x = t6; t6 = Lanes.round(x * 3290 + t7 * 2440); t7 = Lanes.round(x * 2440 - t7 * 3290);
        x = t8; t8 = Lanes.round(x * 2751 + t9 * 3035); t9 = Lanes.round(x * 3035 - t9 * 2751);
        x = t10; t10 = Lanes.round(x * 2106 + t11 * 3513); t11 = Lanes.round(x * 3513 - t11 * 2106);
        x = t12; t12 = Lanes.round(x * 1380 + t13 * 3857); t13 = Lanes.round(x * 3857 - t13 * 1380);
        x = t14; t14 = Lanes.round(x * 601 + t15 * 4052); t15 = Lanes.round(x * 4052 - t15 * 601);

        x = t0; t0 = x + t8; t8 = x - t8;
        x = t1; t1 = x + t9; t9 = x - t9;
        x = t2; t2 = x + t10; t10 = x - t10;
        x = t3; t3 = x + t11; t11 = x - t11;
        x = t4; t4 = x + t12; t12 = x - t12;
        x = t5; t5 = x + t13; t13 = x - t13;
        x = t6; t6 = x + t14; t14 = x - t14;
        x = t7; t7 = x + t15; t15 = x - t15;

        x = t8; t8 = Lanes.round(x * 4017 + t9 * 799); t9 = Lanes.round(x * 799 - t9 * 4017);
        x = t13; t13 = Lanes.round(x * 799 + t12 * 4017); t12 = Lanes.round(x * 4017 - t12 * 799);
        x = t10; t10 = Lanes.round(x * 2276 + t11 * 3406); t11 = Lanes.round(x * 3406 - t11 * 2276);
        x = t15; t15 = Lanes.round(x * 3406 + t14 * 2276); t14 = Lanes.round(x * 2276 - t14 * 3406);

        x = t0; t0 = x + t4; t4 = x - t4;
        x = t8; t8 = x + t12; t12 = x - t12;
        x = t1; t1 = x + t5; t5 = x - t5;
        x = t9; t9 = x + t13; t13 = x - t13;
        x = t2; t2 = x + t6; t6 = x - t6;
        x = t10; t10 = x + t14; t14 = x - t14;
        x = t3; t3 = x + t7; t7 = x - t7;
        x = t11; t11 = x + t15; t15 = x - t15;

        x = t4; t4 = Lanes.round(x * 3784 + t5 * 1567); t5 = Lanes.round(x * 1567 - t5 * 3784);
        x = t12; t12 = Lanes.round(x * 3784 + t13 * 1567); t13 = Lanes.round(x * 1567 - t13 * 3784);
        x = t7; t7 = Lanes.round(x * 1567 + t6 * 3784); t6 = Lanes.round(x * 3784 - t6 * 1567);
        x = t15; t15 = Lanes.round(x * 1567 + t14 * 3784); t14 = Lanes.round(x * 3784 - t14 * 1567);

        x = t0; t0 = x + t2; t2 = x - t2;
        x = t4; t4 = x + t6; t6 = x - t6;
        x = t8; t8 = x + t10; t10 = x - t10;
        x = t12; t12 = x + t14; t14 = x - t14;
        x = t1; t1 = x + t3; t3 = x - t3;
        x = t5; t5 = x + t7; t7 = x - t7;
        x = t9; t9 = x + t11; t11 = x - t11;
        x = t13; t13 = x + t15; t15 = x - t15;

        x = t2; t2 = Lanes.round((x + t3) * 2896); t3 = Lanes.round((x - t3) * 2896);
        x = t6; t6 = Lanes.round((x + t7) * 2896); t7 = Lanes.round((x - t7) * 2896);
        x = t10; t10 = Lanes.round((x + t11) * 2896); t11 = Lanes.round((x - t11) * 2896);
        x = t14; t14 = Lanes.round((x + t15) * 2896); t15 = Lanes.round((x - t15) * 2896);

        out[o] = t0;
        out[o + 4] = -t8;
        out[o + 8] = t12;
        out[o + 12] = -t4;
        out[o + 16] = t6;
        out[o + 20] = -t14;
        out[o + 24] = t10;
        out[o + 28] = -t2;
        out[o + 32] = t3;
        out[o + 36] = -t11;
        out[o + 40] = t15;
        out[o + 44] = -t7;
        out[o + 48] = t5;
        out[o + 52] = -t13;
        out[o + 56] = t9;
        out[o + 60] = -t1;
    }

    /** ADST16 with the first 8 inputs, the others are 0. */
    private static void adst16With8(long[] in, int i, long[] out, int o) {
        long x;
        long t1 = in[i];
        long t3 = in[i + 8];
        long t5 = in[i + 16];
        long t7 = in[i + 24];
        long t8 = in[i + 28];
        long t10 = in[i + 20];
        long t12 = in[i + 12];
        long t14 = in[i + 4];

        long t0 = Lanes.round(t1 * 201); t1 = Lanes.round(t1 * -4091);
        long t2 = Lanes.round(t3 * 995); t3 = Lanes.round(t3 * -3973);
        long t4 = Lanes.round(t5 * 1751); t5 = Lanes.round(t5 * -3703);
        long t6 = Lanes.round(t7 * 2440); t7 = Lanes.round(t7 * -3290);
        long t9 = Lanes.round(t8 * 3035); t8 = Lanes.round(t8 * 2751);
        long t11 = Lanes.round(t10 * 3513); t10 = Lanes.round(t10 * 2106);
        long t13 = Lanes.round(t12 * 3857); t12 = Lanes.round(t12 * 1380);
        long t15 = Lanes.round(t14 * 4052); t14 = Lanes.round(t14 * 601);

        x = t0; t0 = x + t8; t8 = x - t8;
        x = t1; t1 = x + t9; t9 = x - t9;
        x = t2; t2 = x + t10; t10 = x - t10;
        x = t3; t3 = x + t11; t11 = x - t11;
        x = t4; t4 = x + t12; t12 = x - t12;
        x = t5; t5 = x + t13; t13 = x - t13;
        x = t6; t6 = x + t14; t14 = x - t14;
        x = t7; t7 = x + t15; t15 = x - t15;

        x = t8; t8 = Lanes.round(x * 4017 + t9 * 799); t9 = Lanes.round(x * 799 - t9 * 4017);
        x = t13; t13 = Lanes.round(x * 799 + t12 * 4017); t12 = Lanes.round(x * 4017 - t12 * 799);
        x = t10; t10 = Lanes.round(x * 2276 + t11 * 3406); t11 = Lanes.round(x * 3406 - t11 * 2276);
        x = t15; t15 = Lanes.round(x * 3406 + t14 * 2276); t14 = Lanes.round(x * 2276 - t14 * 3406);

        x = t0; t0 = x + t4; t4 = x - t4;
        x = t8; t8 = x + t12; t12 = x - t12;
        x = t1; t1 = x + t5; t5 = x - t5;
        x = t9; t9 = x + t13; t13 = x - t13;
        x = t2; t2 = x + t6; t6 = x - t6;
        x = t10; t10 = x + t14; t14 = x - t14;
        x = t3; t3 = x + t7; t7 = x - t7;
        x = t11; t11 = x + t15; t15 = x - t15;

        x = t4; t4 = Lanes.round(x * 3784 + t5 * 1567); t5 = Lanes.round(x * 1567 - t5 * 3784);
        x = t12; t12 = Lanes.round(x * 3784 + t13 * 1567); t13 = Lanes.round(x * 1567 - t13 * 3784);
        x = t7; t7 = Lanes.round(x * 1567 + t6 * 3784); t6 = Lanes.round(x * 3784 - t6 * 1567);
        x = t15; t15 = Lanes.round(x * 1567 + t14 * 3784); t14 = Lanes.round(x * 3784 - t14 * 1567);

        x = t0; t0 = x + t2; t2 = x - t2;
        x = t4; t4 = x + t6; t6 = x - t6;
        x = t8; t8 = x + t10; t10 = x - t10;
        x = t12; t12 = x + t14; t14 = x - t14;
        x = t1; t1 = x + t3; t3 = x - t3;
        x = t5; t5 = x + t7; t7 = x - t7;
        x = t9; t9 = x + t11; t11 = x - t11;
        x = t13; t13 = x + t15; t15 = x - t15;

        x = t2; t2 = Lanes.round((x + t3) * 2896); t3 = Lanes.round((x - t3) * 2896);
        x = t6; t6 = Lanes.round((x + t7) * 2896); t7 = Lanes.round((x - t7) * 2896);
        x = t10; t10 = Lanes.round((x + t11) * 2896); t11 = Lanes.round((x - t11) * 2896);
        x = t14; t14 = Lanes.round((x + t15) * 2896); t15 = Lanes.round((x - t15) * 2896);

        out[o] = t0;
        out[o + 4] = -t8;
        out[o + 8] = t12;
        out[o + 12] = -t4;
        out[o + 16] = t6;
        out[o + 20] = -t14;
        out[o + 24] = t10;
        out[o + 28] = -t2;
        out[o + 32] = t3;
        out[o + 36] = -t11;
        out[o + 40] = t15;
        out[o + 44] = -t7;
        out[o + 48] = t5;
        out[o + 52] = -t13;
        out[o + 56] = t9;
        out[o + 60] = -t1;
    }

    /** ADST16 with the first 4 inputs, the others are 0. */
    private static void adst16With4(long[] in, int i, long[] out, int o) {
        long x;
        long t1 = in[i];
        long t3 = in[i + 8];
        long t12 = in[i + 12];
        long t14 = in[i + 4];

        long t0 = Lanes.round(t1 * 201); t1 = Lanes.round(t1 * -4091);
        long t2 = Lanes.round(t3 * 995); t3 = Lanes.round(t3 * -3973);
        long t13 = Lanes.round(t12 * 3857); t12 = Lanes.round(t12 * 1380);
        long t15 = Lanes.round(t14 * 4052); t14 = Lanes.round(t14 * 601);

        long t8 = t0;
        long t9 = t1;
        long t10 = t2;
        long t11 = t3;
        long t4 = t12; t12 = -t12;
        long t5 = t13; t13 = -t13;
        long t6 = t14; t14 = -t14;
        long t7 = t15; t15 = -t15;

        x = t8; t8 = Lanes.round(x * 4017 + t9 * 799); t9 = Lanes.round(x * 799 - t9 * 4017);
        x = t13; t13 = Lanes.round(x * 799 + t12 * 4017); t12 = Lanes.round(x * 4017 - t12 * 799);
        x = t10; t10 = Lanes.round(x * 2276 + t11 * 3406); t11 = Lanes.round(x * 3406 - t11 * 2276);
        x = t15; t15 = Lanes.round(x * 3406 + t14 * 2276); t14 = Lanes.round(x * 2276 - t14 * 3406);

        x = t0; t0 = x + t4; t4 = x - t4;
        x = t8; t8 = x + t12; t12 = x - t12;
        x = t1; t1 = x + t5; t5 = x - t5;
        x = t9; t9 = x + t13; t13 = x - t13;
        x = t2; t2 = x + t6; t6 = x - t6;
        x = t10; t10 = x + t14; t14 = x - t14;
        x = t3; t3 = x + t7; t7 = x - t7;
        x = t11; t11 = x + t15; t15 = x - t15;

        x = t4; t4 = Lanes.round(x * 3784 + t5 * 1567); t5 = Lanes.round(x * 1567 - t5 * 3784);
        x = t12; t12 = Lanes.round(x * 3784 + t13 * 1567); t13 = Lanes.round(x * 1567 - t13 * 3784);
        x = t7; t7 = Lanes.round(x * 1567 + t6 * 3784); t6 = Lanes.round(x * 3784 - t6 * 1567);
        x = t15; t15 = Lanes.round(x * 1567 + t14 * 3784); t14 = Lanes.round(x * 3784 - t14 * 1567);

        x = t0; t0 = x + t2; t2 = x - t2;
        x = t4; t4 = x + t6; t6 = x - t6;
        x = t8; t8 = x + t10; t10 = x - t10;
        x = t12; t12 = x + t14; t14 = x - t14;
        x = t1; t1 = x + t3; t3 = x - t3;
        x = t5; t5 = x + t7; t7 = x - t7;
        x = t9; t9 = x + t11; t11 = x - t11;
        x = t13; t13 = x + t15; t15 = x - t15;

        x = t2; t2 = Lanes.round((x + t3) * 2896); t3 = Lanes.round((x - t3) * 2896);
        x = t6; t6 = Lanes.round((x + t7) * 2896); t7 = Lanes.round((x - t7) * 2896);
        x = t10; t10 = Lanes.round((x + t11) * 2896); t11 = Lanes.round((x - t11) * 2896);
        x = t14; t14 = Lanes.round((x + t15) * 2896); t15 = Lanes.round((x - t15) * 2896);

        out[o] = t0;
        out[o + 4] = -t8;
        out[o + 8] = t12;
        out[o + 12] = -t4;
        out[o + 16] = t6;
        out[o + 20] = -t14;
        out[o + 24] = t10;
        out[o + 28] = -t2;
        out[o + 32] = t3;
        out[o + 36] = -t11;
        out[o + 40] = t15;
        out[o + 44] = -t7;
        out[o + 48] = t5;
        out[o + 52] = -t13;
        out[o + 56] = t9;
        out[o + 60] = -t1;
    }

}

package de.keksuccino.fancymenu.util.video.av1.recon;

/**
 * The part of the inverse DCT32 that depends on the odd inputs. {@link InverseDct} explains how the code works.
 */
final class InverseDct32 {

    private InverseDct32() {
    }

    /**
     * Completes up to four pairs of rows or columns.
     *
     * @param out Has the DCT16 of the even inputs and gets the DCT32.
     * @param inputs Number of odd inputs that can be something else than zero, a power of two.
     */
    static void addOddHalf(long[] in, int i, long[] out, int o, int pairs, int inputs) {
        if (inputs <= 2) {
            for (int pair = 0; pair < pairs; pair++) oddWith2(in, i + pair, out, o + pair);
        } else if (inputs == 4) {
            for (int pair = 0; pair < pairs; pair++) oddWith4(in, i + pair, out, o + pair);
        } else if (inputs == 8) {
            for (int pair = 0; pair < pairs; pair++) oddWith8(in, i + pair, out, o + pair);
        } else {
            for (int pair = 0; pair < pairs; pair++) odd(in, i + pair, out, o + pair);
        }
    }

    /** The odd half with all 16 inputs. */
    private static void odd(long[] in, int i, long[] out, int o) {
        long x;
        long t16 = in[i + 64];
        long t17 = in[i + 96];
        long t18 = in[i + 80];
        long t19 = in[i + 112];
        long t20 = in[i + 72];
        long t21 = in[i + 104];
        long t22 = in[i + 88];
        long t23 = in[i + 120];
        long t24 = in[i + 68];
        long t25 = in[i + 100];
        long t26 = in[i + 84];
        long t27 = in[i + 116];
        long t28 = in[i + 76];
        long t29 = in[i + 108];
        long t30 = in[i + 92];
        long t31 = in[i + 124];

        x = t16; t16 = Lanes.round(x * 201 - t31 * 4091); t31 = Lanes.round(x * 4091 + t31 * 201);
        x = t17; t17 = Lanes.round(x * 3035 - t30 * 2751); t30 = Lanes.round(x * 2751 + t30 * 3035);
        x = t18; t18 = Lanes.round(x * 1751 - t29 * 3703); t29 = Lanes.round(x * 3703 + t29 * 1751);
        x = t19; t19 = Lanes.round(x * 3857 - t28 * 1380); t28 = Lanes.round(x * 1380 + t28 * 3857);
        x = t20; t20 = Lanes.round(x * 995 - t27 * 3973); t27 = Lanes.round(x * 3973 + t27 * 995);
        x = t21; t21 = Lanes.round(x * 3513 - t26 * 2106); t26 = Lanes.round(x * 2106 + t26 * 3513);
        x = t22; t22 = Lanes.round(x * 2440 - t25 * 3290); t25 = Lanes.round(x * 3290 + t25 * 2440);
        x = t23; t23 = Lanes.round(x * 4052 - t24 * 601); t24 = Lanes.round(x * 601 + t24 * 4052);

        x = t16; t16 = x + t17; t17 = x - t17;
        x = t19; t19 = x + t18; t18 = x - t18;
        x = t20; t20 = x + t21; t21 = x - t21;
        x = t23; t23 = x + t22; t22 = x - t22;
        x = t24; t24 = x + t25; t25 = x - t25;
        x = t27; t27 = x + t26; t26 = x - t26;
        x = t28; t28 = x + t29; t29 = x - t29;
        x = t31; t31 = x + t30; t30 = x - t30;

        x = t30; t30 = Lanes.round(x * 4017 + t17 * 799); t17 = Lanes.round(x * 799 - t17 * 4017);
        x = t29; t29 = Lanes.round(x * 799 - t18 * 4017); t18 = Lanes.round(x * -4017 - t18 * 799);
        x = t26; t26 = Lanes.round(x * 2276 + t21 * 3406); t21 = Lanes.round(x * 3406 - t21 * 2276);
        x = t25; t25 = Lanes.round(x * 3406 - t22 * 2276); t22 = Lanes.round(x * -2276 - t22 * 3406);

        x = t16; t16 = x + t19; t19 = x - t19;
        x = t17; t17 = x + t18; t18 = x - t18;
        x = t23; t23 = x + t20; t20 = x - t20;
        x = t22; t22 = x + t21; t21 = x - t21;
        x = t24; t24 = x + t27; t27 = x - t27;
        x = t25; t25 = x + t26; t26 = x - t26;
        x = t31; t31 = x + t28; t28 = x - t28;
        x = t30; t30 = x + t29; t29 = x - t29;

        x = t29; t29 = Lanes.round(x * 3784 + t18 * 1567); t18 = Lanes.round(x * 1567 - t18 * 3784);
        x = t28; t28 = Lanes.round(x * 3784 + t19 * 1567); t19 = Lanes.round(x * 1567 - t19 * 3784);
        x = t27; t27 = Lanes.round(x * 1567 - t20 * 3784); t20 = Lanes.round(x * -3784 - t20 * 1567);
        x = t26; t26 = Lanes.round(x * 1567 - t21 * 3784); t21 = Lanes.round(x * -3784 - t21 * 1567);

        x = t16; t16 = x + t23; t23 = x - t23;
        x = t17; t17 = x + t22; t22 = x - t22;
        x = t18; t18 = x + t21; t21 = x - t21;
        x = t19; t19 = x + t20; t20 = x - t20;
        x = t31; t31 = x + t24; t24 = x - t24;
        x = t30; t30 = x + t25; t25 = x - t25;
        x = t29; t29 = x + t26; t26 = x - t26;
        x = t28; t28 = x + t27; t27 = x - t27;

        x = t27; t27 = Lanes.round((x + t20) * 2896); t20 = Lanes.round((x - t20) * 2896);
        x = t26; t26 = Lanes.round((x + t21) * 2896); t21 = Lanes.round((x - t21) * 2896);
        x = t25; t25 = Lanes.round((x + t22) * 2896); t22 = Lanes.round((x - t22) * 2896);
        x = t24; t24 = Lanes.round((x + t23) * 2896); t23 = Lanes.round((x - t23) * 2896);

        x = out[o]; out[o] = x + t31; out[o + 124] = x - t31;
        x = out[o + 4]; out[o + 4] = x + t30; out[o + 120] = x - t30;
        x = out[o + 8]; out[o + 8] = x + t29; out[o + 116] = x - t29;
        x = out[o + 12]; out[o + 12] = x + t28; out[o + 112] = x - t28;
        x = out[o + 16]; out[o + 16] = x + t27; out[o + 108] = x - t27;
        x = out[o + 20]; out[o + 20] = x + t26; out[o + 104] = x - t26;
        x = out[o + 24]; out[o + 24] = x + t25; out[o + 100] = x - t25;
        x = out[o + 28]; out[o + 28] = x + t24; out[o + 96] = x - t24;
        x = out[o + 32]; out[o + 32] = x + t23; out[o + 92] = x - t23;
        x = out[o + 36]; out[o + 36] = x + t22; out[o + 88] = x - t22;
        x = out[o + 40]; out[o + 40] = x + t21; out[o + 84] = x - t21;
        x = out[o + 44]; out[o + 44] = x + t20; out[o + 80] = x - t20;
        x = out[o + 48]; out[o + 48] = x + t19; out[o + 76] = x - t19;
        x = out[o + 52]; out[o + 52] = x + t18; out[o + 72] = x - t18;
        x = out[o + 56]; out[o + 56] = x + t17; out[o + 68] = x - t17;
        x = out[o + 60]; out[o + 60] = x + t16; out[o + 64] = x - t16;
    }

    /** The odd half with its first 8 inputs, the others are 0. */
    private static void oddWith8(long[] in, int i, long[] out, int o) {
        long x;
        long t16 = in[i + 64];
        long t18 = in[i + 80];
        long t20 = in[i + 72];
        long t22 = in[i + 88];
        long t24 = in[i + 68];
        long t26 = in[i + 84];
        long t28 = in[i + 76];
        long t30 = in[i + 92];

        long t31 = Lanes.round(t16 * 4091); t16 = Lanes.round(t16 * 201);
        long t17 = Lanes.round(t30 * -2751); t30 = Lanes.round(t30 * 3035);
        long t29 = Lanes.round(t18 * 3703); t18 = Lanes.round(t18 * 1751);
        long t19 = Lanes.round(t28 * -1380); t28 = Lanes.round(t28 * 3857);
        long t27 = Lanes.round(t20 * 3973); t20 = Lanes.round(t20 * 995);
        long t21 = Lanes.round(t26 * -2106); t26 = Lanes.round(t26 * 3513);
        long t25 = Lanes.round(t22 * 3290); t22 = Lanes.round(t22 * 2440);
        long t23 = Lanes.round(t24 * -601); t24 = Lanes.round(t24 * 4052);

        x = t16; t16 = x + t17; t17 = x - t17;
        x = t19; t19 = x + t18; t18 = x - t18;
        x = t20; t20 = x + t21; t21 = x - t21;
        x = t23; t23 = x + t22; t22 = x - t22;
        x = t24; t24 = x + t25; t25 = x - t25;
        x = t27; t27 = x + t26; t26 = x - t26;
        x = t28; t28 = x + t29; t29 = x - t29;
        x = t31; t31 = x + t30; t30 = x - t30;

        x = t30; t30 = Lanes.round(x * 4017 + t17 * 799); t17 = Lanes.round(x * 799 - t17 * 4017);
        x = t29; t29 = Lanes.round(x * 799 - t18 * 4017); t18 = Lanes.round(x * -4017 - t18 * 799);
        x = t26; t26 = Lanes.round(x * 2276 + t21 * 3406); t21 = Lanes.round(x * 3406 - t21 * 2276);
        x = t25; t25 = Lanes.round(x * 3406 - t22 * 2276); t22 = Lanes.round(x * -2276 - t22 * 3406);

        x = t16; t16 = x + t19; t19 = x - t19;
        x = t17; t17 = x + t18; t18 = x - t18;
        x = t23; t23 = x + t20; t20 = x - t20;
        x = t22; t22 = x + t21; t21 = x - t21;
        x = t24; t24 = x + t27; t27 = x - t27;
        x = t25; t25 = x + t26; t26 = x - t26;
        x = t31; t31 = x + t28; t28 = x - t28;
        x = t30; t30 = x + t29; t29 = x - t29;

        x = t29; t29 = Lanes.round(x * 3784 + t18 * 1567); t18 = Lanes.round(x * 1567 - t18 * 3784);
        x = t28; t28 = Lanes.round(x * 3784 + t19 * 1567); t19 = Lanes.round(x * 1567 - t19 * 3784);
        x = t27; t27 = Lanes.round(x * 1567 - t20 * 3784); t20 = Lanes.round(x * -3784 - t20 * 1567);
        x = t26; t26 = Lanes.round(x * 1567 - t21 * 3784); t21 = Lanes.round(x * -3784 - t21 * 1567);

        x = t16; t16 = x + t23; t23 = x - t23;
        x = t17; t17 = x + t22; t22 = x - t22;
        x = t18; t18 = x + t21; t21 = x - t21;
        x = t19; t19 = x + t20; t20 = x - t20;
        x = t31; t31 = x + t24; t24 = x - t24;
        x = t30; t30 = x + t25; t25 = x - t25;
        x = t29; t29 = x + t26; t26 = x - t26;
        x = t28; t28 = x + t27; t27 = x - t27;

        x = t27; t27 = Lanes.round((x + t20) * 2896); t20 = Lanes.round((x - t20) * 2896);
        x = t26; t26 = Lanes.round((x + t21) * 2896); t21 = Lanes.round((x - t21) * 2896);
        x = t25; t25 = Lanes.round((x + t22) * 2896); t22 = Lanes.round((x - t22) * 2896);
        x = t24; t24 = Lanes.round((x + t23) * 2896); t23 = Lanes.round((x - t23) * 2896);

        x = out[o]; out[o] = x + t31; out[o + 124] = x - t31;
        x = out[o + 4]; out[o + 4] = x + t30; out[o + 120] = x - t30;
        x = out[o + 8]; out[o + 8] = x + t29; out[o + 116] = x - t29;
        x = out[o + 12]; out[o + 12] = x + t28; out[o + 112] = x - t28;
        x = out[o + 16]; out[o + 16] = x + t27; out[o + 108] = x - t27;
        x = out[o + 20]; out[o + 20] = x + t26; out[o + 104] = x - t26;
        x = out[o + 24]; out[o + 24] = x + t25; out[o + 100] = x - t25;
        x = out[o + 28]; out[o + 28] = x + t24; out[o + 96] = x - t24;
        x = out[o + 32]; out[o + 32] = x + t23; out[o + 92] = x - t23;
        x = out[o + 36]; out[o + 36] = x + t22; out[o + 88] = x - t22;
        x = out[o + 40]; out[o + 40] = x + t21; out[o + 84] = x - t21;
        x = out[o + 44]; out[o + 44] = x + t20; out[o + 80] = x - t20;
        x = out[o + 48]; out[o + 48] = x + t19; out[o + 76] = x - t19;
        x = out[o + 52]; out[o + 52] = x + t18; out[o + 72] = x - t18;
        x = out[o + 56]; out[o + 56] = x + t17; out[o + 68] = x - t17;
        x = out[o + 60]; out[o + 60] = x + t16; out[o + 64] = x - t16;
    }

    /** The odd half with its first 4 inputs, the others are 0. */
    private static void oddWith4(long[] in, int i, long[] out, int o) {
        long x;
        long t16 = in[i + 64];
        long t20 = in[i + 72];
        long t24 = in[i + 68];
        long t28 = in[i + 76];

        long t31 = Lanes.round(t16 * 4091); t16 = Lanes.round(t16 * 201);
        long t19 = Lanes.round(t28 * -1380); t28 = Lanes.round(t28 * 3857);
        long t27 = Lanes.round(t20 * 3973); t20 = Lanes.round(t20 * 995);
        long t23 = Lanes.round(t24 * -601); t24 = Lanes.round(t24 * 4052);

        long t17 = t16;
        long t18 = t19;
        long t21 = t20;
        long t22 = t23;
        long t25 = t24;
        long t26 = t27;
        long t29 = t28;
        long t30 = t31;

        x = t30; t30 = Lanes.round(x * 4017 + t17 * 799); t17 = Lanes.round(x * 799 - t17 * 4017);
        x = t29; t29 = Lanes.round(x * 799 - t18 * 4017); t18 = Lanes.round(x * -4017 - t18 * 799);
        x = t26; t26 = Lanes.round(x * 2276 + t21 * 3406); t21 = Lanes.round(x * 3406 - t21 * 2276);
        x = t25; t25 = Lanes.round(x * 3406 - t22 * 2276); t22 = Lanes.round(x * -2276 - t22 * 3406);

        x = t16; t16 = x + t19; t19 = x - t19;
        x = t17; t17 = x + t18; t18 = x - t18;
        x = t23; t23 = x + t20; t20 = x - t20;
        x = t22; t22 = x + t21; t21 = x - t21;
        x = t24; t24 = x + t27; t27 = x - t27;
        x = t25; t25 = x + t26; t26 = x - t26;
        x = t31; t31 = x + t28; t28 = x - t28;
        x = t30; t30 = x + t29; t29 = x - t29;

        x = t29; t29 = Lanes.round(x * 3784 + t18 * 1567); t18 = Lanes.round(x * 1567 - t18 * 3784);
        x = t28; t28 = Lanes.round(x * 3784 + t19 * 1567); t19 = Lanes.round(x * 1567 - t19 * 3784);
        x = t27; t27 = Lanes.round(x * 1567 - t20 * 3784); t20 = Lanes.round(x * -3784 - t20 * 1567);
        x = t26; t26 = Lanes.round(x * 1567 - t21 * 3784); t21 = Lanes.round(x * -3784 - t21 * 1567);

        x = t16; t16 = x + t23; t23 = x - t23;
        x = t17; t17 = x + t22; t22 = x - t22;
        x = t18; t18 = x + t21; t21 = x - t21;
        x = t19; t19 = x + t20; t20 = x - t20;
        x = t31; t31 = x + t24; t24 = x - t24;
        x = t30; t30 = x + t25; t25 = x - t25;
        x = t29; t29 = x + t26; t26 = x - t26;
        x = t28; t28 = x + t27; t27 = x - t27;

        x = t27; t27 = Lanes.round((x + t20) * 2896); t20 = Lanes.round((x - t20) * 2896);
        x = t26; t26 = Lanes.round((x + t21) * 2896); t21 = Lanes.round((x - t21) * 2896);
        x = t25; t25 = Lanes.round((x + t22) * 2896); t22 = Lanes.round((x - t22) * 2896);
        x = t24; t24 = Lanes.round((x + t23) * 2896); t23 = Lanes.round((x - t23) * 2896);

        x = out[o]; out[o] = x + t31; out[o + 124] = x - t31;
        x = out[o + 4]; out[o + 4] = x + t30; out[o + 120] = x - t30;
        x = out[o + 8]; out[o + 8] = x + t29; out[o + 116] = x - t29;
        x = out[o + 12]; out[o + 12] = x + t28; out[o + 112] = x - t28;
        x = out[o + 16]; out[o + 16] = x + t27; out[o + 108] = x - t27;
        x = out[o + 20]; out[o + 20] = x + t26; out[o + 104] = x - t26;
        x = out[o + 24]; out[o + 24] = x + t25; out[o + 100] = x - t25;
        x = out[o + 28]; out[o + 28] = x + t24; out[o + 96] = x - t24;
        x = out[o + 32]; out[o + 32] = x + t23; out[o + 92] = x - t23;
        x = out[o + 36]; out[o + 36] = x + t22; out[o + 88] = x - t22;
        x = out[o + 40]; out[o + 40] = x + t21; out[o + 84] = x - t21;
        x = out[o + 44]; out[o + 44] = x + t20; out[o + 80] = x - t20;
        x = out[o + 48]; out[o + 48] = x + t19; out[o + 76] = x - t19;
        x = out[o + 52]; out[o + 52] = x + t18; out[o + 72] = x - t18;
        x = out[o + 56]; out[o + 56] = x + t17; out[o + 68] = x - t17;
        x = out[o + 60]; out[o + 60] = x + t16; out[o + 64] = x - t16;
    }

    /** The odd half with its first 2 inputs, the others are 0. */
    private static void oddWith2(long[] in, int i, long[] out, int o) {
        long x;
        long t16 = in[i + 64];
        long t24 = in[i + 68];

        long t31 = Lanes.round(t16 * 4091); t16 = Lanes.round(t16 * 201);
        long t23 = Lanes.round(t24 * -601); t24 = Lanes.round(t24 * 4052);

        long t17 = t16;
        long t22 = t23;
        long t25 = t24;
        long t30 = t31;

        x = t30; t30 = Lanes.round(x * 4017 + t17 * 799); t17 = Lanes.round(x * 799 - t17 * 4017);
        x = t25; t25 = Lanes.round(x * 3406 - t22 * 2276); t22 = Lanes.round(x * -2276 - t22 * 3406);

        long t19 = t16;
        long t18 = t17;
        long t20 = t23;
        long t21 = t22;
        long t27 = t24;
        long t26 = t25;
        long t28 = t31;
        long t29 = t30;

        x = t29; t29 = Lanes.round(x * 3784 + t18 * 1567); t18 = Lanes.round(x * 1567 - t18 * 3784);
        x = t28; t28 = Lanes.round(x * 3784 + t19 * 1567); t19 = Lanes.round(x * 1567 - t19 * 3784);
        x = t27; t27 = Lanes.round(x * 1567 - t20 * 3784); t20 = Lanes.round(x * -3784 - t20 * 1567);
        x = t26; t26 = Lanes.round(x * 1567 - t21 * 3784); t21 = Lanes.round(x * -3784 - t21 * 1567);

        x = t16; t16 = x + t23; t23 = x - t23;
        x = t17; t17 = x + t22; t22 = x - t22;
        x = t18; t18 = x + t21; t21 = x - t21;
        x = t19; t19 = x + t20; t20 = x - t20;
        x = t31; t31 = x + t24; t24 = x - t24;
        x = t30; t30 = x + t25; t25 = x - t25;
        x = t29; t29 = x + t26; t26 = x - t26;
        x = t28; t28 = x + t27; t27 = x - t27;

        x = t27; t27 = Lanes.round((x + t20) * 2896); t20 = Lanes.round((x - t20) * 2896);
        x = t26; t26 = Lanes.round((x + t21) * 2896); t21 = Lanes.round((x - t21) * 2896);
        x = t25; t25 = Lanes.round((x + t22) * 2896); t22 = Lanes.round((x - t22) * 2896);
        x = t24; t24 = Lanes.round((x + t23) * 2896); t23 = Lanes.round((x - t23) * 2896);

        x = out[o]; out[o] = x + t31; out[o + 124] = x - t31;
        x = out[o + 4]; out[o + 4] = x + t30; out[o + 120] = x - t30;
        x = out[o + 8]; out[o + 8] = x + t29; out[o + 116] = x - t29;
        x = out[o + 12]; out[o + 12] = x + t28; out[o + 112] = x - t28;
        x = out[o + 16]; out[o + 16] = x + t27; out[o + 108] = x - t27;
        x = out[o + 20]; out[o + 20] = x + t26; out[o + 104] = x - t26;
        x = out[o + 24]; out[o + 24] = x + t25; out[o + 100] = x - t25;
        x = out[o + 28]; out[o + 28] = x + t24; out[o + 96] = x - t24;
        x = out[o + 32]; out[o + 32] = x + t23; out[o + 92] = x - t23;
        x = out[o + 36]; out[o + 36] = x + t22; out[o + 88] = x - t22;
        x = out[o + 40]; out[o + 40] = x + t21; out[o + 84] = x - t21;
        x = out[o + 44]; out[o + 44] = x + t20; out[o + 80] = x - t20;
        x = out[o + 48]; out[o + 48] = x + t19; out[o + 76] = x - t19;
        x = out[o + 52]; out[o + 52] = x + t18; out[o + 72] = x - t18;
        x = out[o + 56]; out[o + 56] = x + t17; out[o + 68] = x - t17;
        x = out[o + 60]; out[o + 60] = x + t16; out[o + 64] = x - t16;
    }

}

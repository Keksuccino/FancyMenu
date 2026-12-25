package de.keksuccino.fancymenu.util.video.av1.recon;

/**
 * The part of the inverse DCT64 that depends on the odd inputs. {@link InverseDct} explains how the code works. Only the first 32 inputs of a DCT64 can be something else
 * than zero, so there are 16 odd ones at most.
 */
final class InverseDct64 {

    private InverseDct64() {
    }

    /**
     * Completes up to four pairs of rows or columns.
     *
     * @param out Has the DCT32 of the even inputs and gets the DCT64.
     * @param inputs Number of odd inputs that can be something else than zero, a power of two.
     */
    static void addOddHalf(long[] in, int i, long[] out, int o, int pairs, int inputs) {
        if (inputs <= 4) {
            for (int pair = 0; pair < pairs; pair++) oddWith4(in, i + pair, out, o + pair);
        } else if (inputs == 8) {
            for (int pair = 0; pair < pairs; pair++) oddWith8(in, i + pair, out, o + pair);
        } else {
            for (int pair = 0; pair < pairs; pair++) oddWith16(in, i + pair, out, o + pair);
        }
    }

    /** The odd half with its first 16 inputs, the others are 0. */
    private static void oddWith16(long[] in, int i, long[] out, int o) {
        long x;
        long t32 = in[i + 128];
        long t34 = in[i + 160];
        long t36 = in[i + 144];
        long t38 = in[i + 176];
        long t40 = in[i + 136];
        long t42 = in[i + 168];
        long t44 = in[i + 152];
        long t46 = in[i + 184];
        long t48 = in[i + 132];
        long t50 = in[i + 164];
        long t52 = in[i + 148];
        long t54 = in[i + 180];
        long t56 = in[i + 140];
        long t58 = in[i + 172];
        long t60 = in[i + 156];
        long t62 = in[i + 188];

        long t63 = Lanes.round(t32 * 4095); t32 = Lanes.round(t32 * 101);
        long t33 = Lanes.round(t62 * -2824); t62 = Lanes.round(t62 * 2967);
        long t61 = Lanes.round(t34 * 3745); t34 = Lanes.round(t34 * 1660);
        long t35 = Lanes.round(t60 * -1474); t60 = Lanes.round(t60 * 3822);
        long t59 = Lanes.round(t36 * 3996); t36 = Lanes.round(t36 * 897);
        long t37 = Lanes.round(t58 * -2191); t58 = Lanes.round(t58 * 3461);
        long t57 = Lanes.round(t38 * 3349); t38 = Lanes.round(t38 * 2359);
        long t39 = Lanes.round(t56 * -700); t56 = Lanes.round(t56 * 4036);
        long t55 = Lanes.round(t40 * 4065); t40 = Lanes.round(t40 * 501);
        long t41 = Lanes.round(t54 * -2520); t54 = Lanes.round(t54 * 3229);
        long t53 = Lanes.round(t42 * 3564); t42 = Lanes.round(t42 * 2019);
        long t43 = Lanes.round(t52 * -1092); t52 = Lanes.round(t52 * 3948);
        long t51 = Lanes.round(t44 * 3889); t44 = Lanes.round(t44 * 1285);
        long t45 = Lanes.round(t50 * -1842); t50 = Lanes.round(t50 * 3659);
        long t49 = Lanes.round(t46 * 3102); t46 = Lanes.round(t46 * 2675);
        long t47 = Lanes.round(t48 * -301); t48 = Lanes.round(t48 * 4085);

        x = t32; t32 = x + t33; t33 = x - t33;
        x = t35; t35 = x + t34; t34 = x - t34;
        x = t36; t36 = x + t37; t37 = x - t37;
        x = t39; t39 = x + t38; t38 = x - t38;
        x = t40; t40 = x + t41; t41 = x - t41;
        x = t43; t43 = x + t42; t42 = x - t42;
        x = t44; t44 = x + t45; t45 = x - t45;
        x = t47; t47 = x + t46; t46 = x - t46;
        x = t48; t48 = x + t49; t49 = x - t49;
        x = t51; t51 = x + t50; t50 = x - t50;
        x = t52; t52 = x + t53; t53 = x - t53;
        x = t55; t55 = x + t54; t54 = x - t54;
        x = t56; t56 = x + t57; t57 = x - t57;
        x = t59; t59 = x + t58; t58 = x - t58;
        x = t60; t60 = x + t61; t61 = x - t61;
        x = t63; t63 = x + t62; t62 = x - t62;

        x = t62; t62 = Lanes.round(x * 4076 + t33 * 401); t33 = Lanes.round(x * 401 - t33 * 4076);
        x = t61; t61 = Lanes.round(x * 401 - t34 * 4076); t34 = Lanes.round(x * -4076 - t34 * 401);
        x = t58; t58 = Lanes.round(x * 2598 + t37 * 3166); t37 = Lanes.round(x * 3166 - t37 * 2598);
        x = t57; t57 = Lanes.round(x * 3166 - t38 * 2598); t38 = Lanes.round(x * -2598 - t38 * 3166);
        x = t54; t54 = Lanes.round(x * 3612 + t41 * 1931); t41 = Lanes.round(x * 1931 - t41 * 3612);
        x = t53; t53 = Lanes.round(x * 1931 - t42 * 3612); t42 = Lanes.round(x * -3612 - t42 * 1931);
        x = t50; t50 = Lanes.round(x * 1189 + t45 * 3920); t45 = Lanes.round(x * 3920 - t45 * 1189);
        x = t49; t49 = Lanes.round(x * 3920 - t46 * 1189); t46 = Lanes.round(x * -1189 - t46 * 3920);

        x = t32; t32 = x + t35; t35 = x - t35;
        x = t33; t33 = x + t34; t34 = x - t34;
        x = t39; t39 = x + t36; t36 = x - t36;
        x = t38; t38 = x + t37; t37 = x - t37;
        x = t40; t40 = x + t43; t43 = x - t43;
        x = t41; t41 = x + t42; t42 = x - t42;
        x = t47; t47 = x + t44; t44 = x - t44;
        x = t46; t46 = x + t45; t45 = x - t45;
        x = t48; t48 = x + t51; t51 = x - t51;
        x = t49; t49 = x + t50; t50 = x - t50;
        x = t55; t55 = x + t52; t52 = x - t52;
        x = t54; t54 = x + t53; t53 = x - t53;
        x = t56; t56 = x + t59; t59 = x - t59;
        x = t57; t57 = x + t58; t58 = x - t58;
        x = t63; t63 = x + t60; t60 = x - t60;
        x = t62; t62 = x + t61; t61 = x - t61;

        x = t61; t61 = Lanes.round(x * 4017 + t34 * 799); t34 = Lanes.round(x * 799 - t34 * 4017);
        x = t60; t60 = Lanes.round(x * 4017 + t35 * 799); t35 = Lanes.round(x * 799 - t35 * 4017);
        x = t59; t59 = Lanes.round(x * 799 - t36 * 4017); t36 = Lanes.round(x * -4017 - t36 * 799);
        x = t58; t58 = Lanes.round(x * 799 - t37 * 4017); t37 = Lanes.round(x * -4017 - t37 * 799);
        x = t53; t53 = Lanes.round(x * 2276 + t42 * 3406); t42 = Lanes.round(x * 3406 - t42 * 2276);
        x = t52; t52 = Lanes.round(x * 2276 + t43 * 3406); t43 = Lanes.round(x * 3406 - t43 * 2276);
        x = t51; t51 = Lanes.round(x * 3406 - t44 * 2276); t44 = Lanes.round(x * -2276 - t44 * 3406);
        x = t50; t50 = Lanes.round(x * 3406 - t45 * 2276); t45 = Lanes.round(x * -2276 - t45 * 3406);

        x = t32; t32 = x + t39; t39 = x - t39;
        x = t33; t33 = x + t38; t38 = x - t38;
        x = t34; t34 = x + t37; t37 = x - t37;
        x = t35; t35 = x + t36; t36 = x - t36;
        x = t47; t47 = x + t40; t40 = x - t40;
        x = t46; t46 = x + t41; t41 = x - t41;
        x = t45; t45 = x + t42; t42 = x - t42;
        x = t44; t44 = x + t43; t43 = x - t43;
        x = t48; t48 = x + t55; t55 = x - t55;
        x = t49; t49 = x + t54; t54 = x - t54;
        x = t50; t50 = x + t53; t53 = x - t53;
        x = t51; t51 = x + t52; t52 = x - t52;
        x = t63; t63 = x + t56; t56 = x - t56;
        x = t62; t62 = x + t57; t57 = x - t57;
        x = t61; t61 = x + t58; t58 = x - t58;
        x = t60; t60 = x + t59; t59 = x - t59;

        x = t59; t59 = Lanes.round(x * 3784 + t36 * 1567); t36 = Lanes.round(x * 1567 - t36 * 3784);
        x = t58; t58 = Lanes.round(x * 3784 + t37 * 1567); t37 = Lanes.round(x * 1567 - t37 * 3784);
        x = t57; t57 = Lanes.round(x * 3784 + t38 * 1567); t38 = Lanes.round(x * 1567 - t38 * 3784);
        x = t56; t56 = Lanes.round(x * 3784 + t39 * 1567); t39 = Lanes.round(x * 1567 - t39 * 3784);
        x = t55; t55 = Lanes.round(x * 1567 - t40 * 3784); t40 = Lanes.round(x * -3784 - t40 * 1567);
        x = t54; t54 = Lanes.round(x * 1567 - t41 * 3784); t41 = Lanes.round(x * -3784 - t41 * 1567);
        x = t53; t53 = Lanes.round(x * 1567 - t42 * 3784); t42 = Lanes.round(x * -3784 - t42 * 1567);
        x = t52; t52 = Lanes.round(x * 1567 - t43 * 3784); t43 = Lanes.round(x * -3784 - t43 * 1567);

        x = t32; t32 = x + t47; t47 = x - t47;
        x = t63; t63 = x + t48; t48 = x - t48;
        x = t33; t33 = x + t46; t46 = x - t46;
        x = t62; t62 = x + t49; t49 = x - t49;
        x = t34; t34 = x + t45; t45 = x - t45;
        x = t61; t61 = x + t50; t50 = x - t50;
        x = t35; t35 = x + t44; t44 = x - t44;
        x = t60; t60 = x + t51; t51 = x - t51;
        x = t36; t36 = x + t43; t43 = x - t43;
        x = t59; t59 = x + t52; t52 = x - t52;
        x = t37; t37 = x + t42; t42 = x - t42;
        x = t58; t58 = x + t53; t53 = x - t53;
        x = t38; t38 = x + t41; t41 = x - t41;
        x = t57; t57 = x + t54; t54 = x - t54;
        x = t39; t39 = x + t40; t40 = x - t40;
        x = t56; t56 = x + t55; t55 = x - t55;

        x = t55; t55 = Lanes.round((x + t40) * 2896); t40 = Lanes.round((x - t40) * 2896);
        x = t54; t54 = Lanes.round((x + t41) * 2896); t41 = Lanes.round((x - t41) * 2896);
        x = t53; t53 = Lanes.round((x + t42) * 2896); t42 = Lanes.round((x - t42) * 2896);
        x = t52; t52 = Lanes.round((x + t43) * 2896); t43 = Lanes.round((x - t43) * 2896);
        x = t51; t51 = Lanes.round((x + t44) * 2896); t44 = Lanes.round((x - t44) * 2896);
        x = t50; t50 = Lanes.round((x + t45) * 2896); t45 = Lanes.round((x - t45) * 2896);
        x = t49; t49 = Lanes.round((x + t46) * 2896); t46 = Lanes.round((x - t46) * 2896);
        x = t48; t48 = Lanes.round((x + t47) * 2896); t47 = Lanes.round((x - t47) * 2896);

        x = out[o]; out[o] = x + t63; out[o + 252] = x - t63;
        x = out[o + 4]; out[o + 4] = x + t62; out[o + 248] = x - t62;
        x = out[o + 8]; out[o + 8] = x + t61; out[o + 244] = x - t61;
        x = out[o + 12]; out[o + 12] = x + t60; out[o + 240] = x - t60;
        x = out[o + 16]; out[o + 16] = x + t59; out[o + 236] = x - t59;
        x = out[o + 20]; out[o + 20] = x + t58; out[o + 232] = x - t58;
        x = out[o + 24]; out[o + 24] = x + t57; out[o + 228] = x - t57;
        x = out[o + 28]; out[o + 28] = x + t56; out[o + 224] = x - t56;
        x = out[o + 32]; out[o + 32] = x + t55; out[o + 220] = x - t55;
        x = out[o + 36]; out[o + 36] = x + t54; out[o + 216] = x - t54;
        x = out[o + 40]; out[o + 40] = x + t53; out[o + 212] = x - t53;
        x = out[o + 44]; out[o + 44] = x + t52; out[o + 208] = x - t52;
        x = out[o + 48]; out[o + 48] = x + t51; out[o + 204] = x - t51;
        x = out[o + 52]; out[o + 52] = x + t50; out[o + 200] = x - t50;
        x = out[o + 56]; out[o + 56] = x + t49; out[o + 196] = x - t49;
        x = out[o + 60]; out[o + 60] = x + t48; out[o + 192] = x - t48;
        x = out[o + 64]; out[o + 64] = x + t47; out[o + 188] = x - t47;
        x = out[o + 68]; out[o + 68] = x + t46; out[o + 184] = x - t46;
        x = out[o + 72]; out[o + 72] = x + t45; out[o + 180] = x - t45;
        x = out[o + 76]; out[o + 76] = x + t44; out[o + 176] = x - t44;
        x = out[o + 80]; out[o + 80] = x + t43; out[o + 172] = x - t43;
        x = out[o + 84]; out[o + 84] = x + t42; out[o + 168] = x - t42;
        x = out[o + 88]; out[o + 88] = x + t41; out[o + 164] = x - t41;
        x = out[o + 92]; out[o + 92] = x + t40; out[o + 160] = x - t40;
        x = out[o + 96]; out[o + 96] = x + t39; out[o + 156] = x - t39;
        x = out[o + 100]; out[o + 100] = x + t38; out[o + 152] = x - t38;
        x = out[o + 104]; out[o + 104] = x + t37; out[o + 148] = x - t37;
        x = out[o + 108]; out[o + 108] = x + t36; out[o + 144] = x - t36;
        x = out[o + 112]; out[o + 112] = x + t35; out[o + 140] = x - t35;
        x = out[o + 116]; out[o + 116] = x + t34; out[o + 136] = x - t34;
        x = out[o + 120]; out[o + 120] = x + t33; out[o + 132] = x - t33;
        x = out[o + 124]; out[o + 124] = x + t32; out[o + 128] = x - t32;
    }

    /** The odd half with its first 8 inputs, the others are 0. */
    private static void oddWith8(long[] in, int i, long[] out, int o) {
        long x;
        long t32 = in[i + 128];
        long t36 = in[i + 144];
        long t40 = in[i + 136];
        long t44 = in[i + 152];
        long t48 = in[i + 132];
        long t52 = in[i + 148];
        long t56 = in[i + 140];
        long t60 = in[i + 156];

        long t63 = Lanes.round(t32 * 4095); t32 = Lanes.round(t32 * 101);
        long t35 = Lanes.round(t60 * -1474); t60 = Lanes.round(t60 * 3822);
        long t59 = Lanes.round(t36 * 3996); t36 = Lanes.round(t36 * 897);
        long t39 = Lanes.round(t56 * -700); t56 = Lanes.round(t56 * 4036);
        long t55 = Lanes.round(t40 * 4065); t40 = Lanes.round(t40 * 501);
        long t43 = Lanes.round(t52 * -1092); t52 = Lanes.round(t52 * 3948);
        long t51 = Lanes.round(t44 * 3889); t44 = Lanes.round(t44 * 1285);
        long t47 = Lanes.round(t48 * -301); t48 = Lanes.round(t48 * 4085);

        long t33 = t32;
        long t34 = t35;
        long t37 = t36;
        long t38 = t39;
        long t41 = t40;
        long t42 = t43;
        long t45 = t44;
        long t46 = t47;
        long t49 = t48;
        long t50 = t51;
        long t53 = t52;
        long t54 = t55;
        long t57 = t56;
        long t58 = t59;
        long t61 = t60;
        long t62 = t63;

        x = t62; t62 = Lanes.round(x * 4076 + t33 * 401); t33 = Lanes.round(x * 401 - t33 * 4076);
        x = t61; t61 = Lanes.round(x * 401 - t34 * 4076); t34 = Lanes.round(x * -4076 - t34 * 401);
        x = t58; t58 = Lanes.round(x * 2598 + t37 * 3166); t37 = Lanes.round(x * 3166 - t37 * 2598);
        x = t57; t57 = Lanes.round(x * 3166 - t38 * 2598); t38 = Lanes.round(x * -2598 - t38 * 3166);
        x = t54; t54 = Lanes.round(x * 3612 + t41 * 1931); t41 = Lanes.round(x * 1931 - t41 * 3612);
        x = t53; t53 = Lanes.round(x * 1931 - t42 * 3612); t42 = Lanes.round(x * -3612 - t42 * 1931);
        x = t50; t50 = Lanes.round(x * 1189 + t45 * 3920); t45 = Lanes.round(x * 3920 - t45 * 1189);
        x = t49; t49 = Lanes.round(x * 3920 - t46 * 1189); t46 = Lanes.round(x * -1189 - t46 * 3920);

        x = t32; t32 = x + t35; t35 = x - t35;
        x = t33; t33 = x + t34; t34 = x - t34;
        x = t39; t39 = x + t36; t36 = x - t36;
        x = t38; t38 = x + t37; t37 = x - t37;
        x = t40; t40 = x + t43; t43 = x - t43;
        x = t41; t41 = x + t42; t42 = x - t42;
        x = t47; t47 = x + t44; t44 = x - t44;
        x = t46; t46 = x + t45; t45 = x - t45;
        x = t48; t48 = x + t51; t51 = x - t51;
        x = t49; t49 = x + t50; t50 = x - t50;
        x = t55; t55 = x + t52; t52 = x - t52;
        x = t54; t54 = x + t53; t53 = x - t53;
        x = t56; t56 = x + t59; t59 = x - t59;
        x = t57; t57 = x + t58; t58 = x - t58;
        x = t63; t63 = x + t60; t60 = x - t60;
        x = t62; t62 = x + t61; t61 = x - t61;

        x = t61; t61 = Lanes.round(x * 4017 + t34 * 799); t34 = Lanes.round(x * 799 - t34 * 4017);
        x = t60; t60 = Lanes.round(x * 4017 + t35 * 799); t35 = Lanes.round(x * 799 - t35 * 4017);
        x = t59; t59 = Lanes.round(x * 799 - t36 * 4017); t36 = Lanes.round(x * -4017 - t36 * 799);
        x = t58; t58 = Lanes.round(x * 799 - t37 * 4017); t37 = Lanes.round(x * -4017 - t37 * 799);
        x = t53; t53 = Lanes.round(x * 2276 + t42 * 3406); t42 = Lanes.round(x * 3406 - t42 * 2276);
        x = t52; t52 = Lanes.round(x * 2276 + t43 * 3406); t43 = Lanes.round(x * 3406 - t43 * 2276);
        x = t51; t51 = Lanes.round(x * 3406 - t44 * 2276); t44 = Lanes.round(x * -2276 - t44 * 3406);
        x = t50; t50 = Lanes.round(x * 3406 - t45 * 2276); t45 = Lanes.round(x * -2276 - t45 * 3406);

        x = t32; t32 = x + t39; t39 = x - t39;
        x = t33; t33 = x + t38; t38 = x - t38;
        x = t34; t34 = x + t37; t37 = x - t37;
        x = t35; t35 = x + t36; t36 = x - t36;
        x = t47; t47 = x + t40; t40 = x - t40;
        x = t46; t46 = x + t41; t41 = x - t41;
        x = t45; t45 = x + t42; t42 = x - t42;
        x = t44; t44 = x + t43; t43 = x - t43;
        x = t48; t48 = x + t55; t55 = x - t55;
        x = t49; t49 = x + t54; t54 = x - t54;
        x = t50; t50 = x + t53; t53 = x - t53;
        x = t51; t51 = x + t52; t52 = x - t52;
        x = t63; t63 = x + t56; t56 = x - t56;
        x = t62; t62 = x + t57; t57 = x - t57;
        x = t61; t61 = x + t58; t58 = x - t58;
        x = t60; t60 = x + t59; t59 = x - t59;

        x = t59; t59 = Lanes.round(x * 3784 + t36 * 1567); t36 = Lanes.round(x * 1567 - t36 * 3784);
        x = t58; t58 = Lanes.round(x * 3784 + t37 * 1567); t37 = Lanes.round(x * 1567 - t37 * 3784);
        x = t57; t57 = Lanes.round(x * 3784 + t38 * 1567); t38 = Lanes.round(x * 1567 - t38 * 3784);
        x = t56; t56 = Lanes.round(x * 3784 + t39 * 1567); t39 = Lanes.round(x * 1567 - t39 * 3784);
        x = t55; t55 = Lanes.round(x * 1567 - t40 * 3784); t40 = Lanes.round(x * -3784 - t40 * 1567);
        x = t54; t54 = Lanes.round(x * 1567 - t41 * 3784); t41 = Lanes.round(x * -3784 - t41 * 1567);
        x = t53; t53 = Lanes.round(x * 1567 - t42 * 3784); t42 = Lanes.round(x * -3784 - t42 * 1567);
        x = t52; t52 = Lanes.round(x * 1567 - t43 * 3784); t43 = Lanes.round(x * -3784 - t43 * 1567);

        x = t32; t32 = x + t47; t47 = x - t47;
        x = t63; t63 = x + t48; t48 = x - t48;
        x = t33; t33 = x + t46; t46 = x - t46;
        x = t62; t62 = x + t49; t49 = x - t49;
        x = t34; t34 = x + t45; t45 = x - t45;
        x = t61; t61 = x + t50; t50 = x - t50;
        x = t35; t35 = x + t44; t44 = x - t44;
        x = t60; t60 = x + t51; t51 = x - t51;
        x = t36; t36 = x + t43; t43 = x - t43;
        x = t59; t59 = x + t52; t52 = x - t52;
        x = t37; t37 = x + t42; t42 = x - t42;
        x = t58; t58 = x + t53; t53 = x - t53;
        x = t38; t38 = x + t41; t41 = x - t41;
        x = t57; t57 = x + t54; t54 = x - t54;
        x = t39; t39 = x + t40; t40 = x - t40;
        x = t56; t56 = x + t55; t55 = x - t55;

        x = t55; t55 = Lanes.round((x + t40) * 2896); t40 = Lanes.round((x - t40) * 2896);
        x = t54; t54 = Lanes.round((x + t41) * 2896); t41 = Lanes.round((x - t41) * 2896);
        x = t53; t53 = Lanes.round((x + t42) * 2896); t42 = Lanes.round((x - t42) * 2896);
        x = t52; t52 = Lanes.round((x + t43) * 2896); t43 = Lanes.round((x - t43) * 2896);
        x = t51; t51 = Lanes.round((x + t44) * 2896); t44 = Lanes.round((x - t44) * 2896);
        x = t50; t50 = Lanes.round((x + t45) * 2896); t45 = Lanes.round((x - t45) * 2896);
        x = t49; t49 = Lanes.round((x + t46) * 2896); t46 = Lanes.round((x - t46) * 2896);
        x = t48; t48 = Lanes.round((x + t47) * 2896); t47 = Lanes.round((x - t47) * 2896);

        x = out[o]; out[o] = x + t63; out[o + 252] = x - t63;
        x = out[o + 4]; out[o + 4] = x + t62; out[o + 248] = x - t62;
        x = out[o + 8]; out[o + 8] = x + t61; out[o + 244] = x - t61;
        x = out[o + 12]; out[o + 12] = x + t60; out[o + 240] = x - t60;
        x = out[o + 16]; out[o + 16] = x + t59; out[o + 236] = x - t59;
        x = out[o + 20]; out[o + 20] = x + t58; out[o + 232] = x - t58;
        x = out[o + 24]; out[o + 24] = x + t57; out[o + 228] = x - t57;
        x = out[o + 28]; out[o + 28] = x + t56; out[o + 224] = x - t56;
        x = out[o + 32]; out[o + 32] = x + t55; out[o + 220] = x - t55;
        x = out[o + 36]; out[o + 36] = x + t54; out[o + 216] = x - t54;
        x = out[o + 40]; out[o + 40] = x + t53; out[o + 212] = x - t53;
        x = out[o + 44]; out[o + 44] = x + t52; out[o + 208] = x - t52;
        x = out[o + 48]; out[o + 48] = x + t51; out[o + 204] = x - t51;
        x = out[o + 52]; out[o + 52] = x + t50; out[o + 200] = x - t50;
        x = out[o + 56]; out[o + 56] = x + t49; out[o + 196] = x - t49;
        x = out[o + 60]; out[o + 60] = x + t48; out[o + 192] = x - t48;
        x = out[o + 64]; out[o + 64] = x + t47; out[o + 188] = x - t47;
        x = out[o + 68]; out[o + 68] = x + t46; out[o + 184] = x - t46;
        x = out[o + 72]; out[o + 72] = x + t45; out[o + 180] = x - t45;
        x = out[o + 76]; out[o + 76] = x + t44; out[o + 176] = x - t44;
        x = out[o + 80]; out[o + 80] = x + t43; out[o + 172] = x - t43;
        x = out[o + 84]; out[o + 84] = x + t42; out[o + 168] = x - t42;
        x = out[o + 88]; out[o + 88] = x + t41; out[o + 164] = x - t41;
        x = out[o + 92]; out[o + 92] = x + t40; out[o + 160] = x - t40;
        x = out[o + 96]; out[o + 96] = x + t39; out[o + 156] = x - t39;
        x = out[o + 100]; out[o + 100] = x + t38; out[o + 152] = x - t38;
        x = out[o + 104]; out[o + 104] = x + t37; out[o + 148] = x - t37;
        x = out[o + 108]; out[o + 108] = x + t36; out[o + 144] = x - t36;
        x = out[o + 112]; out[o + 112] = x + t35; out[o + 140] = x - t35;
        x = out[o + 116]; out[o + 116] = x + t34; out[o + 136] = x - t34;
        x = out[o + 120]; out[o + 120] = x + t33; out[o + 132] = x - t33;
        x = out[o + 124]; out[o + 124] = x + t32; out[o + 128] = x - t32;
    }

    /** The odd half with its first 4 inputs, the others are 0. */
    private static void oddWith4(long[] in, int i, long[] out, int o) {
        long x;
        long t32 = in[i + 128];
        long t40 = in[i + 136];
        long t48 = in[i + 132];
        long t56 = in[i + 140];

        long t63 = Lanes.round(t32 * 4095); t32 = Lanes.round(t32 * 101);
        long t39 = Lanes.round(t56 * -700); t56 = Lanes.round(t56 * 4036);
        long t55 = Lanes.round(t40 * 4065); t40 = Lanes.round(t40 * 501);
        long t47 = Lanes.round(t48 * -301); t48 = Lanes.round(t48 * 4085);

        long t33 = t32;
        long t38 = t39;
        long t41 = t40;
        long t46 = t47;
        long t49 = t48;
        long t54 = t55;
        long t57 = t56;
        long t62 = t63;

        x = t62; t62 = Lanes.round(x * 4076 + t33 * 401); t33 = Lanes.round(x * 401 - t33 * 4076);
        x = t57; t57 = Lanes.round(x * 3166 - t38 * 2598); t38 = Lanes.round(x * -2598 - t38 * 3166);
        x = t54; t54 = Lanes.round(x * 3612 + t41 * 1931); t41 = Lanes.round(x * 1931 - t41 * 3612);
        x = t49; t49 = Lanes.round(x * 3920 - t46 * 1189); t46 = Lanes.round(x * -1189 - t46 * 3920);

        long t35 = t32;
        long t34 = t33;
        long t36 = t39;
        long t37 = t38;
        long t43 = t40;
        long t42 = t41;
        long t44 = t47;
        long t45 = t46;
        long t51 = t48;
        long t50 = t49;
        long t52 = t55;
        long t53 = t54;
        long t59 = t56;
        long t58 = t57;
        long t60 = t63;
        long t61 = t62;

        x = t61; t61 = Lanes.round(x * 4017 + t34 * 799); t34 = Lanes.round(x * 799 - t34 * 4017);
        x = t60; t60 = Lanes.round(x * 4017 + t35 * 799); t35 = Lanes.round(x * 799 - t35 * 4017);
        x = t59; t59 = Lanes.round(x * 799 - t36 * 4017); t36 = Lanes.round(x * -4017 - t36 * 799);
        x = t58; t58 = Lanes.round(x * 799 - t37 * 4017); t37 = Lanes.round(x * -4017 - t37 * 799);
        x = t53; t53 = Lanes.round(x * 2276 + t42 * 3406); t42 = Lanes.round(x * 3406 - t42 * 2276);
        x = t52; t52 = Lanes.round(x * 2276 + t43 * 3406); t43 = Lanes.round(x * 3406 - t43 * 2276);
        x = t51; t51 = Lanes.round(x * 3406 - t44 * 2276); t44 = Lanes.round(x * -2276 - t44 * 3406);
        x = t50; t50 = Lanes.round(x * 3406 - t45 * 2276); t45 = Lanes.round(x * -2276 - t45 * 3406);

        x = t32; t32 = x + t39; t39 = x - t39;
        x = t33; t33 = x + t38; t38 = x - t38;
        x = t34; t34 = x + t37; t37 = x - t37;
        x = t35; t35 = x + t36; t36 = x - t36;
        x = t47; t47 = x + t40; t40 = x - t40;
        x = t46; t46 = x + t41; t41 = x - t41;
        x = t45; t45 = x + t42; t42 = x - t42;
        x = t44; t44 = x + t43; t43 = x - t43;
        x = t48; t48 = x + t55; t55 = x - t55;
        x = t49; t49 = x + t54; t54 = x - t54;
        x = t50; t50 = x + t53; t53 = x - t53;
        x = t51; t51 = x + t52; t52 = x - t52;
        x = t63; t63 = x + t56; t56 = x - t56;
        x = t62; t62 = x + t57; t57 = x - t57;
        x = t61; t61 = x + t58; t58 = x - t58;
        x = t60; t60 = x + t59; t59 = x - t59;

        x = t59; t59 = Lanes.round(x * 3784 + t36 * 1567); t36 = Lanes.round(x * 1567 - t36 * 3784);
        x = t58; t58 = Lanes.round(x * 3784 + t37 * 1567); t37 = Lanes.round(x * 1567 - t37 * 3784);
        x = t57; t57 = Lanes.round(x * 3784 + t38 * 1567); t38 = Lanes.round(x * 1567 - t38 * 3784);
        x = t56; t56 = Lanes.round(x * 3784 + t39 * 1567); t39 = Lanes.round(x * 1567 - t39 * 3784);
        x = t55; t55 = Lanes.round(x * 1567 - t40 * 3784); t40 = Lanes.round(x * -3784 - t40 * 1567);
        x = t54; t54 = Lanes.round(x * 1567 - t41 * 3784); t41 = Lanes.round(x * -3784 - t41 * 1567);
        x = t53; t53 = Lanes.round(x * 1567 - t42 * 3784); t42 = Lanes.round(x * -3784 - t42 * 1567);
        x = t52; t52 = Lanes.round(x * 1567 - t43 * 3784); t43 = Lanes.round(x * -3784 - t43 * 1567);

        x = t32; t32 = x + t47; t47 = x - t47;
        x = t63; t63 = x + t48; t48 = x - t48;
        x = t33; t33 = x + t46; t46 = x - t46;
        x = t62; t62 = x + t49; t49 = x - t49;
        x = t34; t34 = x + t45; t45 = x - t45;
        x = t61; t61 = x + t50; t50 = x - t50;
        x = t35; t35 = x + t44; t44 = x - t44;
        x = t60; t60 = x + t51; t51 = x - t51;
        x = t36; t36 = x + t43; t43 = x - t43;
        x = t59; t59 = x + t52; t52 = x - t52;
        x = t37; t37 = x + t42; t42 = x - t42;
        x = t58; t58 = x + t53; t53 = x - t53;
        x = t38; t38 = x + t41; t41 = x - t41;
        x = t57; t57 = x + t54; t54 = x - t54;
        x = t39; t39 = x + t40; t40 = x - t40;
        x = t56; t56 = x + t55; t55 = x - t55;

        x = t55; t55 = Lanes.round((x + t40) * 2896); t40 = Lanes.round((x - t40) * 2896);
        x = t54; t54 = Lanes.round((x + t41) * 2896); t41 = Lanes.round((x - t41) * 2896);
        x = t53; t53 = Lanes.round((x + t42) * 2896); t42 = Lanes.round((x - t42) * 2896);
        x = t52; t52 = Lanes.round((x + t43) * 2896); t43 = Lanes.round((x - t43) * 2896);
        x = t51; t51 = Lanes.round((x + t44) * 2896); t44 = Lanes.round((x - t44) * 2896);
        x = t50; t50 = Lanes.round((x + t45) * 2896); t45 = Lanes.round((x - t45) * 2896);
        x = t49; t49 = Lanes.round((x + t46) * 2896); t46 = Lanes.round((x - t46) * 2896);
        x = t48; t48 = Lanes.round((x + t47) * 2896); t47 = Lanes.round((x - t47) * 2896);

        x = out[o]; out[o] = x + t63; out[o + 252] = x - t63;
        x = out[o + 4]; out[o + 4] = x + t62; out[o + 248] = x - t62;
        x = out[o + 8]; out[o + 8] = x + t61; out[o + 244] = x - t61;
        x = out[o + 12]; out[o + 12] = x + t60; out[o + 240] = x - t60;
        x = out[o + 16]; out[o + 16] = x + t59; out[o + 236] = x - t59;
        x = out[o + 20]; out[o + 20] = x + t58; out[o + 232] = x - t58;
        x = out[o + 24]; out[o + 24] = x + t57; out[o + 228] = x - t57;
        x = out[o + 28]; out[o + 28] = x + t56; out[o + 224] = x - t56;
        x = out[o + 32]; out[o + 32] = x + t55; out[o + 220] = x - t55;
        x = out[o + 36]; out[o + 36] = x + t54; out[o + 216] = x - t54;
        x = out[o + 40]; out[o + 40] = x + t53; out[o + 212] = x - t53;
        x = out[o + 44]; out[o + 44] = x + t52; out[o + 208] = x - t52;
        x = out[o + 48]; out[o + 48] = x + t51; out[o + 204] = x - t51;
        x = out[o + 52]; out[o + 52] = x + t50; out[o + 200] = x - t50;
        x = out[o + 56]; out[o + 56] = x + t49; out[o + 196] = x - t49;
        x = out[o + 60]; out[o + 60] = x + t48; out[o + 192] = x - t48;
        x = out[o + 64]; out[o + 64] = x + t47; out[o + 188] = x - t47;
        x = out[o + 68]; out[o + 68] = x + t46; out[o + 184] = x - t46;
        x = out[o + 72]; out[o + 72] = x + t45; out[o + 180] = x - t45;
        x = out[o + 76]; out[o + 76] = x + t44; out[o + 176] = x - t44;
        x = out[o + 80]; out[o + 80] = x + t43; out[o + 172] = x - t43;
        x = out[o + 84]; out[o + 84] = x + t42; out[o + 168] = x - t42;
        x = out[o + 88]; out[o + 88] = x + t41; out[o + 164] = x - t41;
        x = out[o + 92]; out[o + 92] = x + t40; out[o + 160] = x - t40;
        x = out[o + 96]; out[o + 96] = x + t39; out[o + 156] = x - t39;
        x = out[o + 100]; out[o + 100] = x + t38; out[o + 152] = x - t38;
        x = out[o + 104]; out[o + 104] = x + t37; out[o + 148] = x - t37;
        x = out[o + 108]; out[o + 108] = x + t36; out[o + 144] = x - t36;
        x = out[o + 112]; out[o + 112] = x + t35; out[o + 140] = x - t35;
        x = out[o + 116]; out[o + 116] = x + t34; out[o + 136] = x - t34;
        x = out[o + 120]; out[o + 120] = x + t33; out[o + 132] = x - t33;
        x = out[o + 124]; out[o + 124] = x + t32; out[o + 128] = x - t32;
    }

}

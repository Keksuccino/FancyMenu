package de.keksuccino.fancymenu.util.video.av1.recon;

import de.keksuccino.fancymenu.util.video.av1.parse.BlockCommands;

/**
 * The inverse Walsh-Hadamard transform (section 7.13.2.10 of the specification), which lossless blocks use. It only exists for 4x4 pixels.
 */
final class InverseWalshHadamard {

    private InverseWalshHadamard() {
    }

    /**
     * Transforms a block and adds it to the prediction.
     *
     * @param block Scratch memory with at least 16 values.
     * @param commands The coefficients, in the format of {@link BlockCommands}.
     */
    static void add(int[] block, int[] commands, int position, int count, byte[] pixels, int offset, int stride) {
        for (int n = 0; n < 16; n++) block[n] = 0;
        for (int n = position; n < (position + count); n++) block[commands[n] >>> 16] = (short) commands[n] >> 2;
        for (int row = 0; row < 16; row += 4) transform(block, row, 1);
        for (int column = 0; column < 4; column++) transform(block, column, 4);
        for (int y = 0, n = 0; y < 4; y++) {
            for (int p = offset + (y * stride), end = p + 4; p < end; p++, n++) pixels[p] = (byte) Math.max(0, Math.min((pixels[p] & 0xFF) + block[n], 255));
        }
    }

    private static void transform(int[] block, int first, int step) {
        int a = block[first];
        int c = block[first + step];
        int d = block[first + (2 * step)];
        int b = block[first + (3 * step)];
        a += c;
        d -= b;
        int e = (a - d) >> 1;
        b = e - b;
        c = e - c;
        block[first] = a - b;
        block[first + step] = b;
        block[first + (2 * step)] = c;
        block[first + (3 * step)] = d + c;
    }

}

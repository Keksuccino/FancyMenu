package de.keksuccino.fancymenu.util.video.av1.recon;

import de.keksuccino.fancymenu.util.video.av1.Av1Constants;
import de.keksuccino.fancymenu.util.video.av1.Av1Tables;

import static de.keksuccino.fancymenu.util.video.av1.ByteAccess.INTS;
import static de.keksuccino.fancymenu.util.video.av1.ByteAccess.LONGS;

/**
 * The fixed blending masks of inter prediction (sections 7.11.3.9, 7.11.3.11 and 7.11.3.13 of the specification). A mask has one byte per pixel with a weight from 0 to 64,
 * row by row. All arrays have some more bytes at the end, so 8 bytes can be read at every position.
 */
final class InterMasks {

    private static final int PADDING = 8;
    private static final int MASTER_SIZE = 64;

    // Directions of wedges
    private static final int HORIZONTAL = 0;
    private static final int VERTICAL = 1;
    private static final int OBLIQUE_27 = 2;
    private static final int OBLIQUE_63 = 3;
    private static final int OBLIQUE_117 = 4;
    private static final int OBLIQUE_153 = 5;

    /** The part of Wedge_Master_Oblique_Odd, Wedge_Master_Oblique_Even and Wedge_Master_Vertical that isn't 0 (before it) or 64 (behind it), with the position where it starts. */
    private static final byte[] OBLIQUE_ODD = {1, 2, 6, 18, 37, 53, 60, 63};
    private static final byte[] OBLIQUE_EVEN = {1, 4, 11, 27, 46, 58, 62, 63};
    private static final int OBLIQUE_START = 28;
    private static final byte[] STRAIGHT = {2, 7, 21, 43, 57, 62};
    private static final int STRAIGHT_START = 29;

    /** Wedge_Codebook: direction, x offset and y offset of 16 wedges, for blocks that are higher than wide, wider than high, and square. */
    private static final byte[][] WEDGE_CODEBOOK = {
            {
                    OBLIQUE_27, 4, 4, OBLIQUE_63, 4, 4, OBLIQUE_117, 4, 4, OBLIQUE_153, 4, 4, HORIZONTAL, 4, 2, HORIZONTAL, 4, 4, HORIZONTAL, 4, 6, VERTICAL, 4, 4,
                    OBLIQUE_27, 4, 2, OBLIQUE_27, 4, 6, OBLIQUE_153, 4, 2, OBLIQUE_153, 4, 6, OBLIQUE_63, 2, 4, OBLIQUE_63, 6, 4, OBLIQUE_117, 2, 4, OBLIQUE_117, 6, 4
            },
            {
                    OBLIQUE_27, 4, 4, OBLIQUE_63, 4, 4, OBLIQUE_117, 4, 4, OBLIQUE_153, 4, 4, VERTICAL, 2, 4, VERTICAL, 4, 4, VERTICAL, 6, 4, HORIZONTAL, 4, 4,
                    OBLIQUE_27, 4, 2, OBLIQUE_27, 4, 6, OBLIQUE_153, 4, 2, OBLIQUE_153, 4, 6, OBLIQUE_63, 2, 4, OBLIQUE_63, 6, 4, OBLIQUE_117, 2, 4, OBLIQUE_117, 6, 4
            },
            {
                    OBLIQUE_27, 4, 4, OBLIQUE_63, 4, 4, OBLIQUE_117, 4, 4, OBLIQUE_153, 4, 4, HORIZONTAL, 4, 2, HORIZONTAL, 4, 6, VERTICAL, 2, 4, VERTICAL, 6, 4,
                    OBLIQUE_27, 4, 2, OBLIQUE_27, 4, 6, OBLIQUE_153, 4, 2, OBLIQUE_153, 4, 6, OBLIQUE_63, 2, 4, OBLIQUE_63, 6, 4, OBLIQUE_117, 2, 4, OBLIQUE_117, 6, 4
            }
    };

    /** Ii_Weights_1d. */
    private static final byte[] INTER_INTRA_WEIGHTS = {
            60, 58, 56, 54, 52, 50, 48, 47, 45, 44, 42, 41, 39, 38, 37, 35, 34, 33, 32, 31, 30, 29, 28, 27, 26, 25, 24, 23, 22, 22, 21, 20,
            19, 19, 18, 18, 17, 16, 16, 15, 15, 14, 14, 13, 13, 12, 12, 12, 11, 11, 10, 10, 10, 9, 9, 9, 8, 8, 8, 8, 7, 7, 7, 7,
            6, 6, 6, 6, 6, 5, 5, 5, 5, 5, 4, 4, 4, 4, 4, 4, 4, 4, 3, 3, 3, 3, 3, 3, 3, 3, 3, 2, 2, 2, 2, 2,
            2, 2, 2, 2, 2, 2, 2, 2, 2, 2, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1
    };

    /** WedgeMasks, and the masks for chroma that belong to them, at {@link #wedgeIndex(int, int, int)}. NULL for block sizes without wedges. */
    private static final byte[][] WEDGES = new byte[Av1Constants.BLOCK_SIZES * 32][];
    private static final byte[][] CHROMA_WEDGES = new byte[Av1Constants.BLOCK_SIZES * 32][];
    /** The weights of intra prediction for square blocks with a size of 4, 8, 16 and 32, at mode * 4 + log2(size / 4). */
    private static final byte[][] INTER_INTRA = new byte[4 * 4][];
    /**
     * The weights of overlapped predictions, so 64 - Obmc_Mask, for overlaps with a size of 2, 4, 8, 16 and 32, at log2(size / 2). Weights of 0 at the end are the last quarter
     * of the overlap.
     */
    private static final byte[][] OVERLAPS = {
            {19, 0, 0, 0, 0, 0, 0, 0},
            {25, 14, 5, 0, 0, 0, 0, 0},
            {28, 22, 16, 11, 7, 3, 0, 0},
            {30, 27, 24, 21, 18, 15, 12, 10, 8, 6, 4, 3, 0, 0, 0, 0},
            {31, 29, 28, 26, 24, 23, 21, 20, 19, 17, 16, 14, 13, 12, 11, 9, 8, 7, 6, 5, 4, 4, 3, 2, 0, 0, 0, 0, 0, 0, 0, 0}
    };

    static {
        createWedges();
        for (int log2 = 0; log2 < 4; log2++) {
            int size = 4 << log2;
            int scale = 128 / size;
            for (int mode = 0; mode < 4; mode++) {
                byte[] mask = new byte[(size * size) + PADDING];
                for (int i = 0; i < (size * size); i++) {
                    int row = i / size;
                    int column = i % size;
                    mask[i] = switch (mode) {
                        case Av1Constants.II_V_PRED -> INTER_INTRA_WEIGHTS[row * scale];
                        case Av1Constants.II_H_PRED -> INTER_INTRA_WEIGHTS[column * scale];
                        case Av1Constants.II_SMOOTH_PRED -> INTER_INTRA_WEIGHTS[Math.min(row, column) * scale];
                        default -> 32;
                    };
                }
                INTER_INTRA[(mode * 4) + log2] = mask;
            }
        }
    }

    private InterMasks() {
    }

    /**
     * WedgeMasks of the specification. A row has as many bytes as the block is wide.
     *
     * @param chroma If the mask is for the chroma planes, where every weight is the average of 4 luma weights.
     */
    static byte[] wedge(int blockSize, int sign, int wedge, boolean chroma) {
        return (chroma ? CHROMA_WEDGES : WEDGES)[wedgeIndex(blockSize, sign, wedge)];
    }

    /**
     * The weights of the intra prediction in an inter-intra block without wedge. Its mask is the top left part of a square mask, and a row has {@code size} bytes.
     *
     * @param mode interintra_mode.
     * @param size The larger one of width and height: 4, 8, 16 or 32.
     */
    static byte[] interIntra(int mode, int size) {
        return INTER_INTRA[(mode * 4) + (29 - Integer.numberOfLeadingZeros(size))];
    }

    /**
     * The weights of an overlapped prediction, one for every row (blocks above) or column (blocks on the left).
     *
     * @param size 2, 4, 8, 16 or 32.
     */
    static byte[] overlap(int size) {
        return OVERLAPS[30 - Integer.numberOfLeadingZeros(size)];
    }

    /**
     * Creates the mask for the chroma planes from the one for luma, like the mask blend process (section 7.11.3.14 of the specification) does it for 4:2:0 video.
     *
     * @param width Width of the chroma mask, a multiple of 4.
     */
    static void subsample(byte[] luma, int lumaStride, byte[] chroma, int chromaStride, int width, int height) {
        for (int y = 0; y < height; y++) {
            int source = 2 * y * lumaStride;
            int target = y * chromaStride;
            for (int x = 0; x < width; x += 4) {
                long a = (long) LONGS.get(luma, source + (2 * x));
                long b = (long) LONGS.get(luma, source + lumaStride + (2 * x));
                long sum = (a & PixelLanes.BYTES) + ((a >>> 8) & PixelLanes.BYTES) + (b & PixelLanes.BYTES) + ((b >>> 8) & PixelLanes.BYTES) + 0x0002000200020002L;
                // Four averages with 16 bits each, move them together
                sum = (sum >>> 2) & PixelLanes.BYTES;
                sum = (sum | (sum >>> 8)) & PixelLanes.HALVES;
                INTS.set(chroma, target + x, (int) (sum | (sum >>> 16)));
            }
        }
    }

    private static int wedgeIndex(int blockSize, int sign, int wedge) {
        return (blockSize << 5) | (sign << 4) | wedge;
    }

    /**
     * initialise_wedge_mask_table of the specification.
     */
    private static void createWedges() {
        byte[][] masters = createMasterMasks();
        for (int size = Av1Constants.BLOCK_8X8; size < Av1Constants.BLOCK_SIZES; size++) {
            if (Av1Tables.WEDGE_BITS[size] == 0) continue;
            int width = Av1Tables.BLOCK_WIDTH_4[size] * 4;
            int height = Av1Tables.BLOCK_HEIGHT_4[size] * 4;
            byte[] codebook = WEDGE_CODEBOOK[(height > width) ? 0 : ((height < width) ? 1 : 2)];
            for (int wedge = 0; wedge < 16; wedge++) {
                byte[] master = masters[codebook[wedge * 3]];
                int start = (((MASTER_SIZE / 2) - ((codebook[(wedge * 3) + 2] * height) >> 3)) * MASTER_SIZE) + (MASTER_SIZE / 2) - ((codebook[(wedge * 3) + 1] * width) >> 3);
                int sum = 0;
                for (int x = 0; x < width; x++) sum += master[start + x];
                for (int y = 1; y < height; y++) sum += master[start + (y * MASTER_SIZE)];
                int count = width + height - 1;
                int flipSign = (((sum + (count / 2)) / count) < 32) ? 1 : 0;
                for (int sign = 0; sign < 2; sign++) {
                    byte[] mask = new byte[(width * height) + PADDING];
                    for (int y = 0; y < height; y++) {
                        for (int x = 0; x < width; x++) {
                            int weight = master[start + (y * MASTER_SIZE) + x];
                            mask[(y * width) + x] = (byte) ((sign == flipSign) ? weight : (64 - weight));
                        }
                    }
                    byte[] chroma = new byte[((width * height) / 4) + PADDING];
                    subsample(mask, width, chroma, width / 2, width / 2, height / 2);
                    WEDGES[wedgeIndex(size, sign, wedge)] = mask;
                    CHROMA_WEDGES[wedgeIndex(size, sign, wedge)] = chroma;
                }
            }
        }
    }

    private static byte[][] createMasterMasks() {
        byte[][] masters = new byte[6][MASTER_SIZE * MASTER_SIZE];
        int last = MASTER_SIZE - 1;
        for (int y = 0; y < MASTER_SIZE; y++) {
            // The edge of the oblique wedge moves by one pixel every two rows
            int shift = (MASTER_SIZE / 4) - ((y + 1) >> 1);
            for (int x = 0; x < MASTER_SIZE; x++) {
                int weight = edge(((y & 1) == 0) ? OBLIQUE_EVEN : OBLIQUE_ODD, OBLIQUE_START, Math.max(0, Math.min(last, x - shift)));
                masters[OBLIQUE_63][(y * MASTER_SIZE) + x] = (byte) weight;
                masters[OBLIQUE_27][(x * MASTER_SIZE) + y] = (byte) weight;
                masters[OBLIQUE_117][(y * MASTER_SIZE) + last - x] = (byte) (64 - weight);
                masters[OBLIQUE_153][((last - x) * MASTER_SIZE) + y] = (byte) (64 - weight);
                int straight = edge(STRAIGHT, STRAIGHT_START, x);
                masters[VERTICAL][(y * MASTER_SIZE) + x] = (byte) straight;
                masters[HORIZONTAL][(x * MASTER_SIZE) + y] = (byte) straight;
            }
        }
        return masters;
    }

    private static int edge(byte[] weights, int start, int position) {
        if (position < start) return 0;
        return (position < (start + weights.length)) ? weights[position - start] : 64;
    }

}

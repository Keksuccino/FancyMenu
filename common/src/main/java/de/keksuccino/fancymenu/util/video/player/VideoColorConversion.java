package de.keksuccino.fancymenu.util.video.player;

import de.keksuccino.fancymenu.util.video.av1.header.SequenceHeader;
import org.jetbrains.annotations.NotNull;

/**
 * Calculates the numbers that {@code fancymenu_video.fsh} needs to turn the YUV pixels of a video into RGB pixels.
 */
final class VideoColorConversion {

    /** Size of the {@code VideoInfo} block of the shader: four vec4. */
    static final int FLOATS = 16;

    // matrix_coefficients of the AV1 specification, section 6.4.2
    private static final int MATRIX_IDENTITY = 0;
    private static final int MATRIX_UNSPECIFIED = 2;
    private static final int MATRIX_FCC = 4;
    private static final int MATRIX_BT_601 = 6;
    /** chroma_sample_position: chroma pixels are at the position of the top left one of their four luma pixels. */
    private static final int CHROMA_COLOCATED = 2;
    /** Videos without color information use BT.601 up to this height (PAL DVDs), and BT.709 above it. */
    private static final int MAX_SD_HEIGHT = 576;

    private VideoColorConversion() {
    }

    /**
     * Returns the content of the {@code VideoInfo} block: three rows that turn {@code (Y, U, V, 1)} into red, green and blue, and the scale and offset
     * that turn a pixel position of the picture into a texture coordinate of the chroma planes. The shader reads all pixels as values from 0 to 1.
     */
    static float @NotNull [] create(@NotNull SequenceHeader sequence, int width, int height) {
        // Limited range uses 16 to 235 for luma and 16 to 240 for chroma. Zero chroma is 128 in both ranges.
        double lumaScale = sequence.fullColorRange ? 1.0D : (255.0D / 219.0D);
        double lumaOffset = sequence.fullColorRange ? 0.0D : (-16.0D / 219.0D);
        double chromaScale = sequence.fullColorRange ? 1.0D : (255.0D / 224.0D);
        double chromaOffset = chromaScale * (-128.0D / 255.0D);
        float[] info = new float[FLOATS];
        if (sequence.monoChrome) {
            for (int row = 0; row < 3; row++) {
                putRow(info, row, lumaScale, 0.0D, 0.0D, lumaOffset);
            }
        } else if (sequence.matrixCoefficients == MATRIX_IDENTITY) {
            // The planes are green, blue and red, and all of them use the range of luma
            putRow(info, 0, 0.0D, 0.0D, lumaScale, lumaOffset);
            putRow(info, 1, lumaScale, 0.0D, 0.0D, lumaOffset);
            putRow(info, 2, 0.0D, lumaScale, 0.0D, lumaOffset);
        } else {
            // How much red and blue add to the brightness, BT.601 or BT.709
            boolean sd = isSdMatrix(sequence.matrixCoefficients, height);
            double kr = sd ? 0.299D : 0.2126D;
            double kb = sd ? 0.114D : 0.0722D;
            double kg = 1.0D - kr - kb;
            double redV = 2.0D * (1.0D - kr);
            double blueU = 2.0D * (1.0D - kb);
            double greenU = -blueU * kb / kg;
            double greenV = -redV * kr / kg;
            putRow(info, 0, lumaScale, 0.0D, redV * chromaScale, lumaOffset + (redV * chromaOffset));
            putRow(info, 1, lumaScale, greenU * chromaScale, greenV * chromaScale, lumaOffset + ((greenU + greenV) * chromaOffset));
            putRow(info, 2, lumaScale, blueU * chromaScale, 0.0D, lumaOffset + (blueU * chromaOffset));
        }
        // A chroma pixel covers 2x2 luma pixels. Its center is at the left luma pixels, vertically between both of them, or at the upper ones when it's colocated.
        // Moving the sampling position by a quarter of a chroma pixel makes up for that, compared to a center in the middle of all four.
        int chromaWidth = (width + 1) >> 1;
        int chromaHeight = (height + 1) >> 1;
        info[12] = 0.5F / chromaWidth;
        info[13] = 0.5F / chromaHeight;
        info[14] = 0.25F / chromaWidth;
        info[15] = (sequence.chromaSamplePosition == CHROMA_COLOCATED) ? (0.25F / chromaHeight) : 0.0F;
        return info;
    }

    private static boolean isSdMatrix(int matrixCoefficients, int height) {
        if (matrixCoefficients == MATRIX_UNSPECIFIED) return height <= MAX_SD_HEIGHT;
        return (matrixCoefficients >= MATRIX_FCC) && (matrixCoefficients <= MATRIX_BT_601);
    }

    private static void putRow(float @NotNull [] info, int row, double y, double u, double v, double offset) {
        info[row * 4] = (float) y;
        info[(row * 4) + 1] = (float) u;
        info[(row * 4) + 2] = (float) v;
        info[(row * 4) + 3] = (float) offset;
    }

}

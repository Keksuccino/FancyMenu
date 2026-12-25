package de.keksuccino.fancymenu.util.video.player;

import de.keksuccino.fancymenu.util.video.av1.header.SequenceHeader;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;

class VideoColorConversionTest {

    private static final double[] BT_601 = {0.299D, 0.114D};
    private static final double[] BT_709 = {0.2126D, 0.0722D};
    private static final double[][] COLORS = {{0, 0, 0}, {1, 1, 1}, {1, 0, 0}, {0, 1, 0}, {0, 0, 1}, {0.25D, 0.5D, 0.75D}};

    @Test
    void convertsColorsBack() {
        for (boolean fullRange : new boolean[]{false, true}) {
            for (int matrix : new int[]{4, 5, 6}) assertConverts(matrix, fullRange, 1080, BT_601);
            for (int matrix : new int[]{1, 3, 7, 8, 9, 14, 255}) assertConverts(matrix, fullRange, 480, BT_709);
        }
    }

    @Test
    void picksMatrixOfVideosWithoutColorInformationByHeight() {
        assertConverts(2, false, 576, BT_601);
        assertConverts(2, false, 577, BT_709);
    }

    @Test
    void identityMatrixStoresGreenBlueRed() {
        assertArrayEquals(new double[]{0.75D, 0.25D, 0.5D}, convert(VideoColorConversion.create(sequence(0, true, false, 0), 16, 16), 0.25D, 0.5D, 0.75D), 1.0E-6D);
        assertArrayEquals(new double[]{1.0D, 0.0D, 0.0D}, convert(VideoColorConversion.create(sequence(0, false, false, 0), 16, 16), 16 / 255.0D, 16 / 255.0D, 235 / 255.0D), 1.0E-6D);
    }

    @Test
    void monochromeIgnoresChroma() {
        assertArrayEquals(new double[]{0.4D, 0.4D, 0.4D}, convert(VideoColorConversion.create(sequence(1, true, true, 0), 16, 16), 0.4D, 0.9D, 0.1D), 1.0E-6D);
        assertArrayEquals(new double[]{1.0D, 1.0D, 1.0D}, convert(VideoColorConversion.create(sequence(1, false, true, 0), 16, 16), 235 / 255.0D, 0.9D, 0.1D), 1.0E-6D);
    }

    /**
     * The first chroma pixel belongs to the left column of its luma pixels, and vertically between both rows, or to the upper row when it's colocated.
     */
    @Test
    void samplesChromaAtItsPosition() {
        for (int position : new int[]{0, 1, 3}) assertFirstChromaPixel(position, 0.5D, 1.0D);
        assertFirstChromaPixel(2, 0.5D, 0.5D);
    }

    /**
     * Checks that the given position in the picture, where the center of the top left pixel is (0.5, 0.5), hits the center of the first chroma pixel.
     */
    private static void assertFirstChromaPixel(int chromaSamplePosition, double x, double y) {
        // Odd sizes have one more chroma pixel than the half: 4x3 chroma pixels for 7x5 luma pixels
        float[] info = VideoColorConversion.create(sequence(1, false, false, chromaSamplePosition), 7, 5);
        assertArrayEquals(new double[]{0.5D / 4, 0.5D / 3}, new double[]{(x * info[12]) + info[14], (y * info[13]) + info[15]}, 1.0E-6D);
    }

    private static void assertConverts(int matrix, boolean fullRange, int height, double @NotNull [] weights) {
        float[] info = VideoColorConversion.create(sequence(matrix, fullRange, false, 0), 640, height);
        for (double[] color : COLORS) {
            double luma = (weights[0] * color[0]) + ((1.0D - weights[0] - weights[1]) * color[1]) + (weights[1] * color[2]);
            double u = (color[2] - luma) / (2.0D * (1.0D - weights[1]));
            double v = (color[0] - luma) / (2.0D * (1.0D - weights[0]));
            double lumaRange = fullRange ? 255.0D : 219.0D;
            double chromaRange = fullRange ? 255.0D : 224.0D;
            double lumaStart = fullRange ? 0.0D : 16.0D;
            assertArrayEquals(color, convert(info, ((luma * lumaRange) + lumaStart) / 255.0D, ((u * chromaRange) + 128.0D) / 255.0D, ((v * chromaRange) + 128.0D) / 255.0D), 1.0E-5D, "matrix " + matrix);
        }
    }

    private static double @NotNull [] convert(float @NotNull [] info, double y, double u, double v) {
        double[] rgb = new double[3];
        for (int row = 0; row < 3; row++) {
            rgb[row] = (info[row * 4] * y) + (info[(row * 4) + 1] * u) + (info[(row * 4) + 2] * v) + info[(row * 4) + 3];
        }
        return rgb;
    }

    @NotNull
    private static SequenceHeader sequence(int matrix, boolean fullRange, boolean monochrome, int chromaSamplePosition) {
        SequenceHeader sequence = new SequenceHeader();
        sequence.matrixCoefficients = matrix;
        sequence.fullColorRange = fullRange;
        sequence.monoChrome = monochrome;
        sequence.chromaSamplePosition = chromaSamplePosition;
        return sequence;
    }

}

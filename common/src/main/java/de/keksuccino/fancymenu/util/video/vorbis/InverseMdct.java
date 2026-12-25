package de.keksuccino.fancymenu.util.video.vorbis;

import org.jetbrains.annotations.NotNull;

/**
 * The inverse MDCT (section 4.3.7 of the specification) for one block size.<br><br>
 *
 * For a spectrum X with M = blockSize / 2 values, the full result has 2 M values: {@code y[i] = sum of X[k] * cos(pi / (4 M) * (2 i + 1 + M) * (2 k + 1))}. Only M of them are
 * different, the others are mirrored copies: with the DCT-IV {@code u[i] = sum of X[k] * cos(pi / M * (i + 0.5) * (k + 0.5))}, the first half of y is u[M/2] to u[M-1]
 * followed by the same values backwards and negated, and the second half of y is -u[M/2-1] down to -u[0] followed by -u[0] up to -u[M/2-1].
 * So this class only calculates u, through a complex FFT with M / 2 points, and {@link OverlapAdd} does the rest.
 */
final class InverseMdct {

    /** Scales the samples to 16 bits. The sign is negative, because most samples need it. */
    private static final double SCALE = -32768.0D;

    /** M. */
    private final int length;
    /** cos and sin of -pi / M * (k + 1/8) for every FFT point k, both multiplied with the root of the scale, because they get used before and after the FFT. */
    private final float[] twiddles;
    /** Where the FFT needs every input point (bit reversal), as index of its real part. */
    private final short[] inputPositions;
    /**
     * The twiddle factors of the FFT stages behind each other. A stage that combines blocks of n points has 6 values for each of these n points: cos and sin of -2 pi / (4 n)
     * times 1, 2 and 3 times the point.
     */
    private final float[] stageTwiddles;

    InverseMdct(int blockSize) {
        this.length = blockSize / 2;
        int points = this.length / 2;
        this.twiddles = new float[2 * points];
        this.inputPositions = new short[points];
        double scale = Math.sqrt(Math.abs(SCALE));
        int unusedBits = Integer.numberOfLeadingZeros(points - 1);
        for (int k = 0; k < points; k++) {
            double angle = (-Math.PI / this.length) * (k + 0.125D);
            this.twiddles[2 * k] = (float) (Math.cos(angle) * scale);
            this.twiddles[(2 * k) + 1] = (float) (Math.sin(angle) * scale);
            this.inputPositions[k] = (short) (2 * (Integer.reverse(k) >>> unusedBits));
        }
        int size = 0;
        for (int blockPoints = firstBlockPoints(points); blockPoints < points; blockPoints *= 4) size += 6 * blockPoints;
        this.stageTwiddles = new float[size];
        int position = 0;
        for (int blockPoints = firstBlockPoints(points); blockPoints < points; blockPoints *= 4) {
            for (int point = 0; point < blockPoints; point++) {
                for (int factor = 1; factor <= 3; factor++) {
                    double angle = ((-0.5D * Math.PI) / blockPoints) * (point * factor);
                    this.stageTwiddles[position++] = (float) Math.cos(angle);
                    this.stageTwiddles[position++] = (float) Math.sin(angle);
                }
            }
        }
    }

    /**
     * The size of the blocks after the first stage, which either transforms 4 or 8 points, so only stages for 4 blocks are left.
     */
    private static int firstBlockPoints(int points) {
        return ((Integer.numberOfTrailingZeros(points) & 1) == 0) ? 4 : 8;
    }

    /**
     * Replaces the spectrum with {@code -32768 * u}.
     *
     * @param work Scratch memory with at least the same length.
     */
    void transform(float @NotNull [] spectrum, float @NotNull [] work) {
        this.rotateInput(spectrum, work);
        int size = this.length;
        int blockPoints = firstBlockPoints(size / 2);
        if (blockPoints == 4) {
            transform4(work, size);
        } else {
            transform8(work, size);
        }
        int twiddle = 0;
        for (; (2 * blockPoints) < size; blockPoints *= 4) {
            combineBlocks(work, size, 2 * blockPoints, this.stageTwiddles, twiddle);
            twiddle += 6 * blockPoints;
        }
        this.rotateOutput(work, spectrum);
    }

    private void rotateInput(float @NotNull [] spectrum, float @NotNull [] work) {
        float[] twiddles = this.twiddles;
        short[] positions = this.inputPositions;
        int last = this.length - 1;
        for (int k = 0; k < positions.length; k++) {
            float real = spectrum[2 * k];
            float imaginary = spectrum[last - (2 * k)];
            float cos = twiddles[2 * k];
            float sin = twiddles[(2 * k) + 1];
            int position = positions[k];
            work[position] = (real * cos) - (imaginary * sin);
            work[position + 1] = (real * sin) + (imaginary * cos);
        }
    }

    private void rotateOutput(float @NotNull [] work, float @NotNull [] output) {
        float[] twiddles = this.twiddles;
        int last = this.length - 1;
        for (int i = 0; i < last; i += 2) {
            float real = work[i];
            float imaginary = work[i + 1];
            float cos = twiddles[i];
            float sin = twiddles[i + 1];
            // The even values of u are the real parts and the odd ones, backwards, the negated imaginary parts. The scale negates both once more.
            output[i] = (imaginary * sin) - (real * cos);
            output[last - i] = (real * sin) + (imaginary * cos);
        }
    }

    /**
     * FFTs of 4 points in a row. Because of the bit reversal, the points are in the order 0, 2, 1, 3.
     */
    private static void transform4(float @NotNull [] work, int size) {
        for (int i = 0; i < size; i += 8) {
            float sumReal02 = work[i] + work[i + 2];
            float sumImag02 = work[i + 1] + work[i + 3];
            float diffReal02 = work[i] - work[i + 2];
            float diffImag02 = work[i + 1] - work[i + 3];
            float sumReal13 = work[i + 4] + work[i + 6];
            float sumImag13 = work[i + 5] + work[i + 7];
            float diffReal13 = work[i + 4] - work[i + 6];
            float diffImag13 = work[i + 5] - work[i + 7];
            work[i] = sumReal02 + sumReal13;
            work[i + 1] = sumImag02 + sumImag13;
            work[i + 2] = diffReal02 + diffImag13;
            work[i + 3] = diffImag02 - diffReal13;
            work[i + 4] = sumReal02 - sumReal13;
            work[i + 5] = sumImag02 - sumImag13;
            work[i + 6] = diffReal02 - diffImag13;
            work[i + 7] = diffImag02 + diffReal13;
        }
    }

    /**
     * FFTs of 8 points in a row: two FFTs of 4 points (first the even points, then the odd ones), and a last step that combines them.
     */
    private static void transform8(float @NotNull [] work, int size) {
        transform4(work, size);
        float root = (float) Math.sqrt(0.5D);
        for (int i = 0; i < size; i += 16) {
            combine2(work, i, work[i + 8], work[i + 9]);
            combine2(work, i + 2, root * (work[i + 10] + work[i + 11]), root * (work[i + 11] - work[i + 10]));
            combine2(work, i + 4, work[i + 13], -work[i + 12]);
            combine2(work, i + 6, root * (work[i + 15] - work[i + 14]), -root * (work[i + 14] + work[i + 15]));
        }
    }

    private static void combine2(float @NotNull [] work, int even, float oddReal, float oddImag) {
        float evenReal = work[even];
        float evenImag = work[even + 1];
        work[even] = evenReal + oddReal;
        work[even + 1] = evenImag + oddImag;
        work[even + 8] = evenReal - oddReal;
        work[even + 9] = evenImag - oddImag;
    }

    /**
     * Combines 4 finished FFTs to one that is 4 times larger, for all blocks.
     *
     * @param block Number of floats of a finished FFT. In the order of the memory, they belong to the points 0, 2, 1 and 3 of every 4 points.
     */
    private static void combineBlocks(float @NotNull [] work, int size, int block, float @NotNull [] twiddles, int twiddle) {
        for (int start = 0; start < size; start += 4 * block) {
            int w = twiddle;
            for (int i0 = start; i0 < (start + block); i0 += 2) {
                int i2 = i0 + block;
                int i1 = i2 + block;
                int i3 = i1 + block;
                float real1 = (work[i1] * twiddles[w]) - (work[i1 + 1] * twiddles[w + 1]);
                float imag1 = (work[i1] * twiddles[w + 1]) + (work[i1 + 1] * twiddles[w]);
                float real2 = (work[i2] * twiddles[w + 2]) - (work[i2 + 1] * twiddles[w + 3]);
                float imag2 = (work[i2] * twiddles[w + 3]) + (work[i2 + 1] * twiddles[w + 2]);
                float real3 = (work[i3] * twiddles[w + 4]) - (work[i3 + 1] * twiddles[w + 5]);
                float imag3 = (work[i3] * twiddles[w + 5]) + (work[i3 + 1] * twiddles[w + 4]);
                w += 6;
                float sumReal02 = work[i0] + real2;
                float sumImag02 = work[i0 + 1] + imag2;
                float diffReal02 = work[i0] - real2;
                float diffImag02 = work[i0 + 1] - imag2;
                float sumReal13 = real1 + real3;
                float sumImag13 = imag1 + imag3;
                float diffReal13 = real1 - real3;
                float diffImag13 = imag1 - imag3;
                work[i0] = sumReal02 + sumReal13;
                work[i0 + 1] = sumImag02 + sumImag13;
                work[i2] = diffReal02 + diffImag13;
                work[i2 + 1] = diffImag02 - diffReal13;
                work[i1] = sumReal02 - sumReal13;
                work[i1 + 1] = sumImag02 - sumImag13;
                work[i3] = diffReal02 - diffImag13;
                work[i3 + 1] = diffImag02 + diffReal13;
            }
        }
    }

}

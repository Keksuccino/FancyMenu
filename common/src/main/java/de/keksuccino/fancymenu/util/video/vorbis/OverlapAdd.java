package de.keksuccino.fancymenu.util.video.vorbis;

import org.jetbrains.annotations.NotNull;

/**
 * Applies the windows, adds the overlapping halves of two blocks and converts the result to 16 bits (sections 4.3.1 and 4.3.8 of the specification).<br><br>
 *
 * The shape of the overlap comes from the sizes of the two blocks and not from the window flags in the packets, which the specification allows ("Window shape decode" in
 * section 1.3.2). It's always the same in intact files, and it still gives a clean transition when packets are missing.
 */
final class OverlapAdd {

    /** The rising half of the windows of both block sizes. The falling half is the same backwards. */
    private final float[] shortSlope;
    private final float[] longSlope;

    OverlapAdd(int shortBlockSize, int longBlockSize) {
        this.shortSlope = createSlope(shortBlockSize / 2);
        this.longSlope = (longBlockSize == shortBlockSize) ? this.shortSlope : createSlope(longBlockSize / 2);
    }

    private static float @NotNull [] createSlope(int length) {
        float[] slope = new float[length];
        for (int i = 0; i < length; i++) {
            double sine = Math.sin(((i + 0.5D) / length) * (Math.PI / 2.0D));
            slope[i] = (float) Math.sin((Math.PI / 2.0D) * sine * sine);
        }
        return slope;
    }

    /**
     * Writes the samples between the center of the previous block and the center of the current one, which are a quarter of both block sizes together.
     *
     * @param previous The result of {@link InverseMdct#transform(float[], float[])} for the previous block. Only the first half of it is needed.
     * @param previousLength Half of the previous block size.
     * @param current The result for the current block. Only the second half of it is needed.
     * @param step Distance between two samples in the output.
     */
    void write(float @NotNull [] previous, int previousLength, float @NotNull [] current, int currentLength, short @NotNull [] output, int outputOffset, int step) {
        float[] slope = (Math.min(previousLength, currentLength) == this.shortSlope.length) ? this.shortSlope : this.longSlope;
        int overlap = slope.length;
        // A block that is longer than the overlap has a flat part with nothing to add
        int position = outputOffset;
        for (int i = (previousLength / 2) - 1; i >= (overlap / 2); i--) {
            output[position] = toSample(previous[i]);
            position += step;
        }
        writeOverlap(previous, current, currentLength - (overlap / 2), slope, output, position, step);
        position += overlap * step;
        for (int i = currentLength - (overlap / 2) - 1; i >= (currentLength / 2); i--) {
            output[position] = toSample(current[i]);
            position += step;
        }
    }

    /**
     * Calculates the overlapping samples from both ends to the middle, because two mirrored samples need the same values.
     */
    private static void writeOverlap(float @NotNull [] previous, float @NotNull [] current, int currentStart, float @NotNull [] slope, short @NotNull [] output, int start, int step) {
        int last = slope.length - 1;
        int half = slope.length / 2;
        int left = start;
        int right = start + (last * step);
        for (int i = 0; i < half; i++) {
            float falling = previous[half - 1 - i];
            float rising = current[currentStart + i];
            float low = slope[i];
            float high = slope[last - i];
            output[left] = toSample((falling * high) - (rising * low));
            output[right] = toSample((falling * low) + (rising * high));
            left += step;
            right -= step;
        }
    }

    private static short toSample(float value) {
        // Broken files can cause infinite and NaN values. The cast turns NaN into 0, that's silence.
        int sample = (int) Math.floor(value + 0.5F);
        return (short) Math.max(Short.MIN_VALUE, Math.min(Short.MAX_VALUE, sample));
    }

}

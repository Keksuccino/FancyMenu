package de.keksuccino.fancymenu.util.video.vorbis;

import de.keksuccino.fancymenu.util.video.VideoFormatException;
import org.jetbrains.annotations.NotNull;
import java.util.Arrays;

/**
 * Floor type 0, the frequency response of a filter (section 6 of the specification). Only very old encoders used it.
 */
final class Floor0 extends Floor {

    /** Extremely loud, 1 is the normal maximum. Larger values would leave the range of a float in the next steps and destroy the whole block. */
    private static final double MAX_VALUE = 1.0E20D;

    private final int order;
    private final int amplitudeBits;
    private final int amplitudeOffset;
    private final Codebook[] codebooks;
    private final Bands shortBands;
    private final Bands longBands;
    private final float[] coefficients;
    /** 2 * cos(coefficient) for every coefficient. The curve reacts extremely to tiny differences of them, so floats aren't enough here. */
    private final double[] cosines;

    /**
     * Reads the configuration (section 6.2.1).
     */
    Floor0(@NotNull BitReader reader, @NotNull Codebook @NotNull [] allCodebooks, int shortLength, int longLength) throws VideoFormatException {
        this.order = reader.require(8);
        int rate = reader.require(16);
        int barkMapSize = reader.require(16);
        this.amplitudeBits = reader.require(6);
        this.amplitudeOffset = reader.require(8);
        if ((this.order == 0) || (rate == 0) || (barkMapSize == 0)) throw BitReader.broken("floor 0 has invalid values");
        this.codebooks = new Codebook[reader.require(4) + 1];
        for (int i = 0; i < this.codebooks.length; i++) {
            int codebook = reader.require(8);
            if ((codebook >= allCodebooks.length) || !allCodebooks[codebook].hasVectors()) throw BitReader.broken("floor 0 uses an invalid codebook");
            this.codebooks[i] = allCodebooks[codebook];
        }
        this.shortBands = Bands.create(shortLength, rate, barkMapSize);
        this.longBands = (longLength == shortLength) ? this.shortBands : Bands.create(longLength, rate, barkMapSize);
        this.coefficients = new float[this.order];
        this.cosines = new double[this.order];
    }

    @Override
    boolean decode(@NotNull BitReader reader, float @NotNull [] curve, int length) {
        // Section 6.2.2
        int highBits = Math.max(this.amplitudeBits - 32, 0);
        long amplitude = reader.read(this.amplitudeBits - highBits) & 0xFFFFFFFFL;
        amplitude |= (long) reader.read(highBits) << 32;
        if (reader.isExhausted() || (amplitude == 0L)) return false;
        int number = reader.read(BitReader.ilog(this.codebooks.length));
        if (reader.isExhausted() || (number >= this.codebooks.length)) return false;
        Codebook codebook = this.codebooks[number];
        float[] coefficients = this.coefficients;
        Arrays.fill(coefficients, 0.0F);
        // The step list of the specification jumps back to "last = 0", which would make the variable useless. It means that every vector continues from the end of the
        // previous one, and that's also what encoders expect.
        float last = 0.0F;
        for (int start = 0; start < this.order; start += codebook.dimensions) {
            int end = Math.min(start + codebook.dimensions, this.order);
            if (!codebook.addVectors(reader, coefficients, start, end)) return false;
            for (int i = start; i < end; i++) coefficients[i] += last;
            last = coefficients[end - 1];
        }
        double scale = (amplitude * (double) this.amplitudeOffset) / (Math.pow(2.0D, this.amplitudeBits) - 1.0D);
        this.calculateCurve(curve, (length == this.longBands.length()) ? this.longBands : this.shortBands, scale);
        return true;
    }

    /**
     * Section 6.2.3.
     */
    private void calculateCurve(float @NotNull [] curve, @NotNull Bands bands, double scale) {
        double[] cosines = this.cosines;
        for (int i = 0; i < cosines.length; i++) cosines[i] = 2.0D * Math.cos(this.coefficients[i]);
        boolean odd = (cosines.length & 1) != 0;
        int position = 0;
        for (int band = 0; band < bands.ends.length; band++) {
            // 4 * (cos(a) - cos(b))^2 is the same as (2 * cos(a) - 2 * cos(b))^2
            double cosine = bands.cosines[band];
            double p = 1.0D;
            double q = 1.0D;
            int i = 0;
            for (; i < (cosines.length - 1); i += 2) {
                double evenDifference = cosines[i] - cosine;
                double oddDifference = cosines[i + 1] - cosine;
                q *= evenDifference * evenDifference;
                p *= oddDifference * oddDifference;
            }
            if (odd) {
                double difference = cosines[i] - cosine;
                q *= difference * difference * 0.25D;
                p *= 1.0D - (cosine * cosine * 0.25D);
            } else {
                q *= (2.0D + cosine) * 0.25D;
                p *= (2.0D - cosine) * 0.25D;
            }
            float value = (float) Math.min(Math.exp(DECIBEL * ((scale / Math.sqrt(p + q)) - this.amplitudeOffset)), MAX_VALUE);
            Arrays.fill(curve, position, bands.ends[band], value);
            position = bands.ends[band];
        }
    }

    /**
     * The "map" of section 6.2.3 for one block size. Neighbors with the same map element have the same value in the curve, together they are a band.
     *
     * @param ends Where every band ends in the curve.
     * @param cosines 2 * cos(omega) of every band.
     */
    private record Bands(int length, int @NotNull [] ends, double @NotNull [] cosines) {

        @NotNull
        private static Bands create(int length, int rate, int barkMapSize) {
            int[] ends = new int[length];
            double[] cosines = new double[length];
            int count = 0;
            int previous = -1;
            for (int i = 0; i < length; i++) {
                int element = Math.min(barkMapSize - 1, (int) Math.floor(bark((rate * (double) i) / (2.0D * length)) * (barkMapSize / bark(0.5D * rate))));
                if (element != previous) {
                    cosines[count++] = 2.0D * Math.cos((Math.PI * element) / barkMapSize);
                    previous = element;
                }
                ends[count - 1] = i + 1;
            }
            return new Bands(length, Arrays.copyOf(ends, count), Arrays.copyOf(cosines, count));
        }

        private static double bark(double frequency) {
            return (13.1D * Math.atan(0.00074D * frequency)) + (2.24D * Math.atan(0.0000000185D * frequency * frequency)) + (0.0001D * frequency);
        }

    }

}

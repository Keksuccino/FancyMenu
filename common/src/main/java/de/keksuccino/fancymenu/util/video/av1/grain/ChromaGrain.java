package de.keksuccino.fancymenu.util.video.av1.grain;

import de.keksuccino.fancymenu.util.video.av1.header.FilmGrainParams;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import static de.keksuccino.fancymenu.util.video.av1.ByteAccess.LONGS;

/**
 * The film grain of a chroma plane. How strong the noise of a pixel is depends on the luma pixels at the same place, and sometimes also on the chroma pixel itself.
 */
final class ChromaGrain {

    private final GrainTemplate template = new GrainTemplate(GrainTemplate.CHROMA_WIDTH, GrainTemplate.CHROMA_HEIGHT);
    private final NoiseTable ownTable = new NoiseTable();
    private final int[] valueScaling = new int[256];
    /** The own table, or the one of the other chroma plane if both are the same. */
    private NoiseTable table = this.ownTable;
    private int seed;
    private boolean overlap;
    /** If the scaling depends on the chroma pixels. */
    private boolean mixed;
    private int lumaFactor;
    private int chromaFactor;
    private int mixOffset;
    private int min;
    private int max;

    /**
     * @param scaling ScalingLut of the plane.
     * @param luma The luma grain, NULL if the luma plane has none.
     * @param other The other chroma plane if it's prepared already, otherwise NULL.
     */
    void prepare(@NotNull FilmGrainParams params, boolean secondPlane, int @NotNull [] scaling, @Nullable GrainTemplate luma, @Nullable ChromaGrain other, boolean identityMatrix) {
        this.seed = params.grainSeed;
        this.overlap = params.overlapFlag;
        this.min = params.clipToRestrictedRange ? 16 : 0;
        this.max = !params.clipToRestrictedRange ? 255 : (identityMatrix ? 235 : 240);
        this.lumaFactor = params.chromaScalingFromLuma ? 64 : ((secondPlane ? params.crLumaMult : params.cbLumaMult) - 128);
        this.chromaFactor = params.chromaScalingFromLuma ? 0 : ((secondPlane ? params.crMult : params.cbMult) - 128);
        this.mixOffset = params.chromaScalingFromLuma ? 0 : ((secondPlane ? params.crOffset : params.cbOffset) - 256);
        this.mixed = this.chromaFactor != 0;
        int templateSeed = params.grainSeed ^ (secondPlane ? 0x49D8 : 0xB524);
        this.template.generate(templateSeed, params.grainScaleShift, secondPlane ? params.arCoeffsCr : params.arCoeffsCb, params.arCoeffLag, params.arCoeffShift, luma);
        // Without the chroma pixels, the mixed value only depends on the luma value, so the table can use the luma value directly
        for (int value = 0; value < 256; value++) {
            int index = this.mixed ? value : Math.max(0, Math.min(255, ((value * this.lumaFactor) >> 6) + this.mixOffset));
            this.valueScaling[value] = scaling[index];
        }
        if ((other != null) && other.table.matches(this.valueScaling)) {
            this.table = other.table;
        } else {
            this.table = this.ownTable;
            this.table.update(this.valueScaling, params.grainScaling, false, 0, 255);
        }
    }

    /**
     * Writes the average of every pair of luma pixels, 8 of them at once.
     */
    static void averageLuma(byte @NotNull [] source, int sourcePosition, byte @NotNull [] target, int position, int width) {
        for (int x = 0; x < width; x += 16) {
            long left = average((long) LONGS.get(source, sourcePosition + x));
            long right = average((long) LONGS.get(source, sourcePosition + x + 8));
            LONGS.set(target, position + (x >> 1), left | (right << 32));
        }
        // The last pixel of an odd width has no neighbor
        if ((width & 1) != 0) target[position + (width >> 1)] = source[sourcePosition + width - 1];
    }

    /**
     * The averages of four pairs of pixels in the lower 4 bytes.
     */
    private static long average(long pixels) {
        long lanes = (((pixels & GrainRows.EVEN) + ((pixels >>> 8) & GrainRows.EVEN) + GrainRows.LANES) >>> 1) & GrainRows.EVEN;
        lanes = (lanes | (lanes >>> 8)) & 0x0000FFFF0000FFFFL;
        return (lanes | (lanes >>> 16)) & 0xFFFFFFFFL;
    }

    /**
     * @param luma The array with the averages of the luma pixels.
     */
    void writeRow(byte @NotNull [] source, int sourcePosition, byte @NotNull [] luma, int lumaPosition, byte @NotNull [] target, int position, int stride, int width, int y) {
        // The target holds the noise until the pixels replace it
        GrainRows.writeChroma(this.template.grain, this.seed, y >> 4, y & 15, target, position, stride, width, this.overlap);
        if (this.mixed) {
            this.addMixedNoise(source, sourcePosition, luma, lumaPosition, target, position, width);
        } else {
            this.addNoise(source, sourcePosition, luma, lumaPosition, target, position, width);
        }
    }

    private void addNoise(byte[] source, int sourcePosition, byte[] luma, int lumaPosition, byte[] target, int position, int width) {
        byte[] table = this.table.entries;
        // The noise of the table has a bias of 128
        long low = GrainRows.LANES * (this.min + 128);
        long offset = GrainRows.LANES * (this.min + 255 - this.max);
        long headroom = GrainRows.LANES * (255 - this.max);
        for (int x = 0; x < width; x += 8) {
            long pixels = (long) LONGS.get(source, sourcePosition + x);
            long values = (long) LONGS.get(luma, lumaPosition + x);
            long noise = (long) LONGS.get(target, position + x);
            long even = NoiseTable.lookup(table, ((values & GrainRows.EVEN) << 8) | (noise & GrainRows.EVEN));
            long odd = NoiseTable.lookup(table, (values & ~GrainRows.EVEN) | ((noise >>> 8) & GrainRows.EVEN));
            LONGS.set(target, position + x, combine((pixels & GrainRows.EVEN) + even, ((pixels >>> 8) & GrainRows.EVEN) + odd, low, offset, headroom));
        }
    }

    private void addMixedNoise(byte[] source, int sourcePosition, byte[] luma, int lumaPosition, byte[] target, int position, int width) {
        byte[] table = this.table.entries;
        long low = GrainRows.LANES * (this.min + 128);
        long offset = GrainRows.LANES * (this.min + 255 - this.max);
        long headroom = GrainRows.LANES * (255 - this.max);
        long lumaFactor = this.lumaFactor;
        long chromaFactor = this.chromaFactor;
        long mixLow = GrainRows.LANES * (1024 - this.mixOffset);
        for (int x = 0; x < width; x += 8) {
            long pixels = (long) LONGS.get(source, sourcePosition + x);
            long values = (long) LONGS.get(luma, lumaPosition + x);
            long noise = (long) LONGS.get(target, position + x);
            long evenPixels = pixels & GrainRows.EVEN;
            long oddPixels = (pixels >>> 8) & GrainRows.EVEN;
            long even = mix((values & GrainRows.EVEN) * lumaFactor, evenPixels * chromaFactor, mixLow);
            long odd = mix(((values >>> 8) & GrainRows.EVEN) * lumaFactor, oddPixels * chromaFactor, mixLow);
            even = NoiseTable.lookup(table, (even << 8) | (noise & GrainRows.EVEN));
            odd = NoiseTable.lookup(table, (odd << 8) | ((noise >>> 8) & GrainRows.EVEN));
            LONGS.set(target, position + x, combine(evenPixels + even, oddPixels + odd, low, offset, headroom));
        }
    }

    /**
     * Clamps the even and the odd pixels, which still have the bias of 128, and puts them together. It's rare that chroma pixels have to get clamped, so it tests all 8 of
     * them at once first.
     */
    private static long combine(long even, long odd, long low, long offset, long headroom) {
        // Adding toMin sets the top bit of a lane if its pixel isn't below min, adding toMax sets it if the pixel is above max
        long toMin = GrainRows.TOP_BITS - low;
        long toMax = (GrainRows.LANES * (0x7FFF - 128 - 255)) + headroom;
        long inside = (even + toMin) & (odd + toMin) & ~((even + toMax) | (odd + toMax)) & GrainRows.TOP_BITS;
        if (inside == GrainRows.TOP_BITS) return even + (odd << 8) - GrainRows.BYTES_128;
        return GrainRows.clamp(even, low, offset, headroom) | (GrainRows.clamp(odd, low, offset, headroom) << 8);
    }

    /**
     * Clip1( ( combined >> 6 ) + offset ) of the specification for four lanes. The sum of both products needs 17 bits, so it gets halved while adding them, which doesn't
     * change the result, because the lowest bit gets shifted out anyway.
     *
     * @param mixLow 1024 minus the offset in all lanes. The 1024 are what is left of the biases.
     */
    private static long mix(long luma, long chroma, long mixLow) {
        // Every product is between -32640 and 32640, the bias makes the lanes unsigned
        luma += GrainRows.LANES * 32768;
        chroma += GrainRows.LANES * 32768;
        long half = (luma & chroma) + (((luma ^ chroma) >>> 1) & (GrainRows.LANES * 0x7FFF));
        return GrainRows.clampToByte((half >>> 5) & (GrainRows.LANES * 0x07FF), mixLow);
    }

}

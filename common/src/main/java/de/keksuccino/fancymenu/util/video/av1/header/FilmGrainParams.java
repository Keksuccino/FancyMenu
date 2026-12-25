package de.keksuccino.fancymenu.util.video.av1.header;

import org.jetbrains.annotations.NotNull;

/**
 * The film grain parameters of a frame (section 5.9.30 of the specification). The fields have the names of the syntax elements.
 */
public final class FilmGrainParams {

    public boolean applyGrain;
    public int grainSeed;
    public int numYPoints;
    public final int[] pointYValue = new int[16];
    public final int[] pointYScaling = new int[16];
    public boolean chromaScalingFromLuma;
    public int numCbPoints;
    public final int[] pointCbValue = new int[16];
    public final int[] pointCbScaling = new int[16];
    public int numCrPoints;
    public final int[] pointCrValue = new int[16];
    public final int[] pointCrScaling = new int[16];
    /** grain_scaling_minus_8 + 8. */
    public int grainScaling;
    public int arCoeffLag;
    /** The coefficients without the offset of 128 they have in the bitstream. */
    public final int[] arCoeffsY = new int[24];
    public final int[] arCoeffsCb = new int[25];
    public final int[] arCoeffsCr = new int[25];
    /** ar_coeff_shift_minus_6 + 6. */
    public int arCoeffShift;
    public int grainScaleShift;
    public int cbMult;
    public int cbLumaMult;
    public int cbOffset;
    public int crMult;
    public int crLumaMult;
    public int crOffset;
    public boolean overlapFlag;
    public boolean clipToRestrictedRange;

    /**
     * Frames can take over the parameters of a reference frame, but with another grain seed. So every frame needs its own object.
     */
    @NotNull
    public FilmGrainParams copy() {
        FilmGrainParams copy = new FilmGrainParams();
        copy.applyGrain = this.applyGrain;
        copy.grainSeed = this.grainSeed;
        copy.numYPoints = this.numYPoints;
        copy.chromaScalingFromLuma = this.chromaScalingFromLuma;
        copy.numCbPoints = this.numCbPoints;
        copy.numCrPoints = this.numCrPoints;
        copy.grainScaling = this.grainScaling;
        copy.arCoeffLag = this.arCoeffLag;
        copy.arCoeffShift = this.arCoeffShift;
        copy.grainScaleShift = this.grainScaleShift;
        copy.cbMult = this.cbMult;
        copy.cbLumaMult = this.cbLumaMult;
        copy.cbOffset = this.cbOffset;
        copy.crMult = this.crMult;
        copy.crLumaMult = this.crLumaMult;
        copy.crOffset = this.crOffset;
        copy.overlapFlag = this.overlapFlag;
        copy.clipToRestrictedRange = this.clipToRestrictedRange;
        copyArray(this.pointYValue, copy.pointYValue);
        copyArray(this.pointYScaling, copy.pointYScaling);
        copyArray(this.pointCbValue, copy.pointCbValue);
        copyArray(this.pointCbScaling, copy.pointCbScaling);
        copyArray(this.pointCrValue, copy.pointCrValue);
        copyArray(this.pointCrScaling, copy.pointCrScaling);
        copyArray(this.arCoeffsY, copy.arCoeffsY);
        copyArray(this.arCoeffsCb, copy.arCoeffsCb);
        copyArray(this.arCoeffsCr, copy.arCoeffsCr);
        return copy;
    }

    private static void copyArray(int @NotNull [] source, int @NotNull [] target) {
        System.arraycopy(source, 0, target, 0, source.length);
    }

}

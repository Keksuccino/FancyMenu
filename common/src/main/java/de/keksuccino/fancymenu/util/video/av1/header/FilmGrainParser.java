package de.keksuccino.fancymenu.util.video.av1.header;

import de.keksuccino.fancymenu.util.video.VideoFormatException;
import de.keksuccino.fancymenu.util.video.av1.Av1Constants;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Parses film grain parameters (section 5.9.30 of the specification).
 */
final class FilmGrainParser {

    private static final int MAX_LUMA_POINTS = 14;
    private static final int MAX_CHROMA_POINTS = 10;

    private FilmGrainParser() {
    }

    @NotNull
    static FilmGrainParams parse(@NotNull BitReader bits, @NotNull FrameHeader header, @Nullable FrameHeader @NotNull [] references) throws VideoFormatException {
        FilmGrainParams params = new FilmGrainParams();
        params.applyGrain = bits.readFlag();
        if (!params.applyGrain) return params;
        params.grainSeed = bits.readBits(16);
        boolean updateGrain = (header.frameType != Av1Constants.INTER_FRAME) || bits.readFlag();
        if (!updateGrain) {
            FilmGrainParams loaded = findReference(header, references, bits.readBits(3)).filmGrain.copy();
            loaded.grainSeed = params.grainSeed;
            return loaded;
        }
        params.numYPoints = readPoints(bits, params.pointYValue, params.pointYScaling, MAX_LUMA_POINTS);
        params.chromaScalingFromLuma = !header.sequence.monoChrome && bits.readFlag();
        // The decoder only supports 4:2:0, where chroma planes without luma points never have points
        if (!header.sequence.monoChrome && !params.chromaScalingFromLuma && (params.numYPoints > 0)) {
            params.numCbPoints = readPoints(bits, params.pointCbValue, params.pointCbScaling, MAX_CHROMA_POINTS);
            params.numCrPoints = readPoints(bits, params.pointCrValue, params.pointCrScaling, MAX_CHROMA_POINTS);
            if ((params.numCbPoints == 0) != (params.numCrPoints == 0)) throw FrameHeaderParser.broken("AV1 film grain has points for only one chroma plane");
        }
        params.grainScaling = bits.readBits(2) + 8;
        params.arCoeffLag = bits.readBits(2);
        int numPosLuma = 2 * params.arCoeffLag * (params.arCoeffLag + 1);
        int numPosChroma = (params.numYPoints > 0) ? (numPosLuma + 1) : numPosLuma;
        if (params.numYPoints > 0) readCoefficients(bits, params.arCoeffsY, numPosLuma);
        if (params.chromaScalingFromLuma || (params.numCbPoints > 0)) readCoefficients(bits, params.arCoeffsCb, numPosChroma);
        if (params.chromaScalingFromLuma || (params.numCrPoints > 0)) readCoefficients(bits, params.arCoeffsCr, numPosChroma);
        params.arCoeffShift = bits.readBits(2) + 6;
        params.grainScaleShift = bits.readBits(2);
        if (params.numCbPoints > 0) {
            params.cbMult = bits.readBits(8);
            params.cbLumaMult = bits.readBits(8);
            params.cbOffset = bits.readBits(9);
        }
        if (params.numCrPoints > 0) {
            params.crMult = bits.readBits(8);
            params.crLumaMult = bits.readBits(8);
            params.crOffset = bits.readBits(9);
        }
        params.overlapFlag = bits.readFlag();
        params.clipToRestrictedRange = bits.readFlag();
        return params;
    }

    /**
     * The parameters can only come from one of the reference frames of the frame.
     */
    @NotNull
    private static FrameHeader findReference(@NotNull FrameHeader header, @Nullable FrameHeader @NotNull [] references, int slot) throws VideoFormatException {
        for (int used : header.refFrameIdx) {
            if (used == slot) return references[slot];
        }
        throw FrameHeaderParser.broken("AV1 film grain comes from an unused reference frame");
    }

    /**
     * Reads the points of a scaling function. The values have to get larger from point to point.
     *
     * @return The number of points.
     */
    private static int readPoints(@NotNull BitReader bits, int @NotNull [] values, int @NotNull [] scaling, int maxPoints) throws VideoFormatException {
        int points = bits.readBits(4);
        if (points > maxPoints) throw FrameHeaderParser.broken("AV1 film grain has too many points");
        for (int i = 0; i < points; i++) {
            values[i] = bits.readBits(8);
            scaling[i] = bits.readBits(8);
            if ((i > 0) && (values[i] <= values[i - 1])) throw FrameHeaderParser.broken("AV1 film grain points are in the wrong order");
        }
        return points;
    }

    private static void readCoefficients(@NotNull BitReader bits, int @NotNull [] coefficients, int count) throws VideoFormatException {
        for (int i = 0; i < count; i++) {
            coefficients[i] = bits.readBits(8) - 128;
        }
    }

}

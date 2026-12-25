package de.keksuccino.fancymenu.util.video.av1.header;

import de.keksuccino.fancymenu.util.video.VideoFormatException;
import de.keksuccino.fancymenu.util.video.av1.Av1Constants;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Parses the global motion parameters of a frame (sections 5.9.24 to 5.9.29 of the specification).
 */
final class GlobalMotionParser {

    private static final int GM_ABS_ALPHA_BITS = 12;
    private static final int GM_ALPHA_PREC_BITS = 15;
    private static final int GM_ABS_TRANS_ONLY_BITS = 9;
    private static final int GM_TRANS_ONLY_PREC_BITS = 3;
    private static final int GM_ABS_TRANS_BITS = 12;
    private static final int GM_TRANS_PREC_BITS = 6;
    /** The parameters of a model without any motion. */
    private static final int[] IDENTITY_PARAMS = {0, 0, 1 << Av1Constants.WARPEDMODEL_PREC_BITS, 0, 0, 1 << Av1Constants.WARPEDMODEL_PREC_BITS};

    private GlobalMotionParser() {
    }

    /**
     * @param previous The frame that primary_ref_frame points to, NULL for PRIMARY_REF_NONE.
     */
    static void parse(@NotNull BitReader bits, @NotNull FrameHeader header, @Nullable FrameHeader previous) throws VideoFormatException {
        for (int ref = Av1Constants.LAST_FRAME; ref <= Av1Constants.ALTREF_FRAME; ref++) {
            int[] params = header.gmParams[ref];
            System.arraycopy(IDENTITY_PARAMS, 0, params, 0, params.length);
            if (header.frameIsIntra) continue;
            int type = readType(bits);
            header.gmType[ref] = type;
            int[] previousParams = (previous != null) ? previous.gmParams[ref] : IDENTITY_PARAMS;
            if (type >= Av1Constants.ROTZOOM) {
                params[2] = readMatrixParam(bits, previousParams[2], 1 << Av1Constants.WARPEDMODEL_PREC_BITS);
                params[3] = readMatrixParam(bits, previousParams[3], 0);
                boolean affine = type == Av1Constants.AFFINE;
                params[4] = affine ? readMatrixParam(bits, previousParams[4], 0) : -params[3];
                params[5] = affine ? readMatrixParam(bits, previousParams[5], 1 << Av1Constants.WARPEDMODEL_PREC_BITS) : params[2];
            }
            if (type >= Av1Constants.TRANSLATION) {
                int absBits = GM_ABS_TRANS_BITS;
                int precBits = GM_TRANS_PREC_BITS;
                if (type == Av1Constants.TRANSLATION) {
                    int lowPrecision = header.allowHighPrecisionMv ? 0 : 1;
                    absBits = GM_ABS_TRANS_ONLY_BITS - lowPrecision;
                    precBits = GM_TRANS_ONLY_PREC_BITS - lowPrecision;
                }
                params[0] = readParam(bits, previousParams[0], 0, absBits, precBits);
                params[1] = readParam(bits, previousParams[1], 0, absBits, precBits);
            }
        }
    }

    private static int readType(@NotNull BitReader bits) throws VideoFormatException {
        boolean isGlobal = bits.readFlag();
        if (!isGlobal) return Av1Constants.IDENTITY;
        boolean isRotZoom = bits.readFlag();
        if (isRotZoom) return Av1Constants.ROTZOOM;
        boolean isTranslation = bits.readFlag();
        return isTranslation ? Av1Constants.TRANSLATION : Av1Constants.AFFINE;
    }

    private static int readMatrixParam(@NotNull BitReader bits, int previous, int center) throws VideoFormatException {
        return readParam(bits, previous, center, GM_ABS_ALPHA_BITS, GM_ALPHA_PREC_BITS);
    }

    /**
     * read_global_param of the specification.
     *
     * @param previous Value of the same parameter in the previous frame.
     * @param center The value that stands for no motion.
     */
    private static int readParam(@NotNull BitReader bits, int previous, int center, int absBits, int precBits) throws VideoFormatException {
        int precDiff = Av1Constants.WARPEDMODEL_PREC_BITS - precBits;
        int max = 1 << absBits;
        int reference = (previous >> precDiff) - (center >> precDiff);
        int value = readUnsignedSubexpWithRef(bits, (2 * max) + 1, reference + max) - max;
        return (value << precDiff) + center;
    }

    /**
     * decode_unsigned_subexp_with_ref of the specification: a number from 0 to {@code values - 1}. Numbers close to the reference need fewer bits.
     */
    private static int readUnsignedSubexpWithRef(@NotNull BitReader bits, int values, int reference) throws VideoFormatException {
        int value = readSubexp(bits, values);
        if ((reference << 1) <= values) return inverseRecenter(reference, value);
        return values - 1 - inverseRecenter(values - 1 - reference, value);
    }

    private static int readSubexp(@NotNull BitReader bits, int values) throws VideoFormatException {
        int start = 0;
        int rangeBits = 3;
        boolean first = true;
        while (values > start + (3 << rangeBits)) {
            boolean more = bits.readFlag();
            if (!more) return bits.readBits(rangeBits) + start;
            start += 1 << rangeBits;
            // The first two ranges have the same size, every range after them is twice as large as the one before
            if (!first) rangeBits++;
            first = false;
        }
        return bits.readNonSymmetric(values - start) + start;
    }

    private static int inverseRecenter(int reference, int value) {
        if (value > (2 * reference)) return value;
        return ((value & 1) != 0) ? (reference - ((value + 1) >> 1)) : (reference + (value >> 1));
    }

}

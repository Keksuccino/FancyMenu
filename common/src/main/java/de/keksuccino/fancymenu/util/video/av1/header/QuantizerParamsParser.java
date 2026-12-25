package de.keksuccino.fancymenu.util.video.av1.header;

import de.keksuccino.fancymenu.util.video.VideoFormatException;
import de.keksuccino.fancymenu.util.video.av1.Av1Constants;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.Arrays;

/**
 * Parses the quantizer and segmentation parameters of a frame, and how blocks can change them (sections 5.9.12 to 5.9.14, 5.9.17 and 5.9.18 of the specification).
 */
final class QuantizerParamsParser {

    private static final int[] SEGMENTATION_FEATURE_BITS = {8, 6, 6, 6, 6, 3, 0, 0};
    private static final int[] SEGMENTATION_FEATURE_MAX = {255, Av1Constants.MAX_LOOP_FILTER, Av1Constants.MAX_LOOP_FILTER, Av1Constants.MAX_LOOP_FILTER, Av1Constants.MAX_LOOP_FILTER, 7, 0, 0};
    /** The features before this one have signed values. */
    private static final int FIRST_UNSIGNED_FEATURE = Av1Constants.SEG_LVL_REF_FRAME;
    /** The quantizer matrix level that stands for no matrix. */
    private static final int NO_QMATRIX = 15;

    private QuantizerParamsParser() {
    }

    /**
     * @param previous The frame that primary_ref_frame points to, NULL for PRIMARY_REF_NONE.
     */
    static void parse(@NotNull BitReader bits, @NotNull FrameHeader header, @Nullable FrameHeader previous) throws VideoFormatException {
        readQuantization(bits, header);
        readSegmentation(bits, header, previous);
        header.deltaQPresent = (header.baseQIdx > 0) && bits.readFlag();
        if (header.deltaQPresent) {
            header.deltaQRes = bits.readBits(2);
            header.deltaLfPresent = !header.allowIntrabc && bits.readFlag();
            if (header.deltaLfPresent) {
                header.deltaLfRes = bits.readBits(2);
                header.deltaLfMulti = bits.readFlag();
            }
        }
        setLossless(header);
    }

    private static void readQuantization(@NotNull BitReader bits, @NotNull FrameHeader header) throws VideoFormatException {
        SequenceHeader sequence = header.sequence;
        header.baseQIdx = bits.readBits(8);
        header.deltaQYDc = readDeltaQ(bits);
        if (!sequence.monoChrome) {
            boolean diffUvDelta = sequence.separateUvDeltaQ && bits.readFlag();
            header.deltaQUDc = readDeltaQ(bits);
            header.deltaQUAc = readDeltaQ(bits);
            header.deltaQVDc = diffUvDelta ? readDeltaQ(bits) : header.deltaQUDc;
            header.deltaQVAc = diffUvDelta ? readDeltaQ(bits) : header.deltaQUAc;
        }
        header.usingQmatrix = bits.readFlag();
        if (header.usingQmatrix) {
            header.qmY = bits.readBits(4);
            header.qmU = bits.readBits(4);
            header.qmV = sequence.separateUvDeltaQ ? bits.readBits(4) : header.qmU;
        }
    }

    private static int readDeltaQ(@NotNull BitReader bits) throws VideoFormatException {
        return bits.readFlag() ? bits.readSigned(7) : 0;
    }

    private static void readSegmentation(@NotNull BitReader bits, @NotNull FrameHeader header, @Nullable FrameHeader previous) throws VideoFormatException {
        header.segmentationEnabled = bits.readFlag();
        // Without segmentation, all features stay at 0
        if (!header.segmentationEnabled) return;
        if (previous == null) {
            header.segmentationUpdateMap = true;
            header.segmentationUpdateData = true;
        } else {
            header.segmentationUpdateMap = bits.readFlag();
            header.segmentationTemporalUpdate = header.segmentationUpdateMap && bits.readFlag();
            header.segmentationUpdateData = bits.readFlag();
        }
        if (header.segmentationUpdateData) {
            readFeatures(bits, header);
        } else {
            loadSegmentation(header, previous);
        }
        for (int segment = 0; segment < Av1Constants.MAX_SEGMENTS; segment++) {
            for (int feature = 0; feature < Av1Constants.SEG_LVL_MAX; feature++) {
                if (!header.featureEnabled[segment][feature]) continue;
                header.lastActiveSegId = segment;
                if (feature >= Av1Constants.SEG_LVL_REF_FRAME) header.segIdPreSkip = true;
            }
        }
    }

    private static void readFeatures(@NotNull BitReader bits, @NotNull FrameHeader header) throws VideoFormatException {
        for (int segment = 0; segment < Av1Constants.MAX_SEGMENTS; segment++) {
            for (int feature = 0; feature < Av1Constants.SEG_LVL_MAX; feature++) {
                boolean enabled = bits.readFlag();
                if (!enabled) continue;
                int bitsToRead = SEGMENTATION_FEATURE_BITS[feature];
                int limit = SEGMENTATION_FEATURE_MAX[feature];
                int value = (feature < FIRST_UNSIGNED_FEATURE) ? bits.readSigned(1 + bitsToRead) : bits.readBits(bitsToRead);
                header.featureEnabled[segment][feature] = true;
                header.featureData[segment][feature] = Math.max(-limit, Math.min(limit, value));
            }
        }
    }

    /**
     * load_segmentation_params of the specification (section 7.21).
     */
    private static void loadSegmentation(@NotNull FrameHeader header, @NotNull FrameHeader source) {
        for (int segment = 0; segment < Av1Constants.MAX_SEGMENTS; segment++) {
            System.arraycopy(source.featureEnabled[segment], 0, header.featureEnabled[segment], 0, Av1Constants.SEG_LVL_MAX);
            System.arraycopy(source.featureData[segment], 0, header.featureData[segment], 0, Av1Constants.SEG_LVL_MAX);
        }
    }

    private static void setLossless(@NotNull FrameHeader header) {
        boolean noDeltas = (header.deltaQYDc | header.deltaQUDc | header.deltaQUAc | header.deltaQVDc | header.deltaQVAc) == 0;
        header.codedLossless = true;
        for (int segment = 0; segment < Av1Constants.MAX_SEGMENTS; segment++) {
            header.lossless[segment] = noDeltas && (header.getQIndex(segment, header.baseQIdx) == 0);
            header.codedLossless &= header.lossless[segment];
        }
        header.allLossless = header.codedLossless && (header.frameWidth == header.upscaledWidth);
        if (!header.usingQmatrix) return;
        for (int[] levels : header.segQmLevel) {
            Arrays.fill(levels, NO_QMATRIX);
        }
        for (int segment = 0; segment < Av1Constants.MAX_SEGMENTS; segment++) {
            if (header.lossless[segment]) continue;
            header.segQmLevel[0][segment] = header.qmY;
            header.segQmLevel[1][segment] = header.qmU;
            header.segQmLevel[2][segment] = header.qmV;
        }
    }

}

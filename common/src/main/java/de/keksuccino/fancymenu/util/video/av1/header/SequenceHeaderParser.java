package de.keksuccino.fancymenu.util.video.av1.header;

import de.keksuccino.fancymenu.util.video.VideoFormatException;
import de.keksuccino.fancymenu.util.video.VideoFormatException.Problem;
import de.keksuccino.fancymenu.util.video.av1.Av1Constants;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.Arrays;

/**
 * Parses sequence headers (section 5.5 of the specification) and refuses videos that the decoder doesn't support.
 */
public final class SequenceHeaderParser {

    /** The picture size limit of level 5.0. */
    private static final int MAX_PIXELS = 8912896;
    private static final int MAX_SIDE = 8192;
    /** More bytes than the longest possible sequence header has. */
    private static final int MAX_CONTENT_BYTES = 512;
    private static final int CP_BT_709 = 1;
    private static final int CP_UNSPECIFIED = 2;
    private static final int TC_UNSPECIFIED = 2;
    private static final int TC_SRGB = 13;
    private static final int MC_IDENTITY = 0;
    private static final int MC_UNSPECIFIED = 2;

    private SequenceHeaderParser() {
    }

    /**
     * Parses the payload of a sequence header OBU.
     *
     * @throws VideoFormatException If the header is broken, or if the decoder doesn't support the video.
     */
    @NotNull
    public static SequenceHeader parse(byte @NotNull [] data, int offset, int size) throws VideoFormatException {
        BitReader bits = new BitReader(data, offset, size);
        SequenceHeader header = new SequenceHeader();
        byte[] content = Arrays.copyOfRange(data, offset, offset + Math.min(size, MAX_CONTENT_BYTES));
        header.seqProfile = bits.readBits(3);
        if (header.seqProfile > 2) throw new VideoFormatException(Problem.BROKEN_DATA, "Unknown AV1 profile");
        boolean stillPicture = bits.readFlag();
        header.reducedStillPictureHeader = bits.readFlag();
        if (header.reducedStillPictureHeader) {
            if (!stillPicture) throw new VideoFormatException(Problem.BROKEN_DATA, "AV1 still picture header in a video");
            bits.readBits(5); // seq_level_idx
        } else {
            readOperatingPoints(bits, header, content, offset * 8L);
        }
        header.frameWidthBitsMinus1 = bits.readBits(4);
        header.frameHeightBitsMinus1 = bits.readBits(4);
        header.maxFrameWidthMinus1 = bits.readBits(header.frameWidthBitsMinus1 + 1);
        header.maxFrameHeightMinus1 = bits.readBits(header.frameHeightBitsMinus1 + 1);
        if (!header.reducedStillPictureHeader) header.frameIdNumbersPresent = bits.readFlag();
        if (header.frameIdNumbersPresent) {
            header.deltaFrameIdLengthMinus2 = bits.readBits(4);
            header.additionalFrameIdLengthMinus1 = bits.readBits(3);
            if (header.getFrameIdLength() > 16) throw new VideoFormatException(Problem.BROKEN_DATA, "AV1 frame ids are too long");
        }
        header.use128x128Superblock = bits.readFlag();
        header.enableFilterIntra = bits.readFlag();
        header.enableIntraEdgeFilter = bits.readFlag();
        header.seqForceScreenContentTools = Av1Constants.SELECT_SCREEN_CONTENT_TOOLS;
        header.seqForceIntegerMv = Av1Constants.SELECT_INTEGER_MV;
        if (!header.reducedStillPictureHeader) readInterTools(bits, header);
        header.enableSuperres = bits.readFlag();
        header.enableCdef = bits.readFlag();
        header.enableRestoration = bits.readFlag();
        readColorConfig(bits, header);
        header.filmGrainParamsPresent = bits.readFlag();
        int contentBits = (int) (bits.getPosition() - (offset * 8L));
        header.content = Arrays.copyOf(content, (contentBits + 7) >> 3);
        clearBits(header.content, contentBits, header.content.length * 8);
        checkSupport(header);
        return header;
    }

    /**
     * Reads the sequence header out of the codec private data of a WebM track, which is an AV1CodecConfigurationRecord ("av1C": 4 bytes and OBUs behind them).
     *
     * @return NULL if the data has no usable sequence header. The video data has its own sequence headers, so that's not an error.
     * @throws VideoFormatException If the decoder doesn't support the video.
     */
    @Nullable
    public static SequenceHeader parseCodecPrivate(byte @NotNull [] codecPrivate) throws VideoFormatException {
        // The first byte is a marker bit and the version, which is always 1
        if ((codecPrivate.length <= 4) || (codecPrivate[0] != (byte) 0x81)) return null;
        try {
            ObuParser obus = new ObuParser(codecPrivate, 4, codecPrivate.length - 4);
            while (obus.next(0)) {
                if (obus.getType() == ObuParser.OBU_SEQUENCE_HEADER) return parse(codecPrivate, obus.getPayloadOffset(), obus.getPayloadSize());
            }
        } catch (VideoFormatException ex) {
            if (ex.getProblem() != Problem.BROKEN_DATA) throw ex;
        }
        return null;
    }

    /**
     * Reads everything from timing_info_present_flag to the end of the operating points.
     *
     * @param content Copy of the sequence header. operating_parameters_info gets cleared in it, because it's allowed to change without starting a new sequence.
     * @param contentStart Bit position of the sequence header.
     */
    private static void readOperatingPoints(@NotNull BitReader bits, @NotNull SequenceHeader header, byte @NotNull [] content, long contentStart) throws VideoFormatException {
        int bufferDelayLength = 0;
        boolean timingInfoPresent = bits.readFlag();
        if (timingInfoPresent) {
            bits.readBits(32); // num_units_in_display_tick
            bits.readBits(32); // time_scale
            header.equalPictureInterval = bits.readFlag();
            if (header.equalPictureInterval) bits.readUvlc(); // num_ticks_per_picture_minus_1
            header.decoderModelInfoPresent = bits.readFlag();
            if (header.decoderModelInfoPresent) {
                bufferDelayLength = bits.readBits(5) + 1;
                bits.readBits(32); // num_units_in_decoding_tick
                header.bufferRemovalTimeLengthMinus1 = bits.readBits(5);
                header.framePresentationTimeLengthMinus1 = bits.readBits(5);
            }
        }
        boolean initialDisplayDelayPresent = bits.readFlag();
        header.operatingPointsCntMinus1 = bits.readBits(5);
        for (int i = 0; i <= header.operatingPointsCntMinus1; i++) {
            header.operatingPointIdc[i] = bits.readBits(12);
            int level = bits.readBits(5);
            if (level > 7) bits.readBits(1); // seq_tier
            if (header.decoderModelInfoPresent) {
                header.decoderModelPresentForThisOp[i] = bits.readFlag();
                if (header.decoderModelPresentForThisOp[i]) {
                    int start = (int) (bits.getPosition() - contentStart);
                    bits.readBits(bufferDelayLength); // decoder_buffer_delay
                    bits.readBits(bufferDelayLength); // encoder_buffer_delay
                    bits.readBits(1); // low_delay_mode_flag
                    clearBits(content, start, (int) (bits.getPosition() - contentStart));
                }
            }
            if (initialDisplayDelayPresent && bits.readFlag()) bits.readBits(4); // initial_display_delay_minus_1
        }
    }

    private static void clearBits(byte @NotNull [] bytes, int start, int end) {
        for (int i = start; i < end; i++) {
            bytes[i >> 3] &= (byte) ~(0x80 >> (i & 7));
        }
    }

    /**
     * Reads everything from enable_interintra_compound to order_hint_bits_minus_1.
     */
    private static void readInterTools(@NotNull BitReader bits, @NotNull SequenceHeader header) throws VideoFormatException {
        header.enableInterintraCompound = bits.readFlag();
        header.enableMaskedCompound = bits.readFlag();
        header.enableWarpedMotion = bits.readFlag();
        header.enableDualFilter = bits.readFlag();
        header.enableOrderHint = bits.readFlag();
        if (header.enableOrderHint) {
            header.enableJntComp = bits.readFlag();
            header.enableRefFrameMvs = bits.readFlag();
        }
        boolean chooseScreenContentTools = bits.readFlag();
        if (!chooseScreenContentTools) header.seqForceScreenContentTools = bits.readBits(1);
        if (header.seqForceScreenContentTools > 0) {
            boolean chooseIntegerMv = bits.readFlag();
            if (!chooseIntegerMv) header.seqForceIntegerMv = bits.readBits(1);
        }
        if (header.enableOrderHint) header.orderHintBits = bits.readBits(3) + 1;
    }

    /**
     * color_config of the specification (section 5.5.2).
     */
    private static void readColorConfig(@NotNull BitReader bits, @NotNull SequenceHeader header) throws VideoFormatException {
        boolean highBitdepth = bits.readFlag();
        header.bitDepth = highBitdepth ? 10 : 8;
        if ((header.seqProfile == 2) && highBitdepth && bits.readFlag()) header.bitDepth = 12;
        header.monoChrome = (header.seqProfile != 1) && bits.readFlag();
        header.numPlanes = header.monoChrome ? 1 : 3;
        boolean colorDescriptionPresent = bits.readFlag();
        header.colorPrimaries = colorDescriptionPresent ? bits.readBits(8) : CP_UNSPECIFIED;
        header.transferCharacteristics = colorDescriptionPresent ? bits.readBits(8) : TC_UNSPECIFIED;
        header.matrixCoefficients = colorDescriptionPresent ? bits.readBits(8) : MC_UNSPECIFIED;
        if (header.monoChrome) {
            header.fullColorRange = bits.readFlag();
            header.subsamplingX = 1;
            header.subsamplingY = 1;
            return;
        }
        if ((header.colorPrimaries == CP_BT_709) && (header.transferCharacteristics == TC_SRGB) && (header.matrixCoefficients == MC_IDENTITY)) {
            header.fullColorRange = true;
        } else {
            header.fullColorRange = bits.readFlag();
            if (header.seqProfile == 0) {
                header.subsamplingX = 1;
                header.subsamplingY = 1;
            } else if (header.seqProfile == 2) {
                header.subsamplingX = (header.bitDepth == 12) ? bits.readBits(1) : 1;
                if ((header.bitDepth == 12) && (header.subsamplingX == 1)) header.subsamplingY = bits.readBits(1);
            }
            if ((header.subsamplingX == 1) && (header.subsamplingY == 1)) header.chromaSamplePosition = bits.readBits(2);
        }
        header.separateUvDeltaQ = bits.readFlag();
    }

    /**
     * The order of the checks decides which problem the user gets to see for a video with several of them. HDR videos nearly always have 10 bits, and the bit depth is the
     * easier one to understand, so it comes first.
     */
    private static void checkSupport(@NotNull SequenceHeader header) throws VideoFormatException {
        if (header.bitDepth != 8) throw new VideoFormatException(Problem.BIT_DEPTH, header.bitDepth);
        if (header.subsamplingX == 0) throw new VideoFormatException(Problem.CHROMA_FORMAT, "4:4:4");
        if (header.subsamplingY == 0) throw new VideoFormatException(Problem.CHROMA_FORMAT, "4:2:2");
        int width = header.maxFrameWidthMinus1 + 1;
        int height = header.maxFrameHeightMinus1 + 1;
        if ((width > MAX_SIDE) || (height > MAX_SIDE) || ((width * height) > MAX_PIXELS)) throw new VideoFormatException(Problem.RESOLUTION, width, height);
    }

}

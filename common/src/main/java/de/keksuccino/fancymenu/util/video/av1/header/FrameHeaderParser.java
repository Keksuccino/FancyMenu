package de.keksuccino.fancymenu.util.video.av1.header;

import de.keksuccino.fancymenu.util.video.VideoFormatException;
import de.keksuccino.fancymenu.util.video.av1.Av1Constants;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.Arrays;

/**
 * Parses frame headers (section 5.9 of the specification). Every decoder needs its own parser.
 */
public final class FrameHeaderParser {

    private static final int SUPERRES_DENOM_MIN = 9;
    private static final int SUPERRES_DENOM_BITS = 3;
    private static final int MIN_SUPERRES_WIDTH = 16;
    private static final int ALL_FRAMES = (1 << Av1Constants.NUM_REF_FRAMES) - 1;

    /**
     * Replaces RefValid of the specification: a reference slot is invalid as long as it still has the header that is remembered here for the slot. A new frame in the slot
     * has another header, which makes the slot valid again.
     */
    private final FrameHeader[] invalidReferences = new FrameHeader[Av1Constants.NUM_REF_FRAMES];
    private int endOffset;

    /**
     * Parses the payload of a frame header OBU, or the start of the payload of a frame OBU.<br>
     * With show_existing_frame, the returned header only has the elements that belong to it and the film grain of the shown frame. Everything else is in the header of that frame.
     *
     * @param references The headers of the frames in the 8 reference slots, NULL for empty slots.
     * @throws MissingReferenceException If the header needs a reference slot that is empty.
     * @throws VideoFormatException If the header is broken, or if it needs a reference frame that isn't valid.
     */
    @NotNull
    public FrameHeader parse(byte @NotNull [] data, int offset, int size, @NotNull SequenceHeader sequence, @Nullable FrameHeader @NotNull [] references, int temporalId, int spatialId) throws VideoFormatException {
        BitReader bits = new BitReader(data, offset, size);
        FrameHeader header = new FrameHeader(sequence);
        header.temporalId = temporalId;
        header.spatialId = spatialId;
        if (!sequence.reducedStillPictureHeader) header.showExistingFrame = bits.readFlag();
        if (header.showExistingFrame) {
            this.parseExistingFrame(bits, header, references);
        } else {
            this.parseNewFrame(bits, header, references);
        }
        bits.alignToByte();
        this.endOffset = bits.getByteOffset();
        return header;
    }

    /**
     * Array index of the first byte after the latest parsed header. In a frame OBU, the tile group starts there.
     */
    public int getEndOffset() {
        return this.endOffset;
    }

    private void parseExistingFrame(@NotNull BitReader bits, @NotNull FrameHeader header, @Nullable FrameHeader @NotNull [] references) throws VideoFormatException {
        SequenceHeader sequence = header.sequence;
        header.frameToShowMapIdx = bits.readBits(3);
        if (sequence.decoderModelInfoPresent && !sequence.equalPictureInterval) readTemporalPointInfo(bits, sequence);
        FrameHeader shown = this.getReference(header, references, header.frameToShowMapIdx);
        if (sequence.frameIdNumbersPresent && (bits.readBits(sequence.getFrameIdLength()) != shown.currentFrameId)) throw broken("The AV1 frame to show has another id");
        if (!shown.showableFrame) throw broken("The AV1 frame to show isn't showable");
        header.filmGrain = shown.filmGrain;
        // The frame gets stored in all slots again, so its header would still count as invalid in some of them
        if (shown.frameType == Av1Constants.KEY_FRAME) Arrays.fill(this.invalidReferences, null);
    }

    /**
     * uncompressed_header of the specification without show_existing_frame.
     */
    private void parseNewFrame(@NotNull BitReader bits, @NotNull FrameHeader header, @Nullable FrameHeader @NotNull [] references) throws VideoFormatException {
        SequenceHeader sequence = header.sequence;
        readFrameType(bits, header);
        boolean refreshesAll = (header.frameType == Av1Constants.SWITCH_FRAME) || ((header.frameType == Av1Constants.KEY_FRAME) && header.showFrame);
        header.disableCdfUpdate = bits.readFlag();
        header.allowScreenContentTools = (sequence.seqForceScreenContentTools == Av1Constants.SELECT_SCREEN_CONTENT_TOOLS) ? bits.readFlag() : (sequence.seqForceScreenContentTools != 0);
        if (header.allowScreenContentTools) header.forceIntegerMv = (sequence.seqForceIntegerMv == Av1Constants.SELECT_INTEGER_MV) ? bits.readFlag() : (sequence.seqForceIntegerMv != 0);
        if (header.frameIsIntra) header.forceIntegerMv = true;
        if (sequence.frameIdNumbersPresent) {
            header.currentFrameId = bits.readBits(sequence.getFrameIdLength());
            this.markReferenceFrames(header, references);
        }
        if (header.frameType == Av1Constants.SWITCH_FRAME) {
            header.frameSizeOverrideFlag = true;
        } else if (!sequence.reducedStillPictureHeader) {
            header.frameSizeOverrideFlag = bits.readFlag();
        }
        header.orderHint = bits.readBits(sequence.orderHintBits);
        header.primaryRefFrame = (header.frameIsIntra || header.errorResilientMode) ? Av1Constants.PRIMARY_REF_NONE : bits.readBits(3);
        if (sequence.decoderModelInfoPresent) skipBufferRemovalTimes(bits, header);
        header.refreshFrameFlags = refreshesAll ? ALL_FRAMES : bits.readBits(8);
        if ((header.frameType == Av1Constants.INTRA_ONLY_FRAME) && (header.refreshFrameFlags == ALL_FRAMES)) throw broken("AV1 intra only frame refreshes all reference frames");
        if ((!header.frameIsIntra || (header.refreshFrameFlags != ALL_FRAMES)) && header.errorResilientMode && sequence.enableOrderHint) this.checkOrderHints(bits, header, references);
        if (header.frameIsIntra) {
            readFrameSize(bits, header);
            skipRenderSize(bits);
            if (header.allowScreenContentTools && (header.upscaledWidth == header.frameWidth)) header.allowIntrabc = bits.readFlag();
        } else {
            this.readReferences(bits, header, references);
        }
        header.disableFrameEndUpdateCdf = sequence.reducedStillPictureHeader || header.disableCdfUpdate || bits.readFlag();
        // The frame that load_previous of the specification loads values from. Without one, the values start with their defaults (setup_past_independence).
        FrameHeader previous = (header.primaryRefFrame == Av1Constants.PRIMARY_REF_NONE) ? null : references[header.refFrameIdx[header.primaryRefFrame]];
        TileInfoParser.parse(bits, header);
        QuantizerParamsParser.parse(bits, header, previous);
        FilterParamsParser.parse(bits, header, previous);
        if (!header.codedLossless) header.txMode = bits.readFlag() ? Av1Constants.TX_MODE_SELECT : Av1Constants.TX_MODE_LARGEST;
        if (!header.frameIsIntra) header.referenceSelect = bits.readFlag();
        if (header.referenceSelect && ReferenceSelection.findSkipModeFrames(header)) header.skipModePresent = bits.readFlag();
        if (!header.frameIsIntra && !header.errorResilientMode && sequence.enableWarpedMotion) header.allowWarpedMotion = bits.readFlag();
        header.reducedTxSet = bits.readFlag();
        GlobalMotionParser.parse(bits, header, previous);
        if (sequence.filmGrainParamsPresent && (header.showFrame || header.showableFrame)) header.filmGrain = FilmGrainParser.parse(bits, header, references);
    }

    private static void readFrameType(@NotNull BitReader bits, @NotNull FrameHeader header) throws VideoFormatException {
        SequenceHeader sequence = header.sequence;
        if (sequence.reducedStillPictureHeader) {
            header.frameType = Av1Constants.KEY_FRAME;
            header.frameIsIntra = true;
            header.showFrame = true;
            header.errorResilientMode = true;
            return;
        }
        header.frameType = bits.readBits(2);
        header.frameIsIntra = (header.frameType == Av1Constants.KEY_FRAME) || (header.frameType == Av1Constants.INTRA_ONLY_FRAME);
        header.showFrame = bits.readFlag();
        if (header.showFrame) {
            if (sequence.decoderModelInfoPresent && !sequence.equalPictureInterval) readTemporalPointInfo(bits, sequence);
            header.showableFrame = header.frameType != Av1Constants.KEY_FRAME;
        } else {
            header.showableFrame = bits.readFlag();
        }
        boolean alwaysResilient = (header.frameType == Av1Constants.SWITCH_FRAME) || ((header.frameType == Av1Constants.KEY_FRAME) && header.showFrame);
        header.errorResilientMode = alwaysResilient || bits.readFlag();
    }

    private static void readTemporalPointInfo(@NotNull BitReader bits, @NotNull SequenceHeader sequence) throws VideoFormatException {
        bits.readBits(sequence.framePresentationTimeLengthMinus1 + 1); // frame_presentation_time
    }

    private static void skipBufferRemovalTimes(@NotNull BitReader bits, @NotNull FrameHeader header) throws VideoFormatException {
        SequenceHeader sequence = header.sequence;
        boolean present = bits.readFlag();
        if (!present) return;
        for (int i = 0; i <= sequence.operatingPointsCntMinus1; i++) {
            if (!sequence.decoderModelPresentForThisOp[i]) continue;
            int idc = sequence.operatingPointIdc[i];
            boolean inTemporalLayer = ((idc >> header.temporalId) & 1) != 0;
            boolean inSpatialLayer = ((idc >> (header.spatialId + 8)) & 1) != 0;
            if ((idc == 0) || (inTemporalLayer && inSpatialLayer)) bits.readBits(sequence.bufferRemovalTimeLengthMinus1 + 1); // buffer_removal_time
        }
    }

    /**
     * mark_ref_frames of the specification (section 5.9.4): references with a frame id that is too far away from the current one aren't valid anymore.
     */
    private void markReferenceFrames(@NotNull FrameHeader header, @Nullable FrameHeader @NotNull [] references) {
        int id = header.currentFrameId;
        int maxDistance = 1 << (header.sequence.deltaFrameIdLengthMinus2 + 2);
        for (int i = 0; i < Av1Constants.NUM_REF_FRAMES; i++) {
            FrameHeader reference = references[i];
            if (reference == null) continue;
            int referenceId = reference.currentFrameId;
            boolean invalid;
            if (id > maxDistance) {
                invalid = (referenceId > id) || (referenceId < (id - maxDistance));
            } else {
                invalid = (referenceId > id) && (referenceId < ((1 << header.sequence.getFrameIdLength()) + id - maxDistance));
            }
            if (invalid) this.invalidReferences[i] = reference;
        }
    }

    /**
     * Reads ref_order_hint. A reference with another order hint is the wrong one, because the right one got lost. Empty slots are no problem here, only using them is.
     */
    private void checkOrderHints(@NotNull BitReader bits, @NotNull FrameHeader header, @Nullable FrameHeader @NotNull [] references) throws VideoFormatException {
        for (int i = 0; i < Av1Constants.NUM_REF_FRAMES; i++) {
            int orderHint = bits.readBits(header.sequence.orderHintBits);
            if ((references[i] != null) && (references[i].orderHint != orderHint)) this.invalidReferences[i] = references[i];
        }
    }

    /**
     * Returns the frame in a reference slot, or fails if the current frame isn't allowed to use it.
     */
    @NotNull
    private FrameHeader getReference(@NotNull FrameHeader header, @Nullable FrameHeader @NotNull [] references, int slot) throws VideoFormatException {
        FrameHeader reference = references[slot];
        if (reference == null) throw new MissingReferenceException(header.refreshFrameFlags);
        if (reference == this.invalidReferences[slot]) throw broken("AV1 reference frame isn't valid anymore");
        return reference;
    }

    /**
     * Reads the part of the header that only frames with inter prediction have, from frame_refs_short_signaling to use_ref_frame_mvs.
     */
    private void readReferences(@NotNull BitReader bits, @NotNull FrameHeader header, @Nullable FrameHeader @NotNull [] references) throws VideoFormatException {
        SequenceHeader sequence = header.sequence;
        boolean shortSignaling = sequence.enableOrderHint && bits.readFlag();
        if (shortSignaling) {
            int lastFrameIdx = bits.readBits(3);
            int goldFrameIdx = bits.readBits(3);
            ReferenceSelection.setFrameRefs(header, references, lastFrameIdx, goldFrameIdx);
        }
        for (int i = 0; i < Av1Constants.REFS_PER_FRAME; i++) {
            if (!shortSignaling) header.refFrameIdx[i] = bits.readBits(3);
            FrameHeader reference = this.getReference(header, references, header.refFrameIdx[i]);
            if (sequence.frameIdNumbersPresent) {
                int deltaFrameId = bits.readBits(sequence.deltaFrameIdLengthMinus2 + 2) + 1;
                int idRange = 1 << sequence.getFrameIdLength();
                int expectedFrameId = (header.currentFrameId + idRange - deltaFrameId) % idRange;
                if (reference.currentFrameId != expectedFrameId) throw broken("AV1 reference frame has another id");
            }
            int refFrame = Av1Constants.LAST_FRAME + i;
            header.orderHints[refFrame] = reference.orderHint;
            header.refFrameSignBias[refFrame] = sequence.getRelativeDist(reference.orderHint, header.orderHint) > 0;
        }
        if (header.frameSizeOverrideFlag && !header.errorResilientMode) {
            readFrameSizeWithRefs(bits, header, references);
        } else {
            readFrameSize(bits, header);
            skipRenderSize(bits);
        }
        checkReferenceSizes(header, references);
        header.allowHighPrecisionMv = !header.forceIntegerMv && bits.readFlag();
        boolean filterSwitchable = bits.readFlag();
        header.interpolationFilter = filterSwitchable ? Av1Constants.SWITCHABLE : bits.readBits(2);
        header.isMotionModeSwitchable = bits.readFlag();
        header.useRefFrameMvs = !header.errorResilientMode && sequence.enableRefFrameMvs && bits.readFlag();
    }

    /**
     * frame_size_with_refs of the specification (section 5.9.7): the frame can take over the size of a reference frame.
     */
    private static void readFrameSizeWithRefs(@NotNull BitReader bits, @NotNull FrameHeader header, @Nullable FrameHeader @NotNull [] references) throws VideoFormatException {
        for (int i = 0; i < Av1Constants.REFS_PER_FRAME; i++) {
            boolean foundRef = bits.readFlag();
            if (foundRef) {
                FrameHeader reference = references[header.refFrameIdx[i]];
                header.upscaledWidth = reference.upscaledWidth;
                header.frameHeight = reference.frameHeight;
                readSuperres(bits, header);
                return;
            }
        }
        readFrameSize(bits, header);
        skipRenderSize(bits);
    }

    private static void readFrameSize(@NotNull BitReader bits, @NotNull FrameHeader header) throws VideoFormatException {
        SequenceHeader sequence = header.sequence;
        header.upscaledWidth = sequence.maxFrameWidthMinus1 + 1;
        header.frameHeight = sequence.maxFrameHeightMinus1 + 1;
        if (header.frameSizeOverrideFlag) {
            int widthMinus1 = bits.readBits(sequence.frameWidthBitsMinus1 + 1);
            int heightMinus1 = bits.readBits(sequence.frameHeightBitsMinus1 + 1);
            if ((widthMinus1 > sequence.maxFrameWidthMinus1) || (heightMinus1 > sequence.maxFrameHeightMinus1)) throw broken("AV1 frame is larger than the video");
            header.upscaledWidth = widthMinus1 + 1;
            header.frameHeight = heightMinus1 + 1;
        }
        readSuperres(bits, header);
    }

    /**
     * superres_params and compute_image_size of the specification (sections 5.9.8 and 5.9.9). {@link FrameHeader#upscaledWidth} has to be set already.
     */
    private static void readSuperres(@NotNull BitReader bits, @NotNull FrameHeader header) throws VideoFormatException {
        header.useSuperres = header.sequence.enableSuperres && bits.readFlag();
        header.superresDenom = header.useSuperres ? (bits.readBits(SUPERRES_DENOM_BITS) + SUPERRES_DENOM_MIN) : Av1Constants.SUPERRES_NUM;
        // The specification doesn't mention the lower limit, because it doesn't allow frames with less than 16 pixels. But libaom writes such streams and always uses the limit.
        int minWidth = Math.min(MIN_SUPERRES_WIDTH, header.upscaledWidth);
        header.frameWidth = Math.max(((header.upscaledWidth * Av1Constants.SUPERRES_NUM) + (header.superresDenom / 2)) / header.superresDenom, minWidth);
        // Very small frames can keep their width even with super resolution. The upscaling process of the specification would move their pixels then, but encoders count them as not scaled.
        if (header.frameWidth == header.upscaledWidth) header.useSuperres = false;
        header.miCols = 2 * ((header.frameWidth + 7) >> 3);
        header.miRows = 2 * ((header.frameHeight + 7) >> 3);
    }

    /**
     * render_size of the specification (section 5.9.6). It's only a hint for the size on the screen, which the video file knows better.
     */
    private static void skipRenderSize(@NotNull BitReader bits) throws VideoFormatException {
        boolean different = bits.readFlag();
        if (different) bits.readBits(32); // render_width_minus_1 and render_height_minus_1
    }

    /**
     * Reference frames can have at most twice the size and at least a 16th of the size of the frame (section 6.8.6 of the specification).
     */
    private static void checkReferenceSizes(@NotNull FrameHeader header, @Nullable FrameHeader @NotNull [] references) throws VideoFormatException {
        for (int slot : header.refFrameIdx) {
            FrameHeader reference = references[slot];
            boolean tooLarge = ((2 * header.frameWidth) < reference.upscaledWidth) || ((2 * header.frameHeight) < reference.frameHeight);
            boolean tooSmall = (header.frameWidth > (16 * reference.upscaledWidth)) || (header.frameHeight > (16 * reference.frameHeight));
            if (tooLarge || tooSmall) throw broken("AV1 reference frame has an invalid size");
        }
    }

    @NotNull
    static VideoFormatException broken(@NotNull String detail) {
        return new VideoFormatException(VideoFormatException.Problem.BROKEN_DATA, detail);
    }

}

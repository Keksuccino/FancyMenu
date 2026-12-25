package de.keksuccino.fancymenu.util.video.av1.header;

import de.keksuccino.fancymenu.util.video.VideoFormatException;
import de.keksuccino.fancymenu.util.video.av1.Av1Constants;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Parses the parameters of the loop filter, CDEF and loop restoration (sections 5.9.11, 5.9.19 and 5.9.20 of the specification).
 */
final class FilterParamsParser {

    private static final int[] DEFAULT_REF_DELTAS = {1, 0, 0, 0, -1, 0, -1, -1};
    /** Remap_Lr_Type of the specification. */
    private static final int[] RESTORATION_TYPES = {Av1Constants.RESTORE_NONE, Av1Constants.RESTORE_SWITCHABLE, Av1Constants.RESTORE_WIENER, Av1Constants.RESTORE_SGRPROJ};
    private static final int MIN_RESTORATION_SIZE = 64;
    private static final int MIN_CDEF_DAMPING = 3;

    private FilterParamsParser() {
    }

    /**
     * @param previous The frame that primary_ref_frame points to, NULL for PRIMARY_REF_NONE.
     */
    static void parse(@NotNull BitReader bits, @NotNull FrameHeader header, @Nullable FrameHeader previous) throws VideoFormatException {
        SequenceHeader sequence = header.sequence;
        // Frames without a loop filter always go back to the default deltas, and later frames can load them from there
        boolean unfiltered = header.codedLossless || header.allowIntrabc;
        if (unfiltered || (previous == null)) {
            System.arraycopy(DEFAULT_REF_DELTAS, 0, header.loopFilterRefDeltas, 0, header.loopFilterRefDeltas.length);
        } else {
            System.arraycopy(previous.loopFilterRefDeltas, 0, header.loopFilterRefDeltas, 0, header.loopFilterRefDeltas.length);
            System.arraycopy(previous.loopFilterModeDeltas, 0, header.loopFilterModeDeltas, 0, header.loopFilterModeDeltas.length);
        }
        if (!unfiltered) readLoopFilter(bits, header);
        header.cdefDamping = MIN_CDEF_DAMPING;
        if (!unfiltered && sequence.enableCdef) readCdef(bits, header);
        if (!header.allLossless && !header.allowIntrabc && sequence.enableRestoration) readLoopRestoration(bits, header);
    }

    private static void readLoopFilter(@NotNull BitReader bits, @NotNull FrameHeader header) throws VideoFormatException {
        header.loopFilterLevel[0] = bits.readBits(6);
        header.loopFilterLevel[1] = bits.readBits(6);
        if (!header.sequence.monoChrome && ((header.loopFilterLevel[0] != 0) || (header.loopFilterLevel[1] != 0))) {
            header.loopFilterLevel[2] = bits.readBits(6);
            header.loopFilterLevel[3] = bits.readBits(6);
        }
        header.loopFilterSharpness = bits.readBits(3);
        header.loopFilterDeltaEnabled = bits.readFlag();
        boolean deltaUpdate = header.loopFilterDeltaEnabled && bits.readFlag();
        if (!deltaUpdate) return;
        readDeltas(bits, header.loopFilterRefDeltas);
        readDeltas(bits, header.loopFilterModeDeltas);
    }

    private static void readDeltas(@NotNull BitReader bits, int @NotNull [] deltas) throws VideoFormatException {
        for (int i = 0; i < deltas.length; i++) {
            boolean update = bits.readFlag();
            if (update) deltas[i] = bits.readSigned(7);
        }
    }

    private static void readCdef(@NotNull BitReader bits, @NotNull FrameHeader header) throws VideoFormatException {
        header.cdefDamping = bits.readBits(2) + MIN_CDEF_DAMPING;
        header.cdefBits = bits.readBits(2);
        for (int i = 0; i < (1 << header.cdefBits); i++) {
            header.cdefYPriStrength[i] = bits.readBits(4);
            header.cdefYSecStrength[i] = readSecondaryStrength(bits);
            if (header.sequence.monoChrome) continue;
            header.cdefUvPriStrength[i] = bits.readBits(4);
            header.cdefUvSecStrength[i] = readSecondaryStrength(bits);
        }
    }

    private static int readSecondaryStrength(@NotNull BitReader bits) throws VideoFormatException {
        int strength = bits.readBits(2);
        return (strength == 3) ? 4 : strength;
    }

    private static void readLoopRestoration(@NotNull BitReader bits, @NotNull FrameHeader header) throws VideoFormatException {
        boolean usesChromaLr = false;
        for (int plane = 0; plane < header.sequence.numPlanes; plane++) {
            header.frameRestorationType[plane] = RESTORATION_TYPES[bits.readBits(2)];
            if (header.frameRestorationType[plane] == Av1Constants.RESTORE_NONE) continue;
            header.usesLr = true;
            usesChromaLr |= plane > 0;
        }
        if (!header.usesLr) return;
        int unitShift = bits.readBits(1);
        if (header.sequence.use128x128Superblock) {
            // Units can't be smaller than a superblock
            unitShift++;
        } else if (unitShift != 0) {
            unitShift += bits.readBits(1);
        }
        int uvShift = usesChromaLr ? bits.readBits(1) : 0;
        header.loopRestorationSize[0] = MIN_RESTORATION_SIZE << unitShift;
        header.loopRestorationSize[1] = header.loopRestorationSize[0] >> uvShift;
        header.loopRestorationSize[2] = header.loopRestorationSize[1];
    }

}

package de.keksuccino.fancymenu.util.video.av1.header;

import de.keksuccino.fancymenu.util.video.VideoFormatException;
import de.keksuccino.fancymenu.util.video.av1.Av1Constants;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.Arrays;

/**
 * Selects reference frames by their order hints, for the cases where the frame header doesn't name them.
 */
final class ReferenceSelection {

    /** Ref_Frame_List of the specification: the references that take the latest frames that come before the current one. */
    private static final int[] FORWARD_REFERENCES = {Av1Constants.LAST2_FRAME, Av1Constants.LAST3_FRAME, Av1Constants.BWDREF_FRAME, Av1Constants.ALTREF2_FRAME, Av1Constants.ALTREF_FRAME};

    private ReferenceSelection() {
    }

    /**
     * The set frame refs process (section 7.8 of the specification), which fills {@link FrameHeader#refFrameIdx}.
     */
    static void setFrameRefs(@NotNull FrameHeader header, @Nullable FrameHeader @NotNull [] references, int lastFrameIdx, int goldFrameIdx) throws VideoFormatException {
        // Distances to the current frame. The specification adds the same number to all of them, which doesn't change any comparison.
        int[] distances = new int[Av1Constants.NUM_REF_FRAMES];
        for (int i = 0; i < Av1Constants.NUM_REF_FRAMES; i++) {
            if (references[i] == null) throw new MissingReferenceException(header.refreshFrameFlags);
            distances[i] = header.sequence.getRelativeDist(references[i].orderHint, header.orderHint);
        }
        if ((distances[lastFrameIdx] >= 0) || (distances[goldFrameIdx] >= 0)) throw FrameHeaderParser.broken("AV1 reference frame has an invalid order hint");
        boolean[] used = new boolean[Av1Constants.NUM_REF_FRAMES];
        Arrays.fill(header.refFrameIdx, -1);
        assign(header, used, Av1Constants.LAST_FRAME, lastFrameIdx);
        assign(header, used, Av1Constants.GOLDEN_FRAME, goldFrameIdx);
        assign(header, used, Av1Constants.ALTREF_FRAME, findLatest(distances, used, false));
        assign(header, used, Av1Constants.BWDREF_FRAME, findEarliestBackward(distances, used));
        assign(header, used, Av1Constants.ALTREF2_FRAME, findEarliestBackward(distances, used));
        for (int refFrame : FORWARD_REFERENCES) {
            if (header.refFrameIdx[refFrame - Av1Constants.LAST_FRAME] < 0) assign(header, used, refFrame, findLatest(distances, used, true));
        }
        int earliest = 0;
        for (int i = 1; i < Av1Constants.NUM_REF_FRAMES; i++) {
            if (distances[i] < distances[earliest]) earliest = i;
        }
        for (int i = 0; i < Av1Constants.REFS_PER_FRAME; i++) {
            if (header.refFrameIdx[i] < 0) header.refFrameIdx[i] = earliest;
        }
    }

    /**
     * @param slot Nothing happens if it's -1.
     */
    private static void assign(@NotNull FrameHeader header, boolean @NotNull [] used, int refFrame, int slot) {
        if (slot < 0) return;
        header.refFrameIdx[refFrame - Av1Constants.LAST_FRAME] = slot;
        used[slot] = true;
    }

    /**
     * find_latest_forward and find_latest_backward of the specification. If several frames have the same order hint, the last one wins.
     *
     * @param forward True for frames that come before the current frame, false for the others.
     */
    private static int findLatest(int @NotNull [] distances, boolean @NotNull [] used, boolean forward) {
        int result = -1;
        for (int i = 0; i < distances.length; i++) {
            if (used[i] || ((distances[i] < 0) != forward)) continue;
            if ((result < 0) || (distances[i] >= distances[result])) result = i;
        }
        return result;
    }

    /**
     * find_earliest_backward of the specification. If several frames have the same order hint, the first one wins.
     */
    private static int findEarliestBackward(int @NotNull [] distances, boolean @NotNull [] used) {
        int result = -1;
        for (int i = 0; i < distances.length; i++) {
            if (used[i] || (distances[i] < 0)) continue;
            if ((result < 0) || (distances[i] < distances[result])) result = i;
        }
        return result;
    }

    /**
     * The part of skip_mode_params of the specification (section 5.9.22) that sets SkipModeFrame.
     *
     * @return skipModeAllowed
     */
    static boolean findSkipModeFrames(@NotNull FrameHeader header) {
        SequenceHeader sequence = header.sequence;
        if (!sequence.enableOrderHint) return false;
        int forward = -1;
        int backward = -1;
        for (int i = Av1Constants.LAST_FRAME; i <= Av1Constants.ALTREF_FRAME; i++) {
            int hint = header.orderHints[i];
            int distance = sequence.getRelativeDist(hint, header.orderHint);
            if ((distance < 0) && ((forward < 0) || (sequence.getRelativeDist(hint, header.orderHints[forward]) > 0))) forward = i;
            if ((distance > 0) && ((backward < 0) || (sequence.getRelativeDist(hint, header.orderHints[backward]) < 0))) backward = i;
        }
        if (forward < 0) return false;
        int second = backward;
        if (second < 0) {
            // Without a frame that comes later, skip mode uses the two closest frames that come before
            for (int i = Av1Constants.LAST_FRAME; i <= Av1Constants.ALTREF_FRAME; i++) {
                int hint = header.orderHints[i];
                if (sequence.getRelativeDist(hint, header.orderHints[forward]) >= 0) continue;
                if ((second < 0) || (sequence.getRelativeDist(hint, header.orderHints[second]) > 0)) second = i;
            }
            if (second < 0) return false;
        }
        header.skipModeFrame[0] = Math.min(forward, second);
        header.skipModeFrame[1] = Math.max(forward, second);
        return true;
    }

}

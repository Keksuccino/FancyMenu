package de.keksuccino.fancymenu.util.video.av1.parse;

import de.keksuccino.fancymenu.util.video.av1.Av1Constants;
import de.keksuccino.fancymenu.util.video.av1.frame.Av1Frame;
import de.keksuccino.fancymenu.util.video.av1.frame.DecodingFrame;
import de.keksuccino.fancymenu.util.video.av1.header.FrameHeader;
import de.keksuccino.fancymenu.util.video.av1.header.SequenceHeader;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.Arrays;
import java.util.concurrent.atomic.AtomicIntegerArray;

/**
 * Motion field estimation (section 7.9 of the specification) and storage of the motion vectors that later frames read (section 7.19).<br><br>
 *
 * Both have one int per 8x8 luma pixels: {@code row << 19 | (column & 0x1FFF) << 6 | info}. Motion vectors that get saved are never larger than 12 bits plus sign. The
 * info of a saved motion vector is its reference frame. The info of a projected one is the distance to the frame it pointed to (1 to 31), so it can be scaled for every
 * reference frame when somebody reads it, instead of storing it for all 7 of them. In both cases 0 means that there is no motion vector.
 */
public final class MotionField {

    static final int INFO_MASK = 63;
    /** REFMVS_LIMIT: the largest component of a motion vector that gets saved. */
    private static final int SAVED_MV_LIMIT = (1 << 12) - 1;
    /** Rows of 8x8 pixels in a row of 64 luma pixels. */
    private static final int ROWS_PER_ROW64 = 8;
    /** MAX_OFFSET_WIDTH: how far a motion vector can move away from its group of 8 columns. */
    private static final int MAX_OFFSET_WIDTH = 8;
    /** LAST_FRAME, up to 2 of the 3 backward references and LAST2_FRAME. */
    private static final int MAX_SOURCES = 4;

    /** Projected motion vectors of the current frame. */
    int @NotNull [] field = new int[0];
    /** Width of {@link #field} and {@link #savedMvs}, in units of 8 luma pixels. */
    int width;
    /** Factors for {@link MvMath#project(int, int)}, to scale a projected motion vector for a reference frame: {@code [reference frame * 32 + info]}. */
    final int[] factors = new int[8 * 32];
    /** The number of reference frames whose motion vectors get projected. */
    int sourceCount;

    private int height;
    /** The motion vectors that get projected, in the order of the specification: later ones replace earlier ones. */
    private final int[][] sourceMvs = new int[MAX_SOURCES][];
    private final int[] sourceSigns = new int[MAX_SOURCES];
    /** The distance between a source and the reference frames that it used, or 0 if their motion vectors can't get projected: {@code [source * 8 + reference frame]}. */
    private final int[] sourceDistances = new int[MAX_SOURCES * 8];
    private final int[] sourceFactors = new int[MAX_SOURCES * 8];
    private AtomicIntegerArray finishedRows = new AtomicIntegerArray(0);
    private Object @NotNull [] rowLocks = new Object[0];

    /** The motion vectors of the current frame for later frames, or NULL if none of them can use them. */
    private int @Nullable [] savedMvs;
    /** Bit n is set if motion vectors of reference frame n get saved: only the ones that point to an earlier frame. */
    private int savedReferences;

    public void prepare(@NotNull DecodingFrame frame) {
        FrameHeader header = frame.header;
        this.width = header.miCols >> 1;
        this.height = header.miRows >> 1;
        this.prepareSaving(frame);
        this.sourceCount = 0;
        if (header.useRefFrameMvs) this.prepareProjection(frame);
    }

    private void prepareSaving(@NotNull DecodingFrame frame) {
        FrameHeader header = frame.header;
        Av1Frame picture = frame.picture;
        System.arraycopy(header.orderHints, 0, picture.savedOrderHints, 0, 8);
        this.savedMvs = null;
        // Nothing gets projected from intra frames
        if (header.frameIsIntra || (header.refreshFrameFlags == 0) || !header.sequence.enableRefFrameMvs) return;
        if (picture.savedMvs.length < (this.width * this.height)) picture.savedMvs = new int[this.width * this.height];
        this.savedMvs = picture.savedMvs;
        this.savedReferences = 0;
        for (int reference = Av1Constants.LAST_FRAME; reference <= Av1Constants.ALTREF_FRAME; reference++) {
            if (header.sequence.getRelativeDist(header.orderHints[reference], header.orderHint) < 0) this.savedReferences |= 1 << reference;
        }
    }

    /**
     * Selects the reference frames whose motion vectors get projected (section 7.9.1).
     */
    private void prepareProjection(@NotNull DecodingFrame frame) {
        FrameHeader header = frame.header;
        SequenceHeader sequence = header.sequence;
        Av1Frame last = frame.references[Av1Constants.LAST_FRAME];
        if (last.savedOrderHints[Av1Constants.ALTREF_FRAME] != header.orderHints[Av1Constants.GOLDEN_FRAME]) this.addSource(frame, Av1Constants.LAST_FRAME, -1);
        // MFMV_STACK_SIZE - 2
        int stamp = 1;
        if ((sequence.getRelativeDist(header.orderHints[Av1Constants.BWDREF_FRAME], header.orderHint) > 0) && this.addSource(frame, Av1Constants.BWDREF_FRAME, 1)) stamp--;
        if ((sequence.getRelativeDist(header.orderHints[Av1Constants.ALTREF2_FRAME], header.orderHint) > 0) && this.addSource(frame, Av1Constants.ALTREF2_FRAME, 1)) stamp--;
        if ((stamp >= 0) && (sequence.getRelativeDist(header.orderHints[Av1Constants.ALTREF_FRAME], header.orderHint) > 0) && this.addSource(frame, Av1Constants.ALTREF_FRAME, 1)) stamp--;
        if (stamp >= 0) this.addSource(frame, Av1Constants.LAST2_FRAME, -1);

        if (this.field.length < (this.width * this.height)) this.field = new int[this.width * this.height];
        int rows = (this.height + ROWS_PER_ROW64 - 1) / ROWS_PER_ROW64;
        if (this.rowLocks.length < rows) {
            this.rowLocks = new Object[rows];
            for (int row = 0; row < rows; row++) {
                this.rowLocks[row] = new Object();
            }
            this.finishedRows = new AtomicIntegerArray(rows);
        }
        for (int row = 0; row < rows; row++) {
            this.finishedRows.set(row, 0);
        }
        for (int reference = Av1Constants.LAST_FRAME; reference <= Av1Constants.ALTREF_FRAME; reference++) {
            int distance = sequence.getRelativeDist(header.orderHint, header.orderHints[reference]);
            for (int i = 1; i <= MvMath.MAX_FRAME_DISTANCE; i++) {
                this.factors[(reference * 32) + i] = MvMath.projectionFactor(distance, i);
            }
        }
    }

    /**
     * @return The output of the projection process (section 7.9.2): if the motion vectors of the reference frame can be used.
     */
    private boolean addSource(@NotNull DecodingFrame frame, int source, int sign) {
        FrameHeader header = frame.header;
        Av1Frame reference = frame.references[source];
        FrameHeader referenceHeader = reference.header;
        if (referenceHeader.frameIsIntra || (referenceHeader.miRows != header.miRows) || (referenceHeader.miCols != header.miCols)) return false;
        int sourceToCurrent = header.sequence.getRelativeDist(header.orderHints[source], header.orderHint);
        if (Math.abs(sourceToCurrent) > MvMath.MAX_FRAME_DISTANCE) return true;
        int index = this.sourceCount++;
        this.sourceMvs[index] = reference.savedMvs;
        this.sourceSigns[index] = sign;
        for (int i = Av1Constants.LAST_FRAME; i <= Av1Constants.ALTREF_FRAME; i++) {
            int distance = header.sequence.getRelativeDist(header.orderHints[source], reference.savedOrderHints[i]);
            boolean valid = (distance > 0) && (distance <= MvMath.MAX_FRAME_DISTANCE);
            this.sourceDistances[(index * 8) + i] = valid ? distance : 0;
            this.sourceFactors[(index * 8) + i] = valid ? MvMath.projectionFactor(sourceToCurrent * sign, distance) : 0;
        }
        return true;
    }

    /**
     * Makes sure that the motion vectors for a row with a height of 64 luma pixels got projected. Thread-safe, tiles can call it for the same row at the same time.
     */
    public void ensureRow(int row64) {
        if ((this.sourceCount == 0) || (this.finishedRows.get(row64) != 0)) return;
        synchronized (this.rowLocks[row64]) {
            if (this.finishedRows.get(row64) != 0) return;
            // Motion vectors never move to another row of 64 pixels (MAX_OFFSET_HEIGHT is 0), so every row can be projected on its own
            int startY = row64 * ROWS_PER_ROW64;
            int endY = Math.min(startY + ROWS_PER_ROW64, this.height);
            Arrays.fill(this.field, startY * this.width, endY * this.width, 0);
            for (int source = 0; source < this.sourceCount; source++) {
                for (int y = startY; y < endY; y++) {
                    this.projectRow(source, y, startY, endY);
                }
            }
            this.finishedRows.set(row64, 1);
        }
    }

    /**
     * The projection process (section 7.9.2) for one row of 8x8 pixels.
     */
    private void projectRow(int source, int y, int startY, int endY) {
        int[] field = this.field;
        int[] mvs = this.sourceMvs[source];
        int width = this.width;
        int row = y * width;
        int sign = this.sourceSigns[source];
        int x = 0;
        while (x < width) {
            // Neighbors often have the same motion vector, because blocks are larger than 8x8 pixels. So this goes from one change to the next one.
            int mv = mvs[row + x];
            int index = (source * 8) + (mv & 7);
            // It's 0 for reference frame 0 too, which means that there is no motion vector
            int distance = this.sourceDistances[index];
            int targetY = -1;
            int offsetX = 0;
            if (distance != 0) {
                int factor = this.sourceFactors[index];
                // The divisions round towards 0, like the specification
                targetY = y + (sign * (MvMath.project(mvRow(mv), factor) / 64));
                offsetX = sign * (MvMath.project(mvColumn(mv), factor) / 64);
            }
            int end = width;
            int firstX = Math.max(0, -offsetX);
            int lastX = Math.min(width, width - offsetX) - 1;
            if ((targetY < startY) || (targetY >= endY)) {
                lastX = -1;
            } else if (Math.abs(offsetX) > MAX_OFFSET_WIDTH) {
                // Motion vectors can only move this far away from their group of 8 columns, so not all columns of a group are valid, and every group needs its own limits
                int group = x & -8;
                end = Math.min(width, group + 8);
                firstX = Math.max(firstX, group - MAX_OFFSET_WIDTH - offsetX);
                lastX = Math.min(lastX, group + 7 + MAX_OFFSET_WIDTH - offsetX);
            }
            int target = (targetY * width) + offsetX;
            int projected = (mv & ~INFO_MASK) | distance;
            do {
                if ((x >= firstX) && (x <= lastX)) field[target + x] = projected;
                x++;
            } while ((x < end) && (mvs[row + x] == mv));
        }
    }

    static int mvRow(int value) {
        return value >> 19;
    }

    static int mvColumn(int value) {
        return (value << 13) >> 19;
    }

    /**
     * Saves the motion vector of a block for later frames, in all 8x8 pixels whose last row and column of 4x4 pixels belong to the block. Nobody reads the others.
     */
    void save(@NotNull Block block) {
        int[] savedMvs = this.savedMvs;
        if (savedMvs == null) return;
        int width = this.width;
        int startX = block.miCol >> 1;
        int startY = block.miRow >> 1;
        int endX = Math.min((block.miCol + block.width4) >> 1, width);
        int endY = Math.min((block.miRow + block.height4) >> 1, this.height);
        if ((startX >= endX) || (startY >= endY)) return;
        int value = 0;
        if (block.isInter) {
            // The second motion vector wins if both can be saved
            if (block.refFrame1 > Av1Constants.INTRA_FRAME) value = this.pack(block.refFrame1, block.mv1);
            if (value == 0) value = this.pack(block.refFrame0, block.mv0);
        }
        for (int y = startY; y < endY; y++) {
            int row = y * width;
            for (int x = startX; x < endX; x++) {
                savedMvs[row + x] = value;
            }
        }
    }

    private int pack(int reference, int mv) {
        int row = mv >> 16;
        int column = (short) mv;
        if (((this.savedReferences >> reference) & 1) == 0) return 0;
        if ((Math.abs(row) > SAVED_MV_LIMIT) || (Math.abs(column) > SAVED_MV_LIMIT)) return 0;
        return (row << 19) | ((column & 0x1FFF) << 6) | reference;
    }

}

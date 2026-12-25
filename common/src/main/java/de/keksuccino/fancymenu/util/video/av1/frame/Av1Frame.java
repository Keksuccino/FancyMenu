package de.keksuccino.fancymenu.util.video.av1.frame;

import de.keksuccino.fancymenu.util.video.av1.entropy.CdfContext;
import de.keksuccino.fancymenu.util.video.av1.header.FrameHeader;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * The pixels of a decoded frame and everything later frames need from it when they use it as a reference. Frames get pooled, see {@link Av1FramePool}.<br><br>
 *
 * Every plane is one byte array with one byte per pixel. Pixel {@code (x, y)} of a plane is at {@code offset + y * strides[plane] + x}, and the offset is always
 * {@link #ORIGIN}. The width and height of the memory are multiples of 128 luma pixels, so blocks may reach over the edge of the picture. Between two rows there are at
 * least {@link #ROW_SLACK} unused bytes, half of them in front of a row and half of them behind it, and the array ends at least 64 bytes after the last row. So code
 * that reads 8 bytes at once can read a few bytes over the start and the end of a row, but it never gets useful pixels there. Never write into them.
 */
public final class Av1Frame {

    public static final int ROW_SLACK = 64;
    /** Array index of the first pixel of every plane. */
    public static final int ORIGIN = ROW_SLACK / 2;
    /** Value of {@link #finishedRows} for frames that are completely done. */
    public static final int ALL_ROWS = Integer.MAX_VALUE;

    /** Width and height of the memory of the luma plane, multiples of 128. */
    public final int alignedWidth;
    public final int alignedHeight;
    public final int numPlanes;
    /** Y, U and V. The chroma planes of monochrome video are empty arrays. */
    public final byte[][] planes = new byte[3][];
    public final int[] strides = new int[3];

    @Nullable
    public FrameHeader header;
    /** The CDFs that frames start with when they use this frame as their primary reference frame. */
    @NotNull
    public final CdfContext cdfs = new CdfContext();
    /** SavedSegmentIds: one byte per 4x4 luma pixels, a row has {@link FrameHeader#miCols} entries. Only valid with {@link #hasSegmentIds}. */
    public byte @NotNull [] segmentIds = new byte[0];
    /** False if all segment ids of the frame are 0, {@link #segmentIds} has leftovers of another frame then. */
    public boolean hasSegmentIds;
    /** SavedMvs and SavedRefFrames: one int per 8x8 luma pixels, only valid for frames that later frames may use for their motion fields. Owned by MotionField, which describes the format. */
    public int @NotNull [] savedMvs = new int[0];
    /** SavedOrderHints: the order hints of the reference frames that this frame used. */
    public final int[] savedOrderHints = new int[8];

    /**
     * How many rows of luma pixels are completely finished, counted from the top. Other frames may read them (and the chroma rows that belong to them). It gets written
     * after the pixels, so reading it makes the pixels visible to the reading thread.
     */
    public volatile int finishedRows;
    /** If all tiles got parsed, so the CDFs, segment ids and saved motion vectors are complete. Gets written after them, like {@link #finishedRows}. */
    public volatile boolean parsed;
    /** If decoding the frame failed. Its pixels are unusable then, and the frames that need it fail too. */
    public volatile boolean failed;
    private final AtomicInteger references = new AtomicInteger();
    @NotNull
    private final Av1FramePool pool;

    Av1Frame(@NotNull Av1FramePool pool, int alignedWidth, int alignedHeight, int numPlanes) {
        this.pool = pool;
        this.alignedWidth = alignedWidth;
        this.alignedHeight = alignedHeight;
        this.numPlanes = numPlanes;
        for (int plane = 0; plane < 3; plane++) {
            int shift = (plane == 0) ? 0 : 1;
            this.strides[plane] = (alignedWidth >> shift) + ROW_SLACK;
            this.planes[plane] = (plane < numPlanes) ? new byte[ORIGIN + (this.strides[plane] * (alignedHeight >> shift)) + ROW_SLACK] : new byte[0];
        }
    }

    boolean fits(int alignedWidth, int alignedHeight, int numPlanes) {
        return (this.alignedWidth == alignedWidth) && (this.alignedHeight == alignedHeight) && (this.numPlanes == numPlanes);
    }

    void start() {
        this.references.set(1);
        this.finishedRows = 0;
        this.parsed = false;
        this.hasSegmentIds = false;
        this.failed = false;
    }

    public boolean isFinished() {
        return this.finishedRows == ALL_ROWS;
    }

    /**
     * Keeps the frame from going back to the pool until {@link #release()} gets called once more.
     */
    @NotNull
    public Av1Frame retain() {
        this.references.incrementAndGet();
        return this;
    }

    /**
     * Gives up one reference to the frame. The last one puts it back into the pool.
     */
    public void release() {
        int left = this.references.decrementAndGet();
        if (left == 0) {
            this.pool.recycle(this);
        } else if (left < 0) {
            throw new IllegalStateException("AV1 frame got released too often");
        }
    }

}

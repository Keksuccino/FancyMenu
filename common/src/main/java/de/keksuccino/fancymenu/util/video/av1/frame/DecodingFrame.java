package de.keksuccino.fancymenu.util.video.av1.frame;

import de.keksuccino.fancymenu.util.video.av1.entropy.CdfContext;
import de.keksuccino.fancymenu.util.video.av1.filter.CdefInfo;
import de.keksuccino.fancymenu.util.video.av1.filter.DeblockInfo;
import de.keksuccino.fancymenu.util.video.av1.filter.RestorationInfo;
import de.keksuccino.fancymenu.util.video.av1.filter.StripeBoundaries;
import de.keksuccino.fancymenu.util.video.av1.header.FrameHeader;
import de.keksuccino.fancymenu.util.video.av1.header.SequenceHeader;
import de.keksuccino.fancymenu.util.video.av1.parse.ModeInfoMap;
import de.keksuccino.fancymenu.util.video.av1.parse.MotionField;
import de.keksuccino.fancymenu.util.video.av1.recon.InterFrameInfo;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Everything that belongs to a frame while it gets decoded. The objects get reused for later frames, because they hold large arrays.<br><br>
 *
 * Decoding has these steps, which overlap each other and run on several threads:
 * <ol>
 *     <li>Parsing: one thread per tile reads the symbols and writes {@link de.keksuccino.fancymenu.util.video.av1.parse.RowCommands}.</li>
 *     <li>Reconstruction: predicts blocks and adds residuals, one superblock row per thread. A row stays at least one superblock behind the row above it. At the end of a
 *     row, the vertical edges of the row get deblocked.</li>
 *     <li>Deblocking of the horizontal edges, row by row.</li>
 *     <li>CDEF, super resolution and loop restoration, stripe by stripe and independent of other stripes.</li>
 * </ol>
 */
public final class DecodingFrame {

    @NotNull
    public final CdfContext cdfs = new CdfContext();
    @NotNull
    public final ModeInfoMap modeInfo = new ModeInfoMap();
    @NotNull
    public final MotionField motionField = new MotionField();
    @NotNull
    public final InterFrameInfo inter = new InterFrameInfo();
    @NotNull
    public final DeblockInfo deblock = new DeblockInfo();
    @NotNull
    public final CdefInfo cdef = new CdefInfo();
    @NotNull
    public final RestorationInfo restoration = new RestorationInfo();
    @NotNull
    public final StripeBoundaries boundaries = new StripeBoundaries();

    public FrameHeader header;
    public SequenceHeader sequence;
    /** The frame that gets decoded. */
    public Av1Frame picture;
    /** The reference frames, with the reference frame as index (LAST_FRAME = 1 to ALTREF_FRAME = 7). All of them are NULL for intra frames. */
    public final Av1Frame[] references = new Av1Frame[8];
    /** PrevSegmentIds, in the format of {@link Av1Frame#segmentIds}. NULL if all of them are 0. */
    public byte @Nullable [] previousSegmentIds;

    /** Width and height of a superblock in units of 4 luma pixels, 16 or 32. */
    public int superblockSize4;
    public int superblockRows;
    /** Number of rows with a height of 64 luma pixels. The filters work with them, no matter how large superblocks are. */
    public int rows64;
    /**
     * Number of stripes, the parts that CDEF, super resolution and loop restoration work on (StripeNum of the specification). Stripe {@code s} covers the luma rows from
     * {@code max(0, 64 * s - 8)} to {@code min(frameHeight, 64 * s + 56)} (exclusive), and half of that in the chroma planes. So there can be one more stripe than
     * {@link #rows64}, with the last 8 or less rows of the picture.
     */
    public int stripes;

    /**
     * The last row of pixels of every superblock row, like it was before any loop filter changed it. Intra prediction needs those pixels for the superblock row below, but
     * the rows above already get filtered in the meantime. Read it through {@link #bottomLineOffset(int, int)}.
     */
    public final byte[][] bottomLines = {new byte[0], new byte[0], new byte[0]};

    /**
     * Sets up the frame for decoding, after {@link #header}, {@link #picture}, {@link #references} and {@link #previousSegmentIds} got set.
     */
    public void prepare() {
        this.sequence = this.header.sequence;
        this.superblockSize4 = this.sequence.use128x128Superblock ? 32 : 16;
        this.superblockRows = (this.header.miRows + this.superblockSize4 - 1) / this.superblockSize4;
        this.rows64 = (this.header.miRows + 15) >> 4;
        this.stripes = (this.header.frameHeight + 8 + 63) >> 6;
        for (int plane = 0; plane < this.sequence.numPlanes; plane++) {
            int length = this.superblockRows * this.picture.strides[plane];
            if (this.bottomLines[plane].length < length) this.bottomLines[plane] = new byte[length];
        }
        this.modeInfo.prepare(this);
        this.motionField.prepare(this);
        this.inter.prepare(this);
        this.deblock.prepare(this);
        this.cdef.prepare(this);
        this.restoration.prepare(this);
        this.boundaries.prepare(this);
    }

    /**
     * Index of the first pixel of the saved last row of a superblock row in {@link #bottomLines}.
     */
    public int bottomLineOffset(int plane, int superblockRow) {
        return (superblockRow * this.picture.strides[plane]) + Av1Frame.ORIGIN;
    }

}

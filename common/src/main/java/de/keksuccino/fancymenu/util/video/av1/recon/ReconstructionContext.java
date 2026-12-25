package de.keksuccino.fancymenu.util.video.av1.recon;

import de.keksuccino.fancymenu.util.video.av1.frame.Av1Frame;
import de.keksuccino.fancymenu.util.video.av1.frame.DecodingFrame;
import org.jetbrains.annotations.NotNull;

/**
 * The state of one reconstruction thread: the superblock it works on and its scratch objects.
 */
public final class ReconstructionContext {

    @NotNull
    public final DecodedBlocks decoded = new DecodedBlocks();
    @NotNull
    public final InverseTransform transform = new InverseTransform();
    @NotNull
    public final IntraReconstructor intra = new IntraReconstructor();
    @NotNull
    public final InterReconstructor inter = new InterReconstructor();

    public DecodingFrame frame;
    /** The picture of {@link #frame}. */
    public Av1Frame picture;
    /** Position of the superblock in units of 4 luma pixels. */
    public int superblockMiRow;
    public int superblockMiCol;
    /** MiRowEnd, MiColStart and MiColEnd of the tile that the superblock belongs to. */
    public int tileMiRowEnd;
    public int tileMiColStart;
    public int tileMiColEnd;

    /**
     * Forgets the frame, so a thread without work doesn't keep its memory alive.
     */
    public void clearFrame() {
        this.frame = null;
        this.picture = null;
        this.inter.clearFrame();
    }

}

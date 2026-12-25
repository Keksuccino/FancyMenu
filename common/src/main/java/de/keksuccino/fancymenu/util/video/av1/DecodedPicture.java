package de.keksuccino.fancymenu.util.video.av1;

import de.keksuccino.fancymenu.util.video.av1.frame.Av1Frame;
import de.keksuccino.fancymenu.util.video.av1.header.SequenceHeader;
import org.jetbrains.annotations.NotNull;

/**
 * A finished picture of a video. The pixels stay valid until {@link #release()} gets called, which has to happen exactly once, because the memory gets reused.
 */
public final class DecodedPicture {

    /** The planes with 8-bit YUV 4:2:0 pixels, see {@link Av1Frame} for the memory layout. */
    @NotNull
    public final Av1Frame frame;
    /** Size of the visible part in luma pixels. The chroma planes have half the size, rounded up. */
    public final int width;
    public final int height;
    /** The timestamp that got passed to the decoder together with the data of the picture. */
    public final long timestamp;
    @NotNull
    public final SequenceHeader sequence;

    public DecodedPicture(@NotNull Av1Frame frame, int width, int height, long timestamp, @NotNull SequenceHeader sequence) {
        this.frame = frame;
        this.width = width;
        this.height = height;
        this.timestamp = timestamp;
        this.sequence = sequence;
    }

    public void release() {
        this.frame.release();
    }

}

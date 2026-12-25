package de.keksuccino.fancymenu.util.video.av1.frame;

import org.jetbrains.annotations.NotNull;
import java.util.ArrayDeque;

/**
 * Reuses the memory of frames, so playing a video doesn't allocate several megabytes per frame. All frames of a video sequence get the size of
 * its largest one so far, because some videos change the size of their frames all the time.
 */
public final class Av1FramePool {

    private final ArrayDeque<Av1Frame> free = new ArrayDeque<>();
    private int alignedWidth;
    private int alignedHeight;
    private int numPlanes;
    private boolean closed;

    /**
     * Returns a frame with memory for at least the given size. The caller owns one reference to it. Its pixels are leftovers of an older frame.
     */
    @NotNull
    public synchronized Av1Frame acquire(int width, int height, int numPlanes) {
        int alignedWidth = Math.max(this.alignedWidth, (width + 127) & ~127);
        int alignedHeight = Math.max(this.alignedHeight, (height + 127) & ~127);
        if ((alignedWidth != this.alignedWidth) || (alignedHeight != this.alignedHeight) || (numPlanes != this.numPlanes)) {
            this.free.clear();
            this.alignedWidth = alignedWidth;
            this.alignedHeight = alignedHeight;
            this.numPlanes = numPlanes;
        }
        Av1Frame frame = this.free.pollFirst();
        if (frame == null) frame = new Av1Frame(this, alignedWidth, alignedHeight, numPlanes);
        frame.start();
        return frame;
    }

    /**
     * Returns a frame with the same memory layout as another one. Unlike {@link #acquire(int, int, int)}, this never changes the size of the frames of the pool, because the other
     * frame can still belong to the video sequence before the current one.
     */
    @NotNull
    public synchronized Av1Frame acquireLike(@NotNull Av1Frame other) {
        Av1Frame frame = other.fits(this.alignedWidth, this.alignedHeight, this.numPlanes) ? this.free.pollFirst() : null;
        if (frame == null) frame = new Av1Frame(this, other.alignedWidth, other.alignedHeight, other.numPlanes);
        frame.start();
        return frame;
    }

    /**
     * Forgets the size of the frames so far. Has to get called when a new video sequence starts, because it can have a completely different size.
     */
    public synchronized void startSequence() {
        this.free.clear();
        this.alignedWidth = 0;
        this.alignedHeight = 0;
    }

    synchronized void recycle(@NotNull Av1Frame frame) {
        frame.header = null;
        // First in, first out would touch cold memory, so the frame that got used last gets used first again
        if (!this.closed && frame.fits(this.alignedWidth, this.alignedHeight, this.numPlanes)) this.free.addFirst(frame);
    }

    /**
     * Frees all unused frames. Frames that are still in use get freed once they get released.
     */
    public synchronized void close() {
        this.closed = true;
        this.free.clear();
    }

}

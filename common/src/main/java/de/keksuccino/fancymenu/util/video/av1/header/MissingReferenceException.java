package de.keksuccino.fancymenu.util.video.av1.header;

import de.keksuccino.fancymenu.util.video.VideoFormatException;

/**
 * Thrown when a frame needs a reference slot that is empty. That's normal after starting in the middle of a video, because the first frames can refer to frames from before
 * the start. Such a frame can't get decoded, and the reference slots it would have replaced have to become empty.
 */
@SuppressWarnings("serial")
public final class MissingReferenceException extends VideoFormatException {

    private final int refreshFrameFlags;

    public MissingReferenceException(int refreshFrameFlags) {
        super(Problem.BROKEN_DATA, "AV1 reference frame is missing");
        this.refreshFrameFlags = refreshFrameFlags;
    }

    /**
     * refresh_frame_flags of the frame: bit i is set if the frame would have replaced reference slot i. 0 if the frame only wanted to show the frame of an empty slot.
     */
    public int getRefreshFrameFlags() {
        return this.refreshFrameFlags;
    }

}

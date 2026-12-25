package de.keksuccino.fancymenu.util.video.player;

import de.keksuccino.fancymenu.util.video.av1.DecodedPicture;
import org.jetbrains.annotations.NotNull;
import java.io.Closeable;

/**
 * Shows pictures. The {@link PlaybackEngine} never calls two methods at the same time, apart from {@link #close()}.
 */
interface PictureSink extends Closeable {

    /**
     * Copies the pixels of the picture, so uploading it takes less time later. Replaces a staged picture that didn't get uploaded. Can get called by any thread.
     */
    void stage(@NotNull DecodedPicture picture);

    /**
     * Shows the staged picture. Only gets called by the render thread.
     *
     * @return False if that isn't possible right now, for example because the GPU is too busy. The picture stays staged then, and it has to get tried again in the next frame.
     */
    boolean uploadStaged();

    @Override
    void close();

}

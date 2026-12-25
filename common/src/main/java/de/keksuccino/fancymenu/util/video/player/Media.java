package de.keksuccino.fancymenu.util.video.player;

import org.jetbrains.annotations.NotNull;
import java.io.Closeable;
import java.io.IOException;

/**
 * An opened video file and the decoders for it. Only used by one thread.
 */
interface Media extends Closeable {

    @NotNull
    MediaInfo getInfo();

    @NotNull
    PacketReader openVideoReader() throws IOException;

    /**
     * Only for media with audio.
     */
    @NotNull
    PacketReader openAudioReader() throws IOException;

    @NotNull
    PictureDecoder createPictureDecoder();

    /**
     * Only for media with audio.
     */
    @NotNull
    AudioDecoder createAudioDecoder() throws IOException;

    /**
     * Frees everything that doesn't belong to one of the readers.
     */
    @Override
    void close();

}

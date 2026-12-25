package de.keksuccino.fancymenu.util.video.player;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.io.Closeable;
import java.io.IOException;

/**
 * Reads the packets of one track in the order of the file. Only used by one thread. All times are microseconds.<br>
 * Every track has its own reader with its own position, so the video can jump around while the audio goes on.
 */
interface PacketReader extends Closeable {

    /**
     * Returns the next packet, or NULL at the end of the track.
     */
    @Nullable
    MediaPacket read() throws IOException;

    /**
     * Goes to a packet from which everything at the given time can get decoded: the last key frame at or before the time for video, some packet before the time for audio.
     * Also works after a read failed.
     */
    void seek(long time) throws IOException;

    /**
     * Returns the time of the key frame {@link #seek(long)} would go to, without changing the position.
     */
    long findKeyFrame(long time) throws IOException;

    /**
     * Returns the end of the whole video, or -1 if it isn't known, like while it still gets downloaded. Doesn't change the position.
     */
    long findEnd() throws IOException;

    @Override
    void close();

    /**
     * Gets thrown by {@link #read()} and {@link #seek(long)} when waiting for data that isn't downloaded yet got cancelled, because the player has something else to do.
     */
    @SuppressWarnings("serial")
    final class CancelledException extends IOException {

        CancelledException(@NotNull String message) {
            super(message);
        }

    }

}

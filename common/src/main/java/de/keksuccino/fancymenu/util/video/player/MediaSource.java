package de.keksuccino.fancymenu.util.video.player;

import org.jetbrains.annotations.NotNull;
import java.io.Closeable;
import java.io.IOException;
import java.util.function.BooleanSupplier;

/**
 * Where a {@link PlaybackEngine} gets its video from. Apart from {@link #open(BooleanSupplier)}, all methods can get called by any thread.
 */
interface MediaSource extends Closeable {

    /**
     * Opens the video. Can take long, for example while the start of a web video gets downloaded.
     *
     * @param cancelled Readers that wait for data have to stop waiting and throw a {@link PacketReader.CancelledException} as soon as this returns true.
     */
    @NotNull
    Media open(@NotNull BooleanSupplier cancelled) throws IOException;

    /**
     * If a reader waits right now for data that isn't there yet, like when a web video plays faster than it gets downloaded.
     */
    default boolean isStalled() {
        return false;
    }

    /**
     * Makes readers that wait for data check again if they got cancelled.
     */
    default void wakeWaitingReaders() {
    }

    /**
     * Closes the source and everything that got opened from it right away, so no file is open anymore after this.
     */
    @Override
    void close();

}

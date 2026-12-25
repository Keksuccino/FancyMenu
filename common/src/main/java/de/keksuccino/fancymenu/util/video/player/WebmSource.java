package de.keksuccino.fancymenu.util.video.player;

import de.keksuccino.fancymenu.util.video.webm.ByteSource;
import org.jetbrains.annotations.NotNull;
import java.io.IOException;
import java.nio.channels.ClosedChannelException;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;

/**
 * A WebM video. Knows everything that got opened from it, so it can close all of it at once on any thread.
 */
abstract class WebmSource implements MediaSource {

    private final List<ByteSource> openSources = new ArrayList<>();
    private boolean closed;

    /**
     * Opens the bytes of the video. Gets called several times.
     *
     * @param cancelled See {@link MediaSource#open(BooleanSupplier)}.
     */
    @NotNull
    protected abstract ByteSource openBytes(@NotNull BooleanSupplier cancelled) throws IOException;

    @Override
    @NotNull
    public Media open(@NotNull BooleanSupplier cancelled) throws IOException {
        return new WebmMedia(() -> this.track(this.openBytes(cancelled)));
    }

    @NotNull
    private ByteSource track(@NotNull ByteSource source) throws IOException {
        synchronized (this.openSources) {
            if (!this.closed) {
                this.openSources.add(source);
                return source;
            }
        }
        source.close();
        throw new ClosedChannelException();
    }

    @Override
    public void close() {
        List<ByteSource> sources;
        synchronized (this.openSources) {
            this.closed = true;
            sources = new ArrayList<>(this.openSources);
            this.openSources.clear();
        }
        for (ByteSource source : sources) {
            try {
                source.close();
            } catch (IOException ignored) {
                // It only got read, so nothing can get lost
            }
        }
    }

}

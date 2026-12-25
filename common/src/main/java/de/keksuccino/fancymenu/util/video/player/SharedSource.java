package de.keksuccino.fancymenu.util.video.player;

import de.keksuccino.fancymenu.util.video.webm.ByteSource;
import org.jetbrains.annotations.NotNull;
import java.io.IOException;
import java.util.function.BooleanSupplier;

/**
 * A video from a {@link ByteSource} that already exists. All readers of the player share it, which is fine because all of them belong to its worker thread, and it gets
 * closed together with the player.
 */
final class SharedSource extends WebmSource {

    private final ByteSource bytes;

    SharedSource(@NotNull ByteSource bytes) {
        this.bytes = bytes;
    }

    @Override
    @NotNull
    protected ByteSource openBytes(@NotNull BooleanSupplier cancelled) {
        return new View(this.bytes);
    }

    @Override
    public void close() {
        super.close();
        try {
            this.bytes.close();
        } catch (IOException ignored) {
            // It only got read, so nothing can get lost
        }
    }

    /**
     * Closing one reader must not close the bytes for the others.
     */
    private record View(@NotNull ByteSource bytes) implements ByteSource {

        @Override
        public int read(long position, byte @NotNull [] target, int offset, int length) throws IOException {
            return this.bytes.read(position, target, offset, length);
        }

        @Override
        public long size() throws IOException {
            return this.bytes.size();
        }

        @Override
        public long available(long position) throws IOException {
            return this.bytes.available(position);
        }

        @Override
        public void close() {
        }

    }

}

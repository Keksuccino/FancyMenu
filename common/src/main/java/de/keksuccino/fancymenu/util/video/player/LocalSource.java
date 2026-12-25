package de.keksuccino.fancymenu.util.video.player;

import de.keksuccino.fancymenu.util.video.webm.ByteSource;
import de.keksuccino.fancymenu.util.video.webm.FileByteSource;
import org.jetbrains.annotations.NotNull;
import java.io.IOException;
import java.nio.file.Path;
import java.util.function.BooleanSupplier;

/**
 * A video in a local file.
 */
final class LocalSource extends WebmSource {

    private final Path file;

    LocalSource(@NotNull Path file) {
        this.file = file;
    }

    @Override
    @NotNull
    protected ByteSource openBytes(@NotNull BooleanSupplier cancelled) throws IOException {
        return new FileByteSource(this.file);
    }

}

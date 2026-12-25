package de.keksuccino.fancymenu.util.video.player;

import de.keksuccino.fancymenu.util.video.VideoFormatException;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.NotNull;
import java.io.FileNotFoundException;
import java.nio.file.NoSuchFileException;
import java.util.Locale;

/**
 * Localized texts that tell the user why a video can't get played.
 */
final class VideoErrorMessages {

    private static final String KEY_PREFIX = "fancymenu.video_player.error.";

    private VideoErrorMessages() {
    }

    @NotNull
    static Component get(@NotNull Exception error) {
        if (error instanceof VideoFormatException formatError) {
            VideoFormatException.Problem problem = formatError.getProblem();
            String key = KEY_PREFIX + problem.name().toLowerCase(Locale.ROOT);
            // The details of broken data are only for the log
            return (problem == VideoFormatException.Problem.BROKEN_DATA) ? Component.translatable(key) : Component.translatable(key, formatError.getDetails());
        }
        Throwable cause = (error instanceof StreamSource.LoadingException) ? error.getCause() : error;
        if ((cause instanceof NoSuchFileException) || (cause instanceof FileNotFoundException)) return Component.translatable(KEY_PREFIX + "not_found");
        return Component.translatable(KEY_PREFIX + ((error instanceof StreamSource.LoadingException) ? "loading_failed" : "unexpected"));
    }

}

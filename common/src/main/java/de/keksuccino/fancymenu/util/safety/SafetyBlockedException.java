package de.keksuccino.fancymenu.util.safety;

import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.NotNull;

import java.util.Objects;

/**
 * Thrown when FancyMenu refuses to do something because it could harm the computer of the user, like creating a program,
 * changing files of the game or launcher, or opening a file or link that could start a program.
 *
 * <p>It extends {@link SecurityException}, so callers that already handle paths escaping their allowed roots handle it the same way.
 * Callers that run on behalf of the user should hand it to {@link SafetyBlockNotifier}, which tells the user about it.</p>
 */
public class SafetyBlockedException extends SecurityException {

    @NotNull
    private final Reason reason;
    @NotNull
    private final String target;

    /**
     * @param target The blocked path or link, as the user should see it.
     */
    public SafetyBlockedException(@NotNull Reason reason, @NotNull String target) {
        super(Objects.requireNonNull(reason).logDescription + ": " + Objects.requireNonNull(target));
        this.reason = reason;
        this.target = target;
    }

    @NotNull
    public Reason getReason() {
        return this.reason;
    }

    /**
     * @return The blocked path or link, as the user should see it.
     */
    @NotNull
    public String getTarget() {
        return this.target;
    }

    public enum Reason {

        /** Folders of the game, the launcher or the mod loader that FancyMenu must neither read nor change. */
        RESTRICTED_FOLDER("restricted_folder", "Path is inside a folder FancyMenu must not use"),
        /** Files and folders of the game or the launcher that FancyMenu may read, but never change. */
        READ_ONLY("read_only", "Path belongs to the game or launcher and is read-only"),
        /** Adding or removing anything in the mods folder, or changing the mods folder itself. */
        MODS_FOLDER("mods_folder", "Path would add or remove something in the mods folder"),
        /** A folder that contains protected files or folders, like the root of the game directory. */
        PROTECTED_PARENT("protected_parent", "Path contains files of the game or launcher"),
        /** A file or folder name of a type that can run code, like programs, scripts or app bundles. */
        PROGRAM_FILE("program_file", "Path would create a program or script"),
        /** Opening a file of a type that could start a program. */
        UNSAFE_FILE_TYPE("unsafe_file_type", "File type could start a program when opened"),
        /** Opening a link that is no http or https web link. */
        UNSAFE_LINK("unsafe_link", "Link is no http or https web link"),
        /** Changing a file or folder FancyMenu just opened, while the system may still be opening it. */
        RECENTLY_OPENED("recently_opened", "Path got opened a few seconds ago and can't change yet");

        @NotNull
        private final String key;
        @NotNull
        private final String logDescription;

        Reason(@NotNull String key, @NotNull String logDescription) {
            this.key = key;
            this.logDescription = logDescription;
        }

        /**
         * @return The text that explains the user why it got blocked.
         */
        @NotNull
        public Component getDescription() {
            return Component.translatable("fancymenu.safety.blocked.reason." + this.key);
        }

    }

}

package de.keksuccino.fancymenu.util.video.preview;

import de.keksuccino.fancymenu.util.preview.PreviewEnvironment;
import de.keksuccino.fancymenu.util.preview.PreviewSettings;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.function.UnaryOperator;

/**
 * The settings of the dev-only video preview, read from environment variables. See TESTING_GUIDELINES.md for their meaning.
 *
 * @param settings the settings that all previews have, their seconds count from the moment the video is loaded
 * @param video absolute path of a file, URL, or resource location
 * @param inWorld true to show the video in a test world, false to show it on a screen
 * @param actions what happens to the video, sorted by time
 * @param backgroundColor {@code #RRGGBB} color around the video on the screen
 */
public record VideoPreviewConfig(@NotNull PreviewSettings settings, @NotNull String video, boolean inWorld, @NotNull List<Action> actions, @NotNull String backgroundColor) {

    public static final String ENV_VIDEO = "FANCYMENU_VIDEO_PREVIEW";
    public static final String ENV_PLACE = "FANCYMENU_VIDEO_PREVIEW_PLACE";
    public static final String ENV_ACTIONS = "FANCYMENU_VIDEO_PREVIEW_ACTIONS";
    public static final String ENV_BACKGROUND = "FANCYMENU_VIDEO_PREVIEW_BACKGROUND";

    /**
     * Whether the preview was asked for. The preview only runs in off-screen test clients.
     */
    public static boolean isRequested(@NotNull UnaryOperator<String> environment) {
        return PreviewEnvironment.optional(environment, ENV_VIDEO) != null;
    }

    /**
     * Reads the settings. Throws an {@link IllegalArgumentException} that explains what is wrong with a setting.
     */
    @NotNull
    public static VideoPreviewConfig read(@NotNull UnaryOperator<String> environment) {
        String video = PreviewEnvironment.require(environment, ENV_VIDEO).trim();
        String place = PreviewEnvironment.optional(environment, ENV_PLACE);
        if (place == null) place = "gui";
        if (!place.equals("gui") && !place.equals("world")) throw new IllegalArgumentException(ENV_PLACE + " has to be gui or world: " + place);
        List<Action> actions = parseActions(PreviewEnvironment.optional(environment, ENV_ACTIONS));
        String background = PreviewEnvironment.optional(environment, ENV_BACKGROUND);
        background = (background != null) ? PreviewEnvironment.checkColor(background, ENV_BACKGROUND) : "#1B2231";
        String name = video.substring(video.lastIndexOf('/') + 1) + "_" + place;
        // 40 pixels more than 1920x1080, because the screen has a line of text below the video
        PreviewSettings settings = PreviewSettings.read(environment, ENV_VIDEO, name, 2.0F, "960x560", 2);
        return new VideoPreviewConfig(settings, video, place.equals("world"), actions, background);
    }

    @NotNull
    private static List<Action> parseActions(@Nullable String text) {
        List<Action> actions = new ArrayList<>();
        for (String entry : ((text != null) ? text : "0:play").split(";")) {
            if (entry.isBlank()) continue;
            String[] parts = entry.trim().split(":", 3);
            if (parts.length < 2) throw new IllegalArgumentException(ENV_ACTIONS + " entries look like <seconds>:<action>[:<argument>]: " + entry);
            float seconds = PreviewEnvironment.parseSeconds(parts[0], ENV_ACTIONS);
            ActionType type = ActionType.byName(parts[1].trim());
            if (type == null) throw new IllegalArgumentException(ENV_ACTIONS + " has an unknown action '" + parts[1] + "', use " + Arrays.toString(ActionType.values()));
            String argument = (parts.length > 2) ? parts[2].trim() : "";
            if (!argument.matches(type.argumentPattern)) throw new IllegalArgumentException(ENV_ACTIONS + " has a wrong argument for '" + type + "', it has to match " + type.argumentPattern + ": " + entry);
            actions.add(new Action(seconds, type, argument));
        }
        actions.sort(Comparator.comparingDouble(Action::seconds));
        return actions;
    }

    public enum ActionType {

        PLAY(""),
        PAUSE(""),
        STOP(""),
        /** Goes to exactly the given second. */
        SEEK(ActionType.NUMBER),
        /** Goes to the last key frame before the given second. */
        SEEK_FAST(ActionType.NUMBER),
        /** Shows the next picture. */
        STEP(""),
        SPEED(ActionType.NUMBER),
        VOLUME(ActionType.NUMBER),
        LOOP(ActionType.SWITCH),
        MUTE(ActionType.SWITCH),
        CLOSE(""),
        /** Closes the video and opens another one. */
        OPEN(".+"),
        RELOAD_RESOURCES(""),
        RELOAD_SOUNDS(""),
        /** Resizes the window to a size in GUI pixels, like {@code 640x360}. */
        RESIZE("[1-9]\\d*x[1-9]\\d*"),
        /** Moves the camera of the test world. */
        CAMERA("near|far|angle"),
        /** Changes the time of the test world. */
        TIME("day|night"),
        /** Opens or closes the plain screen on top of the test world, so the video is on both. */
        SCREEN(ActionType.SWITCH),
        /** Stops the game right away without closing the video, like a player who quits while it plays. */
        QUIT("");

        private static final String NUMBER = "\\d+(\\.\\d+)?";
        private static final String SWITCH = "true|false";

        @NotNull
        private final String argumentPattern;

        ActionType(@NotNull String argumentPattern) {
            this.argumentPattern = argumentPattern;
        }

        @Nullable
        private static ActionType byName(@NotNull String name) {
            for (ActionType type : values()) {
                if (type.toString().equals(name)) return type;
            }
            return null;
        }

        @Override
        public String toString() {
            return this.name().toLowerCase(Locale.ROOT);
        }

    }

    /**
     * Something that happens to the video at the given time.
     */
    public record Action(float seconds, @NotNull ActionType type, @NotNull String argument) {

        double number() {
            return Double.parseDouble(this.argument);
        }

        boolean isTrue() {
            return this.argument.equals("true");
        }

        @Override
        public String toString() {
            return this.type + (this.argument.isEmpty() ? "" : (" " + this.argument));
        }

    }

}

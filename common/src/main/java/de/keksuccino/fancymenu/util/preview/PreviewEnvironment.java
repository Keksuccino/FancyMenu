package de.keksuccino.fancymenu.util.preview;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.function.UnaryOperator;

/**
 * Reads the environment variables of the dev-only previews. All methods throw an {@link IllegalArgumentException} that explains what is wrong with a value.
 */
public final class PreviewEnvironment {

    private PreviewEnvironment() {
    }

    @NotNull
    public static String require(@NotNull UnaryOperator<String> environment, @NotNull String key) {
        String value = optional(environment, key);
        if (value == null) throw new IllegalArgumentException(key + " is not set");
        return value;
    }

    @Nullable
    public static String optional(@NotNull UnaryOperator<String> environment, @NotNull String key) {
        String value = environment.apply(key);
        return ((value == null) || value.isBlank()) ? null : value;
    }

    public static int parsePositiveInt(@NotNull String text, @NotNull String key) {
        try {
            int value = Integer.parseInt(text.trim());
            if (value > 0) return value;
        } catch (NumberFormatException ignored) {
        }
        throw new IllegalArgumentException(key + " needs a whole number above 0: " + text);
    }

    public static float parseSeconds(@NotNull String text, @NotNull String key) {
        try {
            float value = Float.parseFloat(text.trim());
            if (value >= 0.0F) return value;
        } catch (NumberFormatException ignored) {
        }
        throw new IllegalArgumentException(key + " needs seconds of 0 or more: " + text);
    }

    /**
     * Reads a size like {@code 480x270}.
     *
     * @return Width and height.
     */
    public static int @NotNull [] parseSize(@NotNull String text, @NotNull String key) {
        String[] parts = text.trim().split("[xX]");
        if (parts.length != 2) throw new IllegalArgumentException(key + " has to look like 480x270: " + text);
        return new int[] {parsePositiveInt(parts[0], key), parsePositiveInt(parts[1], key)};
    }

    /**
     * Checks a color like {@code #1B2231}.
     */
    @NotNull
    public static String checkColor(@NotNull String text, @NotNull String key) {
        if (!text.matches("#[0-9a-fA-F]{6}")) throw new IllegalArgumentException(key + " has to be a #RRGGBB color: " + text);
        return text;
    }

}

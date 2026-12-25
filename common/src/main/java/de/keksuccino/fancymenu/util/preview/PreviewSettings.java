package de.keksuccino.fancymenu.util.preview;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.UnaryOperator;

/**
 * The settings that all dev-only previews have. See TESTING_GUIDELINES.md for their meaning.
 *
 * @param outputDirectory absolute folder the screenshots go to
 * @param namePrefix start of the screenshot file names
 * @param shotSeconds when screenshots get taken, in seconds after the preview started, sorted
 * @param guiWidth width of the screen in GUI pixels
 * @param guiHeight height of the screen in GUI pixels
 * @param guiScale GUI scale of the preview
 */
public record PreviewSettings(@NotNull Path outputDirectory, @NotNull String namePrefix, @NotNull List<Float> shotSeconds, int guiWidth, int guiHeight, int guiScale) {

    /**
     * Reads the settings. Throws an {@link IllegalArgumentException} that explains what is wrong with a setting.
     *
     * @param mainKey the variable that turns the preview on. The names of all other variables start with it.
     * @param defaultSize the screen size in GUI pixels if there is no other one, like {@code 480x270}
     */
    @NotNull
    public static PreviewSettings read(@NotNull UnaryOperator<String> environment, @NotNull String mainKey, @NotNull String defaultName, float defaultShot, @NotNull String defaultSize, int defaultGuiScale) {
        String outputKey = mainKey + "_OUT";
        String output = PreviewEnvironment.require(environment, outputKey).trim();
        Path outputDirectory = Path.of(output);
        // A relative folder would end up in the game directory, which previews must leave as they found it
        if (!outputDirectory.isAbsolute()) throw new IllegalArgumentException(outputKey + " has to be an absolute path: " + output);
        String name = PreviewEnvironment.optional(environment, mainKey + "_NAME");
        name = ((name != null) ? name : defaultName).replaceAll("[^A-Za-z0-9_.-]", "_");
        List<Float> shots = parseShots(PreviewEnvironment.optional(environment, mainKey + "_SHOTS"), mainKey + "_SHOTS", defaultShot);
        String size = PreviewEnvironment.optional(environment, mainKey + "_SIZE");
        int[] guiSize = PreviewEnvironment.parseSize((size != null) ? size : defaultSize, mainKey + "_SIZE");
        String scale = PreviewEnvironment.optional(environment, mainKey + "_GUI_SCALE");
        int guiScale = (scale != null) ? PreviewEnvironment.parsePositiveInt(scale, mainKey + "_GUI_SCALE") : defaultGuiScale;
        return new PreviewSettings(outputDirectory, name, shots, guiSize[0], guiSize[1], guiScale);
    }

    @NotNull
    private static List<Float> parseShots(@Nullable String text, @NotNull String key, float defaultShot) {
        List<Float> shots = new ArrayList<>();
        if (text == null) {
            shots.add(defaultShot);
            return shots;
        }
        for (String part : text.split(",")) {
            if (!part.isBlank()) shots.add(PreviewEnvironment.parseSeconds(part, key));
        }
        shots.sort(Comparator.naturalOrder());
        return shots;
    }

}

package de.keksuccino.fancymenu.testing;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.net.URISyntaxException;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertNotNull;

/**
 * Reads FancyMenu's language files from the test runtime classpath.
 */
public final class TestLocalizations {

    public static final String ENGLISH_FILE_NAME = "en_us.json";
    private static final String ENGLISH_FILE = "/assets/fancymenu/lang/" + ENGLISH_FILE_NAME;

    private TestLocalizations() {
    }

    /**
     * @return The English translations, by localization key.
     */
    @NotNull
    public static JsonObject readEnglish() throws IOException {
        try (InputStream stream = TestLocalizations.class.getResourceAsStream(ENGLISH_FILE)) {
            assertNotNull(stream, "English localization resource is missing from the test runtime classpath");
            return JsonParser.parseReader(new InputStreamReader(stream, StandardCharsets.UTF_8)).getAsJsonObject();
        }
    }

    /**
     * @return The translations of every language file, by file name, like {@code de_de.json}.
     */
    @NotNull
    public static Map<String, JsonObject> readAllLanguages() throws IOException, URISyntaxException {
        URL english = TestLocalizations.class.getResource(ENGLISH_FILE);
        assertNotNull(english, "English localization resource is missing from the test runtime classpath");
        Path directory = Path.of(english.toURI()).getParent();
        Map<String, JsonObject> languages = new TreeMap<>();
        try (Stream<Path> files = Files.list(directory)) {
            for (Path file : files.filter(path -> path.getFileName().toString().endsWith(".json")).toList()) {
                try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
                    languages.put(file.getFileName().toString(), JsonParser.parseReader(reader).getAsJsonObject());
                }
            }
        }
        return languages;
    }

}

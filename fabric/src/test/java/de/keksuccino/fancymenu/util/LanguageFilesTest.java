package de.keksuccino.fancymenu.util;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import de.keksuccino.fancymenu.testing.TestLocalizations;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.URISyntaxException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Checks every language file of FancyMenu against the English one, which all other languages get translated from.
 */
class LanguageFilesTest {

    /** Format arguments like Minecraft reads them ({@code %s}, {@code %2$s}) and escaped percent signs ({@code %%}). */
    private static final Pattern FORMAT_TOKEN = Pattern.compile("%(?:(\\d+)\\$)?s|%%");

    private static Map<String, JsonObject> languages;
    private static JsonObject english;

    @BeforeAll
    static void readLanguages() throws IOException, URISyntaxException {
        languages = TestLocalizations.readAllLanguages();
        english = languages.get(TestLocalizations.ENGLISH_FILE_NAME);
        assertTrue((english != null) && (languages.size() > 1), () -> "Only found the language files " + languages.keySet());
    }

    @Test
    void everyLanguageHasExactlyTheKeysOfEnglish() {
        List<String> problems = new ArrayList<>();
        languages.forEach((file, translations) -> {
            for (String key : english.keySet()) {
                if (!translations.has(key)) problems.add(file + " misses " + key);
            }
            for (String key : translations.keySet()) {
                if (!english.has(key)) problems.add(file + " has the key " + key + ", which English doesn't have");
            }
        });
        assertEquals(List.of(), problems);
    }

    @Test
    void noTranslationIsEmpty() {
        // Whitespace alone can be a real translation, like the digit group separator of languages that group digits with a space
        List<String> problems = new ArrayList<>();
        languages.forEach((file, translations) -> {
            for (Map.Entry<String, JsonElement> entry : translations.entrySet()) {
                if (entry.getValue().getAsString().isEmpty()) problems.add(file + ": " + entry.getKey());
            }
        });
        assertEquals(List.of(), problems);
    }

    @Test
    void translationsUseTheFormatArgumentsOfEnglish() {
        List<String> problems = new ArrayList<>();
        languages.forEach((file, translations) -> {
            for (Map.Entry<String, JsonElement> entry : translations.entrySet()) {
                JsonElement englishText = english.get(entry.getKey());
                if (englishText == null) continue;
                Set<Integer> expected = formatArguments(englishText.getAsString());
                Set<Integer> actual = formatArguments(entry.getValue().getAsString());
                if (!expected.equals(actual)) problems.add(file + ": " + entry.getKey() + " uses " + actual + " instead of " + expected);
            }
        });
        assertEquals(List.of(), problems);
    }

    @Test
    void percentSignsAreFormatArgumentsOrEscaped() {
        // Texts that get formatted by I18n.get() or String.format() show a format error instead of a single percent sign
        List<String> problems = new ArrayList<>();
        languages.forEach((file, translations) -> {
            for (Map.Entry<String, JsonElement> entry : translations.entrySet()) {
                if (FORMAT_TOKEN.matcher(entry.getValue().getAsString()).replaceAll("").contains("%")) problems.add(file + ": " + entry.getKey());
            }
        });
        assertEquals(List.of(), problems, "Write a single percent sign as %%");
    }

    /**
     * @return The numbers of the arguments a text shows. Arguments without a number count up from 1, like in Minecraft's translatable texts.
     */
    @NotNull
    private static Set<Integer> formatArguments(@NotNull String text) {
        Set<Integer> arguments = new TreeSet<>();
        int nextArgument = 1;
        Matcher matcher = FORMAT_TOKEN.matcher(text);
        while (matcher.find()) {
            if (matcher.group().equals("%%")) continue;
            arguments.add((matcher.group(1) != null) ? Integer.parseInt(matcher.group(1)) : nextArgument++);
        }
        return arguments;
    }

}

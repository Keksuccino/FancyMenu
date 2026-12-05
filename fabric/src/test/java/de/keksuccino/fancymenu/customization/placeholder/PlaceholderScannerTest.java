package de.keksuccino.fancymenu.customization.placeholder;

import de.keksuccino.fancymenu.testing.TestPlaceholderCaching;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Finding placeholders in texts through {@link PlaceholderScanner} (used by {@link PlaceholderParser#findPlaceholders(String, HashMap)}).
 */
@ExtendWith(TestPlaceholderCaching.class)
class PlaceholderScannerTest {

    @Test
    void compactPlaceholderIsFound() {
        assertFound("{\"placeholder\":\"a\"}", "{\"placeholder\":\"a\"}");
        assertFound("Hi {\"placeholder\":\"a\"}!", "{\"placeholder\":\"a\"}");
    }

    @Test
    void structuralWhitespaceAroundTheKeyIsAllowed() {
        assertFound("{ \"placeholder\" : \"a\" }", "{ \"placeholder\" : \"a\" }");
        assertFound("{%n%\"placeholder\"%n%:%n%\"a\"}", "{%n%\"placeholder\"%n%:%n%\"a\"}");
        assertFound("{\n\t\"placeholder\"\r\n:\"a\"}", "{\n\t\"placeholder\"\r\n:\"a\"}");
        assertFound("{%n% %n%\"placeholder\":\"a\"}", "{%n% %n%\"placeholder\":\"a\"}");
    }

    @Test
    void anythingElseAroundTheKeyIsNoStart() {
        assertFound("{\"place holder\":\"a\"}");
        assertFound("{\"placeholder\" \"a\"}");
        assertFound("{n\"placeholder\":\"a\"}");
        assertFound("{%n\"placeholder\":\"a\"}");
        assertFound("{%n%n\"placeholder\":\"a\"}");
        assertFound("{\\\"placeholder\":\"a\"}");
        assertFound("{\"placeholder\":a}");
        assertFound("{\"placeholder\":");
        assertFound("\"placeholder\":\"a\"}");
    }

    @Test
    void escapedStartBraceStillStartsAPlaceholder() {
        assertFound("\\{\"placeholder\":\"a\"}", "{\"placeholder\":\"a\"}");
    }

    @Test
    void startWithoutEndIsNoPlaceholder() {
        assertFound("{\"placeholder\":\"a\"");
        assertFound("{\"placeholder\":\"a}");
        assertFound("{\"placeholder\":\"a\"{}");
    }

    @Test
    void placeholderInsideOtherJsonIsFound() {
        assertFound("{\"a\":{\"placeholder\":\"b\"}}", "{\"placeholder\":\"b\"}");
        assertFound("{\"placeholder\" \"a\", {\"placeholder\":\"b\"}}", "{\"placeholder\":\"b\"}");
    }

    @Test
    void nestedPlaceholderIsPartOfItsParent() {
        String nested = "{\"placeholder\":\"a\",\"values\":{\"text\":\"{\"placeholder\":\"b\",\"values\":{\"text\":\"c\"}}\"}}";
        assertFound(nested + " and " + nested, nested, nested);
    }

    @Test
    void bracesInsideQuotesAndEscapedBracesAreIgnored() {
        assertFound("{\"placeholder\":\"a\",\"values\":{\"text\":\"}\"}}", "{\"placeholder\":\"a\",\"values\":{\"text\":\"}\"}}");
        assertFound("{\"placeholder\":\"a\",\"values\":{\"text\":\"\\\"}\"}}", "{\"placeholder\":\"a\",\"values\":{\"text\":\"\\\"}\"}}");
        assertFound("{\"placeholder\":\"a\"\\}}", "{\"placeholder\":\"a\"\\}}");
    }

    @Test
    void placeholdersAfterBrokenStartsAreFound() {
        String broken = "{\"placeholder\":\"x".repeat(50);
        assertFound(broken + "{\"placeholder\":\"y\"}" + broken + "{\"placeholder\":\"z\"}", "{\"placeholder\":\"y\"}", "{\"placeholder\":\"z\"}");
        assertFound("{\"placeholder\":\"x {\"placeholder\":\"y\"} {\"placeholder\":\"z\"}", "{\"placeholder\":\"y\"}", "{\"placeholder\":\"z\"}");
        assertFound("{".repeat(500) + "{\"placeholder\":\"y\"}" + "}".repeat(3), "{\"placeholder\":\"y\"}");
    }

    @Test
    void textsWithoutPlaceholdersFindNothing() {
        assertTrue(PlaceholderParser.findPlaceholders(null, new HashMap<>()).isEmpty());
        assertFound("");
        assertFound("{");
        assertFound("{{x}}{\"a\":\"b\"}");
    }

    @Test
    void identifierIsTheValueOfThePlaceholderKey() {
        assertEquals(List.of("abc", "d", "e"), identifiers("{\"placeholder\":\"abc\"} { \"placeholder\" : \"d\" } {%n%\"placeholder\"%n%:%n%\"e\",\"values\":{\"text\":\"f\"}}"));
    }

    private static void assertFound(@NotNull String text, @NotNull String... expected) {
        List<String> found = new ArrayList<>();
        for (PlaceholderParser.ParsedPlaceholder placeholder : PlaceholderParser.findPlaceholders(text, new HashMap<>())) {
            assertEquals(placeholder.placeholderString, text.substring(placeholder.startIndex, placeholder.endIndex));
            found.add(placeholder.placeholderString);
        }
        assertEquals(List.of(expected), found, text);
        // The quick check that lets texts skip parsing must never skip a text with placeholders
        if (expected.length > 0) assertTrue(PlaceholderParser.containsPlaceholders(text), text);
    }

    @NotNull
    private static List<String> identifiers(@NotNull String text) {
        List<String> identifiers = new ArrayList<>();
        PlaceholderParser.findPlaceholders(text, new HashMap<>()).forEach(placeholder -> identifiers.add(placeholder.getIdentifier()));
        return identifiers;
    }

}

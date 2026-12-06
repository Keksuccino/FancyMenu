package de.keksuccino.fancymenu.customization.placeholder;

import de.keksuccino.fancymenu.testing.TestPlaceholderCaching;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import static de.keksuccino.fancymenu.testing.TestPlaceholders.counter;
import static de.keksuccino.fancymenu.testing.TestPlaceholders.echo;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

/**
 * Cleared results must get parsed again, and the parser keeps caching the new results like before.
 * Caching is on with a caching duration of a minute, so every cached result stays usable during the whole test.
 */
@ExtendWith(TestPlaceholderCaching.class)
class PlaceholderParserClearCachedResultsTest {

    @BeforeEach
    void setUp() {
        TestPlaceholderCaching.on();
    }

    @Test
    void clearedTextResultsGetParsedAgain() {
        String text = counter("clear_cached_results_text");

        assertEquals("1", PlaceholderParser.replacePlaceholders(text));
        assertEquals("1", PlaceholderParser.replacePlaceholders(text));

        PlaceholderParser.clearCachedResults();
        assertEquals("2", PlaceholderParser.replacePlaceholders(text));
        assertEquals("2", PlaceholderParser.replacePlaceholders(text));
    }

    @Test
    void clearedValueResultsGetParsedAgain() {
        String counter = counter("clear_cached_results_value");

        assertEquals("1", PlaceholderParser.replacePlaceholders(echo(counter)));
        assertEquals("1", PlaceholderParser.replacePlaceholders(echo(counter)));

        PlaceholderParser.clearCachedResults();
        // Another text with the same value, so only the cached value could answer without parsing it again
        assertEquals("2|", PlaceholderParser.replacePlaceholders(echo(counter) + "|"));
    }

    @Test
    void clearingKeepsTheCachingController() {
        PlaceholderParser.PlaceholderCachingController controller = PlaceholderParser.getPlaceholderCachingController();

        PlaceholderParser.clearCachedResults();

        assertSame(controller, PlaceholderParser.getPlaceholderCachingController());
    }

}

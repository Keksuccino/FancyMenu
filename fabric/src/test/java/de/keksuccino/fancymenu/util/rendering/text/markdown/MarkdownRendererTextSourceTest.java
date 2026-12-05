package de.keksuccino.fancymenu.util.rendering.text.markdown;

import de.keksuccino.fancymenu.customization.placeholder.PlaceholderParser;
import de.keksuccino.fancymenu.customization.placeholder.ShortReferenceResolver;
import de.keksuccino.fancymenu.testing.TestPlaceholderCaching;
import de.keksuccino.fancymenu.testing.TestPlaceholders;
import net.minecraft.client.resources.language.I18n;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Stream;

import static de.keksuccino.fancymenu.util.rendering.text.markdown.MarkdownTestRenderer.joinText;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Covers the text the renderer parses: its line breaks and formatting codes, its placeholders and {@code $$name} variable references, and its length limit.<br>
 * Variable references get resolved by a test processor here, which runs at the same point as the processor for FancyMenu variables, and the
 * renderer sees the revision of these test variables, so the tests don't need the global variable store, which writes to disk.
 */
@ExtendWith(TestPlaceholderCaching.class)
class MarkdownRendererTextSourceTest {

    private static final String MARKER = "mrv_";
    /** The renderer accepts texts of up to this many characters and replaces their placeholders without the length limit of the placeholder parser, because it limits the length of its text itself. */
    private static final int RENDERER_LIMIT = 45000;

    private final Map<String, String> variables = new LinkedHashMap<>();
    /** How many texts with a test variable name the test processor resolved, which is how often the renderer built its render text. */
    private final AtomicInteger resolvedTexts = new AtomicInteger();
    /** Runs once, right after the test processor resolved the next text. */
    @Nullable
    private Runnable afterNextResolve;
    private long processorId;

    @BeforeEach
    void addVariableProcessor() {
        this.processorId = PlaceholderParser.addParsingProcessor(PlaceholderParser.ParsingProcessorTiming.AFTER_REPLACING_PLACEHOLDERS, in -> {
            if (!in.contains(MARKER)) return in;
            this.resolvedTexts.incrementAndGet();
            // Like FancyMenu's variables: the longest name wins at every $$
            String resolved = ShortReferenceResolver.resolve(in, (text, nameStart) -> {
                String name = ShortReferenceResolver.findLongestName(text, nameStart, this.variables.keySet(), n -> n);
                return (name != null) ? new ShortReferenceResolver.Reference(name.length(), this.variables.get(name)) : null;
            });
            Runnable after = this.afterNextResolve;
            this.afterNextResolve = null;
            if (after != null) after.run();
            return resolved;
        });
    }

    @AfterEach
    void removeVariableProcessor() {
        PlaceholderParser.removeParsingProcessor(this.processorId);
    }

    @Test
    void everySpellingOfALineBreakBecomesANewlineAndFormattingCodesStay() {
        String text = "&aFirst%n%Second\rThird\\nFourth<br>";
        MarkdownTestRenderer renderer = new MarkdownTestRenderer(text, 2000);
        String renderText = renderer.buildRenderText();

        assertEquals("&aFirst\nSecond\nThird\nFourth", renderText);
        assertEquals(text, renderer.getText());
        // The render text of a render text stays the same
        renderer.setText(renderText);
        assertEquals(renderText, renderer.buildRenderText());
    }

    /**
     * The placeholder parser turns ampersand codes into codes with a section sign, which it only does in a text with a placeholder.
     * The renderer reads both kinds of codes itself, so it asks for its text with the codes as they are.
     */
    @ParameterizedTest
    @ValueSource(strings = {"&0&1&2&3&4&5&6&7&8&9&a&b&c&d&e&f&k&l&m&n&o&r", "Plain &aformatted", "§aGreen §lBold", "&A &L &z &x", "&&a", "[link](https://example.test/&a)"})
    void formattingCodesStayInTheRenderTextAsTheyAre(String text) {
        String placeholder = "{\"placeholder\":\"markdown_render_text_test\"}";
        long id = PlaceholderParser.addParsingProcessor(PlaceholderParser.ParsingProcessorTiming.AFTER_REPLACING_PLACEHOLDERS, value -> value.replace(placeholder, "value"));
        try {
            assertEquals(text, new MarkdownTestRenderer(text, 2000).buildRenderText());
            assertEquals(text + " value", new MarkdownTestRenderer(text + " " + placeholder, 2000).buildRenderText());
        } finally {
            PlaceholderParser.removeParsingProcessor(id);
        }
    }

    @Test
    void changedPlaceholderValueParsesTheTextAgainAlsoWithTheSameHashCode() {
        String key = "markdown_renderer_changed_value";
        assertEquals("Aa".hashCode(), "BB".hashCode());
        TestPlaceholders.setValue(key, "Aa");
        MarkdownTestRenderer renderer = new MarkdownTestRenderer("Value: " + TestPlaceholders.value(key), 400);

        renderer.tick();
        renderer.tick();

        assertEquals(1, renderer.parses);
        assertEquals("Aa", renderer.fragmentContaining("Aa").text);

        TestPlaceholders.setValue(key, "BB");
        renderer.tick();

        assertEquals(2, renderer.parses);
        assertEquals("BB", renderer.fragmentContaining("BB").text);
    }

    @Test
    void placeholderChangeThatResultsInTheSameRenderTextDoesNotParseAgain() {
        String key = "markdown_renderer_same_render_text";
        TestPlaceholders.setValue(key, "word");
        MarkdownTestRenderer renderer = new MarkdownTestRenderer("A " + TestPlaceholders.value(key), 400);
        renderer.tick();

        // HTML breaks get removed from the render text, so the text that gets parsed stays the same
        TestPlaceholders.setValue(key, "word<br>");
        renderer.tick();

        assertEquals(1, renderer.parses);
        assertEquals(1, renderer.layouts);
        assertTrue(TestPlaceholders.evaluations(key) >= 2);
    }

    @Test
    void sizeQueryWhileReplacingPlaceholdersDoesNotStartAnotherRefresh() {
        MarkdownTestRenderer renderer = new MarkdownTestRenderer("some text", 400);
        long id = PlaceholderParser.addParsingProcessor(PlaceholderParser.ParsingProcessorTiming.BEFORE_REPLACING_PLACEHOLDERS, value -> {
            renderer.getRealHeight();
            renderer.getRealWidth();
            return value;
        });
        try {
            renderer.tick();
            renderer.setText("some other text\nwith two lines");
            renderer.getRealHeight();
        } finally {
            PlaceholderParser.removeParsingProcessor(id);
        }

        assertEquals(2, renderer.parses);
        assertEquals(2, renderer.layouts);
        assertEquals(2, renderer.lines.size());
    }

    @ParameterizedTest
    @ValueSource(ints = {1000, RENDERER_LIMIT})
    void textUpToTheLimitOfTheRendererRenders(int length) {
        String text = words(length);
        MarkdownTestRenderer renderer = new MarkdownTestRenderer(text, 400);
        renderer.tick();

        assertEquals(text, renderer.getText());
        assertEquals(text, joinText(renderer.fragments));
    }

    @Test
    void textAboveTheLimitOfTheRendererGetsReplacedWithTheErrorTextOfTheRenderer() {
        MarkdownTestRenderer renderer = new MarkdownTestRenderer(words(RENDERER_LIMIT + 1), 400);
        renderer.tick();

        assertEquals(I18n.get("fancymenu.markdown.error.text_too_long"), renderer.getText());
    }

    @Test
    void placeholdersOfALongTextGetReplacedAndTheirChangesNoticed() {
        String key = "markdown_renderer_long_text";
        TestPlaceholders.setValue(key, "first");
        // The placeholders alone are almost as long as the limit of the renderer
        StringBuilder text = new StringBuilder();
        while (text.length() < (RENDERER_LIMIT - 1000)) text.append(TestPlaceholders.value(key)).append(' ');
        MarkdownTestRenderer renderer = new MarkdownTestRenderer(text.toString(), 400);

        renderer.tick();
        int words = renderer.fragments.size();

        assertEquals("first ", renderer.fragments.get(0).text);
        assertEquals("first ", renderer.fragments.get(words - 2).text);

        TestPlaceholders.setValue(key, "second");
        renderer.tick();

        assertEquals(2, renderer.parses);
        assertEquals(words, renderer.fragments.size());
        assertEquals("second ", renderer.fragments.get(0).text);
        assertEquals("second ", renderer.fragments.get(words - 2).text);
    }

    @Test
    void longValueInsideAPlaceholderGetsItsPlaceholdersReplacedAsWell() {
        // The placeholder parser replaces the placeholders inside the value of a placeholder with a call of its own
        String value = words(RENDERER_LIMIT - 1000);
        MarkdownTestRenderer renderer = new MarkdownTestRenderer(TestPlaceholders.echo(value), 400);
        renderer.tick();

        assertEquals(value, joinText(renderer.fragments));
    }

    @Test
    void changedVariableBuildsAndParsesTheTextAgain() {
        this.variables.put("mrv_coins", "1");
        MarkdownTestRenderer renderer = new MarkdownTestRenderer("Coins: $$mrv_coins", 400);
        renderer.tick();
        assertEquals("Coins: 1", renderer.renderText);

        this.changeVariable(renderer, "mrv_coins", "2");
        renderer.tick();

        assertAll(() -> assertEquals("Coins: 2", renderer.renderText), () -> assertEquals("2", renderer.fragmentContaining("2").text), () -> assertEquals(2, renderer.parses));
    }

    @Test
    void addedAndRemovedVariablesChangeWhichNameWins() {
        this.variables.put("mrv_c", "C");
        MarkdownTestRenderer renderer = new MarkdownTestRenderer("Record: $$mrv_c_record!", 400);
        renderer.tick();
        assertEquals("Record: C_record!", renderer.renderText);

        this.changeVariable(renderer, "mrv_c_record", "80");
        renderer.tick();
        assertEquals("Record: 80!", renderer.renderText);

        this.removeVariable(renderer, "mrv_c_record");
        renderer.tick();
        assertEquals("Record: C_record!", renderer.renderText);

        this.removeVariable(renderer, "mrv_c");
        renderer.tick();
        assertAll(() -> assertEquals("Record: $$mrv_c_record!", renderer.renderText), () -> assertEquals(4, renderer.parses));
    }

    @Test
    void unchangedVariablesNeverBuildTheTextAgain() {
        this.variables.put("mrv_coins", "1");
        MarkdownTestRenderer renderer = new MarkdownTestRenderer("Coins: $$mrv_coins", 400);

        for (int i = 0; i < 5; i++) {
            renderer.tick();
            renderer.getRealHeight();
            renderer.getRealWidth();
        }

        // The revision gets read once per frame, and nothing else happens while it stays the same
        assertAll(() -> assertEquals(5, renderer.variablesRevisionReads), () -> assertEquals(1, this.resolvedTexts.get()), () -> assertEquals(1, renderer.parses), () -> assertEquals(1, renderer.layouts));
    }

    @Test
    void changeThatResolvesToTheSameTextBuildsTheTextButDoesNotParseIt() {
        this.variables.put("mrv_coins", "1");
        this.variables.put("mrv_other", "a");
        MarkdownTestRenderer renderer = new MarkdownTestRenderer("Coins: $$mrv_coins", 400);
        renderer.tick();

        this.changeVariable(renderer, "mrv_other", "b");
        renderer.tick();

        assertAll(() -> assertEquals(2, this.resolvedTexts.get()), () -> assertEquals("Coins: 1", renderer.renderText), () -> assertEquals(1, renderer.parses), () -> assertEquals(1, renderer.layouts));
    }

    @Test
    void textsWithoutReferencesOfTheirOwnNeverReadTheRevision() {
        this.variables.put("mrv_coins", "1");
        List<String> texts = List.of("plain text", "price: 5 $", "a $ b $", "ends with $$", "$$", TestPlaceholders.echo("value") + " $ " + TestPlaceholders.echo("value"), "Coins: " + TestPlaceholders.echo("$$mrv_coins"));
        for (String text : texts) {
            MarkdownTestRenderer renderer = new MarkdownTestRenderer(text, 400);
            renderer.tick();
            renderer.variablesRevision++;
            renderer.tick();
            renderer.tick();
            assertEquals(0, renderer.variablesRevisionReads, text);
        }
    }

    @Test
    void referenceInsidePlaceholderGetsNoticedThroughThePlaceholder() {
        this.variables.put("mrv_coins", "1");
        MarkdownTestRenderer renderer = new MarkdownTestRenderer("Coins: " + TestPlaceholders.echo("$$mrv_coins"), 400);
        renderer.tick();
        assertEquals("Coins: 1", renderer.renderText);

        // Without a new revision: the placeholders of the text get replaced every frame, which resolves the reference in their value
        this.variables.put("mrv_coins", "2");
        renderer.tick();

        assertAll(() -> assertEquals("Coins: 2", renderer.renderText), () -> assertEquals(0, renderer.variablesRevisionReads));
    }

    /**
     * @return The text, and the render text it should get with {@code %s} for the value of the variable.
     */
    static Stream<Arguments> textsWithReferencesOfTheirOwn() {
        return Stream.of(
                Arguments.of("# Coins\n\n$$mrv_coins coins", "# Coins\n\n%s coins"),
                Arguments.of("$$mrv_coins" + TestPlaceholders.echo(" coins"), "%s coins"),
                // The name comes from the output of the placeholder
                Arguments.of("$$" + TestPlaceholders.echo("mrv_coins") + " coins", "%s coins"),
                // The output of the placeholder adds the other $ of the reference
                Arguments.of("$" + TestPlaceholders.echo("$mrv_coins") + " coins", "%s coins"),
                Arguments.of(TestPlaceholders.echo("$") + "$mrv_coins coins", "%s coins")
        );
    }

    @ParameterizedTest
    @MethodSource("textsWithReferencesOfTheirOwn")
    void referencesThatStartInTheTextItselfFollowTheVariables(String text, String expected) {
        this.variables.put("mrv_coins", "1");
        MarkdownTestRenderer renderer = new MarkdownTestRenderer(text, 400);
        renderer.tick();
        assertEquals(String.format(expected, "1"), renderer.renderText);

        this.changeVariable(renderer, "mrv_coins", "2");
        renderer.tick();

        assertAll(() -> assertEquals(String.format(expected, "2"), renderer.renderText), () -> assertEquals(2, renderer.variablesRevisionReads));
    }

    @Test
    void newTextDecidesAgainIfTheVariablesGetWatched() {
        this.variables.put("mrv_coins", "1");
        MarkdownTestRenderer renderer = new MarkdownTestRenderer("$$mrv_coins", 400);
        renderer.tick();
        assertEquals(1, renderer.variablesRevisionReads);

        renderer.setText("plain text");
        renderer.tick();
        renderer.tick();
        assertEquals(1, renderer.variablesRevisionReads);

        // The variable changed while the renderer didn't watch it, so the next text with the reference has to show the current value
        this.changeVariable(renderer, "mrv_coins", "2");
        renderer.setText("$$mrv_coins!");
        renderer.tick();
        assertAll(() -> assertEquals("2!", renderer.renderText), () -> assertEquals(2, renderer.variablesRevisionReads));

        // Texts that are too long get replaced with an error text, which has no references
        renderer.setText("$$mrv_coins " + "x".repeat(RENDERER_LIMIT + 1));
        renderer.tick();
        renderer.tick();
        assertEquals(2, renderer.variablesRevisionReads);
    }

    @Test
    void variableChangeWhileTheTextGetsBuiltGetsNoticedTheNextFrame() {
        this.variables.put("mrv_coins", "1");
        MarkdownTestRenderer renderer = new MarkdownTestRenderer("Coins: $$mrv_coins", 400);
        renderer.tick();

        this.changeVariable(renderer, "mrv_coins", "2");
        // Acts like a script on another thread that changes the variable right after the parser read it
        this.afterNextResolve = () -> this.changeVariable(renderer, "mrv_coins", "3");
        renderer.tick();
        assertEquals("Coins: 2", renderer.renderText);

        renderer.tick();
        assertEquals("Coins: 3", renderer.renderText);
    }

    private void changeVariable(@NotNull MarkdownTestRenderer renderer, @NotNull String name, @NotNull String value) {
        this.variables.put(name, value);
        renderer.variablesRevision++;
    }

    private void removeVariable(@NotNull MarkdownTestRenderer renderer, @NotNull String name) {
        this.variables.remove(name);
        renderer.variablesRevision++;
    }

    /**
     * Returns a text of exactly the given length that is made of short words, so it has no markers and wraps like normal text.
     */
    private static String words(int length) {
        StringBuilder text = new StringBuilder(length + 5);
        while (text.length() < length) text.append("word ");
        text.setLength(length - 1);
        return text.append('x').toString();
    }

}

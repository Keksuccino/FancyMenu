package de.keksuccino.fancymenu.util.rendering.text.markdown;

import de.keksuccino.fancymenu.customization.placeholder.PlaceholderParser;
import de.keksuccino.fancymenu.testing.TestPlaceholderCaching;
import de.keksuccino.fancymenu.util.rendering.DrawableColor;
import de.keksuccino.fancymenu.util.rendering.text.color.DynamicTextColorFormatter;
import de.keksuccino.fancymenu.util.rendering.text.color.TextColorFormatter;
import de.keksuccino.fancymenu.util.rendering.text.color.TextColorFormatterRegistry;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import java.awt.Color;
import java.lang.reflect.Field;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import static de.keksuccino.fancymenu.util.rendering.text.markdown.MarkdownTestRenderer.fragmentContaining;
import static de.keksuccino.fancymenu.util.rendering.text.markdown.MarkdownTestRenderer.joinText;
import static de.keksuccino.fancymenu.util.rendering.text.markdown.MarkdownTestRenderer.parse;
import static de.keksuccino.fancymenu.util.rendering.text.markdown.MarkdownTestRenderer.parserRenderer;
import static de.keksuccino.fancymenu.util.rendering.text.markdown.MarkdownTestRenderer.rgb;
import static de.keksuccino.fancymenu.util.rendering.text.markdown.MarkdownTestRenderer.tableFragment;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Covers the formatting codes of Minecraft in Markdown text: codes with a section sign, codes with an ampersand, and the codes of custom text color formatters.<br>
 * Code shows the way it got typed, so an ampersand code is text inside of code and of a code block, while a code with a section sign formats code too.
 */
class MarkdownFormattingCodeTest {

    private static final TextColor RED = TextColor.fromLegacyFormat(ChatFormatting.RED);
    private static final TextColorFormatter CUSTOM_FORMATTER = new TextColorFormatter('q', DrawableColor.of(new Color(18, 52, 86)));
    private static final int CUSTOM_COLOR = CUSTOM_FORMATTER.getColor().getColorInt() & 0xFFFFFF;

    @BeforeAll
    static void registerCustomFormatter() {
        TextColorFormatterRegistry.register("markdown_formatting_code_test", CUSTOM_FORMATTER);
    }

    @Test
    void formattingPersistsAcrossWordAndLineFragmentsAndLeavesNoControlText() {
        List<MarkdownTextFragment> fragments = parse("§nOne two\nthree §rplain");

        assertTrue(styleOf(fragmentContaining(fragments, "One")).isUnderlined());
        assertTrue(styleOf(fragmentContaining(fragments, "two")).isUnderlined());
        assertTrue(styleOf(fragmentContaining(fragments, "three")).isUnderlined());
        assertFalse(styleOf(fragmentContaining(fragments, "plain")).isUnderlined());
        assertFalse(joinText(fragments).contains("§"));
    }

    @Test
    void formattingWorksWhenMarkdownParsingIsDisabled() {
        List<MarkdownTextFragment> fragments = MarkdownParser.parse(parserRenderer(), "§oOne two §rplain `&cred`", false);

        assertTrue(styleOf(fragmentContaining(fragments, "One")).isItalic());
        assertTrue(styleOf(fragmentContaining(fragments, "two")).isItalic());
        assertFalse(styleOf(fragmentContaining(fragments, "plain")).isItalic());
        // Text that is no Markdown has no code for an ampersand code to be text in
        assertTrue(joinText(fragments).endsWith("`red`"));
        assertEquals(RED, styleOf(fragmentContaining(fragments, "red")).getColor());
    }

    @Test
    void formattingTransitionsOwnTheWhitespaceRightBehindThem() {
        MarkdownTextFragment enabledSpace = fragmentWithText(parse("base§n §rnext"), " ");
        MarkdownTextFragment resetSpace = fragmentWithText(parse("§nbase§r next"), " ");

        assertTrue(styleOf(enabledSpace).isUnderlined());
        assertFalse(styleOf(resetSpace).isUnderlined());
    }

    @Test
    void resetClearsOnlyVanillaFormattingInsideMarkdownFormatting() {
        List<MarkdownTextFragment> fragments = parse("**§lA §rB**");
        MarkdownTextFragment beforeReset = fragmentContaining(fragments, "A");
        MarkdownTextFragment afterReset = fragmentContaining(fragments, "B");

        assertTrue(beforeReset.bold);
        assertTrue(afterReset.bold);
        assertTrue(beforeReset.minecraftFormatting.applyTo(Style.EMPTY).isBold());
        assertFalse(afterReset.minecraftFormatting.applyTo(Style.EMPTY).isBold());
        assertTrue(styleOf(afterReset).isBold());
    }

    @Test
    void codesAtTheStartOfALineKeepItsMarkdownPrefixWorking() {
        MarkdownTextFragment heading = fragmentContaining(parse("§c§l# Heading"), "Heading");
        MarkdownTextFragment quote = fragmentContaining(parse("§c> Quote"), "Quote");
        MarkdownTextFragment listItem = fragmentContaining(parse("§c- Item"), "Item");

        assertEquals(MarkdownTextFragment.HeadlineType.BIGGEST, heading.headlineType);
        assertEquals(RED, styleOf(heading).getColor());
        assertTrue(styleOf(heading).isBold());
        assertNotNull(quote.quoteContext);
        assertEquals(1, listItem.bulletListLevel);
        assertTrue(listItem.bulletListItemStart);
    }

    @ParameterizedTest
    @ValueSource(strings = {"§c", "&c", "§c ", "&c "})
    void codesInFrontOfATableFormatOnlyItsFirstCell(String formatting) {
        MarkdownTextFragment.TableRow header = tableFragment(parse(formatting + "| Header | Other |\n| --- | --- |\n| Value | Two |"), 0).tableContext.rows.get(0);

        assertEquals(2, header.cells.size());
        assertEquals(RED, styleOf(fragmentContaining(header.cells.get(0).fragments, "Header")).getColor());
        assertNull(styleOf(fragmentContaining(header.cells.get(1).fragments, "Other")).getColor());
    }

    @Test
    void colorOfLinksWinsOverTheColorOfCodes() {
        MarkdownRenderer renderer = parserRenderer();
        MarkdownTextFragment hyperlink = fragmentContaining(parse(renderer, "§c[Link](https://example.invalid)"), "Link");

        assertEquals(renderer.getHyperlinkColor().getColorInt() & 0xFFFFFF, rgb(styleOf(hyperlink)));
    }

    @Test
    void codesApplyInsideCodeAndPlainTextWithoutRestoringTheMarkdownStyle() {
        List<MarkdownTextFragment> fragments = parse("`§ncode §rplain` ;;§otext §rplain;;");
        MarkdownTextFragment code = fragmentContaining(fragments, "code");
        MarkdownTextFragment codeAfterReset = fragmentContaining(fragments, "plain");
        MarkdownTextFragment plain = fragmentContaining(fragments, "text");
        MarkdownTextFragment plainAfterReset = fragments.stream().filter(fragment -> fragment.text.equals("plain")).reduce((first, second) -> second).orElseThrow();

        assertNotNull(code.codeBlockContext);
        assertTrue(styleOf(code).isUnderlined());
        assertFalse(styleOf(codeAfterReset).isUnderlined());
        assertTrue(plain.plainText);
        assertTrue(styleOf(plain).isItalic());
        assertTrue(plainAfterReset.plainText);
        assertFalse(styleOf(plainAfterReset).isItalic());
    }

    @Test
    void customColorPersistsAcrossFragmentsAndCombinesWithVanillaDecoration() {
        List<MarkdownTextFragment> fragments = parse("§q§lOne two");

        assertEquals(CUSTOM_COLOR, rgb(styleOf(fragmentContaining(fragments, "One"))));
        assertEquals(CUSTOM_COLOR, rgb(styleOf(fragmentContaining(fragments, "two"))));
        assertTrue(styleOf(fragmentContaining(fragments, "One")).isBold());
        assertTrue(styleOf(fragmentContaining(fragments, "two")).isBold());
        assertFalse(joinText(fragments).contains("§q"));
    }

    @Test
    void unregisteredSectionCodesRemainForTheDownstreamFormatter() {
        assertTrue(joinText(parse("§?Unknown text")).contains("§?Unknown"));
    }

    @Test
    void visibleLowercaseAmpersandCodesGetParsedWithoutChangingUppercaseOrCustomForms() {
        String source = "&nOne two &rplain &A &x";
        MarkdownRenderer renderer = parserRenderer();
        renderer.setText(source);
        String renderText = renderer.buildRenderText();
        List<MarkdownTextFragment> fragments = parse(renderer, renderText);

        assertEquals(source, renderText);
        assertTrue(styleOf(fragmentContaining(fragments, "One")).isUnderlined());
        assertTrue(styleOf(fragmentContaining(fragments, "two")).isUnderlined());
        assertFalse(styleOf(fragmentContaining(fragments, "plain")).isUnderlined());
        assertTrue(joinText(fragments).contains("&A &x"));
        assertFalse(joinText(fragments).contains("&n"));
        assertFalse(joinText(fragments).contains("&r"));
    }

    @Test
    void linkDestinationKeepsTheAmpersandsOfItsQueryParameters() {
        String destination = "https://example.invalid/path?foo=1&lang=en&next=2";
        String source = "[Link](" + destination + ")";
        MarkdownRenderer renderer = parserRenderer();
        renderer.setText(source);
        String renderText = renderer.buildRenderText();
        MarkdownTextFragment link = fragmentContaining(parse(renderer, renderText), "Link");

        assertEquals(source, renderText);
        assertNotNull(link.hyperlink);
        assertEquals(destination, link.hyperlink.link);
    }

    @Test
    void placeholderReplacementKeepsTheLinkDestinationAndBypassesTheFormattedCache() {
        String placeholder = "{\"placeholder\":\"markdown_formatting_cache_test\"}";
        String destination = "https://example.invalid/path?foo=1&lang=en";
        String source = "[Link](" + destination + ") " + placeholder;
        long processorId = PlaceholderParser.addParsingProcessor(PlaceholderParser.ParsingProcessorTiming.AFTER_REPLACING_PLACEHOLDERS, value -> value.replace(placeholder, "Dynamic"));
        try (TestPlaceholderCaching.Restore ignored = TestPlaceholderCaching.on()) {
            assertTrue(PlaceholderParser.replacePlaceholders(source).contains("§lang"));
            MarkdownRenderer renderer = parserRenderer();
            renderer.setText(source);
            String renderText = renderer.buildRenderText();
            MarkdownTextFragment link = fragmentContaining(parse(renderer, renderText), "Link");
            assertTrue(renderText.endsWith(" Dynamic"));
            assertTrue(renderText.contains("&lang"));
            assertNotNull(link.hyperlink);
            assertEquals(destination, link.hyperlink.link);
        } finally {
            PlaceholderParser.removeParsingProcessor(processorId);
        }
    }

    @Test
    void ampersandCodeInsideOfCodeStaysText() {
        for (char code : "0123456789abcdefklmnor".toCharArray()) {
            List<MarkdownTextFragment> fragments = parse("before `&" + code + "inside code` after");

            assertEquals("before &" + code + "inside code after", joinText(fragments));
            assertNotNull(fragmentContaining(fragments, "&" + code + "inside").codeBlockContext);
            for (MarkdownTextFragment fragment : fragments) assertSame(MinecraftFormattingState.EMPTY, fragment.minecraftFormatting, () -> code + " <" + fragment.text + ">");
        }
    }

    @Test
    void ampersandCodeInsideOfACodeBlockStaysText() {
        List<MarkdownTextFragment> fragments = parse("before\n```\n&cfirst line\nsecond &l line &r\n```\nafter");

        assertEquals("before&cfirst linesecond &l line &rafter", joinText(fragments));
        assertFalse(fragmentContaining(fragments, "&cfirst").codeBlockContext.singleLine);
        assertFalse(fragmentContaining(fragments, "&l").codeBlockContext.singleLine);
        for (MarkdownTextFragment fragment : fragments) assertSame(MinecraftFormattingState.EMPTY, fragment.minecraftFormatting, () -> "<" + fragment.text + ">");
    }

    @Test
    void ampersandCodeInFrontOfAndBehindCodeIsAFormattingCode() {
        List<MarkdownTextFragment> behind = parse("`&c` plain &cred\n```\n&l\n```\n&lbold");
        List<MarkdownTextFragment> inFront = parse("&cred `code` red\n```\nblock\n```");

        assertEquals("&c plain red&lbold", joinText(behind));
        assertNull(styleOf(fragmentContaining(behind, "plain")).getColor());
        assertEquals(RED, styleOf(fragmentContaining(behind, "red")).getColor());
        assertFalse(styleOf(fragmentContaining(behind, "&l")).isBold());
        assertTrue(styleOf(fragmentContaining(behind, "bold")).isBold());
        assertEquals("red code redblock", joinText(inFront));
        assertEquals(RED, styleOf(fragmentContaining(inFront, "code")).getColor());
        assertEquals(RED, styleOf(fragmentContaining(inFront, "block")).getColor());
    }

    @Test
    void sectionSignCodeInsideOfCodeAndAmpersandCodeInsideOfPlainTextAreFormattingCodes() {
        List<MarkdownTextFragment> code = parse("`§cred` and\n```\n§lbold\n```");
        List<MarkdownTextFragment> plain = parse(";;&cred;; and\n;;;\n&lbold\n;;;");

        assertEquals("red andbold", joinText(code));
        assertEquals(RED, styleOf(fragmentContaining(code, "red")).getColor());
        assertTrue(styleOf(fragmentContaining(code, "bold")).isBold());
        assertEquals("red andbold", joinText(plain));
        assertTrue(fragmentContaining(plain, "red").plainText);
        assertEquals(RED, styleOf(fragmentContaining(plain, "red")).getColor());
        assertTrue(styleOf(fragmentContaining(plain, "bold")).isBold());
    }

    @Test
    void markerLineBehindAnAmpersandCodeIsTextOfTheCodeBlock() {
        List<MarkdownTextFragment> fragments = parse("```\ncode\n&c```\nmore\n```\nafter");

        assertEquals("code&c```moreafter", joinText(fragments));
        assertNotNull(fragmentContaining(fragments, "&c```").codeBlockContext);
        assertNotNull(fragmentContaining(fragments, "more").codeBlockContext);
        assertNull(fragmentContaining(fragments, "after").codeBlockContext);
        for (MarkdownTextFragment fragment : fragments) assertSame(MinecraftFormattingState.EMPTY, fragment.minecraftFormatting, () -> "<" + fragment.text + ">");
    }

    @Test
    void markerLineBehindAnAmpersandCodeClosesNoCodeBlock() {
        // Nothing closes the block, so its marker line is text and the ampersand code a formatting code
        List<MarkdownTextFragment> fragments = parse("```\ncode\n&c```\nafter");

        assertEquals("```code```after", joinText(fragments));
        assertTrue(fragments.stream().noneMatch(fragment -> fragment.codeBlockContext != null));
        assertEquals(RED, styleOf(fragmentContaining(fragments, "after")).getColor());
    }

    @Test
    void ampersandCodeInsideOfCodeInATableCellAndInALinkStaysText() {
        List<MarkdownTextFragment> cell = tableFragment(parse("| `&c` | b |\n| --- | --- |"), 0).tableContext.rows.get(0).cells.get(0).fragments;
        List<MarkdownTextFragment> link = parse("[label `&c` label](target) after");

        assertEquals("&c", joinText(cell).trim());
        assertNotNull(fragmentContaining(cell, "&c").codeBlockContext);
        assertEquals("label &c label after", joinText(link));
        assertNotNull(fragmentContaining(link, "&c").hyperlink);
        assertNull(styleOf(fragmentContaining(link, "after")).getColor());
    }

    @ParameterizedTest
    @ValueSource(strings = {"before `open §`text end", "before ;;open §;;text end", "before *open §*text end", "before _open §_text end", "before ~open §~text end"})
    void characterOfACustomFormattingCodeIsNoClosingMarker(String text) {
        try (MarkerCodeFormatters ignored = MarkerCodeFormatters.register()) {
            List<MarkdownTextFragment> fragments = parse(text);

            // Only the formatting code is gone
            assertEquals(text.replaceAll("§.", ""), joinText(fragments));
            for (MarkdownTextFragment fragment : fragments) {
                assertNull(fragment.codeBlockContext);
                assertFalse(fragment.plainText || fragment.bold || fragment.italic || fragment.strikethrough);
            }
            assertSame(MinecraftFormattingState.EMPTY, fragmentContaining(fragments, "open").minecraftFormatting);
            assertTrue(fragmentContaining(fragments, "text").minecraftFormatting != MinecraftFormattingState.EMPTY);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"`inside §`more` end", ";;inside §;more;; end"})
    void realMarkerBehindACustomFormattingCodeWithTheSameCharacterStillCloses(String text) {
        try (MarkerCodeFormatters ignored = MarkerCodeFormatters.register()) {
            List<MarkdownTextFragment> fragments = parse(text);
            MarkdownTextFragment more = fragmentContaining(fragments, "more");
            MarkdownTextFragment end = fragmentContaining(fragments, "end");

            assertEquals("inside more end", joinText(fragments));
            assertTrue(more.plainText || (more.codeBlockContext != null));
            assertTrue(more.minecraftFormatting != MinecraftFormattingState.EMPTY);
            assertFalse(end.plainText || (end.codeBlockContext != null));
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"[one §]two](target) rest", "[one §[two](target) rest", "[one §\\](target) rest"})
    void bracketOfACustomFormattingCodeDoesNotEndTheLabelOfALink(String text) {
        try (MarkerCodeFormatters ignored = MarkerCodeFormatters.register()) {
            List<MarkdownTextFragment> fragments = parse(text);
            MarkdownTextFragment one = fragmentContaining(fragments, "one");

            assertNotNull(one.hyperlink);
            assertEquals("target", one.hyperlink.link);
            assertNull(fragmentContaining(fragments, "rest").hyperlink);
            assertTrue(joinText(fragments).endsWith(" rest"));
            assertFalse(joinText(fragments).contains("target"));
            // A bracket of a code in front of a target opens no link that never closes
            List<MarkdownTextFragment> noLink = parse("[label§](target) rest");
            assertEquals("[label(target) rest", joinText(noLink));
            for (MarkdownTextFragment fragment : noLink) assertNull(fragment.hyperlink);
        }
    }

    @Test
    void pipeOfACustomFormattingCodeSeparatesNoTableCells() {
        try (MarkerCodeFormatters ignored = MarkerCodeFormatters.register()) {
            List<MarkdownTextFragment.TableCell> cells = tableFragment(parse("left §|side | right §|\n--- | ---"), 0).tableContext.rows.get(0).cells;

            assertEquals(2, cells.size());
            assertEquals("left side", joinText(cells.get(0).fragments));
            assertEquals("right ", joinText(cells.get(1).fragments));
        }
    }

    @Test
    void graveAccentOfACustomFormattingCodeInTheInfoStringOfACodeBlockKeepsTheBlock() {
        try (MarkerCodeFormatters ignored = MarkerCodeFormatters.register()) {
            List<MarkdownTextFragment> fragments = parse("```java §`x\ncode\n```\nafter");

            assertEquals("codeafter", joinText(fragments));
            assertNotNull(fragmentContaining(fragments, "code").codeBlockContext);
            assertNull(fragmentContaining(fragments, "after").codeBlockContext);
        }
    }

    @Test
    void stateSupportsEveryVanillaDecorationAndColor() {
        Style decorated = MinecraftFormattingState.EMPTY.apply(ChatFormatting.BOLD).apply(ChatFormatting.ITALIC).apply(ChatFormatting.UNDERLINE).apply(ChatFormatting.STRIKETHROUGH).apply(ChatFormatting.OBFUSCATED).applyTo(Style.EMPTY);

        assertTrue(decorated.isBold());
        assertTrue(decorated.isItalic());
        assertTrue(decorated.isUnderlined());
        assertTrue(decorated.isStrikethrough());
        assertTrue(decorated.isObfuscated());
        MinecraftFormattingState state = MinecraftFormattingState.EMPTY;
        ChatFormatting[] colors = {
                ChatFormatting.BLACK, ChatFormatting.DARK_BLUE, ChatFormatting.DARK_GREEN, ChatFormatting.DARK_AQUA, ChatFormatting.DARK_RED, ChatFormatting.DARK_PURPLE,
                ChatFormatting.GOLD, ChatFormatting.GRAY, ChatFormatting.DARK_GRAY, ChatFormatting.BLUE, ChatFormatting.GREEN, ChatFormatting.AQUA, ChatFormatting.RED,
                ChatFormatting.LIGHT_PURPLE, ChatFormatting.YELLOW, ChatFormatting.WHITE
        };
        // Every color replaces the color in front of it
        for (ChatFormatting color : colors) {
            state = state.apply(color);
            assertEquals(TextColor.fromLegacyFormat(color), state.applyTo(Style.EMPTY).getColor());
        }
    }

    @Test
    void stateVanillaColorClearsOnlyEarlierVanillaDecorations() {
        Style markdownStyle = Style.EMPTY.withBold(true).withUnderlined(true);
        MinecraftFormattingState state = MinecraftFormattingState.EMPTY.apply(ChatFormatting.ITALIC).apply(ChatFormatting.STRIKETHROUGH).apply(ChatFormatting.RED);

        Style combined = state.applyTo(markdownStyle);

        assertEquals(RED, combined.getColor());
        assertTrue(combined.isBold());
        assertTrue(combined.isUnderlined());
        assertFalse(combined.isItalic());
        assertFalse(combined.isStrikethrough());
    }

    @Test
    void stateResetRestoresTheUnmodifiedMarkdownStyleWithoutCustomColor() {
        Style markdownStyle = Style.EMPTY.withColor(ChatFormatting.GOLD).withBold(true).withItalic(true).withStrikethrough(true);
        MinecraftFormattingState reset = MinecraftFormattingState.EMPTY.apply(ChatFormatting.AQUA).apply(ChatFormatting.UNDERLINE).apply(ChatFormatting.RESET);

        assertSame(markdownStyle, reset.applyTo(markdownStyle));
    }

    @Test
    void stateCustomColorSurvivesVanillaDecorationAndReset() {
        MinecraftFormattingState decorated = MinecraftFormattingState.EMPTY.apply(CUSTOM_FORMATTER).apply(ChatFormatting.BOLD);
        MinecraftFormattingState reset = decorated.apply(ChatFormatting.RESET);

        assertEquals(CUSTOM_COLOR, rgb(decorated.applyTo(Style.EMPTY)));
        assertTrue(decorated.applyTo(Style.EMPTY).isBold());
        assertEquals(CUSTOM_COLOR, rgb(reset.applyTo(Style.EMPTY)));
        assertFalse(reset.applyTo(Style.EMPTY).isBold());
    }

    @Test
    void stateLastColorSourceWinsAndVanillaResetRevealsStoredCustomColor() {
        MinecraftFormattingState vanillaThenCustom = MinecraftFormattingState.EMPTY.apply(ChatFormatting.RED).apply(CUSTOM_FORMATTER);
        MinecraftFormattingState customThenVanilla = MinecraftFormattingState.EMPTY.apply(CUSTOM_FORMATTER).apply(ChatFormatting.RED);

        assertEquals(CUSTOM_COLOR, rgb(vanillaThenCustom.applyTo(Style.EMPTY)));
        assertEquals(RED, customThenVanilla.applyTo(Style.EMPTY).getColor());
        assertEquals(CUSTOM_COLOR, rgb(customThenVanilla.apply(ChatFormatting.RESET).applyTo(Style.EMPTY)));
    }

    @Test
    void stateResolvesDynamicCustomColorsWhenItGetsApplied() {
        AtomicReference<DrawableColor> color = new AtomicReference<>(DrawableColor.of(new Color(17, 34, 51)));
        MinecraftFormattingState state = MinecraftFormattingState.EMPTY.apply(new DynamicTextColorFormatter('q', color::get));

        assertEquals(0x112233, rgb(state.applyTo(Style.EMPTY)));
        color.set(DrawableColor.of(new Color(68, 85, 102)));
        assertEquals(0x445566, rgb(state.applyTo(Style.EMPTY)));
    }

    @Test
    void ampersandCodesAreOnlyTheLowercaseFormsOfTheVanillaCodes() {
        assertEquals(ChatFormatting.UNDERLINE, MinecraftFormattingState.getAmpersandFormattingAt("&nUnderlined", 0));
        assertEquals(ChatFormatting.RESET, MinecraftFormattingState.getAmpersandFormattingAt("&rReset", 0));
        assertEquals(ChatFormatting.RED, MinecraftFormattingState.getSectionFormattingAt("§cRed", 0));
        assertNull(MinecraftFormattingState.getAmpersandFormattingAt("&AUppercase", 0));
        assertNull(MinecraftFormattingState.getAmpersandFormattingAt("&xHexOrCustom", 0));
        assertNull(MinecraftFormattingState.getSectionFormattingAt("§", 0));
        assertNull(MinecraftFormattingState.getSectionFormattingAt("plain", 0));
    }

    private static Style styleOf(MarkdownTextFragment fragment) {
        return fragment.buildRenderComponent(false).getStyle();
    }

    private static MarkdownTextFragment fragmentWithText(List<MarkdownTextFragment> fragments, String text) {
        for (MarkdownTextFragment fragment : fragments) {
            if (fragment.text.equals(text)) return fragment;
        }
        throw new AssertionError("Missing fragment with the text: " + text);
    }

    /**
     * Custom text color formatters whose codes are characters that Markdown uses for its markers. The character behind the section sign belongs
     * to the formatting code then and is no part of a marker.<br>
     * The registry keeps formatters forever and has no way to remove one, so they get taken out of its fields again. They would change how
     * the texts of every later test get parsed otherwise.
     */
    private static final class MarkerCodeFormatters implements AutoCloseable {

        private static final String ID_PREFIX = "markdown_marker_code_formatter_";
        private static final String CODES = "`;[]|*_~\\";

        @NotNull
        private static MarkerCodeFormatters register() {
            for (int i = 0; i < CODES.length(); i++) {
                TextColorFormatterRegistry.register(ID_PREFIX + i, new TextColorFormatter(CODES.charAt(i), DrawableColor.of(new Color(10 + i, 20, 30))));
            }
            return new MarkerCodeFormatters();
        }

        @Override
        @SuppressWarnings("unchecked")
        public void close() {
            try {
                Field formattersField = TextColorFormatterRegistry.class.getDeclaredField("FORMATTERS");
                formattersField.setAccessible(true);
                Map<String, TextColorFormatter> formatters = (Map<String, TextColorFormatter>) formattersField.get(null);
                formatters.keySet().removeIf(identifier -> identifier.startsWith(ID_PREFIX));
                Field snapshotField = TextColorFormatterRegistry.class.getDeclaredField("formatterSnapshot");
                snapshotField.setAccessible(true);
                snapshotField.set(null, formatters.values().toArray(new TextColorFormatter[0]));
            } catch (ReflectiveOperationException ex) {
                throw new IllegalStateException("Failed to remove the test formatters from the registry", ex);
            }
        }

    }

}

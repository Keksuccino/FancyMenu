package de.keksuccino.fancymenu.util.rendering.text.markdown;

import de.keksuccino.fancymenu.util.rendering.DrawableColor;
import de.keksuccino.fancymenu.util.rendering.text.markdown.MarkdownTextFragment.CalloutType;
import de.keksuccino.fancymenu.util.rendering.text.markdown.MarkdownTextFragment.QuoteContext;
import de.keksuccino.fancymenu.util.rendering.text.markdown.style.MarkdownCalloutIcons;
import de.keksuccino.fancymenu.util.rendering.text.markdown.style.MarkdownLook;
import de.keksuccino.fancymenu.util.rendering.text.markdown.style.MarkdownQuoteBarPosition;
import de.keksuccino.fancymenu.util.rendering.text.markdown.style.MarkdownStyle;
import de.keksuccino.fancymenu.util.rendering.text.markdown.style.MarkdownStyleOption;
import net.minecraft.network.chat.Component;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import java.util.List;

import static de.keksuccino.fancymenu.util.rendering.text.markdown.MarkdownTestRenderer.fragmentContaining;
import static de.keksuccino.fancymenu.util.rendering.text.markdown.MarkdownTestRenderer.joinText;
import static de.keksuccino.fancymenu.util.rendering.text.markdown.MarkdownTestRenderer.parse;
import static de.keksuccino.fancymenu.util.rendering.text.markdown.MarkdownTestRenderer.parserRenderer;
import static de.keksuccino.fancymenu.util.rendering.text.markdown.MarkdownTestRenderer.rgb;
import static de.keksuccino.fancymenu.util.rendering.text.markdown.MarkdownTestRenderer.texts;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Covers quotes and callouts, which are quotes with a marker line like "[!NOTE]" as their first line: how the parser finds them, and where the renderer puts their bars, panels and labels.<br>
 * A quote starts at a line with the quote prefix and goes on over the lines behind it until a blank line ends it. Callouts need the callouts of the renderer.
 */
class MarkdownQuoteAndCalloutTest {

    private static final int CHAR_WIDTH = 6;
    private static final int LINE_HEIGHT = 9;

    @Test
    void linesWithAndWithoutPrefixContinueTheQuoteWithoutShowingThePrefix() {
        List<MarkdownTextFragment> prefixed = parse("> one\n> two\n> three");
        List<MarkdownTextFragment> mixed = parse("> one\ntwo\n> three\nfour");

        assertEquals(List.of("one", "two", "three"), texts(prefixed));
        assertOneQuote(prefixed);
        assertEquals(List.of("one", "two", "three", "four"), texts(mixed));
        assertOneQuote(mixed);
    }

    @ParameterizedTest
    @ValueSource(strings = {"> one\n>\n> two", "> one\n> \n> two", "> one\n>\ntwo"})
    void lineWithOnlyTheQuoteCharacterIsAnEmptyLineOfTheQuote(String text) {
        List<MarkdownTextFragment> fragments = parse(text);

        assertEquals(List.of("one", "", "two"), texts(fragments));
        assertOneQuote(fragments);
        assertTrue(fragments.get(1).naturalLineBreakAfter);
    }

    @ParameterizedTest
    @ValueSource(strings = {"> one\n>", "> one\n> "})
    void quoteCanEndWithAnEmptyLine(String text) {
        List<MarkdownTextFragment> fragments = parse(text);

        assertEquals(List.of("one", ""), texts(fragments));
        assertOneQuote(fragments);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " ", "\t", "  \t "})
    void blankLineEndsTheQuoteAndTheNextPrefixOpensANewOne(String blankLine) {
        List<MarkdownTextFragment> fragments = parse("> one\n> two\n" + blankLine + "\n> three\n> four\n" + blankLine + "\nplain");
        QuoteContext first = fragmentContaining(fragments, "one").quoteContext;
        QuoteContext second = fragmentContaining(fragments, "three").quoteContext;

        assertNotNull(first);
        assertNotNull(second);
        assertNotSame(first, second);
        assertEquals(List.of("one", "two"), texts(first.quoteFragments));
        assertEquals(List.of("three", "four"), texts(second.quoteFragments));
        assertNull(fragmentContaining(fragments, "plain").quoteContext);
        assertEquals("onetwothreefourplain", joinText(fragments).replace(" ", "").replace("\t", ""));
    }

    @Test
    void prefixedLinesKeepTheirInlineFormatting() {
        List<MarkdownTextFragment> fragments = parse("> **a**\n> _b_ [c](https://example.invalid)\n> ~~d~~");

        assertTrue(fragmentContaining(fragments, "a").bold);
        assertTrue(fragmentContaining(fragments, "b").italic);
        assertEquals("https://example.invalid", fragmentContaining(fragments, "c").hyperlink.link);
        assertTrue(fragmentContaining(fragments, "d").strikethrough);
        assertOneQuote(fragments);
        assertEquals("ab cd", joinText(fragments));
    }

    @Test
    void formattingCodesInFrontOfThePrefixKeepItWorking() {
        List<MarkdownTextFragment> fragments = parse("> one\n§c> two\n§c§l>\n&a> three");

        assertEquals(List.of("one", "two", "", "three"), texts(fragments));
        assertOneQuote(fragments);
    }

    @Test
    void quoteCharacterInsideALineOrWithoutSpaceStaysTextOfTheQuote() {
        List<MarkdownTextFragment> inside = parse("> one > two\n> three > four\nfive > six >");
        List<MarkdownTextFragment> withoutSpace = parse("> one\n>two\n>> three");

        assertEquals("one > twothree > fourfive > six >", joinText(inside));
        assertOneQuote(inside);
        assertEquals(List.of("one", ">two", ">> ", "three"), texts(withoutSpace));
        assertOneQuote(withoutSpace);
    }

    @ParameterizedTest
    @ValueSource(strings = {">", ">\n> quote", "plain\n>\nplain", ">\n>"})
    void lineWithOnlyTheQuoteCharacterStaysTextOutsideAQuote(String text) {
        List<MarkdownTextFragment> quoteCharacters = parse(text).stream().filter(fragment -> fragment.text.equals(">")).toList();

        assertFalse(quoteCharacters.isEmpty());
        for (MarkdownTextFragment fragment : quoteCharacters) assertNull(fragment.quoteContext);
    }

    @ParameterizedTest
    @ValueSource(strings = {"```", ";;;"})
    void blockInsideAQuoteKeepsItsPrefixesAndEmptyLinesAsLinesOfTheQuote(String blockMarker) {
        List<MarkdownTextFragment> prefixes = parse("> one\n" + blockMarker + "\n> two\n>\n" + blockMarker + "\n> three");
        List<MarkdownTextFragment> emptyLines = parse("> quote\n" + blockMarker + "\nfirst\n\n   \nsecond\n" + blockMarker + "\nstill quote\n\nafter");
        QuoteContext quote = fragmentContaining(emptyLines, "quote").quoteContext;
        MarkdownTextFragment second = fragmentContaining(emptyLines, "second");

        assertEquals(List.of("one", "> ", "two", ">", "three"), texts(prefixes));
        assertOneQuote(prefixes);
        assertNotNull(quote);
        assertSame(quote, fragmentContaining(emptyLines, "first").quoteContext);
        assertSame(quote, second.quoteContext);
        assertTrue(second.plainText || (second.codeBlockContext != null));
        assertSame(quote, fragmentContaining(emptyLines, "still").quoteContext);
        assertNull(fragmentContaining(emptyLines, "after").quoteContext);
        // The quote has the line that opens it, the four lines of the block, two of which are empty, and the line behind the block
        assertEquals(6, quote.quoteFragments.stream().filter(fragment -> fragment.naturalLineBreakAfter).count());
        // An empty line behind the block ends the quote
        List<MarkdownTextFragment> endedBehind = parse("> quote\n" + blockMarker + "\ninside\n" + blockMarker + "\n\nafter");
        assertNotNull(fragmentContaining(endedBehind, "inside").quoteContext);
        assertNull(fragmentContaining(endedBehind, "after").quoteContext);
    }

    @Test
    void emptyLineInsidePlainTextThatSpansLinesOfAQuoteDoesNotEndTheQuote() {
        List<MarkdownTextFragment> fragments = parse("> quote ;;plain\n\nmore;; still\n\nafter");
        QuoteContext quote = fragmentContaining(fragments, "quote").quoteContext;

        assertNotNull(quote);
        assertTrue(fragmentContaining(fragments, "more").plainText);
        assertSame(quote, fragmentContaining(fragments, "more").quoteContext);
        assertSame(quote, fragmentContaining(fragments, "still").quoteContext);
        assertNull(fragmentContaining(fragments, "after").quoteContext);
    }

    @ParameterizedTest
    @EnumSource(CalloutType.class)
    void quoteThatStartsWithAMarkerLineIsACalloutOfItsType(CalloutType type) {
        List<MarkdownTextFragment> fragments = parseWithCallouts("> [!" + type.name() + "]\n> first line\nsecond line\n\nafter");
        MarkdownTextFragment marker = fragments.get(0);
        QuoteContext callout = marker.quoteContext;

        assertEquals(List.of("", "first ", "line", "second ", "line", "", "after"), texts(fragments));
        assertNotNull(callout);
        assertEquals(type, callout.calloutType);
        assertEquals(fragments.subList(0, 5), callout.quoteFragments);
        assertTrue(marker.calloutMarker);
        assertTrue(marker.naturalLineBreakAfter);
        for (MarkdownTextFragment fragment : fragments.subList(1, fragments.size())) assertFalse(fragment.calloutMarker);
        assertNull(fragmentContaining(fragments, "after").quoteContext);
    }

    @ParameterizedTest
    @ValueSource(strings = {"> [!note]", "> [!Note]", "> [!nOtE]", "> [!NOTE]   ", "§c> [!NOTE]"})
    void markerTypeIgnoresCaseAndSpacesBehindIt(String markerLine) {
        List<MarkdownTextFragment> fragments = parseWithCallouts(markerLine + "\n> body");

        assertEquals(List.of("", "body"), texts(fragments));
        assertEquals(CalloutType.NOTE, fragments.get(0).quoteContext.calloutType);
        assertTrue(fragments.get(0).calloutMarker);
        assertSame(fragments.get(0).quoteContext, fragments.get(1).quoteContext);
    }

    @ParameterizedTest
    @ValueSource(strings = {"> [!TIP]", "> [!TIP]\n", "> [!TIP]\n\nafter", "> [!TIP]\n   \nafter"})
    void calloutWithoutABodyStillIsACallout(String text) {
        List<MarkdownTextFragment> fragments = parseWithCallouts(text);
        MarkdownTextFragment marker = fragments.get(0);

        assertEquals("", marker.text);
        assertTrue(marker.calloutMarker);
        assertEquals(CalloutType.TIP, marker.quoteContext.calloutType);
        assertEquals(List.of(marker), marker.quoteContext.quoteFragments);
        for (MarkdownTextFragment fragment : fragments.subList(1, fragments.size())) assertNull(fragment.quoteContext);
    }

    @ParameterizedTest
    @ValueSource(strings = {"[!UNKNOWN]", "[!]", "[!NOTE] text", "[!NOTE]x", " [!NOTE]", "[!NOTE", "[NOTE]", "[! NOTE]", "[!NOTE ]", "[!NOTES]", "[!NOTE]\t"})
    void quoteWithAnythingElseInItsFirstLineStaysANormalQuote(String firstLine) {
        List<MarkdownTextFragment> fragments = parseWithCallouts("> " + firstLine + "\n> body");
        QuoteContext quote = fragments.get(0).quoteContext;

        assertNotNull(quote);
        assertNull(quote.calloutType);
        assertEquals(fragments, quote.quoteFragments);
        assertFalse(fragments.get(0).text.isEmpty());
        for (MarkdownTextFragment fragment : fragments) assertFalse(fragment.calloutMarker);
    }

    @Test
    void markerLineStaysTextWhileCalloutsAreSwitchedOffAndOnlyCountsInTheFirstLineOfAQuote() {
        List<MarkdownTextFragment> off = parse("> [!NOTE]\n> body");
        List<MarkdownTextFragment> notFirst = parseWithCallouts("> quote\n> [!NOTE]\n> more");

        assertEquals(List.of("[!NOTE]", "body"), texts(off));
        assertNull(off.get(0).quoteContext.calloutType);
        assertFalse(off.get(0).calloutMarker);
        assertEquals(List.of("quote", "[!NOTE]", "more"), texts(notFirst));
        assertNull(notFirst.get(0).quoteContext.calloutType);
        for (MarkdownTextFragment fragment : notFirst) {
            assertSame(notFirst.get(0).quoteContext, fragment.quoteContext);
            assertFalse(fragment.calloutMarker);
        }
    }

    @Test
    void calloutsAndQuotesBehindEachOtherKeepTheirOwnContexts() {
        List<MarkdownTextFragment> fragments = parseWithCallouts("> [!WARNING]\n> **bold** warning\n\n> normal quote\n\n> [!CAUTION]\n> caution");
        QuoteContext warning = fragmentContaining(fragments, "warning").quoteContext;
        QuoteContext quote = fragmentContaining(fragments, "normal").quoteContext;
        QuoteContext caution = fragmentContaining(fragments, "caution").quoteContext;

        assertEquals(CalloutType.WARNING, warning.calloutType);
        assertNull(quote.calloutType);
        assertEquals(CalloutType.CAUTION, caution.calloutType);
        assertNotSame(warning, quote);
        assertNotSame(quote, caution);
        assertTrue(fragmentContaining(fragments, "bold").bold);
        assertSame(warning, fragmentContaining(fragments, "bold").quoteContext);
        assertTrue(warning.getQuoteStart().calloutMarker);
        assertFalse(quote.getQuoteStart().calloutMarker);
        assertTrue(caution.getQuoteStart().calloutMarker);
    }

    @ParameterizedTest
    @ValueSource(floats = {2.0F, 6.0F, 15.0F})
    void barsStandInsideTheTextAreaBetweenTheBorderAndTheQuoteText(float border) {
        MarkdownTestRenderer renderer = new MarkdownTestRenderer("> left quote\n\n|||\n> right quote\n|||", 400);
        renderer.setBorder(border);
        renderer.setX(30).setY(50);
        renderer.tick();
        MarkdownTextFragment left = renderer.fragmentContaining("left");
        MarkdownTextFragment right = renderer.fragmentContaining("right");
        float textAreaLeft = 30 + border;
        float textAreaRight = 30 + renderer.getRealWidth() - border;
        float barWidth = MarkdownQuotePainter.getBarWidth(renderer);
        float leftBar = MarkdownQuotePainter.getBarX(left.quoteContext);
        float rightBar = MarkdownQuotePainter.getBarX(right.quoteContext);

        // Containers like scroll areas clip the border in front of the text area, so nothing may get drawn in there
        assertTrue(leftBar >= textAreaLeft, "the bar starts inside the border");
        assertTrue((leftBar + barWidth) <= left.parentLine.fragments.get(0).getTextX(), "the bar reaches into the quote text");
        // The bar of a right-aligned quote mirrors the bar of a left-aligned one
        assertEquals(leftBar - textAreaLeft, textAreaRight - (rightBar + barWidth));
        MarkdownTextFragment lastOfLine = right.parentLine.fragments.get(right.parentLine.fragments.size() - 1);
        assertTrue(rightBar >= (lastOfLine.getTextX() + lastOfLine.getTextWidth()), "the bar reaches into the quote text");
    }

    @ParameterizedTest
    @EnumSource(MarkdownLook.class)
    void barsStandAtTheEdgesOfTheTextAreaInEveryLook(MarkdownLook look) {
        MarkdownTestRenderer renderer = new MarkdownTestRenderer("> left quote\n\n|||\n> right quote\n|||", 400);
        renderer.setParentRenderScale(2.0F);
        renderer.getStyle().applyLook(look);
        renderer.setX(30).setY(50);
        renderer.tick();
        float padding = renderer.getStyle().padding.get();
        float barWidth = MarkdownQuotePainter.getBarWidth(renderer);

        assertTrue(barWidth > 0);
        assertEquals(30 + padding, MarkdownQuotePainter.getBarX(renderer.fragmentContaining("left").quoteContext));
        assertEquals(30 + renderer.getRealWidth() - padding - barWidth, MarkdownQuotePainter.getBarX(renderer.fragmentContaining("right").quoteContext));
    }

    @Test
    void barInTheBorderStandsNextToTheTextArea() {
        MarkdownTestRenderer renderer = new MarkdownTestRenderer("> left quote\n\n|||\n> right quote\n|||", 400);
        renderer.setBorder(10);
        renderer.getStyle().quoteBarPosition.set(MarkdownQuoteBarPosition.BORDER);
        renderer.getStyle().quoteBarWidth.set(3);
        renderer.setX(30).setY(50);
        renderer.tick();

        assertEquals(30 + 10 - 3, MarkdownQuotePainter.getBarX(renderer.fragmentContaining("left").quoteContext));
        assertEquals(30 + renderer.getRealWidth() - 10, MarkdownQuotePainter.getBarX(renderer.fragmentContaining("right").quoteContext));
    }

    @Test
    void centeredQuoteHasNoBar() {
        MarkdownTestRenderer renderer = new MarkdownTestRenderer("> left\n\n^^^\n> centered\n^^^", 400);
        renderer.tick();

        assertTrue(MarkdownQuotePainter.hasBar(renderer.fragmentContaining("left").quoteContext));
        assertFalse(MarkdownQuotePainter.hasBar(renderer.fragmentContaining("centered").quoteContext));
    }

    @ParameterizedTest
    @ValueSource(strings = {"> quote\nlast line\n\nafter", "> quote\n- last line\n\nafter", "> quote\n# last line\n\nafter"})
    void barOfAQuoteReachesBelowTheTextOfItsLastLine(String text) {
        MarkdownTestRenderer renderer = new MarkdownTestRenderer(text, 400);
        renderer.setBulletListSpacing(7);
        renderer.setX(30).setY(50);
        renderer.tick();
        MarkdownTextFragment quote = renderer.fragmentContaining("quote");
        MarkdownTextFragment last = renderer.fragmentContaining("last");

        // The last line of a quote can be a list item or a headline
        assertTrue(MarkdownQuotePainter.getBottom(quote.quoteContext) >= (last.getTextY() + last.getTextHeight()), "the bar ends above the bottom of the last line of the quote");
        assertEquals(quote.getTextY(), MarkdownQuotePainter.getTop(quote.quoteContext));
    }

    @Test
    void panelPaddingOfAQuoteKeepsItsTextAwayFromTheOtherEdgeOfTheTextArea() {
        MarkdownTestRenderer renderer = new MarkdownTestRenderer("> aaaa aaaa aaaa aaaa aaaa aaaa aaaa aaaa", 120);
        renderer.setParentRenderScale(3.0F);
        renderer.getStyle().applyLook(MarkdownLook.PIXEL);
        renderer.tick();
        float textAreaRight = 120 - renderer.getStyle().padding.get() - renderer.getStyle().quotePaddingSide.get();

        assertTrue(renderer.lines.size() > 1);
        for (MarkdownTextLine line : renderer.lines) {
            MarkdownTextFragment last = line.fragments.get(line.fragments.size() - 1);
            assertTrue((last.getTextX() + last.getTextWidth() - (last.text.endsWith(" ") ? CHAR_WIDTH : 0)) <= textAreaRight, "text reaches into the padding of the panel");
        }
    }

    @Test
    void wrappedLinesOfARightAlignedQuoteKeepTheirIndentInsideTheOptimalWidth() {
        // Three words and the spaces behind them are exactly as wide as the text area, so the third one only fits without the quote indent behind it
        String word = "aaaaaaaaaa";
        float optimalWidth = (3 * (word.length() + 1) * CHAR_WIDTH) + 4;
        MarkdownTestRenderer renderer = new MarkdownTestRenderer("|||\n> " + word + " " + word + " " + word + " " + word + "\n|||", optimalWidth);
        renderer.tick();

        assertEquals(optimalWidth, renderer.getRealWidth());
        assertTrue(renderer.lines.size() > 1);
        for (MarkdownTextLine line : renderer.lines) {
            assertTrue(line.getLineWidth() <= (optimalWidth - 4), "line is wider than the text area");
        }
    }

    @Test
    void indentOfRightAlignedQuotesScalesWithTheTextLikeTheIndentOfLeftAlignedQuotes() {
        MarkdownTestRenderer renderer = new MarkdownTestRenderer("> left\n\n|||\n> right\n|||", 2000);
        renderer.setQuoteIndent(8);
        renderer.setTextBaseScale(2.0F);
        renderer.tick();
        MarkdownTextFragment left = renderer.fragmentContaining("left");
        MarkdownTextFragment right = renderer.fragmentContaining("right");

        assertEquals(("left".length() * CHAR_WIDTH * 2) + 16, left.getRenderWidth());
        assertEquals(("right".length() * CHAR_WIDTH * 2) + 16, right.getRenderWidth());
        assertEquals(right.getRenderWidth(), right.parentLine.getLineWidth());
    }

    @ParameterizedTest
    @EnumSource(MarkdownLook.class)
    void everyCalloutTypeHasItsOwnLabelAndColorsInEveryLook(MarkdownLook look) {
        for (CalloutType type : CalloutType.values()) {
            MarkdownTestRenderer renderer = calloutRenderer("> [!" + type.name() + "]\n> body", look);
            MarkdownStyle style = renderer.getStyle();
            MarkdownStyle.Callout callout = style.callout(type.ordinal());
            MarkdownTextFragment marker = renderer.fragments.get(0);
            assertTrue(marker.calloutMarker);

            Component label = marker.getRenderComponent();

            assertFalse(label.getString().isEmpty());
            assertEquals(MarkdownCalloutPainter.getLabel(type), label.getString());
            assertEquals(callout.color.argb() & 0xFFFFFF, rgb(label));
            assertEquals(style.calloutLabelBold.get(), label.getStyle().isBold());
            assertEquals(label.getString().length() * CHAR_WIDTH, marker.unscaledTextWidth);
            assertSame(callout.color, MarkdownQuotePainter.getBarColor(renderer, marker.quoteContext));
            // The text of a callout looks like the text of a quote unless the style gives it a color of its own
            MarkdownStyleOption.ColorOption textColor = style.calloutTextColor.isSet() ? style.calloutTextColor : style.quoteTextColor;
            assertEquals(textColor.argb() & 0xFFFFFF, rgb(renderer.fragmentContaining("body").getRenderComponent()));
            for (CalloutType other : CalloutType.values()) {
                if (other != type) assertNotSame(callout, style.callout(other.ordinal()));
            }
        }
    }

    @Test
    void calloutWithoutTextIsAPanelWithNothingButItsLabel() {
        MarkdownTestRenderer renderer = calloutRenderer("> [!NOTE]\n\nafter", MarkdownLook.PIXEL);
        MarkdownTextFragment marker = renderer.fragments.get(0);

        assertEquals(renderer.getStyle().quotePaddingTop.get() + LINE_HEIGHT + renderer.getStyle().quotePaddingBottom.get(), marker.parentLine.getLineHeight());
        assertSame(marker.parentLine, renderer.lines.get(0));
        assertEquals(MarkdownBlockType.QUOTE, marker.parentLine.blockType);
    }

    @Test
    void calloutWithoutPanelColorOfItsOwnHasThePanelOfQuotes() {
        MarkdownTestRenderer renderer = calloutRenderer("> [!WARNING]\n> body\n\n> quote", MarkdownLook.CLASSIC);
        MarkdownStyle style = renderer.getStyle();
        MarkdownTextFragment marker = renderer.fragments.get(0);

        assertFalse(MarkdownQuotePainter.getBackgroundColor(renderer, marker.quoteContext).isSet());

        style.quoteBackgroundColor.set(DrawableColor.of(1, 2, 3));
        assertSame(style.quoteBackgroundColor, MarkdownQuotePainter.getBackgroundColor(renderer, marker.quoteContext));

        style.callout(3).backgroundColor.set(DrawableColor.of(4, 5, 6));
        assertSame(style.callout(3).backgroundColor, MarkdownQuotePainter.getBackgroundColor(renderer, marker.quoteContext));
        assertSame(style.quoteBackgroundColor, MarkdownQuotePainter.getBackgroundColor(renderer, renderer.fragmentContaining("quote").quoteContext));
        assertSame(style.quoteBarColor, MarkdownQuotePainter.getBarColor(renderer, renderer.fragmentContaining("quote").quoteContext));
    }

    @Test
    void labelStartsBehindTheIconOrWhereTheTextOfTheCalloutStartsWithoutIcon() {
        MarkdownTestRenderer renderer = calloutRenderer("> [!NOTE]\n> body", MarkdownLook.PIXEL);

        assertTrue(renderer.fragments.get(0).getTextX() > renderer.fragmentContaining("body").getTextX());

        renderer.getStyle().calloutIcons.set(MarkdownCalloutIcons.NONE);
        renderer.tick();

        assertEquals(renderer.fragmentContaining("body").getTextX(), renderer.fragments.get(0).getTextX());
    }

    private static List<MarkdownTextFragment> parseWithCallouts(String text) {
        return parse(parserRenderer().setCalloutsEnabled(true), text);
    }

    private static void assertOneQuote(List<MarkdownTextFragment> fragments) {
        QuoteContext quote = fragments.get(0).quoteContext;
        assertNotNull(quote);
        for (MarkdownTextFragment fragment : fragments) assertSame(quote, fragment.quoteContext);
        assertEquals(fragments, quote.quoteFragments);
    }

    private static MarkdownTestRenderer calloutRenderer(String text, MarkdownLook look) {
        MarkdownTestRenderer renderer = new MarkdownTestRenderer(text, 400);
        renderer.setParentRenderScale(3.0F);
        renderer.setCalloutsEnabled(true);
        renderer.getStyle().applyLook(look);
        renderer.tick();
        return renderer;
    }

}

package de.keksuccino.fancymenu.util.rendering.text.markdown;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;
import java.util.stream.Stream;

import static de.keksuccino.fancymenu.util.rendering.text.markdown.MarkdownTestRenderer.fragmentContaining;
import static de.keksuccino.fancymenu.util.rendering.text.markdown.MarkdownTestRenderer.joinText;
import static de.keksuccino.fancymenu.util.rendering.text.markdown.MarkdownTestRenderer.parse;
import static de.keksuccino.fancymenu.util.rendering.text.markdown.MarkdownTestRenderer.tableFragment;
import static de.keksuccino.fancymenu.util.rendering.text.markdown.MarkdownTestRenderer.texts;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Covers escapes, markers that never get closed, the spaces around markers, inline code and plain text, which show their characters as they are,
 * and the prefixes and suffixes of fonts and colors.<br>
 * The comments show the Markdown source without the escaping of the Java strings.
 */
class MarkdownParserInlineTest {

    /** Everything that shows its content as it is. "TEXT" stands for the content. */
    private static final String[] LITERAL_TEXTS = {" `TEXT` ", " ;;TEXT;; ", "\n```\nTEXT\n```\n", "\n;;;\nTEXT\n;;;\n"};

    @Test
    void backslashOnlyEscapesEscapableCharacters() {
        // \*a\* \b \
        assertEquals("*a* \\b \\", joinText(parse("\\*a\\* \\b \\")));
        // C:\\Users\\.minecraft\\-data\\(1\\)
        assertEquals("C:\\Users\\.minecraft\\-data\\(1\\)", joinText(parse("C:\\\\Users\\\\.minecraft\\\\-data\\\\(1\\\\)")));
        // \\\\ and \\\\\\
        assertEquals("\\\\", joinText(parse("\\\\\\\\")));
        assertEquals("\\\\\\", joinText(parse("\\\\\\\\\\\\")));
        // a\\*b
        assertEquals("a\\*b", joinText(parse("a\\\\*b")));
        // \\\*x*
        List<MarkdownTextFragment> escapedMarker = parse("\\\\\\*x*");
        assertEquals("\\*x*", joinText(escapedMarker));
        assertFalse(fragmentContaining(escapedMarker, "x").italic);
    }

    @Test
    void escapedMarkersStayTextWithoutTheirBackslash() {
        List<MarkdownTextFragment> fragments = parse("\\*a\\* \\_b\\_ \\~c\\~ \\`d\\` \\[e\\](f) \\# g \\~\\~h\\~\\~ \\+\\+i\\+\\+");

        for (MarkdownTextFragment fragment : fragments) {
            assertFalse(fragment.bold || fragment.italic || fragment.strikethrough || fragment.underlined);
            assertNull(fragment.codeBlockContext);
            assertNull(fragment.hyperlink);
        }
        assertEquals("*a* _b_ ~c~ `d` [e](f) # g ~~h~~ ++i++", joinText(fragments));
    }

    @Test
    void escapedBackslashLeavesTheMarkerBehindItActive() {
        // \\*x* and \\\\*y*
        List<MarkdownTextFragment> oneBackslash = parse("\\\\*x*");
        List<MarkdownTextFragment> twoBackslashes = parse("\\\\\\\\*y*");

        assertEquals("\\x", joinText(oneBackslash));
        assertTrue(fragmentContaining(oneBackslash, "x").italic);
        assertEquals("\\\\y", joinText(twoBackslashes));
        assertTrue(fragmentContaining(twoBackslashes, "y").italic);
    }

    @Test
    void escapedBackslashStaysInsideATableCell() {
        // | a\\.b | c |
        MarkdownTextFragment table = tableFragment(parse("| a\\\\.b | c |\n| --- | --- |"), 0);

        assertEquals("a\\.b", joinText(table.tableContext.rows.get(0).cells.get(0).fragments));
    }

    @Test
    void escapedBoldMarkerClosesNoBoldText() {
        // **open \** text
        List<MarkdownTextFragment> fragments = parse("**open \\** text");

        assertEquals("*open * text", joinText(fragments));
        for (MarkdownTextFragment fragment : fragments) assertFalse(fragment.bold);
        // The second asterisk of the marker and the one behind the escaped one are single markers, which is how CommonMark reads them too
        assertTrue(fragmentContaining(fragments, "open").italic);
        assertFalse(fragmentContaining(fragments, "text").italic);
    }

    @ParameterizedTest
    @ValueSource(strings = {"*", "_", "~", "~~"})
    void escapedMarkerClosesNothingButAMarkerBehindItStillCloses(String marker) {
        // *open \* text and *closed \* here* text
        String escapedMarker = "\\" + marker;
        List<MarkdownTextFragment> open = parse(marker + "open " + escapedMarker + " text");
        List<MarkdownTextFragment> closed = parse(marker + "closed " + escapedMarker + " here" + marker + " text");

        assertEquals(marker + "open " + marker + " text", joinText(open));
        for (MarkdownTextFragment fragment : open) assertFalse(fragment.bold || fragment.italic || fragment.strikethrough);
        assertEquals("closed " + marker + " here text", joinText(closed));
        for (String word : List.of("closed", "here")) {
            MarkdownTextFragment fragment = fragmentContaining(closed, word);
            assertTrue(fragment.bold || fragment.italic || fragment.strikethrough);
        }
        MarkdownTextFragment text = fragmentContaining(closed, "text");
        assertFalse(text.bold || text.italic || text.strikethrough);
    }

    @Test
    void markerBehindAnEscapedBackslashOrRightBehindAnEscapedAsteriskStillCloses() {
        // **bold \\** text and **bold \*** text
        List<MarkdownTextFragment> behindBackslash = parse("**bold \\\\** text");
        List<MarkdownTextFragment> behindAsterisk = parse("**bold \\*** text");

        assertEquals("bold \\ text", joinText(behindBackslash));
        assertTrue(fragmentContaining(behindBackslash, "bold").bold);
        assertFalse(fragmentContaining(behindBackslash, "text").bold);
        assertEquals("bold * text", joinText(behindAsterisk));
        assertTrue(fragmentContaining(behindAsterisk, "bold").bold);
        assertTrue(fragmentContaining(behindAsterisk, "*").bold);
        assertFalse(fragmentContaining(behindAsterisk, "text").bold);
    }

    @Test
    void escapedUnderscoreFormsNoRowWithTheSingleUnderscoreBehindIt() {
        // \__italic_ rest
        List<MarkdownTextFragment> fragments = parse("\\__italic_ rest");

        assertEquals("_italic rest", joinText(fragments));
        assertTrue(fragmentContaining(fragments, "italic").italic);
        assertFalse(fragmentContaining(fragments, "rest").italic);
    }

    @ParameterizedTest
    @ValueSource(strings = {"~~open", "open~~", "a ~~ b", "~~open~", "~~~", "~~", "a ~~b\nc ~d", "**open", "*open", "_open", "~open", "`open", ";;open", "%!!uniform%open", "%#ff0000%open", "[open", "[open](target"})
    void markerWithoutAClosingOneStaysText(String text) {
        List<MarkdownTextFragment> fragments = parse(text);

        assertEquals(text.replace("\n", ""), joinText(fragments));
        for (MarkdownTextFragment fragment : fragments) {
            assertFalse(fragment.bold || fragment.italic || fragment.strikethrough || fragment.plainText);
            assertNull(fragment.codeBlockContext);
            assertNull(fragment.hyperlink);
            assertNull(fragment.font);
            assertNull(fragment.textColor);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"```", "```\ncode", "text\n```\nmore", "```java\ncode", "```\ncode\n```java", "````", "``", "a `` b", "```\n\n"})
    void graveAccentsWithoutAClosingMarkerStayText(String text) {
        List<MarkdownTextFragment> fragments = parse(text);

        assertEquals(text.replace("\n", ""), joinText(fragments));
        for (MarkdownTextFragment fragment : fragments) assertNull(fragment.codeBlockContext);
    }

    @Test
    void closedMarkersStillWorkNextToUnclosedOnes() {
        List<MarkdownTextFragment> fragments = parse("~~struck~~ ~one~ `code` ~~open and ``");

        assertTrue(fragmentContaining(fragments, "struck").strikethrough);
        assertTrue(fragmentContaining(fragments, "one").strikethrough);
        assertNotNull(fragmentContaining(fragments, "code").codeBlockContext);
        assertFalse(fragmentContaining(fragments, "open").strikethrough);
        assertEquals("struck one code ~~open and ``", joinText(fragments));
    }

    @Test
    void inlineCodeNeedsItsClosingMarkerInTheSameLine() {
        List<MarkdownTextFragment> fragments = parse("`code` and `open\nnext` line");
        MarkdownTextFragment code = fragmentContaining(fragments, "code");

        assertNotNull(code.codeBlockContext);
        assertTrue(code.codeBlockContext.singleLine);
        assertEquals("code ", code.text);
        assertNull(fragmentContaining(fragments, "`open").codeBlockContext);
        assertNull(fragmentContaining(fragments, "next`").codeBlockContext);
    }

    @Test
    void inlineCodeStillStartsAtTheSecondOfTwoGraveAccents() {
        // `` a ` b
        List<MarkdownTextFragment> fragments = parse("`` a ` b");

        assertEquals("` a  b", joinText(fragments));
        assertNotNull(fragmentContaining(fragments, "a").codeBlockContext);
        assertNull(fragmentContaining(fragments, "b").codeBlockContext);
    }

    @Test
    void plainTextKeepsMarkersAndBackslashesUntouched() {
        List<MarkdownTextFragment> fragments = parse(";;**a** \\*;; **b**");
        MarkdownTextFragment markers = fragmentContaining(fragments, "**a**");
        MarkdownTextFragment backslash = fragmentContaining(fragments, "\\*");
        MarkdownTextFragment bold = fragmentContaining(fragments, "b");

        assertTrue(markers.plainText);
        assertFalse(markers.bold);
        assertTrue(backslash.plainText);
        assertFalse(bold.plainText);
        assertTrue(bold.bold);
        assertEquals("b", bold.text);
    }

    static Stream<Arguments> formatsAndLiteralTexts() {
        List<Arguments> arguments = new ArrayList<>();
        for (Span span : Span.values()) {
            if (!span.canHoldCode) continue;
            for (String literalText : LITERAL_TEXTS) arguments.add(Arguments.of(span, literalText));
        }
        return arguments.stream();
    }

    @ParameterizedTest
    @MethodSource("formatsAndLiteralTexts")
    void closingMarkerInsideCodeOrPlainTextStaysTextAndClosesNothing(Span format, String literalText) {
        String content = "inner1 " + format.closing + " inner2";
        List<MarkdownTextFragment> fragments = parse(format.opening + "before" + literalText.replace("TEXT", content) + "after" + format.closing + " end");

        // Fragments end at spaces, and their texts hold no line breaks
        assertTrue(joinText(fragments).contains(content), () -> joinText(fragments));
        assertTrue(format.applied.test(fragmentContaining(fragments, "before")));
        assertTrue(format.applied.test(fragmentContaining(fragments, "inner1")));
        assertTrue(format.applied.test(fragmentContaining(fragments, "inner2")));
        assertTrue(format.applied.test(fragmentContaining(fragments, "after")));
        assertFalse(format.applied.test(fragmentContaining(fragments, "end")));
        assertEquals("after", fragmentContaining(fragments, "after").text.trim());
    }

    @ParameterizedTest
    @MethodSource("formatsAndLiteralTexts")
    void markerInsideCodeOrPlainTextIsNoClosingMarkerForAFormatInFrontOfIt(Span format, String literalText) {
        List<MarkdownTextFragment> fragments = parse(format.opening + "before" + literalText.replace("TEXT", "inner " + format.closing) + "after");

        assertTrue(fragments.stream().noneMatch(format.applied));
        assertTrue(joinText(fragments).startsWith(format.opening + "before"), () -> joinText(fragments));
        assertTrue(joinText(fragments).contains("inner " + format.closing), () -> joinText(fragments));
    }

    @ParameterizedTest
    @ValueSource(strings = {"**", "*", "_", "~", "~~", "__", "++"})
    void markersInsideCodeStayTextWhenNoFormatIsOpen(String marker) {
        List<MarkdownTextFragment> fragments = parse("before `one" + marker + " two" + marker + "` after");

        assertEquals("before one" + marker + " two" + marker + " after", joinText(fragments));
        assertTrue(fragments.stream().noneMatch(fragment -> fragment.bold || fragment.italic || fragment.strikethrough || fragment.underlined));
    }

    @ParameterizedTest
    @ValueSource(strings = {"`code ;;plain;; code`", "```\ncode ;;plain;; code\n```", "```\ncode\n;;;\nplain\n;;;\ncode\n```"})
    void plainTextMarkersInsideCodeStayText(String text) {
        List<MarkdownTextFragment> fragments = parse(text);

        // Only the markers of the code are gone, and the text between the plain text markers is code like the text around them
        assertEquals(text.replace("`", "").replace("\n", ""), joinText(fragments));
        for (MarkdownTextFragment fragment : fragments) {
            assertFalse(fragment.plainText);
            // Code inside of a line leaves an empty fragment in front of it when it starts the line
            assertTrue((fragment.codeBlockContext != null) || fragment.text.isEmpty(), () -> "<" + fragment.text + ">");
        }
    }

    @Test
    void codeEndsAtItsMarkerBehindPlainTextMarkersInsideOfIt() {
        List<MarkdownTextFragment> fragments = parse("`one ;;two` three;; four");

        assertEquals("one ;;two three;; four", joinText(fragments));
        assertNotNull(fragmentContaining(fragments, "two").codeBlockContext);
        assertNull(fragmentContaining(fragments, "three").codeBlockContext);
        assertTrue(fragments.stream().noneMatch(fragment -> fragment.plainText));
    }

    @Test
    void formatAroundCodeStillClosesBehindIt() {
        List<MarkdownTextFragment> fragments = parse("**bold `code` bold** plain");

        assertTrue(fragmentContaining(fragments, "code").bold);
        assertFalse(fragmentContaining(fragments, "plain").bold);
        assertEquals("bold code bold plain", joinText(fragments));
    }

    static Stream<Span> spansThatOpenInFrontOfASpace() {
        return Stream.of(Span.values()).filter(span -> span.opensInFrontOfASpace);
    }

    /**
     * A space right behind a marker that opens something is part of what the marker opens. It does not join the fragment in front of the marker,
     * which is how a space behind the text of a fragment ends the word of that fragment.
     */
    @ParameterizedTest
    @MethodSource("spansThatOpenInFrontOfASpace")
    void spaceBehindAnOpeningMarkerBelongsToWhatItOpens(Span opened) {
        List<MarkdownTextFragment> separate = parse("before " + opened.opening + " inside" + opened.closing + " after");
        List<MarkdownTextFragment> attached = parse("before" + opened.opening + " inside" + opened.closing + " after");

        // The space behind the closing marker ends the word in front of that marker, like it does for every other word
        assertEquals(List.of("before ", " ", "inside ", "after"), texts(separate));
        assertFalse(opened.applied.test(separate.get(0)));
        assertTrue(opened.applied.test(separate.get(1)));
        assertTrue(opened.applied.test(separate.get(2)));
        assertFalse(opened.applied.test(separate.get(3)));
        assertEquals(List.of("before", " ", "inside ", "after"), texts(attached));
        assertFalse(attached.get(0).endOfWord);
        assertTrue(opened.applied.test(attached.get(1)));
    }

    @Test
    void rowOfSpacesBehindAnOpeningMarkerStaysTogether() {
        List<MarkdownTextFragment> fragments = parse("before `   inside` after");

        assertEquals(List.of("before ", "   ", "inside ", "after"), texts(fragments));
        assertNotNull(fragments.get(1).codeBlockContext);
    }

    @ParameterizedTest
    @ValueSource(strings = {"#  text", ">  text", "-  text"})
    void spaceBehindThePrefixOfALineStaysInItsLine(String line) {
        List<MarkdownTextFragment> firstLine = parse(line);
        List<MarkdownTextFragment> laterLine = parse("first\n" + line);

        assertEquals(List.of(" ", "text"), texts(firstLine));
        assertEquals(List.of("first", " ", "text"), texts(laterLine));
        assertTrue(laterLine.get(0).naturalLineBreakAfter);
        MarkdownTextFragment space = laterLine.get(1);
        assertTrue((space.headlineType != MarkdownTextFragment.HeadlineType.NONE) || (space.quoteContext != null) || (space.bulletListLevel == 1));
    }

    @Test
    void spaceBehindAClosingMarkerStillEndsTheWordInFrontOfIt() {
        List<MarkdownTextFragment> fragments = parse("**bold** after");

        assertEquals("bold ", fragments.get(1).text);
        assertTrue(fragments.get(1).bold);
        assertTrue(fragments.get(1).endOfWord);
    }

    @Test
    void rowsOfSpacesStayInTheFragmentOfTheWordBeforeThem() {
        List<MarkdownTextFragment> fragments = parse("a    **b**   c");

        assertEquals(List.of("a    ", "b   ", "c"), texts(fragments));
        assertTrue(fragments.get(0).endOfWord);
        assertTrue(fragments.get(1).endOfWord);
        assertTrue(fragments.get(1).bold);
        assertEquals(5.0F, fragments.get(0).unscaledTextWidth);
        assertEquals(4.0F, fragments.get(1).unscaledTextWidth);
    }

    @Test
    void fontAndColorApplyBetweenTheirPrefixAndSuffix() {
        List<MarkdownTextFragment> font = parse("a %!!uniform%b c%!!% d");
        List<MarkdownTextFragment> color = parse("a %#ff0000%b c%#% d");

        assertEquals("minecraft:uniform", String.valueOf(fragmentContaining(font, "b").font));
        assertEquals("minecraft:uniform", String.valueOf(fragmentContaining(font, "c").font));
        assertNull(fragmentContaining(font, "a").font);
        assertNull(fragmentContaining(font, "d").font);
        assertEquals("a b c d", joinText(font));
        assertEquals(0xFF0000, fragmentContaining(color, "b").textColor.getColorInt() & 0xFFFFFF);
        assertEquals(0xFF0000, fragmentContaining(color, "c").textColor.getColorInt() & 0xFFFFFF);
        assertNull(fragmentContaining(color, "a").textColor);
        assertNull(fragmentContaining(color, "d").textColor);
        assertEquals("a b c d", joinText(color));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "%!!Bad Name%x%!!%", "%!!uniform", "%!!%x%!!%", "%#nocolor%x%#%", "%#ff0000", "%#%x%#%",
            // The end of a prefix is no start of the suffix that closes it
            "%!!uniform%!!%", "%!!uniform%!!% text", "%#ff0000%#%", "%#ff0000%#% text", "before %!!my_font%!!% text"
    })
    void fontOrColorWithoutSuffixOrValidValueStaysText(String text) {
        List<MarkdownTextFragment> fragments = parse(text);

        assertEquals(text, joinText(fragments));
        for (MarkdownTextFragment fragment : fragments) {
            assertNull(fragment.font);
            assertNull(fragment.textColor);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"%!!uniform%%!!%text", "%#ff0000%%#%text"})
    void suffixRightBehindItsPrefixClosesIt(String text) {
        List<MarkdownTextFragment> fragments = parse(text);

        assertEquals("text", joinText(fragments));
        assertNull(fragmentContaining(fragments, "text").font);
        assertNull(fragmentContaining(fragments, "text").textColor);
    }

    @Test
    void underscoreInTheNameOfAFontClosesNoItalicText() {
        List<MarkdownTextFragment> fragments = parse("_first %!!my_font%font%!!% second_ rest");
        MarkdownTextFragment font = fragmentContaining(fragments, "font");

        assertEquals("first font second rest", joinText(fragments));
        assertTrue(fragmentContaining(fragments, "first").italic);
        assertTrue(font.italic);
        assertEquals("my_font", font.font.getPath());
        assertTrue(fragmentContaining(fragments, "second").italic);
        assertNull(fragmentContaining(fragments, "second").font);
        assertFalse(fragmentContaining(fragments, "rest").italic);
    }

    @ParameterizedTest
    @ValueSource(strings = {"_first %!!my_font%font%!!% rest", "__first %!!my__font%font%!!% rest"})
    void underscoreInTheNameOfAFontIsNoClosingMarkerForAnUnderscoreInFrontOfIt(String text) {
        List<MarkdownTextFragment> fragments = parse(text);

        assertEquals(text.substring(0, text.indexOf(' ')) + " font rest", joinText(fragments));
        assertTrue(fragments.stream().noneMatch(fragment -> fragment.italic || fragment.bold));
        assertNotNull(fragmentContaining(fragments, "font").font);
        assertNull(fragmentContaining(fragments, "rest").font);
    }

    @Test
    void underscoreInAFontPrefixWithoutSuffixIsNoMarkerEither() {
        List<MarkdownTextFragment> fragments = parse("_first %!!my_font% second_ rest");

        assertEquals("first %!!my_font% second rest", joinText(fragments));
        assertTrue(fragmentContaining(fragments, "%!!my_font%").italic);
        assertTrue(fragmentContaining(fragments, "second").italic);
        assertFalse(fragmentContaining(fragments, "rest").italic);
        assertTrue(fragments.stream().allMatch(fragment -> fragment.font == null));
    }

    @Test
    void fontWithAnUnderscoreInItsNameStillApplies() {
        List<MarkdownTextFragment> fragments = parse("%!!my_font%font%!!% _italic_");

        assertEquals("my_font", fragmentContaining(fragments, "font").font.getPath());
        assertTrue(fragmentContaining(fragments, "italic").italic);
        assertNull(fragmentContaining(fragments, "italic").font);
    }

    /**
     * The markers of fonts and colors start and end with a percent sign, so the last percent sign of one marker can be the first one
     * of the next marker. Both markers work then, and neither a font nor a color stays open because its marker got lost.<br>
     * The words say how they have to look: "font", "color", "both" or "none".
     */
    @ParameterizedTest
    @ValueSource(strings = {
            // The prefix of a color ends where the suffix of the font starts, and the other way around
            "%!!uniform%font %#ff0000%!!%color%#% none",
            "%#ff0000%color %!!uniform%#%font%!!% none",
            // Both suffixes share a percent sign
            "%!!uniform%%#ff0000%both%!!%#% none",
            "%#ff0000%%!!uniform%both%#%!!% none",
            // A suffix ends where the prefix of the other format starts
            "%!!uniform%font%!!%#ff0000%color%#% none",
            "%#ff0000%color%#%!!uniform%font%!!% none",
            // A suffix ends where the next prefix of the same format starts
            "%!!uniform%font%!!%!!default%font%!!% none",
            "%#ff0000%color%#%#00ff00%color%#% none",
            // Both prefixes share a percent sign
            "%!!uniform%#ff0000%both%#%!!% none",
            "%#ff0000%!!uniform%both%!!%#% none",
            // Markers that share nothing
            "%!!uniform%font%!!% %#ff0000%color%#% none",
            "%!!uniform%font %#ff0000%both%#% font%!!% none"
    })
    void markersThatShareAPercentSignAllWork(String text) {
        List<MarkdownTextFragment> fragments = parse(text);

        // Nothing of the markers is left in the text
        assertEquals(text.replaceAll("%(!!|#)[a-z0-9]*", "").replace("%", ""), joinText(fragments));
        for (MarkdownTextFragment fragment : fragments) {
            String word = fragment.text.trim();
            if (word.isEmpty()) continue;
            assertEquals(word.equals("font") || word.equals("both"), fragment.font != null, () -> text + " <" + fragment.text + ">");
            assertEquals(word.equals("color") || word.equals("both"), fragment.textColor != null, () -> text + " <" + fragment.text + ">");
        }
    }

    @Test
    void percentSignThatEndsAMarkerAndStartsNoOtherOneIsNoText() {
        assertEquals("fonttext colortext", joinText(parse("%!!uniform%font%!!%text %#ff0000%color%#%text")));
    }

    /**
     * Markers that open something and close it again.
     */
    private enum Span {

        CODE("`", "`", fragment -> fragment.codeBlockContext != null, true, false),
        PLAIN_TEXT(";;", ";;", fragment -> fragment.plainText, true, false),
        BOLD("**", "**", fragment -> fragment.bold, true, true),
        BOLD_UNDERSCORE("__", "__", fragment -> fragment.bold, false, true),
        ITALIC_ASTERISK("*", "*", fragment -> fragment.italic, true, true),
        ITALIC_UNDERSCORE("_", "_", fragment -> fragment.italic, false, true),
        STRIKETHROUGH("~", "~", fragment -> fragment.strikethrough, true, true),
        STRIKETHROUGH_DOUBLE("~~", "~~", fragment -> fragment.strikethrough, true, true),
        UNDERLINE("++", "++", fragment -> fragment.underlined, false, true),
        LINK("[", "](target)", fragment -> fragment.hyperlink != null, true, false),
        CLICK_EVENT("[", "](click:event)", fragment -> fragment.clickEvent != null, true, false),
        FONT("%!!uniform%", "%!!%", fragment -> fragment.font != null, true, true),
        COLOR("%#ff0000%", "%#%", fragment -> fragment.textColor != null, true, true);

        private final String opening;
        private final String closing;
        private final Predicate<MarkdownTextFragment> applied;
        /** Underscores and plus signs open nothing in front of a space. */
        private final boolean opensInFrontOfASpace;
        /** If it is a format that applies to code and plain text inside of it. */
        private final boolean canHoldCode;

        Span(String opening, String closing, Predicate<MarkdownTextFragment> applied, boolean opensInFrontOfASpace, boolean canHoldCode) {
            this.opening = opening;
            this.closing = closing;
            this.applied = applied;
            this.opensInFrontOfASpace = opensInFrontOfASpace;
            this.canHoldCode = canHoldCode;
        }

    }

}

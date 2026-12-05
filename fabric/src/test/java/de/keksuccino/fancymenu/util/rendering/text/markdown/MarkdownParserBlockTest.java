package de.keksuccino.fancymenu.util.rendering.text.markdown;

import de.keksuccino.fancymenu.util.rendering.text.markdown.MarkdownRenderer.MarkdownLineAlignment;
import de.keksuccino.fancymenu.util.rendering.text.markdown.MarkdownTextFragment.CodeBlockContext;
import de.keksuccino.fancymenu.util.rendering.text.markdown.MarkdownTextFragment.HeadlineType;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

import static de.keksuccino.fancymenu.util.rendering.text.markdown.MarkdownRenderer.MarkdownLineAlignment.CENTERED;
import static de.keksuccino.fancymenu.util.rendering.text.markdown.MarkdownRenderer.MarkdownLineAlignment.LEFT;
import static de.keksuccino.fancymenu.util.rendering.text.markdown.MarkdownRenderer.MarkdownLineAlignment.RIGHT;
import static de.keksuccino.fancymenu.util.rendering.text.markdown.MarkdownTestRenderer.PARSER_FONT;
import static de.keksuccino.fancymenu.util.rendering.text.markdown.MarkdownTestRenderer.fragmentContaining;
import static de.keksuccino.fancymenu.util.rendering.text.markdown.MarkdownTestRenderer.joinText;
import static de.keksuccino.fancymenu.util.rendering.text.markdown.MarkdownTestRenderer.parse;
import static de.keksuccino.fancymenu.util.rendering.text.markdown.MarkdownTestRenderer.texts;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Covers what the parser does with whole lines: code blocks, plain text blocks, aligned blocks, headlines and separation lines.<br>
 * A block starts at a line that is its marker and ends at the next line that is the same marker. Whitespace behind a marker does not count,
 * and code blocks can have an info string like the name of a language behind their opening marker. Lines of code blocks and plain text are text,
 * so they open and close nothing.
 */
class MarkdownParserBlockTest {

    @ParameterizedTest
    @EnumSource(Block.class)
    void markerLinesOpenAndCloseTheBlockAndWhitespaceBehindThemDoesNotCount(Block block) {
        for (String whitespace : new String[] {"", " ", "   ", "\t", " \t ", "\r"}) {
            String marker = block.marker + whitespace;
            List<MarkdownTextFragment> fragments = parse("before\n" + marker + "\ninside\n" + marker + "\nafter **bold** end");

            assertEquals(List.of("before", "inside", "after ", "bold ", "end"), texts(fragments), block + " with <" + whitespace + ">");
            assertTrue(isOutside(fragmentContaining(fragments, "before")));
            assertTrue(block.inside.test(fragmentContaining(fragments, "inside")), () -> block + " with <" + whitespace + ">");
            assertTrue(isOutside(fragmentContaining(fragments, "after")));
            assertTrue(fragmentContaining(fragments, "bold").bold);
        }
    }

    @ParameterizedTest
    @EnumSource(Block.class)
    void closingMarkerLineAddsNoEmptyFragment(Block block) {
        for (String text : new String[] {block.marker + "\ntest\n" + block.marker, block.marker + "\ntest\n" + block.marker + "\n"}) {
            List<MarkdownTextFragment> fragments = parse(text);

            assertEquals(List.of("test"), texts(fragments), block.toString());
            assertTrue(fragments.get(0).naturalLineBreakAfter);
        }
        List<MarkdownTextFragment> withLineBehind = parse(block.marker + "\ntest\n" + block.marker + "\nafter");
        assertEquals(List.of("test", "after"), texts(withLineBehind));
        assertTrue(withLineBehind.get(0).naturalLineBreakAfter);
        assertTrue(withLineBehind.get(1).naturalLineBreakAfter);
    }

    @ParameterizedTest
    @EnumSource(Block.class)
    void markerLineWithoutALineThatClosesItsBlockStaysText(Block block) {
        List<String> texts = new ArrayList<>(List.of(block.marker + "\ntext **bold**", block.marker + " \ntext **bold**"));
        // Lines that start with semicolons hold markers of inline plain text, so plain text blocks only get checked without any line that could close them
        if (block != Block.PLAIN_TEXT) {
            String opening = block.marker + "\ntext **bold**\n";
            texts.addAll(List.of(opening + block.marker + "x", opening + block.marker + " x", opening + block.marker + block.marker.charAt(0), opening + " " + block.marker, opening + "x" + block.marker));
        }
        for (String text : texts) {
            List<MarkdownTextFragment> fragments = parse(text);

            assertEquals(text.replace("**", "").replace("\n", ""), joinText(fragments), text);
            for (MarkdownTextFragment fragment : fragments) assertTrue(isOutside(fragment), () -> text + " <" + fragment.text + ">");
            assertTrue(fragmentContaining(fragments, "bold").bold, text);
        }
    }

    @ParameterizedTest
    @EnumSource(value = Block.class, names = {"CODE", "CENTERED", "RIGHT"})
    void closingMarkerLineBehindAFormattingCodeClosesTheBlock(Block block) {
        List<MarkdownTextFragment> fragments = parse(block.marker + "\ninside\n§c" + block.marker + "\nafter");

        assertEquals(List.of("inside", "after"), texts(fragments));
        assertTrue(block.inside.test(fragmentContaining(fragments, "inside")));
        assertTrue(isOutside(fragmentContaining(fragments, "after")));
    }

    @Test
    void codeBlockKeepsItsLinesUnparsedInOneContext() {
        List<MarkdownTextFragment> fragments = parse("```\n**stays** `x`\nsecond\n```\nafter **bold**");
        CodeBlockContext context = fragmentContaining(fragments, "**stays**").codeBlockContext;

        assertNotNull(context);
        assertFalse(context.singleLine);
        assertEquals(List.of("**stays** ", "`x`", "second"), texts(context.codeBlockFragments));
        for (MarkdownTextFragment fragment : context.codeBlockFragments) {
            assertSame(context, fragment.codeBlockContext);
            assertFalse(fragment.bold);
        }
        MarkdownTextFragment after = fragmentContaining(fragments, "bold");
        assertNull(after.codeBlockContext);
        assertTrue(after.bold);
        assertNull(fragmentContaining(fragments, "after").codeBlockContext);
    }

    @Test
    void codeBlockStillOpensAndClosesAtItsMarkerLinesNextToOtherGraveAccents() {
        List<MarkdownTextFragment> fragments = parse("```\ncode `` here\n```\n```");

        assertTrue(Block.CODE.inside.test(fragmentContaining(fragments, "code")));
        assertEquals("code `` here```", joinText(fragments));
        assertNull(fragments.get(fragments.size() - 1).codeBlockContext);
    }

    @ParameterizedTest
    @ValueSource(strings = {"```java", "``` java", "```java  ", "```{.python title=\"x\"}", "```c++ linenums", "```~~~"})
    void openingLineOfACodeBlockCanHaveAnInfoStringThatIsNotShown(String openingLine) {
        List<MarkdownTextFragment> fragments = parse("before\n" + openingLine + "\ncode **text**\n```\nafter");

        assertEquals(List.of("before", "code ", "**text**", "after"), texts(fragments));
        assertTrue(isOutside(fragmentContaining(fragments, "before")));
        assertTrue(Block.CODE.inside.test(fragmentContaining(fragments, "code")));
        assertTrue(Block.CODE.inside.test(fragmentContaining(fragments, "**text**")));
        assertTrue(isOutside(fragmentContaining(fragments, "after")));
    }

    @Test
    void codeBlocksWithAndWithoutInfoStringFollowEachOther() {
        List<MarkdownTextFragment> fragments = parse("```\nfirst\n```\nbetween\n```java\nsecond\n``` \nafter");

        assertEquals(List.of("first", "between", "second", "after"), texts(fragments));
        assertTrue(Block.CODE.inside.test(fragmentContaining(fragments, "first")));
        assertTrue(isOutside(fragmentContaining(fragments, "between")));
        assertTrue(Block.CODE.inside.test(fragmentContaining(fragments, "second")));
        assertTrue(isOutside(fragmentContaining(fragments, "after")));
        assertNotSame(fragmentContaining(fragments, "first").codeBlockContext, fragmentContaining(fragments, "second").codeBlockContext);
    }

    @Test
    void markerLineWithInfoStringInsideACodeBlockIsTextOfTheBlock() {
        List<MarkdownTextFragment> fragments = parse("```\n```java\ninside\n```\nafter");

        assertEquals(List.of("```java", "inside", "after"), texts(fragments));
        assertTrue(Block.CODE.inside.test(fragmentContaining(fragments, "```java")));
        assertTrue(Block.CODE.inside.test(fragmentContaining(fragments, "inside")));
        assertTrue(isOutside(fragmentContaining(fragments, "after")));
    }

    @ParameterizedTest
    @ValueSource(strings = {"```code``` text\nmore **bold**\n```", "``` a `b` c\nmore **bold**\n```"})
    void lineWithGraveAccentsBehindTheMarkerOpensNoCodeBlock(String text) {
        List<MarkdownTextFragment> fragments = parse(text);

        assertTrue(fragments.stream().noneMatch(Block.CODE.inside));
        assertTrue(fragmentContaining(fragments, "bold").bold);
    }

    @ParameterizedTest
    @ValueSource(strings = {"^^^", "|||"})
    void alignmentMarkerLinesInsidePlainTextStayText(String marker) {
        List<MarkdownTextFragment> fragments = parse(";;;\n" + marker + "\ninside\n" + marker + "\n;;;\nafter");

        assertEquals(List.of(marker, "inside", marker, "after"), texts(fragments));
        for (MarkdownTextFragment fragment : fragments) assertEquals(LEFT, fragment.alignment);
        assertTrue(fragmentContaining(fragments, "inside").plainText);
    }

    @ParameterizedTest
    @ValueSource(strings = {"```", ";;;"})
    void alignedBlockCanHoldCodeBlocksAndPlainText(String blockMarker) {
        List<MarkdownTextFragment> fragments = parse("^^^\n" + blockMarker + "\ninside\n" + blockMarker + "\n^^^\nafter");
        MarkdownTextFragment inside = fragmentContaining(fragments, "inside");

        assertEquals(List.of("inside", "after"), texts(fragments));
        assertEquals(CENTERED, inside.alignment);
        assertTrue(inside.plainText || (inside.codeBlockContext != null));
        assertEquals(LEFT, fragmentContaining(fragments, "after").alignment);
    }

    @ParameterizedTest
    @ValueSource(strings = {"```", ";;;"})
    void alignmentMarkerLineInsideACodeBlockOrPlainTextNeitherClosesNorEndsABlock(String blockMarker) {
        List<MarkdownTextFragment> around = parse("^^^\nfirst\n" + blockMarker + "\n^^^\n" + blockMarker + "\nsecond\n^^^\nafter");
        List<MarkdownTextFragment> inFront = parse("^^^\nfirst\n" + blockMarker + "\n^^^\n" + blockMarker + "\nafter");

        assertEquals(List.of("first", "^^^", "second", "after"), texts(around));
        assertEquals(CENTERED, fragmentContaining(around, "first").alignment);
        assertEquals(CENTERED, fragmentContaining(around, "^^^").alignment);
        assertEquals(CENTERED, fragmentContaining(around, "second").alignment);
        assertEquals(LEFT, fragmentContaining(around, "after").alignment);
        assertEquals(List.of("^^^", "first", "^^^", "after"), texts(inFront));
        for (MarkdownTextFragment fragment : inFront) assertEquals(LEFT, fragment.alignment);
    }

    @Test
    void markerLinesOfTheOtherAlignmentInsideABlockStayText() {
        List<MarkdownTextFragment> closed = parse("^^^\n|||\ninside\n|||\n^^^\nafter");
        List<MarkdownTextFragment> unclosed = parse("^^^\n|||\ninside\n|||\nafter");

        assertEquals(List.of("|||", "inside", "|||", "after"), texts(closed));
        assertEquals(CENTERED, fragmentContaining(closed, "inside").alignment);
        assertEquals(LEFT, fragmentContaining(closed, "after").alignment);
        // A marker line without a closing line stays text and leaves the blocks behind it alone
        assertEquals(List.of("^^^", "inside", "after"), texts(unclosed));
        assertEquals(LEFT, unclosed.get(0).alignment);
        assertEquals(RIGHT, fragmentContaining(unclosed, "inside").alignment);
        assertEquals(LEFT, fragmentContaining(unclosed, "after").alignment);
    }

    @Test
    void alignedBlocksOpenAndCloseOneAfterTheOther() {
        List<MarkdownTextFragment> fragments = parse("^^^\none\n^^^\ntwo\n^^^\nthree\n^^^\nfour\n^^^\nfive");

        assertEquals(CENTERED, fragmentContaining(fragments, "one").alignment);
        assertEquals(LEFT, fragmentContaining(fragments, "two").alignment);
        assertEquals(CENTERED, fragmentContaining(fragments, "three").alignment);
        assertEquals(LEFT, fragmentContaining(fragments, "four").alignment);
        // The fifth marker has no line that closes it
        assertEquals(LEFT, fragmentContaining(fragments, "five").alignment);
        assertNotNull(fragmentContaining(fragments, "^^^"));
    }

    /**
     * The text editor aligns the lines of the text like the renderer does, with the alignments the parser finds for the lines of the text.
     * Marker lines have no alignment.
     */
    @Test
    void lineAlignmentsOfTheTextFollowItsAlignedBlocks() {
        assertAlignments("a\n^^^\nb\n^^^\n|||\nc\n|||\nd", LEFT, null, CENTERED, null, null, RIGHT, null, LEFT);
        assertAlignments("", LEFT);
        assertAlignments("a\n", LEFT, LEFT);
        assertAlignments("\n\n", LEFT, LEFT, LEFT);
        assertAlignments("^^^  \na\n^^^ ", null, CENTERED, null);
        // Marker lines without a later one that closes their block are text
        assertAlignments("^^^\na", LEFT, LEFT);
        assertAlignments("^^^\na\n^^^\n^^^\nb", null, CENTERED, null, LEFT, LEFT);
        assertAlignments("^^^\n|||\na\n^^^\n|||", null, CENTERED, CENTERED, null, LEFT);
        // Marker lines inside of code blocks and plain text, and markers inside of lines, are text
        assertAlignments("```\n^^^\nx\n^^^\n```", LEFT, LEFT, LEFT, LEFT, LEFT);
        assertAlignments(";;;\n|||\nx\n|||\n;;;", LEFT, LEFT, LEFT, LEFT, LEFT);
        assertAlignments("a ^^^\nb\nc ^^^", LEFT, LEFT, LEFT);
    }

    @Test
    void headlineSwallowsOneEmptyLineBelowIt() {
        List<MarkdownTextFragment> fragments = parse("# Title\n\ntext\n## Second\ndirect\n### Third\n\n\nlast");

        assertEquals(List.of("Title", "text", "Second", "direct", "Third", "", "last"), texts(fragments));
        assertEquals(HeadlineType.BIGGEST, fragments.get(0).headlineType);
        assertEquals(HeadlineType.NONE, fragments.get(1).headlineType);
        assertEquals(HeadlineType.BIGGER, fragments.get(2).headlineType);
        assertEquals(HeadlineType.NONE, fragments.get(3).headlineType);
        assertEquals(HeadlineType.BIG, fragments.get(4).headlineType);
        assertEquals(HeadlineType.NONE, fragments.get(5).headlineType);
    }

    @ParameterizedTest
    @ValueSource(strings = {"---", "----------", "--- - --", "---   "})
    void separationLineAcceptsDashesAndSpaces(String line) {
        List<MarkdownTextFragment> fragments = parse("above\n" + line + "\nbelow");

        assertEquals(3, fragments.size());
        assertFalse(fragments.get(0).separationLine);
        assertTrue(fragments.get(1).separationLine);
        assertFalse(fragments.get(2).separationLine);
    }

    @ParameterizedTest
    @ValueSource(strings = {"--", "---x", "--- | ---", "x---"})
    void otherLinesAreNoSeparationLines(String line) {
        for (MarkdownTextFragment fragment : parse("above\n" + line + "\nbelow")) {
            assertFalse(fragment.separationLine);
        }
    }

    @Test
    void lineBreaksAtTheEndCreateNoFragments() {
        assertEquals(List.of("text"), texts(parse("text\n\n\n")));
        assertEquals(List.of("te|xt"), texts(parse("te|xt\n\n\n")));
    }

    @Test
    void disabledMarkdownKeepsAllMarkersAsText() {
        String text = "# **a** `b` [c](d) ~e~\n- f\n> g\n```\nh\n```";
        List<MarkdownTextFragment> fragments = MarkdownParser.parse(new MarkdownRenderer(PARSER_FONT), text, false);

        for (MarkdownTextFragment fragment : fragments) {
            assertFalse(fragment.bold || fragment.italic || fragment.strikethrough);
            assertEquals(HeadlineType.NONE, fragment.headlineType);
            assertNull(fragment.codeBlockContext);
            assertNull(fragment.hyperlink);
            assertNull(fragment.quoteContext);
            assertEquals(0, fragment.bulletListLevel);
        }
        assertEquals(text.replace("\n", ""), joinText(fragments));
    }

    private static boolean isOutside(MarkdownTextFragment fragment) {
        return (fragment.codeBlockContext == null) && !fragment.plainText && (fragment.alignment == LEFT);
    }

    private static void assertAlignments(String text, MarkdownLineAlignment... expected) {
        assertArrayEquals(expected, MarkdownParser.getLineAlignments(text), text);
    }

    private enum Block {

        CODE("```", fragment -> (fragment.codeBlockContext != null) && !fragment.codeBlockContext.singleLine),
        PLAIN_TEXT(";;;", fragment -> fragment.plainText),
        CENTERED("^^^", fragment -> fragment.alignment == MarkdownLineAlignment.CENTERED),
        RIGHT("|||", fragment -> fragment.alignment == MarkdownLineAlignment.RIGHT);

        private final String marker;
        private final Predicate<MarkdownTextFragment> inside;

        Block(String marker, Predicate<MarkdownTextFragment> inside) {
            this.marker = marker;
            this.inside = inside;
        }

    }

}

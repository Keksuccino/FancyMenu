package de.keksuccino.fancymenu.util.rendering.text.markdown;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import java.lang.management.ManagementFactory;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Guards the parser and the layout against work that grows faster than their text, like copying the rest of the text for every character
 * or every line, or building a fragment again for every character that gets added to it.
 *
 * <p>The guards count allocated bytes instead of measuring time, so they do not depend on the speed of the machine.</p>
 */
class MarkdownPerformanceTest {

    private static final int TEXT_LENGTH = 40000;
    /**
     * The parser and the layout allocate less than 10 MB for each of the texts, most of it for the fragments, the lines and the pieces.
     * Copying the rest of a text of this length for every character takes 800 MB or more, and for each of its 4000 lines 160 MB or more.
     */
    private static final long MAX_ALLOCATED_BYTES = 64L * 1024L * 1024L;

    /**
     * Parses with every syntax switched on, which includes everything the parser does with its default settings.
     */
    @ParameterizedTest
    @EnumSource(RepeatedText.class)
    void allocationOfTheParserStaysProportionalToTheTextLength(RepeatedText repeatedText) {
        com.sun.management.ThreadMXBean threads = allocationCounter();
        MarkdownRenderer renderer = MarkdownTestRenderer.parserRenderer().setExtendedBulletListMarkersEnabled(true).setNumberedListsEnabled(true).setCalloutsEnabled(true);
        String document = repeatedText.text.repeat((TEXT_LENGTH / repeatedText.text.length()) + 1).substring(0, TEXT_LENGTH);
        // The first run loads all classes, which keeps their one-time allocations out of the measured run
        MarkdownParser.parse(renderer, document, true);

        long allocatedBefore = threads.getCurrentThreadAllocatedBytes();
        MarkdownParser.parse(renderer, document, true);
        long allocated = threads.getCurrentThreadAllocatedBytes() - allocatedBefore;

        assertTrue(allocated < MAX_ALLOCATED_BYTES, () -> "Allocated " + allocated + " bytes for " + TEXT_LENGTH + " characters");
    }

    /**
     * Text of a script without spaces is one fragment for a whole paragraph, which the layout splits into a piece for every line.
     */
    @ParameterizedTest
    @EnumSource(LongText.class)
    void allocationOfTheLayoutStaysProportionalToTheTextLength(LongText longText) {
        com.sun.management.ThreadMXBean threads = allocationCounter();
        String repeated = longText.repeatedText.repeat((TEXT_LENGTH / longText.repeatedText.length()) + 1).substring(0, TEXT_LENGTH);
        // Ten characters fit into a line
        MarkdownTestRenderer renderer = new MarkdownTestRenderer(longText.start + repeated + longText.end, 64);
        // The first layout loads all classes, which keeps their one-time allocations out of the measured one
        renderer.tick();
        // The test font keeps every text it measures, which is no work of the layout
        renderer.testFont().measuredFragmentTexts.clear();
        renderer.setOptimalWidth(70);

        long allocatedBefore = threads.getCurrentThreadAllocatedBytes();
        renderer.tick();
        long allocated = threads.getCurrentThreadAllocatedBytes() - allocatedBefore;

        assertTrue(renderer.lines.size() >= longText.minLines, () -> "The text only has " + renderer.lines.size() + " lines");
        assertTrue(allocated < MAX_ALLOCATED_BYTES, () -> "Allocated " + allocated + " bytes for " + TEXT_LENGTH + " characters");
    }

    private static com.sun.management.ThreadMXBean allocationCounter() {
        assumeTrue(ManagementFactory.getThreadMXBean() instanceof com.sun.management.ThreadMXBean);
        com.sun.management.ThreadMXBean threads = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
        assumeTrue(threads.isThreadAllocatedMemorySupported() && threads.isThreadAllocatedMemoryEnabled());
        return threads;
    }

    /**
     * Texts that get repeated up to the text length. Most of them hold markers that never get closed, which makes every one of them look ahead for a closing marker.
     */
    private enum RepeatedText {

        MIXED_DOCUMENT("# Headline\n\nSome **bold**, *italic*, _italic_ and ~struck~ words with `code` and a [link](https://example.invalid/page?a=1&b=2).\n\n- first item\n  - nested item\n\n> quote line\nsecond quote line\n\n```\ncode line\n```\n\n| Key | Value |\n| :-- | --: |\n| a | **b** |\n\n---\n\n^^^\n%#ff8800%centered%#% %!!uniform%text%!!%\n^^^\n\n;;plain **text**;; \\*escaped\\* [click](click:event) §6gold§r &agreen&r\n![image](image.png)\n[![image](image.png)](https://example.invalid)\n"),
        WORDS("word "),
        SPACES(" "),
        SPACES_BEHIND_A_WORD("a" + " ".repeat(199)),
        BACKSLASHES("\\"),
        EMPHASIS_MARKERS("*a _b ~c **d ~~e "),
        ESCAPED_MARKERS("*a \\*b _c \\_d ~e \\~f **g \\**h "),
        SINGLE_ASTERISKS_BETWEEN_BOLD_TEXT("a * b **c** "),
        SINGLE_ASTERISKS_INSIDE_BOLD_TEXT("**a * b** "),
        SINGLE_ASTERISKS_IN_FRONT_OF_BOLD_TEXT("* ".repeat(50) + "**a** ".repeat(50)),
        DOUBLE_TILDES_WITHOUT_END("~~a "),
        GRAVE_ACCENT_PAIRS("``a "),
        FONT_PREFIXES_WITHOUT_SUFFIX("%!!uniform%a "),
        COLOR_PREFIXES_WITHOUT_SUFFIX("%#ff0000%a "),
        OPEN_BRACKETS("[a "),
        HYPERLINK_TARGETS_WITHOUT_END("[a](b "),
        HYPERLINK_TARGETS_WITH_OPEN_ROUND_BRACKETS("[a](b(c "),
        MARKERS_IN_HYPERLINK_TARGETS("a_b ~c *d [e](f_g~h*i) "),
        MARKERS_IN_IMAGE_LINES("a_b ~c *d\n![e_f](g_h.png)\n[![i_j](k_l.png)](m_n)\n"),
        IMAGES_WITHOUT_END_IN_ONE_HYPERLINK_IMAGE_LINE("[![a](b "),
        INLINE_CODE_MARKERS_IN_SEPARATE_LINES("`a\n"),
        PLAIN_TEXT_MARKERS(";;a ;b "),
        BLOCK_MARKER_LINES("```\na\n;;;\nb\n^^^\nc\n|||\nd\n"),
        HEADLINES("# a\n\n## b\n   \n"),
        QUOTES("> a\n> b\n>\nc\n   \n"),
        BULLET_LIST_ITEMS("- a\n  - b\n" + " ".repeat(40) + "- c\n"),
        LIST_ITEMS_OF_EVERY_MARKER("+ a\n  * b\n    ~ c\n1. d\n  22) e\n" + " ".repeat(40) + "* f\n1234567890. g\n"),
        LIST_MARKERS_BEHIND_SINGLE_MARKERS("a * b ~ c\n* d\n~ e\n"),
        CALLOUTS("> [!NOTE]\n> a\n\n> [!tip]  \n\n> [!UNKNOWN]\nb\n\n"),
        SEPARATION_LINES("---\n--- - -\n"),
        TABLES("| a | b |\n| :-- | --: |\n| c | d |\n\n"),
        TABLE_SYNTAX_IN_CODE_BLOCKS("```\n| a | b |\n| --- | --- |\n\n| ;; | ** |\n| --- | --- |\n```\n"),
        TABLE_SYNTAX_IN_ONE_PLAIN_TEXT_BLOCK("| a | ;; |\n| --- | --- |\n\n;;;\n"),
        TABLE_CELLS_IN_ONE_ROW("| a "),
        TABLE_SEPARATOR_CELLS_IN_ONE_ROW("| --- "),
        FORMATTING_CODES("§c&l§ra "),
        MARKERS_IN_INLINE_CODE("*a _b ~c **d ~~e `*f _g ~h **i ~~j %!!% %#%` "),
        MARKERS_IN_PLAIN_TEXT("*a _b ~c **d ;;*e _f ~g **h;; "),
        MARKERS_IN_CODE_BLOCKS("*a _b ~c **d\n```\n*e _f ~g **h\n```\n"),
        MARKERS_IN_TABLE_SYNTAX_INSIDE_ONE_CODE_BLOCK("| *a | _b |\n| --- | --- |\n| ~c | **d |\n\n*e\n"),
        PLAIN_TEXT_MARKERS_IN_INLINE_CODE("`a ;;b` ;;c "),
        LINK_LABELS_THAT_END_IN_INLINE_CODE("[a `b](c) d` "),
        LINK_LABELS_THAT_END_IN_INLINE_CODE_OF_ONE_LABEL("[a `b](c)` `d](e)` "),
        LINK_LABELS_THAT_END_IN_PLAIN_TEXT("[a ;;b](c) d;; "),
        UNDERSCORES_IN_ROWS("_a __b__ c___ "),
        TRIPLE_ASTERISKS("***a** b ***c* d "),
        FONT_PREFIXES_WITH_UNDERSCORES_WITHOUT_SUFFIX("_a %!!b_c%d "),
        FONT_PREFIXES_WITHOUT_END("%!!a_b "),
        FONT_AND_COLOR_PREFIXES_THAT_END_IN_A_SUFFIX("%!!a%!!% %#f00%#% "),
        ALIGNMENT_MARKERS_WITHOUT_END("^^^\na\n|||\nb\n```\n^^^\n|||\n```\n"),
        ALIGNMENT_BLOCKS("^^^\na\n^^^\n|||\nb\n|||\n;;;\n^^^\n|||\n;;;\n"),
        SPACES_BEHIND_OPENING_MARKERS("* a* ` b` [ c](d) #  e\n-  f\n>  g\n"),
        CODE_BLOCKS_WITH_INFO_STRINGS("```java\na\n``` \n```{b}\nc\n```\t\n"),
        CODE_BLOCK_MARKERS_WITH_INFO_STRINGS_WITHOUT_END("```java\na\n"),
        CODE_BLOCK_MARKERS_BEHIND_ONE_THAT_NO_LINE_CLOSES("```\na\n```b\n ```\n```` \n"),
        CODE_BLOCK_MARKERS_IN_ONE_LINE("``` "),
        CODE_BLOCK_MARKERS_BEHIND_FORMATTING_CODES("§c§l§r```a\n§c§l§r```\n§c x§l```\n"),
        FORMATTING_CODES_IN_ONE_LINE_IN_FRONT_OF_CODE_BLOCK_MARKERS("§c``` "),
        PLAIN_TEXT_BLOCKS_WITH_WHITESPACE_BEHIND_THEIR_MARKERS(";;; \na\n;;;\t\n;;;x\n"),
        ALIGNMENT_MARKERS_WITH_WHITESPACE_BEHIND_THEM("^^^ \na\n^^^\t\n|||  \nb\n||| x\n"),
        QUOTES_WITH_EMPTY_LINES_IN_CODE_BLOCKS("> a\n```\nb\n\nc\n```\n\n> d\n;;;\n\n;;;\n\n"),
        FONT_AND_COLOR_MARKERS_THAT_SHARE_PERCENT_SIGNS("%!!a%#f00%!!%#%b %#f00%!!a%c%!!%#%!!%#f00% "),
        PERCENT_SIGNS("%!!%#%!!%#%"),
        FORMATTING_CODES_IN_LINK_LABELS("[a §cb &lc](d) [e §c](f "),
        FORMATTING_CODE_PREFIXES("§§&&§` &&; §§] "),
        DOUBLE_UNDERSCORES("__a__ b__c__d __e f__ ___g___ §c__h§r__ "),
        DOUBLE_UNDERSCORES_WITHOUT_END("__a "),
        FORMATTING_CODES_NEXT_TO_DOUBLE_UNDERSCORES("§c§l§r__a"),
        ESCAPED_PIPES_AT_THE_END_OF_TABLE_ROWS("| a | b \\|\n| --- | --- |\n| c \\|\n\n");

        private final String text;

        RepeatedText(String text) {
            this.text = text;
        }

    }

    /**
     * Texts without a space, made of a text that gets repeated up to the text length.
     */
    private enum LongText {

        IDEOGRAPHS("", "一二三四五六七八九十", "", 3000),
        IDEOGRAPHS_AND_WORDS("", "日本語のMinecraftは「楽しい」です。", "", 3000),
        ONE_LINK("[", "一二三四五六七八九十", "](https://example.invalid)", 3000),
        ONE_QUOTE("> ", "一二三四五六七八九十", "", 3000),
        BOLD_AND_PLAIN_CHARACTERS("", "**字**文", "", 1000),
        // A line can only break in front of the last character
        WORD_WITH_AN_IDEOGRAPH_BEHIND_IT("", "a", "字", 2),
        IDEOGRAPH_WITH_A_WORD_BEHIND_IT("字", "a", "", 2),
        // No line can break inside of these
        CHARACTERS_THAT_MUST_NOT_START_A_LINE("", "。", "", 1),
        CHARACTERS_THAT_MUST_NOT_END_A_LINE("", "「", "", 1);

        private final String start;
        private final String repeatedText;
        private final String end;
        private final int minLines;

        LongText(String start, String repeatedText, String end, int minLines) {
            this.start = start;
            this.repeatedText = repeatedText;
            this.end = end;
            this.minLines = minLines;
        }

    }

}

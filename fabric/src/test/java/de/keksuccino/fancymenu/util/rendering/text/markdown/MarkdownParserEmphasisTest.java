package de.keksuccino.fancymenu.util.rendering.text.markdown;

import de.keksuccino.fancymenu.util.rendering.ui.screen.texteditor.TextEditorMarkdownFormatting;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import java.util.List;

import static de.keksuccino.fancymenu.util.rendering.text.markdown.MarkdownTestRenderer.fragmentContaining;
import static de.keksuccino.fancymenu.util.rendering.text.markdown.MarkdownTestRenderer.joinText;
import static de.keksuccino.fancymenu.util.rendering.text.markdown.MarkdownTestRenderer.parse;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Covers the markers that format the text between them: asterisks and underscores for bold and italic text, tildes for struck through text
 * and pairs of plus signs for underlined text.<br>
 * Asterisks in pairs open and close bold text, so a single asterisk only opens italic text if a later asterisk is left to close it.
 * Underscores work like asterisks, but not inside of a word: "_init_" is the italic and "__init__" the bold word "init", while "my_var_name" stays as it is.
 */
class MarkdownParserEmphasisTest {

    /**
     * The words say how they have to be formatted: they are bold if they contain "bold" or "both", italic if they contain "italic" or "both",
     * struck through if they contain "struck" and underlined if they contain "under". "none" has no format.
     */
    @ParameterizedTest
    @ValueSource(strings = {
            // Asterisks
            "***both*** none", "***both** italic* none", "***both* bold** none", "**bold *both*** none", "*italic **both*** none",
            "***both** italic **both*** none", "***both* bold *both*** none", "none ***both** italic* none ***both* bold** none",
            "**bold *both* bold** none", "*italic **both** italic* none", "**bold***italic* none", "*italic***bold** none",
            "**bold** *italic* ***both*** none", "_italic **both**_ none", "**_both_ bold** none", "***both** italic\nitalic* none",
            // Two underscores
            "__bold__ none", "none __bold__", "__bold bold__ none", "(__bold__) none", "__bold__, none", "__bold__\nnone", "none\n__bold__",
            "__bold _both_ bold__ none", "_italic __both__ italic_ none", "___both___ none", "___both__ italic_ none", "___both_ bold__ none",
            "__bold _both___ none", "_italic __both___ none", "__bold *both* bold__ none", "*italic __both__ italic* none",
            "__bold ~boldstruck~ bold__ none", "**bold __bold__ bold** none", "__bold **bold** bold__ none", "__bold__ _italic_ **bold** *italic* none",
            "§c__bold__§r none", "none §c__bold__ none", "__bold §cbold__ none",
            // One underscore
            "_italic_ none", "none _italic_", "_italic italic_ none", "(_italic_) none", "\"_italic_\" none", "_italic_, none", "none _italic_.",
            "_italic_\nnone", "none\n_italic_", "_italic_ none _italic_", "§c_italic_§r none", "none §c_italic_ none", "_italic §citalic_ none", "none/_italic_/none",
            // Tildes
            "none ~~struck struck~~ none", "~~struck~~ none ~~struck~~", "~struck~ ~~struck~~ ~struck~ none",
            // Plus signs
            "none ++under under++ none", "++under++ none ++under++", "++under\nunder++ none", "&l++under++&r none",
            "**++boldunder++** ++*italicunder*++ ~~++struckunder++~~"
    })
    void markersFormatTheWordsBetweenThem(String text) {
        List<MarkdownTextFragment> fragments = parse(text);

        assertEquals(text.replaceAll("[§&][0-9a-fk-or]", "").replaceAll("[_*~+\n]", ""), joinText(fragments));
        for (MarkdownTextFragment fragment : fragments) {
            String word = fragment.text.replaceAll("[ (),\"./]", "");
            if (word.isEmpty()) continue;
            assertEquals(word.contains("bold") || word.contains("both"), fragment.bold, () -> text + " <" + fragment.text + "> bold");
            assertEquals(word.contains("italic") || word.contains("both"), fragment.italic, () -> text + " <" + fragment.text + "> italic");
            assertEquals(word.contains("struck"), fragment.strikethrough, () -> text + " <" + fragment.text + "> struck");
            assertEquals(word.contains("under"), fragment.underlined, () -> text + " <" + fragment.text + "> underlined");
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {
            // Underscores inside of a word
            "my__var__name", "a__b__c", "a__b__", "__a__b", "one__ two__", "snake_case_name", "config/my_mod/some_file.json", "2_000_000", "my_var and other_var",
            "a_b_c d_e_f", "日本_語_です", "_a_b", "a_b_", "snake§c_case_§rname",
            // Underscores without a partner that can close
            "__open", "__open text", "__open __text", "open__ text__", "a __ b", "__ a __", "__", "a__", "open_ text_", "_open _text", "a _ b _ c", "_ a _",
            "before _ inside_ after", "before_ inside_ after", "_open", "open_", "_", "a_ _b", "_open snake_case rest", "_open a__ b",
            // Rows of underscores that are no markers, and a row that can open but not close the italic text in front of it
            "___", "____", "____bold____", "a___b", "_____", "_open ___text",
            // A pair of asterisks closes no bold text that underscores opened
            "__open text**", "**open text__",
            // Plus signs of names and code, other rows of plus signs and unclosed pairs
            "C++ and C++", "C++, Java and C++.", "Notepad++ is better than Notepad++", "i++; j++;", "++i and ++j", "a ++ b ++ c", "x++ ++y",
            "+single+", "+++triple+++", "++++quadruple++++", "++never closed", "never opened++"
    })
    void charactersThatAreNoMarkersStayText(String text) {
        List<MarkdownTextFragment> fragments = parse(text);

        assertEquals(text.replaceAll("§.", ""), joinText(fragments));
        for (MarkdownTextFragment fragment : fragments) {
            assertFalse(fragment.bold || fragment.italic || fragment.underlined, () -> text + " <" + fragment.text + ">");
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"5 * 3 is **fifteen** and more", "*.png and **bold** and more", "a * b **c** d **e** and more", "**bold** a * b **bold** and more"})
    void singleAsteriskWithOnlyBoldTextBehindItOpensNoItalicText(String text) {
        List<MarkdownTextFragment> fragments = parse(text);

        for (MarkdownTextFragment fragment : fragments) assertFalse(fragment.italic);
        assertEquals(text.replace("**", ""), joinText(fragments));
        assertFalse(fragmentContaining(fragments, "more").bold);
    }

    @Test
    void singleAsteriskInsideBoldTextOpensNoItalicTextThatOutlivesTheBoldText() {
        List<MarkdownTextFragment> fragments = parse("**bold *text** and more");

        for (MarkdownTextFragment fragment : fragments) assertFalse(fragment.italic);
        assertTrue(fragmentContaining(fragments, "bold").bold);
        assertTrue(fragmentContaining(fragments, "*text").bold);
        assertFalse(fragmentContaining(fragments, "more").bold);
        assertEquals("bold *text and more", joinText(fragments));
    }

    @Test
    void thirdAsteriskOfARowStaysTextWithoutASingleAsteriskToCloseItalicText() {
        List<MarkdownTextFragment> fragments = parse("***bold** and more");

        for (MarkdownTextFragment fragment : fragments) assertFalse(fragment.italic);
        assertTrue(fragmentContaining(fragments, "bold").bold);
        assertFalse(fragmentContaining(fragments, "more").bold);
        assertEquals("*bold and more", joinText(fragments));
    }

    @Test
    void pairOfAsterisksThatOpensNoBoldTextClosesItalicTextWithItsSecondAsterisk() {
        List<MarkdownTextFragment> fragments = parse("*italic **rest");

        assertTrue(fragmentContaining(fragments, "italic").italic);
        assertFalse(fragmentContaining(fragments, "rest").italic);
        assertEquals("italic *rest", joinText(fragments));
    }

    @Test
    void italicTextsNextToEachOtherAndSingleAsterisksWithoutPartnerStillWork() {
        List<MarkdownTextFragment> fragments = parse("*one* and *two* and * three");

        assertTrue(fragmentContaining(fragments, "one").italic);
        assertTrue(fragmentContaining(fragments, "two").italic);
        assertFalse(fragmentContaining(fragments, "three").italic);
        assertEquals("one and two and * three", joinText(fragments));
    }

    @Test
    void asterisksInsideOfWordsStillOpenAndCloseItalicAndBoldText() {
        List<MarkdownTextFragment> italic = parse("snake*case*name");
        List<MarkdownTextFragment> bold = parse("snake**case**name");

        assertEquals("snakecasename", joinText(italic));
        assertTrue(fragmentContaining(italic, "case").italic);
        assertFalse(fragmentContaining(italic, "snake").italic);
        assertFalse(fragmentContaining(italic, "name").italic);
        assertEquals("snakecasename", joinText(bold));
        assertTrue(fragmentContaining(bold, "case").bold);
        assertFalse(fragmentContaining(bold, "snake").bold);
        assertFalse(fragmentContaining(bold, "name").bold);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "snake_case and [link](https://example.invalid/some_page) and more",
            "2 * 3 and [link](https://example.invalid/*) and more",
            "about ~5 and [link](https://example.invalid/~user) and more",
            "about ~~5 and [link](https://example.invalid/~~user) and more",
            "**open and [link](https://example.invalid/**) and more",
            "__open and [link](https://example.invalid/__page__) and more",
            "snake_case and [click](click:some_event) and more",
            "snake_case\n![alternative text](some_image.png)\nand more",
            "snake_case\n![alternative_text](image.png)\nand more",
            "snake_case\n[![alternative_text](some_image.png)](https://example.invalid/some_page)\nand more"
    })
    void markerInsideALinkTargetOrAnImageLineClosesNothing(String text) {
        List<MarkdownTextFragment> fragments = parse(text);

        for (MarkdownTextFragment fragment : fragments) {
            assertFalse(fragment.bold);
            assertFalse(fragment.italic);
            assertFalse(fragment.strikethrough);
        }
        assertTrue(joinText(fragments).endsWith("and more"));
        // The text in front of the link or image keeps its marker
        int textEnd = text.length();
        for (char linkOrLineStart : new char[] {'[', '!', '\n'}) {
            int index = text.indexOf(linkOrLineStart);
            if ((index != -1) && (index < textEnd)) textEnd = index;
        }
        assertTrue(joinText(fragments).startsWith(text.substring(0, textEnd)));
    }

    @Test
    void markerBehindALinkStillCloses() {
        List<MarkdownTextFragment> fragments = parse("_italic [link](https://example.invalid/some_page) italic_ and more");

        assertTrue(fragmentContaining(fragments, "italic").italic);
        assertTrue(fragmentContaining(fragments, "link").italic);
        assertEquals("https://example.invalid/some_page", fragmentContaining(fragments, "link").hyperlink.link);
        assertFalse(fragmentContaining(fragments, "more").italic);
        assertEquals("italic link italic and more", joinText(fragments));
    }

    @Test
    void markerInTextThatOnlyLooksLikeALinkTargetStaysAMarker() {
        // No link can end at a closing square bracket that is escaped, so this is no target
        List<MarkdownTextFragment> fragments = parse("_italic \\](some_text) italic_ and more");

        assertFalse(fragmentContaining(fragments, "more").italic);
        assertTrue(fragmentContaining(fragments, "italic").italic);
    }

    @Test
    void boldTextCanHoldALinkAndCode() {
        List<MarkdownTextFragment> fragments = parse("__bold [label](target) and `code`__ rest");

        assertEquals("bold label and code rest", joinText(fragments));
        assertTrue(fragmentContaining(fragments, "label").bold);
        assertNotNull(fragmentContaining(fragments, "label").hyperlink);
        assertTrue(fragmentContaining(fragments, "code").bold);
        assertFalse(fragmentContaining(fragments, "rest").bold);
    }

    @Test
    void underscoresInsideOfAWordCloseNoItalicText() {
        List<MarkdownTextFragment> snakeCase = parse("_italic snake_case italic_ rest");
        List<MarkdownTextFragment> row = parse("_start a__b end_ rest");

        assertEquals("italic snake_case italic rest", joinText(snakeCase));
        assertTrue(fragmentContaining(snakeCase, "snake_case").italic);
        assertTrue(snakeCase.get(snakeCase.size() - 2).italic);
        assertFalse(fragmentContaining(snakeCase, "rest").italic);
        assertEquals("start a__b end rest", joinText(row));
        assertTrue(fragmentContaining(row, "a__b").italic);
        assertTrue(fragmentContaining(row, "end").italic);
        assertFalse(fragmentContaining(row, "rest").italic);
    }

    @Test
    void italicWordNextToWordsWithUnderscores() {
        List<MarkdownTextFragment> fragments = parse("set max_stack_size in _your_ config/my_mod/some_file.json to 2_000_000");

        assertEquals("set max_stack_size in your config/my_mod/some_file.json to 2_000_000", joinText(fragments));
        for (MarkdownTextFragment fragment : fragments) {
            assertEquals(fragment.text.trim().equals("your"), fragment.italic, () -> "<" + fragment.text + ">");
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"@text@", "before @two words@ after", "@first\nsecond@", "@a@ plain @b@", "**@bold@**", "# @headline@\n- @item@", "| @cell@ | b |\n| --- | --- |"})
    void doubleTildesParseExactlyLikeSingleTildes(String template) {
        // Every @ of the template is one strikethrough marker
        List<MarkdownTextFragment> doubleMarkers = parse(template.replace("@", "~~"));
        List<MarkdownTextFragment> singleMarkers = parse(template.replace("@", "~"));

        assertSameFragments(singleMarkers, doubleMarkers);
    }

    @Test
    void singleTildeInsideDoubleTildesStaysText() {
        List<MarkdownTextFragment> fragments = parse("~~a ~ b~~ c");

        assertTrue(fragmentContaining(fragments, "a").strikethrough);
        assertTrue(fragmentContaining(fragments, "~").strikethrough);
        assertTrue(fragmentContaining(fragments, "b").strikethrough);
        assertFalse(fragmentContaining(fragments, "c").strikethrough);
        assertEquals("a ~ b c", joinText(fragments));
    }

    @Test
    void singleTildeStillClosesAtTheFirstTildeOfADoubleTilde() {
        List<MarkdownTextFragment> fragments = parse("~struck~~ plain");

        assertTrue(fragmentContaining(fragments, "struck").strikethrough);
        assertFalse(fragmentContaining(fragments, "plain").strikethrough);
    }

    @Test
    void doubleTildesKeepTheOtherFormattingOfTheirText() {
        List<MarkdownTextFragment> fragments = parse("**~~[link](https://example.invalid)~~**");
        MarkdownTextFragment link = fragmentContaining(fragments, "link");

        assertTrue(link.strikethrough);
        assertTrue(link.bold);
        assertNotNull(link.hyperlink);
        assertEquals("link", joinText(fragments));
    }

    @Test
    void underlineCanStartAndEndInsideOfAWord() {
        List<MarkdownTextFragment> latin = parse("un++der++line");
        List<MarkdownTextFragment> chinese = parse("这是++重要++的句子");

        assertTrue(fragmentContaining(latin, "der").underlined);
        assertFalse(fragmentContaining(latin, "un").underlined);
        assertFalse(fragmentContaining(latin, "line").underlined);
        assertEquals("underline", joinText(latin));
        assertTrue(fragmentContaining(chinese, "重要").underlined);
        assertFalse(fragmentContaining(chinese, "这是").underlined);
        assertEquals("这是重要的句子", joinText(chinese));
    }

    @ParameterizedTest
    @ValueSource(strings = {"C++ is [cool]", "un[der]line", "[two words]", "这是[重要]的", "keep [this]!", "a [(note)] b"})
    void textTheUnderlineShortcutFormatsGetsUnderlined(String template) {
        // The brackets of the template are the selection of the shortcut
        int start = template.indexOf('[');
        int end = template.indexOf(']') - 1;
        String selected = template.substring(start + 1, end + 1);
        TextEditorMarkdownFormatting.Edit edit = TextEditorMarkdownFormatting.apply(TextEditorMarkdownFormatting.Shortcut.UNDERLINE, template.replace("[", "").replace("]", ""), start, end);
        assertNotNull(edit);

        List<MarkdownTextFragment> fragments = parse(edit.text());

        StringBuilder underlined = new StringBuilder();
        for (MarkdownTextFragment fragment : fragments) {
            if (fragment.underlined) underlined.append(fragment.text);
        }
        assertEquals(selected, underlined.toString().trim());
        assertEquals(template.replace("[", "").replace("]", ""), joinText(fragments));
    }

    private static void assertSameFragments(List<MarkdownTextFragment> expected, List<MarkdownTextFragment> actual) {
        assertEquals(expected.size(), actual.size());
        for (int i = 0; i < expected.size(); i++) {
            MarkdownTextFragment expectedFragment = expected.get(i);
            MarkdownTextFragment actualFragment = actual.get(i);
            assertEquals(expectedFragment.text, actualFragment.text);
            assertEquals(expectedFragment.strikethrough, actualFragment.strikethrough);
            assertEquals(expectedFragment.bold, actualFragment.bold);
            assertEquals(expectedFragment.headlineType, actualFragment.headlineType);
            assertEquals(expectedFragment.bulletListLevel, actualFragment.bulletListLevel);
            assertEquals(expectedFragment.naturalLineBreakAfter, actualFragment.naturalLineBreakAfter);
            assertEquals(expectedFragment.endOfWord, actualFragment.endOfWord);
            assertEquals(expectedFragment.unscaledTextWidth, actualFragment.unscaledTextWidth);
            assertEquals(expectedFragment.isTable(), actualFragment.isTable());
            if (expectedFragment.isTable()) {
                List<MarkdownTextFragment> expectedCell = expectedFragment.tableContext.rows.get(0).cells.get(0).fragments;
                assertSameFragments(expectedCell, actualFragment.tableContext.rows.get(0).cells.get(0).fragments);
                assertTrue(fragmentContaining(expectedCell, "cell").strikethrough);
            }
        }
    }

}

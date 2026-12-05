package de.keksuccino.fancymenu.util.rendering.text.markdown;

import de.keksuccino.fancymenu.util.rendering.text.markdown.MarkdownTextFragment.ListItemMarker;
import de.keksuccino.fancymenu.util.rendering.text.markdown.style.MarkdownLook;
import de.keksuccino.fancymenu.util.rendering.text.markdown.style.MarkdownNumberAlignment;
import de.keksuccino.fancymenu.util.rendering.text.markdown.style.MarkdownRemovedMarkerMode;
import de.keksuccino.fancymenu.util.rendering.text.markdown.style.MarkdownStyle;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import java.util.List;
import java.util.stream.Stream;

import static de.keksuccino.fancymenu.util.rendering.text.markdown.MarkdownTestRenderer.fragmentContaining;
import static de.keksuccino.fancymenu.util.rendering.text.markdown.MarkdownTestRenderer.joinText;
import static de.keksuccino.fancymenu.util.rendering.text.markdown.MarkdownTestRenderer.parse;
import static de.keksuccino.fancymenu.util.rendering.text.markdown.MarkdownTestRenderer.parserRenderer;
import static de.keksuccino.fancymenu.util.rendering.text.markdown.MarkdownTestRenderer.tableFragment;
import static de.keksuccino.fancymenu.util.rendering.text.markdown.MarkdownTestRenderer.texts;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Covers bullet lists with all their markers, numbered lists, and the markers and numbers the renderer draws in front of their items.<br>
 * Items with "+", "*" and "~" need the extended bullet list markers of the renderer, and numbered items its numbered lists.
 */
class MarkdownListTest {

    @Test
    void everyBulletCharacterStartsAnItemWithItsOwnMarker() {
        List<MarkdownTextFragment> fragments = parseWithEveryList("- dash\n+ plus\n* asterisk\n~ tilde");

        assertEquals(List.of("dash", "plus", "asterisk", "tilde"), texts(fragments));
        assertItem(fragments.get(0), 1, ListItemMarker.DASH);
        assertItem(fragments.get(1), 1, ListItemMarker.PLUS);
        assertItem(fragments.get(2), 1, ListItemMarker.ASTERISK);
        assertItem(fragments.get(3), 1, ListItemMarker.TILDE);
    }

    @Test
    void markersOfTheListsThatAreSwitchedOffStayText() {
        List<MarkdownTextFragment> fragments = parse("- dash\n+ plus\n1 * 2\n~ tilde\n1. first\n2) second");

        assertItem(fragmentContaining(fragments, "dash"), 1, ListItemMarker.DASH);
        assertEquals("dash+ plus1 * 2~ tilde1. first2) second", joinText(fragments));
        for (MarkdownTextFragment fragment : fragments.subList(1, fragments.size())) assertNoItem(fragment);
    }

    @Test
    void itemsNestByTheirIndentUpToTheTenthLevel() {
        List<MarkdownTextFragment> fragments = parseWithEveryList("+ one\n  * two\n    ~ three\n   - odd\n" + " ".repeat(18) + "+ ten\n" + " ".repeat(20) + "+ eleven");

        assertItem(fragmentContaining(fragments, "one"), 1, ListItemMarker.PLUS);
        assertItem(fragmentContaining(fragments, "two"), 2, ListItemMarker.ASTERISK);
        assertItem(fragmentContaining(fragments, "three"), 3, ListItemMarker.TILDE);
        assertItem(fragmentContaining(fragments, "odd"), 2, ListItemMarker.DASH);
        assertItem(fragmentContaining(fragments, "ten"), 10, ListItemMarker.PLUS);
        assertNoItem(fragmentContaining(fragments, "eleven"));
    }

    @Test
    void numberedAndBulletItemsNestAndMixByTheirIndent() {
        List<MarkdownTextFragment> fragments = parseWithEveryList("- bullet\n  1. nested\n    + deeper\n      2) deepest\n3. back\n" + " ".repeat(18) + "4. ten\n" + " ".repeat(20) + "5. eleven");

        assertItem(fragmentContaining(fragments, "bullet"), 1, ListItemMarker.DASH);
        assertNull(fragmentContaining(fragments, "bullet").listItemNumber);
        assertNumberedItem(fragmentContaining(fragments, "nested"), 2, "1.");
        assertItem(fragmentContaining(fragments, "deeper"), 3, ListItemMarker.PLUS);
        assertNumberedItem(fragmentContaining(fragments, "deepest"), 4, "2)");
        assertNumberedItem(fragmentContaining(fragments, "back"), 1, "3.");
        assertNumberedItem(fragmentContaining(fragments, "ten"), 10, "4.");
        assertNoItem(fragmentContaining(fragments, "eleven"));
    }

    @Test
    void numberWithDotOrBracketStartsANumberedItemAndStaysAsItGotTyped() {
        List<MarkdownTextFragment> fragments = parseWithEveryList("1. first\n2) second\n10. tenth\n007) seventh\n123456789. long\n5. a\n5. b\n0. c");

        assertEquals(List.of("first", "second", "tenth", "seventh", "long", "a", "b", "c"), texts(fragments));
        assertNumberedItem(fragments.get(0), 1, "1.");
        assertNumberedItem(fragments.get(1), 1, "2)");
        assertNumberedItem(fragments.get(2), 1, "10.");
        assertNumberedItem(fragments.get(3), 1, "007)");
        assertNumberedItem(fragments.get(4), 1, "123456789.");
        assertEquals(List.of("5.", "5.", "0."), fragments.subList(5, 8).stream().map(fragment -> fragment.listItemNumber).toList());
    }

    @Test
    void allFragmentsOfTheLineOfAnItemHaveItsMarker() {
        List<MarkdownTextFragment> fragments = parseWithEveryList("+ one **two** three\nfour\n12. five *six* seven\neight");

        for (String word : List.of("one", "two", "three")) {
            assertEquals(ListItemMarker.PLUS, fragmentContaining(fragments, word).listItemMarker);
            assertEquals(1, fragmentContaining(fragments, word).bulletListLevel);
        }
        for (String word : List.of("five", "six", "seven")) {
            assertEquals(ListItemMarker.NUMBER, fragmentContaining(fragments, word).listItemMarker);
            assertEquals("12.", fragmentContaining(fragments, word).listItemNumber);
            assertEquals(1, fragmentContaining(fragments, word).bulletListLevel);
        }
        assertTrue(fragmentContaining(fragments, "one").bulletListItemStart);
        assertFalse(fragmentContaining(fragments, "two").bulletListItemStart);
        assertTrue(fragmentContaining(fragments, "five").bulletListItemStart);
        assertFalse(fragmentContaining(fragments, "seven").bulletListItemStart);
        assertNoItem(fragmentContaining(fragments, "four"));
        assertNoItem(fragmentContaining(fragments, "eight"));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            // Bullet characters without a space behind them or outside of the line start
            "*italic*", "**bold**", "~struck~", "~~struck~~", "+text", "*", "+", "~", "text + more", "text * more", "\\+ escaped", "\\* escaped", "\\~ escaped",
            // Numbers without a dot or bracket and a space behind them, or outside of the line start
            "1.text", "1 . text", "1.", "1)", "1", "a1. text", "text 1. more", "1234567890. text", "1: text", "1] text", "١. text", "1\\. text", "\\1. text"
    })
    void markerWithoutASpaceBehindItOrOutsideTheLineStartIsNoItem(String text) {
        for (MarkdownTextFragment fragment : parseWithEveryList(text)) assertNoItem(fragment);
    }

    @Test
    void asteriskAndTildeItemsWinOverItalicAndStruckTextOnlyWhileTheyAreSwitchedOn() {
        List<MarkdownTextFragment> on = parseWithEveryList("* item *italic*\n~ other ~struck~");
        List<MarkdownTextFragment> off = parse("* item *italic*\n~ other ~struck~");

        assertItem(fragmentContaining(on, "item"), 1, ListItemMarker.ASTERISK);
        assertFalse(fragmentContaining(on, "item").italic);
        assertTrue(fragmentContaining(on, "italic").italic);
        assertItem(fragmentContaining(on, "other"), 1, ListItemMarker.TILDE);
        assertFalse(fragmentContaining(on, "other").strikethrough);
        assertTrue(fragmentContaining(on, "struck").strikethrough);
        assertEquals("item italicother struck", joinText(on));
        assertNoItem(fragmentContaining(off, "item"));
        assertTrue(fragmentContaining(off, "item").italic);
        assertFalse(fragmentContaining(off, "italic").italic);
        assertTrue(fragmentContaining(off, "other").strikethrough);
        assertFalse(fragmentContaining(off, "struck").strikethrough);
    }

    @Test
    void formatsStillWorkInsideAndNextToItems() {
        List<MarkdownTextFragment> fragments = parseWithEveryList("*italic* text\n* **bold** and *italic*\n~ ~~struck~~\n~struck~\n+ ++under++ text");

        assertTrue(fragments.get(1).italic);
        assertEquals(0, fragments.get(1).bulletListLevel);
        assertTrue(fragmentContaining(fragments, "bold").bold);
        assertEquals(ListItemMarker.ASTERISK, fragmentContaining(fragments, "bold").listItemMarker);
        MarkdownTextFragment struckItem = fragments.stream().filter(fragment -> fragment.listItemMarker == ListItemMarker.TILDE).filter(fragment -> fragment.text.equals("struck")).findFirst().orElseThrow();
        assertTrue(struckItem.strikethrough);
        MarkdownTextFragment struck = fragments.stream().filter(fragment -> fragment.text.equals("struck")).reduce((first, second) -> second).orElseThrow();
        assertTrue(struck.strikethrough);
        assertEquals(ListItemMarker.NONE, struck.listItemMarker);
        MarkdownTextFragment under = fragmentContaining(fragments, "under");
        assertEquals(ListItemMarker.PLUS, under.listItemMarker);
        assertTrue(under.underlined);
        assertFalse(fragments.get(fragments.size() - 1).underlined);
    }

    @ParameterizedTest
    @ValueSource(strings = {"2 * 3 is six\n* first\n* second", "about ~5 or so\n~ first\n  ~ second", "2 * 3 is six\n  * first\n    * second\nlast", "2 * 3 is six\n§c* first\n§c* second", "about ~5 or so\n&a~ first\n&a~ second"})
    void markerOfAnItemClosesNoFormatThatAMarkerInFrontOfItWouldOpen(String text) {
        List<MarkdownTextFragment> fragments = parseWithEveryList(text);

        for (MarkdownTextFragment fragment : fragments) {
            assertFalse(fragment.italic);
            assertFalse(fragment.strikethrough);
        }
        assertTrue(fragmentContaining(fragments, "first").bulletListItemStart);
        assertTrue(fragmentContaining(fragments, "second").bulletListItemStart);
        assertTrue(joinText(fragments).startsWith(text.substring(0, text.indexOf('\n'))));
    }

    @Test
    void markerThatIsNoItemStillClosesAFormat() {
        // An asterisk at the line start while extended markers are off, and markers without a space behind them while they are on
        List<MarkdownTextFragment> off = parse("2 * 3 is six\n* rest");
        List<MarkdownTextFragment> on = parseWithEveryList("2 * 3 is six\n*rest and ~struck\n~rest");

        assertTrue(fragmentContaining(off, "six").italic);
        assertFalse(fragmentContaining(off, "rest").italic);
        assertEquals(0, fragmentContaining(off, "rest").bulletListLevel);
        assertTrue(fragmentContaining(on, "six").italic);
        assertFalse(fragmentContaining(on, "rest").italic);
        assertTrue(fragmentContaining(on, "struck").strikethrough);
    }

    @Test
    void itemsWorkInsideTableCells() {
        MarkdownTextFragment.TableRow row = tableFragment(parseWithEveryList("| + added | ~ changed | 1. first | 2) second |\n| --- | --- | --- | --- |"), 0).tableContext.rows.get(0);

        assertItem(fragmentContaining(row.cells.get(0).fragments, "added"), 1, ListItemMarker.PLUS);
        assertItem(fragmentContaining(row.cells.get(1).fragments, "changed"), 1, ListItemMarker.TILDE);
        assertNumberedItem(fragmentContaining(row.cells.get(2).fragments, "first"), 1, "1.");
        assertNumberedItem(fragmentContaining(row.cells.get(3).fragments, "second"), 1, "2)");
    }

    @ParameterizedTest
    @EnumSource(MarkdownLook.class)
    void markerFollowsTheCharacterAnItemStartsWithInEveryLook(MarkdownLook look) {
        MarkdownTestRenderer renderer = renderer("+ added\n- removed\n  - nested\n~ changed\n* highlight", look);
        MarkdownStyle style = renderer.getStyle();

        assertMarker(renderer, "added", style.listPlusMarkerShape.get(), style.listPlusMarkerColor);
        assertMarker(renderer, "removed", style.listMinusMarkerShape.get(), style.listMinusMarkerColor);
        assertMarker(renderer, "changed", style.listTildeMarkerShape.get(), style.listTildeMarkerColor);
        assertMarker(renderer, "highlight", style.listAsteriskMarkerShape.get(), style.listAsteriskMarkerColor);
        // Items of a list inside of a list item always have the marker of their level
        assertMarker(renderer, "nested", style.listLevel(2).markerShape.get(), style.listLevel(2).markerColor);
        // Deeper levels share the options of the third one
        assertSame(style.listLevel(3), style.listLevel(4));
        assertSame(style.listLevel(3), style.listLevel(10));
    }

    @Test
    void listOfDashItemsWithoutPlusItemsStaysANormalList() {
        MarkdownTestRenderer renderer = renderer("- one\n- two\n  - nested\n~ changed\n* highlight", MarkdownLook.PIXEL);
        MarkdownStyle style = renderer.getStyle();

        assertFalse(isRemovedItem(renderer, "one"));
        assertMarker(renderer, "one", style.listLevel(1).markerShape.get(), style.listLevel(1).markerColor);
        assertMarker(renderer, "two", style.listLevel(1).markerShape.get(), style.listLevel(1).markerColor);
        assertMarker(renderer, "nested", style.listLevel(2).markerShape.get(), style.listLevel(2).markerColor);
    }

    /**
     * @return The text, the items that are removed items because their list has "+" items, and the items that are no removed items.
     */
    static Stream<Arguments> listsWithAndWithoutPlusItems() {
        return Stream.of(
                // Only the list of an item counts, whatever the lists around it have
                Arguments.of("## Added\n- plain\n- list\n\n### Patch notes\n+ added\n- removed\n\ntext\n\n- last", List.of("removed"), List.of("plain", "list", "last")),
                Arguments.of("- first\n+ added\n- last", List.of("first", "last"), List.of()),
                Arguments.of("- first\n- text with a + in it\n- last", List.of(), List.of("first", "last")),
                Arguments.of("- **bold** first [link](https://example.com) item\n+ *added*", List.of("first"), List.of()),
                // Blank lines stay inside of a list, anything else between two items makes them two lists
                Arguments.of("- first\n\n\n+ added\n   \n- last\n\n", List.of("first", "last"), List.of()),
                Arguments.of("- first\ntext\n+ added", List.of(), List.of("first")),
                Arguments.of("- first\n\ntext\n\n+ added", List.of(), List.of("first")),
                Arguments.of("- first\n# Headline\n+ added", List.of(), List.of("first")),
                Arguments.of("- first\n\n## Headline\n\n+ added", List.of(), List.of("first")),
                Arguments.of("- first\n---\n+ added", List.of(), List.of("first")),
                Arguments.of("- first\n| a | b |\n| --- | --- |\n| 1 | 2 |\n+ added", List.of(), List.of("first")),
                Arguments.of("- first\n```\ncode\n```\n+ added", List.of(), List.of("first")),
                Arguments.of("+ added\ntext\n- first", List.of(), List.of("first")),
                // Items that continue a quote are no part of the list behind the quote, which a blank line ends
                Arguments.of("- first\n> quote\n+ added", List.of(), List.of("first")),
                Arguments.of("> quote\n- inside\n\n+ added\n- removed", List.of("removed"), List.of("inside")),
                // Plus items of every level count for their list, and nested items stay neutral
                Arguments.of("- first\n  + deeper plus\n\ntext\n\n+ added\n  - nested\n- removed", List.of("first", "removed"), List.of("nested"))
        );
    }

    @ParameterizedTest
    @MethodSource("listsWithAndWithoutPlusItems")
    void dashItemsAreRemovedItemsInListsWithPlusItems(String text, List<String> removedItems, List<String> normalItems) {
        MarkdownTestRenderer renderer = renderer(text, MarkdownLook.PIXEL);
        MarkdownStyle style = renderer.getStyle();

        for (String item : removedItems) {
            assertTrue(isRemovedItem(renderer, item), item);
            assertMarker(renderer, item, style.listMinusMarkerShape.get(), style.listMinusMarkerColor);
        }
        for (String item : normalItems) assertFalse(isRemovedItem(renderer, item), item);
    }

    @Test
    void itemsWithNumbersAndOtherMarkersArePartOfTheList() {
        MarkdownTestRenderer renderer = renderer("- first\n1. numbered\n~ changed\n* highlight\n  - nested\n+ added\n2) numbered too\n- last", MarkdownLook.PIXEL);
        renderer.setNumberedListsEnabled(true);
        renderer.tick();

        assertTrue(isRemovedItem(renderer, "first"));
        assertTrue(isRemovedItem(renderer, "last"));
        assertFalse(isRemovedItem(renderer, "nested"));
        assertFalse(isRemovedItem(renderer, "numbered"));

        // Without numbered lists, a line with a number is text, which ends the list in front of it
        renderer.setNumberedListsEnabled(false);
        renderer.tick();

        assertFalse(isRemovedItem(renderer, "first"));
        assertFalse(isRemovedItem(renderer, "last"));
    }

    @Test
    void modeCanSwitchTheRemovedMarkerOffOrKeepItOn() {
        MarkdownTestRenderer renderer = renderer("- one\n  - nested", MarkdownLook.PIXEL);

        renderer.getStyle().listMinusMarkerMode.set(MarkdownRemovedMarkerMode.ALWAYS);
        assertTrue(isRemovedItem(renderer, "one"));
        assertFalse(isRemovedItem(renderer, "nested"));

        renderer.setText("+ added\n- removed");
        renderer.getStyle().listMinusMarkerMode.set(MarkdownRemovedMarkerMode.NEVER);
        renderer.tick();
        assertFalse(isRemovedItem(renderer, "removed"));
        // The mode is no part of the layout or the text
        assertEquals(2, renderer.parses);
        assertEquals(2, renderer.layouts);
    }

    @Test
    void markerOfAnItemInsideAQuoteStaysNextToTheTextOfTheItem() {
        // A quote goes on over the lines behind it until a blank line ends it, so the second line is a list item of the quote
        MarkdownTestRenderer renderer = new MarkdownTestRenderer("- plain\n\n> quote\n- quoted", 400);
        renderer.setX(30).setY(50);
        renderer.tick();
        MarkdownTextFragment plain = renderer.fragmentContaining("plain");
        MarkdownTextFragment quoted = renderer.fragmentContaining("quoted");

        assertEquals(plain.getTextX() + renderer.getQuoteIndent(), quoted.getTextX());
        assertEquals(plain.getTextX() - MarkdownListMarkerPainter.getMarkerX(plain), quoted.getTextX() - MarkdownListMarkerPainter.getMarkerX(quoted));
    }

    @Test
    void markerScalesWithTheTextOfItsItem() {
        MarkdownTextFragment normal = renderer("- item", MarkdownLook.PIXEL).fragmentContaining("item");
        MarkdownTestRenderer scaledRenderer = renderer("- item", MarkdownLook.PIXEL);
        scaledRenderer.setTextBaseScale(2.0F);
        scaledRenderer.tick();
        MarkdownTextFragment scaled = scaledRenderer.fragmentContaining("item");

        assertEquals((normal.getTextX() - normal.x) * 2, scaled.getTextX() - scaled.x);
        assertEquals((MarkdownListMarkerPainter.getMarkerX(normal) - normal.x) * 2, MarkdownListMarkerPainter.getMarkerX(scaled) - scaled.x);
        assertEquals((MarkdownListMarkerPainter.getMarkerY(normal) - normal.getTextY()) * 2, MarkdownListMarkerPainter.getMarkerY(scaled) - scaled.getTextY());
    }

    @Test
    void indentOfTheRendererSetterKeepsTheClassicOffsetOfTheText() {
        MarkdownTestRenderer renderer = new MarkdownTestRenderer("- one\n  - two\n    - three\n      - four", 400);
        renderer.setBulletListIndent(12);
        renderer.tick();

        for (int level = 1; level <= 4; level++) {
            MarkdownTextFragment item = renderer.lines.get(level - 1).fragments.get(0);
            assertEquals(item.x + (12 * level) + 5, item.getTextX());
            assertEquals(item.x + (12 * level) - 5, MarkdownListMarkerPainter.getMarkerX(item));
        }
    }

    @ParameterizedTest
    @EnumSource(MarkdownLook.class)
    void numberStandsRightAlignedInFrontOfItsItemInEveryLook(MarkdownLook look) {
        MarkdownTestRenderer renderer = renderer("1. one\n2. two\n10. ten\n  7) nested\n- bullet\ntext", look);
        float gap = renderer.getStyle().listNumberGap.get();

        float textX = line(renderer, "one").fragments.get(0).getTextX();
        for (String item : new String[] {"one", "two", "ten"}) {
            MarkdownTextLine line = line(renderer, item);
            MarkdownTextFragment first = line.fragments.get(0);
            assertNotNull(line.listNumber);
            assertEquals(first.listItemNumber, line.listNumber.getString());
            assertEquals(first.listItemNumber.length() * 6, line.listNumberWidth);
            // The texts of all items of a level start below each other, and their numbers end below each other
            assertEquals(textX, first.getTextX());
            assertEquals(textX - gap, MarkdownListMarkerPainter.getNumberX(line) + line.listNumberWidth);
            // Short numbers have room in front of their item
            if (first.listItemNumber.length() == 2) assertTrue(MarkdownListMarkerPainter.getNumberX(line) >= renderer.getStyle().padding.get(), "number starts in front of the text area");
        }
        assertEquals("7)", line(renderer, "nested").listNumber.getString());
        assertNull(line(renderer, "bullet").listNumber);
        assertNull(line(renderer, "text").listNumber);
    }

    @Test
    void leftAlignedNumbersStartWhereTheMarkersOfTheirLevelStart() {
        MarkdownTestRenderer renderer = renderer("1. one\n10. ten\n- bullet", MarkdownLook.PIXEL);
        renderer.getStyle().listNumberAlignment.set(MarkdownNumberAlignment.LEFT);

        assertEquals(MarkdownListMarkerPainter.getMarkerX(line(renderer, "bullet").fragments.get(0)), MarkdownListMarkerPainter.getNumberX(line(renderer, "one")));
        assertEquals(MarkdownListMarkerPainter.getNumberX(line(renderer, "one")), MarkdownListMarkerPainter.getNumberX(line(renderer, "ten")));
    }

    @Test
    void wrappedLinesOfANumberedItemKeepItsIndentButGetNoNumber() {
        MarkdownTestRenderer renderer = new MarkdownTestRenderer("1. one two three four five six seven", 100);
        renderer.setNumberedListsEnabled(true);
        renderer.tick();

        assertTrue(renderer.lines.size() > 1);
        float textX = renderer.lines.get(0).fragments.get(0).getTextX();
        assertNotNull(renderer.lines.get(0).listNumber);
        for (int i = 1; i < renderer.lines.size(); i++) {
            assertNull(renderer.lines.get(i).listNumber);
            assertEquals(textX, renderer.lines.get(i).fragments.get(0).getTextX());
        }
    }

    private static List<MarkdownTextFragment> parseWithEveryList(String text) {
        return parse(parserRenderer().setExtendedBulletListMarkersEnabled(true).setNumberedListsEnabled(true), text);
    }

    private static void assertItem(MarkdownTextFragment itemStart, int level, ListItemMarker marker) {
        assertEquals(level, itemStart.bulletListLevel);
        assertTrue(itemStart.bulletListItemStart);
        assertEquals(marker, itemStart.listItemMarker);
    }

    private static void assertNumberedItem(MarkdownTextFragment itemStart, int level, String number) {
        assertItem(itemStart, level, ListItemMarker.NUMBER);
        assertEquals(number, itemStart.listItemNumber);
    }

    private static void assertNoItem(MarkdownTextFragment fragment) {
        assertEquals(0, fragment.bulletListLevel, fragment.text);
        assertFalse(fragment.bulletListItemStart, fragment.text);
        assertEquals(ListItemMarker.NONE, fragment.listItemMarker, fragment.text);
        assertNull(fragment.listItemNumber, fragment.text);
    }

    private static void assertMarker(MarkdownTestRenderer renderer, String text, Object shape, Object color) {
        MarkdownTextFragment item = line(renderer, text).fragments.get(0);
        assertSame(shape, MarkdownListMarkerPainter.getMarkerShape(item), text);
        assertSame(color, MarkdownListMarkerPainter.getMarkerColor(item), text);
    }

    private static boolean isRemovedItem(MarkdownTestRenderer renderer, String text) {
        return MarkdownListMarkerPainter.isRemovedItem(line(renderer, text).fragments.get(0));
    }

    private static MarkdownTextLine line(MarkdownTestRenderer renderer, String text) {
        return renderer.fragmentContaining(text).parentLine;
    }

    /**
     * A renderer with the extended bullet list markers and the numbered lists switched on.
     */
    private static MarkdownTestRenderer renderer(String text, MarkdownLook look) {
        MarkdownTestRenderer renderer = new MarkdownTestRenderer(text, 400);
        renderer.setParentRenderScale(3.0F);
        renderer.setExtendedBulletListMarkersEnabled(true);
        renderer.setNumberedListsEnabled(true);
        renderer.getStyle().applyLook(look);
        renderer.tick();
        return renderer;
    }

}

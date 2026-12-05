package de.keksuccino.fancymenu.util.rendering.text.markdown;

import de.keksuccino.fancymenu.util.rendering.DrawableColor;
import de.keksuccino.fancymenu.util.rendering.text.markdown.MarkdownTextFragment.HeadlineType;
import de.keksuccino.fancymenu.util.rendering.text.markdown.MarkdownTextFragment.TableCell;
import de.keksuccino.fancymenu.util.rendering.text.markdown.MarkdownTextFragment.TableContext;
import de.keksuccino.fancymenu.util.rendering.text.markdown.MarkdownTextFragment.TableRow;
import de.keksuccino.fancymenu.util.rendering.text.markdown.style.MarkdownLook;
import de.keksuccino.fancymenu.util.rendering.text.markdown.style.MarkdownStyle;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import java.util.List;

import static de.keksuccino.fancymenu.util.rendering.text.markdown.MarkdownTestRenderer.fragmentContaining;
import static de.keksuccino.fancymenu.util.rendering.text.markdown.MarkdownTestRenderer.joinText;
import static de.keksuccino.fancymenu.util.rendering.text.markdown.MarkdownTestRenderer.parse;
import static de.keksuccino.fancymenu.util.rendering.text.markdown.MarkdownTestRenderer.parserRenderer;
import static de.keksuccino.fancymenu.util.rendering.text.markdown.MarkdownTestRenderer.tableFragment;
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
 * Covers tables: how the parser finds them and their cells, how big the renderer makes them, and how their cells and rows look.
 */
class MarkdownTableTest {

    private static final int CHAR_WIDTH = 6;
    private static final int LINE_HEIGHT = 9;
    /** The text the parser gives the fragment that stands for a table. */
    private static final String TABLE_FRAGMENT_TEXT = "[TABLE]";
    private static final String TABLE = "| Name | Value |\n| --- | ---: |\n| a | longer cell |\n| bb | c |";
    private static final String ALIGNED_TABLE = "| Item | Old | New |\n|:-----|----:|:---:|\n| Copper Pick | 12 | 14 |\n| Oil Flask | 30 | 24 |\n| Glow Berry | 5 | 8 |";

    @Test
    void tableBecomesOneFragmentWithParsedCells() {
        List<MarkdownTextFragment> fragments = parse("before\n| Left | Center | Right |\n| :-- | :-: | --: |\n| **b** | a \\| b | [l](x) |\nafter");
        MarkdownTextFragment table = tableFragment(fragments, 0);
        List<TableRow> rows = table.tableContext.rows;

        assertEquals(List.of("before", TABLE_FRAGMENT_TEXT, "after"), texts(fragments));
        assertEquals(2, rows.size());
        assertTrue(rows.get(0).isHeader);
        assertFalse(rows.get(1).isHeader);
        assertEquals(TableCell.TableCellAlignment.LEFT, rows.get(1).cells.get(0).alignment);
        assertEquals(TableCell.TableCellAlignment.CENTER, rows.get(1).cells.get(1).alignment);
        assertEquals(TableCell.TableCellAlignment.RIGHT, rows.get(1).cells.get(2).alignment);
        assertEquals(List.of("Left", "Center", "Right"), List.of(joinText(rows.get(0).cells.get(0).fragments), joinText(rows.get(0).cells.get(1).fragments), joinText(rows.get(0).cells.get(2).fragments)));
        MarkdownTextFragment bold = fragmentContaining(rows.get(1).cells.get(0).fragments, "b");
        assertTrue(bold.bold);
        assertSame(table.tableContext, bold.tableContext);
        assertEquals("a | b", joinText(rows.get(1).cells.get(1).fragments));
        assertEquals("x", fragmentContaining(rows.get(1).cells.get(2).fragments, "l").hyperlink.link);
    }

    @Test
    void tableRowWithThousandsOfCellsGetsParsed() {
        int columns = 20000;
        List<TableCell> cells = tableFragment(parse("| a ".repeat(columns) + "|\n" + "| :-: ".repeat(columns) + "|"), 0).tableContext.rows.get(0).cells;

        assertEquals(columns, cells.size());
        assertEquals(TableCell.TableCellAlignment.CENTER, cells.get(columns - 1).alignment);
    }

    @Test
    void cellWithTheTextOfTheTableFragmentIsNoTable() {
        List<MarkdownTextFragment> fragments = parse("| " + TABLE_FRAGMENT_TEXT + " | b |\n| --- | --- |\n| c | " + TABLE_FRAGMENT_TEXT + " |");
        MarkdownTextFragment table = tableFragment(fragments, 0);

        assertEquals(1, fragments.size());
        assertEquals(TABLE_FRAGMENT_TEXT, table.text);
        assertTrue(table.isTable());
        assertEquals(TABLE_FRAGMENT_TEXT, joinText(table.tableContext.rows.get(0).cells.get(0).fragments));
        assertEquals(TABLE_FRAGMENT_TEXT, joinText(table.tableContext.rows.get(1).cells.get(1).fragments));
        for (TableRow row : table.tableContext.rows) {
            for (TableCell cell : row.cells) {
                for (MarkdownTextFragment fragment : cell.fragments) {
                    assertSame(table.tableContext, fragment.tableContext);
                    assertFalse(fragment.isTable());
                }
            }
        }
    }

    @Test
    void cellWithTheTextOfTheTableFragmentGetsMeasuredClickedAndHoveredLikeText() {
        MarkdownTestRenderer renderer = new MarkdownTestRenderer("| a | " + TABLE_FRAGMENT_TEXT + " |\n| --- | --- |\n| b | c |", 400);
        renderer.tick();
        MarkdownTextFragment table = renderer.tableFragment(0);
        MarkdownTextFragment cell = MarkdownTestRenderer.fragmentContaining(table.tableContext.rows.get(0).cells.get(1).fragments, TABLE_FRAGMENT_TEXT);

        assertEquals(1, renderer.lines.size());
        assertEquals((TABLE_FRAGMENT_TEXT.length() * CHAR_WIDTH) + (renderer.getTableCellPadding() * 2), table.tableContext.columnWidths[1]);
        assertEquals(TABLE_FRAGMENT_TEXT.length() * CHAR_WIDTH, cell.getRenderWidth());
        assertFalse(cell.isMouseOver(-100, -100));
        // Everything that walks into the cells of tables has to get past that cell. The click is inside the table and on the cell fragment, which both sit at the origin.
        MarkdownTextFragment parsedTable = tableFragment(parse("| " + TABLE_FRAGMENT_TEXT + " | b |\n| --- | --- |"), 0);
        assertFalse(parsedTable.mouseClicked(1.0D, parsedTable.parent.getTableMargin() + 1.0D, 0));
        cell.setHovered(true);
        renderer.resetHovered();
        assertFalse(cell.hovered);
        assertTrue(renderer.children().isEmpty());
    }

    @ParameterizedTest
    @ValueSource(strings = {"[TABLE_0]", "[TABLE_1]", "[TABLE_x]", "[TABLE_", "[TABLE_0] and more", TABLE_FRAGMENT_TEXT})
    void linesThatLookLikeTableMarkersStayText(String line) {
        List<MarkdownTextFragment> withoutTable = parse("above\n" + line + "\nbelow");
        List<MarkdownTextFragment> withTable = parse("| a | b |\n| --- | --- |\n" + line + "\nbelow");
        List<MarkdownTextFragment> withoutMarkdown = MarkdownParser.parse(parserRenderer(), "above\n" + line + "\nbelow", false);

        assertEquals("above" + line + "below", joinText(withoutTable));
        assertTrue(withoutTable.stream().noneMatch(MarkdownTextFragment::isTable));
        assertEquals(TABLE_FRAGMENT_TEXT + line + "below", joinText(withTable));
        assertEquals(1, withTable.stream().filter(MarkdownTextFragment::isTable).count());
        assertTrue(withTable.get(0).isTable());
        assertEquals("above" + line + "below", joinText(withoutMarkdown));
    }

    @Test
    void cellThatLooksLikeATableMarkerKeepsItsText() {
        List<MarkdownTextFragment> fragments = parse("| a | b |\n| --- | --- |\n\n| [TABLE_0] | d |\n| --- | --- |");
        List<TableCell> cells = tableFragment(fragments, 1).tableContext.rows.get(0).cells;

        assertEquals(2, fragments.stream().filter(MarkdownTextFragment::isTable).count());
        assertEquals(2, cells.size());
        assertEquals("[TABLE_0]", joinText(cells.get(0).fragments));
        assertTrue(cells.get(0).fragments.stream().noneMatch(MarkdownTextFragment::isTable));
        assertEquals("d", joinText(cells.get(1).fragments));
    }

    @Test
    void tableDoesNotCloseAnUnderscoreInFrontOfIt() {
        List<MarkdownTextFragment> fragments = parse("snake_case\n| a | b |\n| --- | --- |\nafter");

        assertEquals(List.of("snake_case", TABLE_FRAGMENT_TEXT, "after"), texts(fragments));
        for (MarkdownTextFragment fragment : fragments) assertFalse(fragment.italic);
    }

    @Test
    void tableDirectlyBelowAHeadlineKeepsTheHeadlineInItsOwnLine() {
        List<MarkdownTextFragment> direct = parse("# Title\n| a | b |\n| --- | --- |\ntext");
        List<MarkdownTextFragment> withEmptyLine = parse("# Title\n\n| a | b |\n| --- | --- |\ntext");

        for (List<MarkdownTextFragment> fragments : List.of(direct, withEmptyLine)) {
            assertEquals(List.of("Title", TABLE_FRAGMENT_TEXT, "text"), texts(fragments));
            assertEquals(HeadlineType.BIGGEST, fragments.get(0).headlineType);
            assertTrue(fragments.get(0).naturalLineBreakAfter);
            assertTrue(fragments.get(1).isTable());
            assertEquals(HeadlineType.NONE, fragments.get(2).headlineType);
        }
    }

    @Test
    void tablesKeepTheirPlaceBetweenTheLinesAroundThem() {
        List<MarkdownTextFragment> fragments = parse("first\n| a | b |\n| --- | --- |\n| c | d |\nsecond\n\n| e |\n| --- |\n| f |\n| g |");
        TableContext first = tableFragment(fragments, 0).tableContext;
        TableContext second = tableFragment(fragments, 1).tableContext;

        assertEquals(List.of("first", TABLE_FRAGMENT_TEXT, "second", "", TABLE_FRAGMENT_TEXT), texts(fragments));
        assertEquals(2, first.rows.size());
        assertEquals("c", joinText(first.rows.get(1).cells.get(0).fragments));
        assertEquals(3, second.rows.size());
        assertEquals("g", joinText(second.rows.get(2).cells.get(0).fragments));
    }

    @ParameterizedTest
    @ValueSource(strings = {"```", ";;;"})
    void tableSyntaxInsideACodeOrPlainTextBlockStaysText(String blockMarker) {
        List<MarkdownTextFragment> fragments = parse("before\n" + blockMarker + "\n| a | **b** |\n| --- | --- |\n| c | d |\nlast line\n" + blockMarker + "\nafter");
        List<MarkdownTextFragment> block = fragments.subList(1, fragments.size() - 1);

        assertTrue(fragments.stream().noneMatch(MarkdownTextFragment::isTable));
        assertEquals("before", fragments.get(0).text);
        assertEquals("after", fragments.get(fragments.size() - 1).text);
        assertEquals("| a | **b** || --- | --- || c | d |last line", joinText(block));
        // One line of the block for every line of the table, and one for the line behind it
        assertEquals(List.of("|", "|", "|", "line"), block.stream().filter(fragment -> fragment.naturalLineBreakAfter).map(fragment -> fragment.text).toList());
        for (MarkdownTextFragment fragment : block) {
            assertTrue(fragment.plainText || ((fragment.codeBlockContext != null) && !fragment.codeBlockContext.singleLine));
            assertFalse(fragment.bold);
            assertNull(fragment.tableContext);
        }
        assertNull(fragments.get(fragments.size() - 1).codeBlockContext);
        assertFalse(fragments.get(fragments.size() - 1).plainText);
    }

    @Test
    void tableSyntaxInsidePlainTextThatSpansLinesStaysText() {
        List<MarkdownTextFragment> fragments = parse("start ;;\n| x | y |\n| --- | --- |\n;; end");

        assertTrue(fragments.stream().noneMatch(MarkdownTextFragment::isTable));
        assertEquals("start | x | y || --- | --- | end", joinText(fragments));
        assertFalse(fragmentContaining(fragments, "start").plainText);
        assertTrue(fragmentContaining(fragments, "x").plainText);
        assertTrue(fragmentContaining(fragments, "---").plainText);
        assertFalse(fragmentContaining(fragments, "end").plainText);
    }

    @Test
    void tablesAroundACodeBlockWithTableSyntaxStayTables() {
        List<MarkdownTextFragment> fragments = parse("| first |\n| --- |\n```\n| x |\n| --- |\n```\n| second |\n| --- |\n```\n| y |\n| --- |\n```");

        assertEquals(2, fragments.stream().filter(MarkdownTextFragment::isTable).count());
        assertEquals("first", joinText(tableFragment(fragments, 0).tableContext.rows.get(0).cells.get(0).fragments));
        assertEquals("second", joinText(tableFragment(fragments, 1).tableContext.rows.get(0).cells.get(0).fragments));
        assertSame(tableFragment(fragments, 0), fragments.get(0));
        assertEquals(TABLE_FRAGMENT_TEXT + "| x || --- |" + TABLE_FRAGMENT_TEXT + "| y || --- |", joinText(fragments));
        assertNotNull(fragmentContaining(fragments, "x").codeBlockContext);
        assertNotNull(fragmentContaining(fragments, "y").codeBlockContext);
        assertNotSame(fragmentContaining(fragments, "x").codeBlockContext, fragmentContaining(fragments, "y").codeBlockContext);
    }

    @Test
    void tableBehindACodeBlockMarkerWithoutClosingLineStaysATable() {
        List<MarkdownTextFragment> fragments = parse("```\n| a | b |\n| --- | --- |");

        assertEquals(1, fragments.stream().filter(MarkdownTextFragment::isTable).count());
        assertTrue(fragments.get(fragments.size() - 1).isTable());
    }

    @Test
    void closingMarkerOfAPlainTextBlockIsFoundBehindTableSyntaxInIt() {
        // The table lines are no part of the text the block markers get searched in, the lines around them are
        List<MarkdownTextFragment> fragments = parse(";;;\n| a |\n| --- |\n;;;\n**bold**");

        assertTrue(fragments.stream().noneMatch(MarkdownTextFragment::isTable));
        assertTrue(fragmentContaining(fragments, "a").plainText);
        assertFalse(fragmentContaining(fragments, "bold").plainText);
        assertTrue(fragmentContaining(fragments, "bold").bold);
    }

    @Test
    void escapedPipeAtTheEndOfARowIsTextOfItsLastCell() {
        // | a | b \|
        TableContext table = tableFragment(parse("| a | b \\|\n| --- | --- |\n| c | d |"), 0).tableContext;
        List<TableCell> headerCells = table.rows.get(0).cells;

        assertEquals(2, headerCells.size());
        assertEquals("a", joinText(headerCells.get(0).fragments));
        assertEquals("b |", joinText(headerCells.get(1).fragments));
        assertEquals("d", joinText(table.rows.get(1).cells.get(1).fragments));
    }

    @Test
    void tableTakesOverTheAlignmentOfItsBlock() {
        List<MarkdownTextFragment> fragments = parse("^^^\n| a | b |\n| --- | --- |\n^^^\n| c | d |\n| --- | --- |");

        assertEquals(2, fragments.size());
        assertEquals(MarkdownRenderer.MarkdownLineAlignment.CENTERED, tableFragment(fragments, 0).alignment);
        assertEquals(MarkdownRenderer.MarkdownLineAlignment.LEFT, tableFragment(fragments, 1).alignment);
    }

    @Test
    void tableSizesComeFromItsCells() {
        MarkdownTestRenderer renderer = new MarkdownTestRenderer(TABLE, 400);
        renderer.setTableCellPadding(5);
        renderer.setTableLineThickness(2);
        renderer.setTableMargin(3);
        renderer.tick();
        MarkdownTextFragment table = renderer.tableFragment(0);
        TableContext context = table.tableContext;

        float firstColumn = ("Name".length() * CHAR_WIDTH) + 10;
        float secondColumn = ("longer cell".length() * CHAR_WIDTH) + 10;
        float rowHeight = LINE_HEIGHT + 10;
        assertArrayEquals(new float[] {firstColumn, secondColumn}, context.columnWidths);
        assertEquals(firstColumn + secondColumn, context.totalWidth);
        assertEquals(3, context.rows.size());
        for (TableRow row : context.rows) assertEquals(rowHeight, row.height);
        assertEquals(rowHeight * 3, context.totalRowHeight);
        assertEquals("longer cell".length() * CHAR_WIDTH, context.rows.get(1).cells.get(1).textWidth);
        // The full grid puts its lines onto the cells and keeps the room of one line per row and one more
        assertEquals(firstColumn + secondColumn, table.getRenderWidth());
        assertEquals((rowHeight * 3) + (2 * 4), table.getRenderHeight());
        assertEquals(table.getRenderWidth(), table.parentLine.getLineWidth());
        assertEquals(table.getRenderHeight(), table.parentLine.getLineHeight());
        // The margin is space around the line of the table and no part of it
        assertEquals(2 + 3, table.parentLine.offsetY);
        assertEquals(2 + 3 + table.getRenderHeight() + 3 + 2 + 2, renderer.getRealHeight());
    }

    @Test
    void frameGridAddsItsFrameAndTheLineBelowAShownHeader() {
        MarkdownTestRenderer renderer = pixelRenderer(ALIGNED_TABLE);
        MarkdownStyle style = renderer.getStyle();
        MarkdownTextFragment table = renderer.tableFragment(0);
        TableContext context = table.tableContext;
        float frame = style.tableLineThickness.get();
        float headerLine = style.tableHeaderSeparatorThickness.get();
        float width = table.getRenderWidth();
        float height = table.getRenderHeight();

        // The letters of the widest cell and the paddings, without the empty column the Minecraft font ends every letter with
        assertEquals(("Copper Pick".length() * CHAR_WIDTH) - 1 + style.tableCellPaddingLeft.get() + style.tableCellPaddingRight.get(), context.columnWidths[0]);
        assertEquals(context.columnWidths[0] + context.columnWidths[1] + context.columnWidths[2] + (2 * frame), width);
        assertEquals(context.totalRowHeight + (2 * frame) + headerLine, height);
        assertEquals(frame, context.rows.get(0).offsetY);
        assertEquals(frame + context.rows.get(0).height + headerLine, context.rows.get(1).offsetY);

        style.tableShowHeader.set(false);
        renderer.tick();
        table = renderer.tableFragment(0);
        MarkdownTextFragment header = table.tableContext.rows.get(0).cells.get(0).fragments.get(0);

        assertEquals(height - headerLine, table.getRenderHeight());
        assertEquals(frame + table.tableContext.rows.get(0).height, table.tableContext.rows.get(1).offsetY);
        assertFalse(header.getRenderComponent().getStyle().isBold());
        assertNull(header.getRenderComponent().getStyle().getColor());
    }

    @Test
    void lettersOfCellsGetAlignedInsideTheirPaddings() {
        MarkdownTestRenderer renderer = pixelRenderer(ALIGNED_TABLE);
        renderer.setX(30).setY(50);
        renderer.tick();
        MarkdownStyle style = renderer.getStyle();
        MarkdownTextFragment table = renderer.tableFragment(0);
        TableContext context = table.tableContext;

        MarkdownTablePainter.positionCells(table);

        MarkdownTextFragment left = context.rows.get(2).cells.get(0).fragments.get(0);
        MarkdownTextFragment right = context.rows.get(3).cells.get(1).fragments.get(0);
        MarkdownTextFragment centered = context.rows.get(3).cells.get(2).fragments.get(0);
        float frame = style.tableLineThickness.get();
        float thirdColumn = table.x + frame + context.columnWidths[0] + context.columnWidths[1];
        assertEquals(table.x + frame + style.tableCellPaddingLeft.get(), left.getTextX());
        assertEquals(table.y + context.rows.get(2).offsetY + style.tableCellPaddingTop.get(), left.getTextY());
        // The empty column behind the last letter is no part of the letters of a right-aligned cell
        assertEquals(thirdColumn - style.tableCellPaddingRight.get(), right.getTextX() + right.getTextWidth() - 1);
        assertEquals(thirdColumn + ((context.columnWidths[2] - (centered.getTextWidth() - 1)) / 2), centered.getTextX());
    }

    @Test
    void inlineCodeInACellTakesTheSameSpaceAsInALineOfText() {
        MarkdownTestRenderer renderer = new MarkdownTestRenderer("a `code` b\n\n| a `code` b |\n| --- |\n| x |", 400);
        renderer.setTableCellPadding(5);
        renderer.tick();
        TableContext context = renderer.tableFragment(0).tableContext;
        float lineWidth = renderer.fragmentContaining("code").parentLine.getLineWidth();

        // The paddings of the code are part of the cell, so the column has room for the background of the code
        assertTrue(lineWidth > ("a code b".length() * CHAR_WIDTH));
        assertEquals(lineWidth, context.rows.get(0).cells.get(0).textWidth);
        assertEquals(lineWidth + 10, context.columnWidths[0]);
    }

    @Test
    void tableGetsMeasuredOncePerLayout() {
        MarkdownTestRenderer renderer = new MarkdownTestRenderer(TABLE, 400);
        renderer.tick();
        MarkdownTextFragment table = renderer.tableFragment(0);
        TableContext context = table.tableContext;
        float[] columnWidths = context.columnWidths;
        float width = table.getRenderWidth();
        float height = table.getRenderHeight();

        // The next measurement would show this, so the sizes staying the same proves that nothing measured the table again
        MarkdownTestRenderer.fragmentContaining(context.rows.get(1).cells.get(1).fragments, "longer").unscaledTextWidth += 100;
        for (int i = 0; i < 5; i++) {
            renderer.tick();
            renderer.getRealWidth();
            table.isMouseOver(table.x + 1, table.y + renderer.getTableMargin() + 1);
            table.getRenderWidth();
            table.getRenderHeight();
        }

        assertSame(columnWidths, context.columnWidths);
        assertEquals(width, table.getRenderWidth());
        assertEquals(height, table.getRenderHeight());
        assertEquals(1, renderer.layouts);

        renderer.setTableCellPadding(renderer.getTableCellPadding() + 1);
        renderer.tick();

        assertEquals(2, renderer.layouts);
        assertEquals(width + 100 + 4, table.getRenderWidth());
        assertEquals(height + 6, table.getRenderHeight());
    }

    @Test
    void mouseIsOverTheTableButNotOverTheSpaceAroundIt() {
        MarkdownTestRenderer renderer = new MarkdownTestRenderer(TABLE, 400);
        renderer.setTableMargin(10);
        renderer.setX(20).setY(40);
        renderer.tick();
        MarkdownTextFragment table = renderer.tableFragment(0);
        float tableHeight = table.getRenderHeight();

        assertEquals(40 + 2 + 10, table.y);
        assertTrue(table.isMouseOver(table.x, table.y));
        assertTrue(table.isMouseOver(table.x + table.getRenderWidth() - 0.5F, table.y + tableHeight - 0.5F));
        assertFalse(table.isMouseOver(table.x, table.y - 1));
        assertFalse(table.isMouseOver(table.x + table.getRenderWidth(), table.y));
        assertFalse(table.isMouseOver(table.x, table.y + tableHeight));
    }

    @Test
    void textScaleChangesTheTableSizes() {
        MarkdownTestRenderer renderer = new MarkdownTestRenderer(TABLE, 400);
        renderer.tick();
        MarkdownTextFragment table = renderer.tableFragment(0);
        float width = table.getRenderWidth();
        float padding = renderer.getTableCellPadding();

        renderer.setTextBaseScale(2.0F);
        renderer.tick();

        assertSame(table, renderer.tableFragment(0));
        assertEquals(((width - (padding * 4)) * 2) + (padding * 4), table.getRenderWidth());
    }

    @Test
    void shownHeaderHasItsOwnRowColorAndTheRowsBehindItAlternate() {
        DrawableColor header = DrawableColor.of(1, 2, 3);
        DrawableColor row = DrawableColor.of(4, 5, 6);
        DrawableColor alternate = DrawableColor.of(7, 8, 9);
        MarkdownTestRenderer renderer = new MarkdownTestRenderer("| Name | Value |\n| --- | --- |\n| a | 1 |\n| b | 2 |\n| c | 3 |", 400);
        renderer.setTableHeaderBackgroundColor(header);
        renderer.setTableRowBackgroundColor(row);
        renderer.setTableAlternateRowColor(alternate);
        renderer.tick();

        assertRowColors(renderer, header, row, alternate, row);

        // The header row is a row like every other one while headers are not shown
        renderer.setTableShowHeader(false);
        assertRowColors(renderer, row, alternate, row, alternate);

        renderer.setTableShowHeader(true);
        renderer.setTableAlternateRowColors(false);
        assertRowColors(renderer, header, row, row, row);
    }

    private static void assertRowColors(MarkdownTestRenderer renderer, DrawableColor... colors) {
        TableContext table = renderer.tableFragment(0).tableContext;
        for (int row = 0; row < colors.length; row++) {
            assertSame(colors[row], MarkdownTablePainter.getRowBackgroundColor(renderer, table, row).get(), "row " + row);
        }
    }

    private static MarkdownTestRenderer pixelRenderer(String text) {
        MarkdownTestRenderer renderer = new MarkdownTestRenderer(text, 400);
        renderer.setParentRenderScale(3.0F);
        renderer.getStyle().applyLook(MarkdownLook.PIXEL);
        renderer.tick();
        return renderer;
    }

}

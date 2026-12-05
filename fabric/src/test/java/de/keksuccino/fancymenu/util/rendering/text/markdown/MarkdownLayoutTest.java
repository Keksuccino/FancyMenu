package de.keksuccino.fancymenu.util.rendering.text.markdown;

import de.keksuccino.fancymenu.util.rendering.text.markdown.style.MarkdownBlankLineMode;
import de.keksuccino.fancymenu.util.rendering.text.markdown.style.MarkdownBlockGapMode;
import de.keksuccino.fancymenu.util.rendering.text.markdown.style.MarkdownLook;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.function.Predicate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Covers where the renderer puts its lines: their sizes, the space between them and between blocks, which lines are visible,
 * and where the lines of the text are for scrolling to them.
 */
class MarkdownLayoutTest {

    private static final int CHAR_WIDTH = 6;
    private static final int LINE_HEIGHT = 9;
    /** Wide enough for every line of the texts below, so only their line breaks end lines. */
    private static final float WIDE = 2000.0F;
    /** Room for ten characters, so lines with more words than that wrap. */
    private static final float NARROW = 2 + (10 * CHAR_WIDTH) + 2;

    @Test
    void lineSizesStayTheSizesTheirFragmentsHaveAfterTheLayout() {
        MarkdownTestRenderer renderer = new MarkdownTestRenderer(document(40), 180);
        renderer.tick();

        for (MarkdownTextLine line : renderer.lines) {
            float width = line.getLineWidth();
            float height = line.getLineHeight();
            float expectedWidth = 0;
            float expectedHeight = 0;
            for (MarkdownTextFragment fragment : line.fragments) {
                expectedWidth += fragment.getRenderWidth();
                expectedHeight = Math.max(expectedHeight, fragment.getRenderHeight());
            }
            MarkdownTextFragment last = line.fragments.get(line.fragments.size() - 1);
            if (last.text.endsWith(" ")) expectedWidth -= CHAR_WIDTH * last.getScale();

            assertEquals(Math.max(0, expectedWidth), width);
            assertEquals(line.paddingTop + expectedHeight + line.paddingBottom, height);
            line.updateSize();
            assertEquals(width, line.getLineWidth());
            assertEquals(height, line.getLineHeight());
        }
    }

    @Test
    void classicLookStacksAllLinesWithTheLineSpacingAndKeepsBlankLines() {
        // Blocks without a space of their own above or below them
        MarkdownTestRenderer renderer = new MarkdownTestRenderer("## Headline\n\nA paragraph with **bold** words and `inline code` that wraps around in a narrow renderer.\n\n> quote\n\n```\ncode\nmore code\n```\n\nlast", 180);
        renderer.setLineSpacing(4);
        renderer.setBorder(6);
        renderer.setX(30).setY(50);
        renderer.tick();

        float offsetY = 6;
        float width = 0;
        int blankLines = 0;
        for (MarkdownTextLine line : renderer.lines) {
            assertEquals(offsetY, line.offsetY);
            for (MarkdownTextFragment fragment : line.fragments) assertEquals(50 + offsetY, fragment.y);
            assertEquals(30 + line.offsetX, line.fragments.get(0).x);
            if (line.blockType == MarkdownBlockType.BLANK) {
                assertFalse(line.collapsed);
                assertEquals(LINE_HEIGHT, line.getLineHeight());
                blankLines++;
            }
            offsetY += line.getLineHeight() + 4;
            width = Math.max(width, line.getLineWidth());
        }
        assertTrue(blankLines > 0);
        // The last line is followed by the line spacing and the border
        assertEquals(offsetY + 6, renderer.getRealHeight());
        assertEquals(Math.max(width + 12, 180), renderer.getRealWidth());
    }

    @Test
    void multiLineCodeBlockGetsItsPaddingOnItsFirstAndLastLineOnly() {
        MarkdownTestRenderer renderer = new MarkdownTestRenderer("before\n```\nfirst\nmiddle\nlast\n```\nafter", 400);
        renderer.tick();
        float padding = renderer.getStyle().codeBlockPaddingVertical.get();

        assertEquals(LINE_HEIGHT, renderer.fragmentContaining("before").parentLine.getLineHeight());
        assertEquals(LINE_HEIGHT + padding, renderer.fragmentContaining("first").parentLine.getLineHeight());
        assertEquals(LINE_HEIGHT, renderer.fragmentContaining("middle").parentLine.getLineHeight());
        assertEquals(LINE_HEIGHT + padding, renderer.fragmentContaining("last").parentLine.getLineHeight());
        assertEquals(LINE_HEIGHT, renderer.fragmentContaining("after").parentLine.getLineHeight());

        // The sizes don't depend on where the renderer is or was
        renderer.setY(500);
        renderer.setLineSpacing(0);
        renderer.tick();

        assertEquals(LINE_HEIGHT + padding, renderer.fragmentContaining("first").parentLine.getLineHeight());
        assertEquals(LINE_HEIGHT, renderer.fragmentContaining("middle").parentLine.getLineHeight());
        assertEquals(LINE_HEIGHT + padding, renderer.fragmentContaining("last").parentLine.getLineHeight());
    }

    @Test
    void alignedLinesGetTheirOffsetFromTheRealWidth() {
        MarkdownTestRenderer renderer = new MarkdownTestRenderer("left\n^^^\nmid\n^^^\n|||\nright\n|||", 200);
        renderer.tick();

        float innerWidth = 200 - 2 - 2;
        assertEquals(2.0F, line(renderer, "left").offsetX);
        assertEquals(2.0F + ((innerWidth - (3 * CHAR_WIDTH)) / 2.0F), line(renderer, "mid").offsetX);
        assertEquals(2.0F + (innerWidth - (5 * CHAR_WIDTH)), line(renderer, "right").offsetX);
    }

    @Test
    void inlineCodeSpanGetsOnePartPerLineItWrapsOver() {
        MarkdownTestRenderer renderer = new MarkdownTestRenderer("some text `code span with quite a few words in it` and more text", 110);
        renderer.tick();

        int linesWithCode = 0;
        for (MarkdownTextLine line : renderer.lines) {
            MarkdownTextFragment firstCode = null;
            MarkdownTextFragment lastCode = null;
            for (MarkdownTextFragment fragment : line.fragments) {
                if (fragment.codeBlockContext == null) continue;
                if (firstCode == null) firstCode = fragment;
                lastCode = fragment;
            }
            if (firstCode == null) {
                assertTrue(line.singleLineCodeBlockStartEndPairs.isEmpty());
                continue;
            }
            linesWithCode++;
            MarkdownTextLine.SingleLineCodeBlockPart part = line.singleLineCodeBlockStartEndPairs.get(firstCode.codeBlockContext);
            assertNotNull(part);
            assertSame(firstCode, part.start);
            assertSame(lastCode, part.end);
        }
        assertTrue(linesWithCode > 1);
    }

    @Test
    void everyFragmentOfALineHasItsPositionBeforeTheFirstOneRenders() {
        MarkdownTestRenderer renderer = new MarkdownTestRenderer("", 400);
        List<Float> lastFragmentPositions = new ArrayList<>();
        MarkdownTextFragment last = new MarkdownTextFragment(renderer, "last") {
            @Override
            public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partial) {
            }
        };
        // Fragments draw things that reach to fragments after them, like the background of an inline code span
        MarkdownTextFragment first = new MarkdownTextFragment(renderer, "first") {
            @Override
            public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partial) {
                lastFragmentPositions.add(last.x);
                lastFragmentPositions.add(last.y);
            }
        };
        first.unscaledTextWidth = 30;
        last.unscaledTextWidth = 24;
        MarkdownTextLine line = new MarkdownTextLine(renderer);
        line.fragments.add(first);
        line.fragments.add(last);
        line.offsetX = 2;
        line.offsetY = 5;

        renderer.setX(100).setY(200);
        line.extractRenderState(null, 0, 0, 0);
        renderer.setX(150).setY(300);
        line.extractRenderState(null, 0, 0, 0);

        assertEquals(List.of(132.0F, 205.0F, 182.0F, 305.0F), lastFragmentPositions);
    }

    @Test
    void emptyTextStillHasOneLine() {
        MarkdownTestRenderer renderer = new MarkdownTestRenderer("", 150);
        renderer.tick();

        assertEquals(1, renderer.lines.size());
        assertEquals(LINE_HEIGHT + 2 + 2 + 2, renderer.getRealHeight());
        assertFalse(renderer.fragments.isEmpty());
    }

    @Test
    void fullLineHeightChangesNothingForTextInTheMinecraftFont() {
        MarkdownTestRenderer renderer = new MarkdownTestRenderer(document(3), 180);
        renderer.getStyle().fullLineHeight.set(false);
        renderer.tick();
        float lineHeight = renderer.textFont.lineHeight();
        float height = renderer.getRealHeight();
        float width = renderer.getRealWidth();
        int lines = renderer.lines.size();

        renderer.getStyle().fullLineHeight.set(true);
        renderer.tick();

        assertFalse(renderer.isUIFontRenderingEnabled());
        assertEquals(LINE_HEIGHT, lineHeight);
        assertEquals(lineHeight, renderer.textFont.lineHeight());
        assertEquals(height, renderer.getRealHeight());
        assertEquals(width, renderer.getRealWidth());
        assertEquals(lines, renderer.lines.size());
    }

    @Test
    void classicLookKeepsItsSpacesAboveListItemsAndAroundTables() {
        MarkdownTestRenderer renderer = new MarkdownTestRenderer("- first\n- second\n  - nested\ntext\n| a | b |\n| --- | --- |\n| c | d |\nlast", 400);
        renderer.setBulletListSpacing(3);
        renderer.setTableMargin(4);
        renderer.tick();

        // The first block of the text has its space above it as well
        assertEquals(2 + 3, line(renderer, "first").offsetY);
        assertEquals(2 + 3, spaceAbove(renderer, line(renderer, "second")));
        assertEquals(2 + 3, spaceAbove(renderer, line(renderer, "nested")));
        assertEquals(2, spaceAbove(renderer, line(renderer, "text")));
        assertEquals(2 + 4, spaceAbove(renderer, renderer.tableFragment(0).parentLine));
        assertEquals(2 + 4, spaceAbove(renderer, line(renderer, "last")));
    }

    @Test
    void listItemInsideAQuoteKeepsItsItemSpacing() {
        // A quote goes on over the lines behind it until a blank line ends it
        MarkdownTestRenderer renderer = new MarkdownTestRenderer("> quote\n- item\nmore", 400);
        renderer.setBulletListSpacing(3);
        renderer.tick();
        MarkdownTextLine item = line(renderer, "item");

        assertEquals(MarkdownBlockType.QUOTE, item.blockType);
        assertEquals(2 + 3, spaceAbove(renderer, item));
        assertEquals(2, spaceAbove(renderer, line(renderer, "more")));

        renderer.setParentRenderScale(3.0F);
        renderer.getStyle().applyLook(MarkdownLook.PIXEL);
        renderer.tick();

        MarkdownTestRenderer withoutItem = pixelRenderer("> quote\nmore");
        assertEquals(renderer.getStyle().listItemSpacing.get(), spaceAbove(renderer, line(renderer, "item")));
        assertEquals(spaceAbove(withoutItem, line(withoutItem, "more")), spaceAbove(renderer, line(renderer, "more")));
    }

    @Test
    void blankLinesOfThePixelLookTakeNoSpaceAndOnlySeparateBlocks() {
        MarkdownTestRenderer renderer = pixelRenderer("\n\none\n\n\n\ntwo\nthree\n\n- item\n\n- other item");
        MarkdownTestRenderer aligned = pixelRenderer("left\n^^^\ncentered\n^^^");
        float blockGap = spaceAbove(renderer, line(renderer, "two"));

        int collapsed = 0;
        for (MarkdownTextLine line : renderer.lines) {
            if (line.blockType != MarkdownBlockType.BLANK) continue;
            assertTrue(line.collapsed);
            assertEquals(0, line.getLineHeight());
            collapsed++;
        }
        assertEquals(7, collapsed);
        assertEquals(renderer.getStyle().padding.get(), line(renderer, "one").offsetY);
        assertTrue(blockGap > spaceAbove(renderer, line(renderer, "three")));
        assertEquals(blockGap, spaceAbove(renderer, line(renderer, "item")));
        // A blank line ends the list, so this is the space between two lists and not the one between two items
        assertEquals(blockGap, spaceAbove(renderer, line(renderer, "other")));
        // A paragraph that changes its alignment is a new block
        assertEquals(blockGap, spaceAbove(aligned, line(aligned, "centered")));
    }

    @Test
    void blankLinesBehindTheFirstOneAreEmptyLinesWhileTheyDoNotCollapse() {
        MarkdownTestRenderer renderer = pixelRenderer("one\n\n\n\ntwo");
        float blockGap = spaceAbove(renderer, line(renderer, "two"));
        renderer.getStyle().collapseBlankLines.set(false);
        renderer.tick();

        assertTrue(renderer.lines.get(1).collapsed);
        assertFalse(renderer.lines.get(2).collapsed);
        assertFalse(renderer.lines.get(3).collapsed);
        assertEquals(LINE_HEIGHT, renderer.lines.get(2).getLineHeight());
        // Two empty lines between the two paragraphs, with the space between blocks on both sides of them
        assertEquals(line(renderer, "one").offsetY + LINE_HEIGHT + blockGap + LINE_HEIGHT + LINE_HEIGHT + blockGap, line(renderer, "two").offsetY);
    }

    @Test
    void emptyLineModeCollapsesRowsOfBlankLinesIntoOneLine() {
        MarkdownTestRenderer renderer = new MarkdownTestRenderer("one\n\n\n\ntwo", 400);
        renderer.getStyle().collapseBlankLines.set(true);
        renderer.tick();

        assertEquals(line(renderer, "one").offsetY + LINE_HEIGHT + 2 + LINE_HEIGHT + 2, line(renderer, "two").offsetY);
    }

    @Test
    void gapModesBuildTheSpaceBetweenBlocksDifferently() {
        MarkdownTestRenderer renderer = new MarkdownTestRenderer("# headline\ntext", 400);
        renderer.getStyle().blankLineMode.set(MarkdownBlankLineMode.PARAGRAPH_GAP);
        renderer.getStyle().headline(1).spaceBelow.set(7);
        renderer.getStyle().paragraphSpaceAbove.set(4);
        renderer.setLineSpacing(3);
        renderer.tick();

        assertEquals(3 + 7 + 4, spaceAbove(renderer, line(renderer, "text")));

        renderer.getStyle().blockGapMode.set(MarkdownBlockGapMode.LARGEST);
        renderer.tick();

        assertEquals(7, spaceAbove(renderer, line(renderer, "text")));
    }

    @Test
    void visibleLineLookupFindsTheSameLinesAsWalkingAllLines() {
        MarkdownTestRenderer renderer = new MarkdownTestRenderer(document(110), 150);
        renderer.tick();
        assertTrue(renderer.lines.size() > 300);
        float textHeight = renderer.getRealHeight();
        Random random = new Random(42);

        for (int i = 0; i < 2000; i++) {
            float y = (random.nextFloat() * textHeight * 1.5F) - (textHeight * 1.2F);
            float top = (random.nextFloat() * 400.0F) - 100.0F;
            float bottom = top + (random.nextFloat() * 300.0F);
            assertVisibleLinesMatchFullWalk(renderer, y, top, bottom);
        }
        // Edges of the visible range that are exactly on the edges of lines
        for (MarkdownTextLine line : renderer.lines) {
            assertVisibleLinesMatchFullWalk(renderer, 0, line.offsetY, line.offsetY + line.getLineHeight());
            assertVisibleLinesMatchFullWalk(renderer, 0, line.offsetY + line.getLineHeight(), line.offsetY + line.getLineHeight());
        }
        // Lines that overlap
        renderer.setLineSpacing(-30);
        renderer.tick();
        for (int i = 0; i < 500; i++) {
            float top = (random.nextFloat() * 3000.0F) - 3000.0F;
            assertVisibleLinesMatchFullWalk(renderer, 0, top, top + 60.0F);
        }
    }

    @Test
    void visibleLineLookupOnlyLooksAtTheLinesAroundTheVisibleRange() {
        MarkdownTestRenderer renderer = new MarkdownTestRenderer(document(110), 150);
        renderer.setY(-2000);
        renderer.setVisibleVerticalRange(0, 100);
        renderer.tick();

        renderer.layout.updateVisibleLines();

        int visible = visibleLines(renderer).size();
        assertTrue(visible > 0);
        assertTrue((renderer.layout.visibleLinesEnd - renderer.layout.firstVisibleLine) <= (visible + 2));
    }

    @Test
    void everyLineIsVisibleWithoutAVisibleRange() {
        MarkdownTestRenderer renderer = new MarkdownTestRenderer(document(20), 150);
        renderer.setY(-5000);
        renderer.tick();

        assertEquals(renderer.lines, visibleLines(renderer));
    }

    @ParameterizedTest
    @EnumSource(Panel.class)
    void panelOfABlockGetsDrawnOnceByTheFirstVisibleLineOfTheBlock(Panel panel) {
        MarkdownTestRenderer renderer = new MarkdownTestRenderer(panel.text, 400);
        renderer.tick();

        assertEquals(List.of(firstFragmentOfLine(renderer, "one")), panelDrawers(renderer, panel));

        // The first line of the block is only partly inside the visible range
        MarkdownTextLine firstLine = line(renderer, "one");
        renderer.setVisibleVerticalRange(firstLine.offsetY + firstLine.getLineHeight(), 1000);
        assertEquals(List.of(firstFragmentOfLine(renderer, "one")), panelDrawers(renderer, panel));

        renderer.setVisibleVerticalRange(line(renderer, "two").offsetY, 1000);
        assertEquals(List.of(firstFragmentOfLine(renderer, "two")), panelDrawers(renderer, panel));

        renderer.setVisibleVerticalRange(line(renderer, panel.lastWord).offsetY, 1000);
        assertEquals(List.of(firstFragmentOfLine(renderer, panel.lastWord)), panelDrawers(renderer, panel));

        renderer.setVisibleVerticalRange(line(renderer, "after").offsetY, 1000);
        assertEquals(List.of(), panelDrawers(renderer, panel));
    }

    @Test
    void quotePanelGetsDrawnOnceWhenATableSplitsTheLinesOfTheQuote() {
        // A table inside a quote is no part of the quote, which goes on behind it
        MarkdownTestRenderer renderer = new MarkdownTestRenderer("> one\n| a | b |\n| --- | --- |\n| c | d |\ntwo\n\nafter", 400);
        renderer.tick();
        assertSame(renderer.fragmentContaining("one").quoteContext, renderer.fragmentContaining("two").quoteContext);

        assertEquals(List.of(firstFragmentOfLine(renderer, "one")), panelDrawers(renderer, Panel.QUOTE));

        renderer.setVisibleVerticalRange(renderer.tableFragment(0).parentLine.offsetY, 1000);
        assertEquals(List.of(firstFragmentOfLine(renderer, "two")), panelDrawers(renderer, Panel.QUOTE));
    }

    @Test
    void panelsCoverTheWholeBlockNoMatterWhichLinesAreVisible() {
        MarkdownTestRenderer code = new MarkdownTestRenderer(Panel.CODE_BLOCK.text, 400);
        MarkdownTestRenderer quote = new MarkdownTestRenderer(Panel.QUOTE.text, 400);
        code.tick();
        quote.tick();
        MarkdownTextFragment firstCode = code.fragmentContaining("one");
        MarkdownTextFragment lastCode = code.fragmentContaining("four");
        MarkdownTextFragment firstQuote = firstFragmentOfLine(quote, "one");
        MarkdownTextLine lastQuoteLine = line(quote, "three");

        // Scrolling moves the renderer, and lines outside the visible range don't render, so their fragments don't get moved
        code.setY(-500);
        code.setVisibleVerticalRange(-500 + line(code, "two").offsetY, -500 + line(code, "three").offsetY);
        quote.setY(-500);
        quote.setVisibleVerticalRange(-500 + line(quote, "two").offsetY, -500 + line(quote, "two").offsetY + 1);

        assertEquals(-500 + firstCode.parentLine.offsetY, firstCode.getRenderLineY());
        assertEquals(-500 + lastCode.parentLine.offsetY, lastCode.getRenderLineY());
        assertEquals(-500 + firstQuote.parentLine.offsetY, MarkdownQuotePainter.getTop(firstQuote.quoteContext));
        assertEquals(-500 + lastQuoteLine.offsetY + lastQuoteLine.getLineHeight(), MarkdownQuotePainter.getBottom(firstQuote.quoteContext));
    }

    @Test
    void linesGetFoundByTheNumberTheyHaveInTheText() {
        MarkdownTestRenderer renderer = renderer(WIDE, "alpha", "beta", "", "gamma");
        MarkdownLinePositions positions = renderer.getLinePositions();

        assertEquals(positionOfLineWith(renderer, "alpha"), positions.find(1));
        // The padding of the text stays above the line, so the first line never needs the text to move
        assertTrue(positions.find(1) < renderer.lines.get(0).getLineHeight());
        assertEquals(positionOfLineWith(renderer, "beta"), positions.find(2));
        assertEquals(positionOfLineWith(renderer, "gamma"), positions.find(4));
        assertTrue(positions.find(4) > positions.find(2));
        assertTrue(positions.find(2) > positions.find(1));
        // Numbers outside of the text are its first and its last line
        assertEquals(positions.find(1), positions.find(0));
        assertEquals(positions.find(1), positions.find(-5));
        assertEquals(positions.find(4), positions.find(5));
        assertEquals(positions.find(4), positions.find(900));
    }

    @Test
    void nothingOfTheLineInFrontOfALineShowsAboveIt() {
        MarkdownTestRenderer renderer = renderer(NARROW, "# Headline", "one two three four five six", "", "omega");
        renderer.getStyle().padding.set(6.0F);
        renderer.tick();
        List<Double> positions = new ArrayList<>();
        renderer.getLinePositions().forEach(false, positions::add);
        assertTrue(positions.size() > 3);
        int position = 0;
        for (MarkdownTextLine line : renderer.lines) {
            if (line.collapsed) continue;
            double top = positions.get(position++);
            MarkdownTextLine previous = line.getPreviousLine();
            // What shows starts at the position, which is never in the line in front of this one, and never below the top of this one
            if (previous != null) assertTrue(top >= (previous.offsetY + previous.getLineHeight()), "line " + line.index);
            assertTrue(top <= line.offsetY, "line " + line.index);
            // The padding of the text is the most room a line has above itself
            assertTrue((line.offsetY - top) <= renderer.scaling.padding(), "line " + line.index);
        }
        assertEquals(positions.size(), position);
    }

    @Test
    void linesThatShowAsSeveralLinesOrAsNoneStillAreLinesOfTheText() {
        // The second line shows as several lines, which all come in front of the third one
        MarkdownTestRenderer wrapped = renderer(NARROW, "alpha", "beta beta beta beta beta beta", "gamma");
        MarkdownTextLine gamma = line(wrapped, "gamma");
        assertTrue(gamma.index > 2);
        assertEquals(positionOf(wrapped, gamma), wrapped.getLinePositions().find(3));
        assertEquals(positionOf(wrapped, wrapped.lines.get(1)), wrapped.getLinePositions().find(2));

        // The fences of a code block are lines of the text that never show, so they are where the next line is
        MarkdownTestRenderer fenced = renderer(WIDE, "alpha", "```", "code", "```", "omega");
        MarkdownLinePositions positions = fenced.getLinePositions();
        assertEquals(positionOfLineWith(fenced, "code"), positions.find(2));
        assertEquals(positionOfLineWith(fenced, "code"), positions.find(3));
        assertEquals(positionOfLineWith(fenced, "omega"), positions.find(4));
        assertEquals(positionOfLineWith(fenced, "omega"), positions.find(5));

        // Every line of a table is where the table is
        MarkdownTestRenderer table = renderer(WIDE, "alpha", "| a | b |", "|---|---|", "| c | d |", "omega");
        double tablePosition = positionOf(table, table.tableFragment(0).parentLine);
        assertEquals(tablePosition, table.getLinePositions().find(2));
        assertEquals(tablePosition, table.getLinePositions().find(3));
        assertEquals(tablePosition, table.getLinePositions().find(4));
        assertEquals(positionOfLineWith(table, "omega"), table.getLinePositions().find(5));
        assertNotEquals(tablePosition, table.getLinePositions().find(5));
    }

    @Test
    void textGetsFoundTheWayItShowsInAnyCase() {
        MarkdownTestRenderer renderer = renderer(WIDE, "alpha one", "Beta Two", "some **bold** words", "## The Headline", "omega");
        MarkdownLinePositions positions = renderer.getLinePositions();

        assertEquals(positions.find(2), positions.find("ta tw"));
        assertEquals(positions.find(2), positions.find("bETA tWO"));
        assertEquals(positions.find(3), positions.find("some bold words"));
        assertEquals(positions.find(4), positions.find("the headline"));
        // The first line that holds the text wins
        assertEquals(positions.find(1), positions.find("a"));
        // The asterisks are no part of what the line shows
        assertTrue(Double.isNaN(positions.find("**bold**")));
    }

    @Test
    void textGetsFoundWhereItsLineWrapsInTheMiddleOfIt() {
        MarkdownTestRenderer renderer = renderer(NARROW, "alpha", "one two three four five six", "omega");
        MarkdownLinePositions positions = renderer.getLinePositions();
        MarkdownTextLine three = line(renderer, "three");
        MarkdownTextLine four = line(renderer, "four");
        assertNotEquals(three.index, four.index, "The words have to be in two lines for this test");

        // The text starts in the line of its first word, which is the one that gets scrolled to
        assertEquals(positionOf(renderer, three), positions.find("three four"));
        assertEquals(positionOf(renderer, four), positions.find("four"));
    }

    @Test
    void textInATableIsWhereTheTableIsAndTextOfNoLineHasNoPosition() {
        MarkdownTestRenderer renderer = renderer(WIDE, "alpha", "| first | second |", "|---|---|", "| third | fourth |", "omega");
        MarkdownLinePositions positions = renderer.getLinePositions();

        assertEquals(positions.find(2), positions.find("fourth"));
        // Cells are lines of their own, and so are the lines of the text, so nothing gets found across two of them
        assertTrue(Double.isNaN(positions.find("first second")));
        assertTrue(Double.isNaN(positions.find("alphafirst")));
        assertTrue(Double.isNaN(positions.find("missing")));
        assertTrue(Double.isNaN(positions.find("")));
    }

    @Test
    void everyLineThatShowsHasAPositionInOrder() {
        MarkdownTestRenderer renderer = renderer(NARROW, "alpha", "one two three four five six", "omega");
        List<Double> positions = new ArrayList<>();
        renderer.getLinePositions().forEach(false, positions::add);

        assertEquals(renderer.lines.size(), positions.size());
        for (int i = 0; i < positions.size(); i++) {
            assertEquals(positionOf(renderer, renderer.lines.get(i)), positions.get(i));
            if (i > 0) assertTrue(positions.get(i) > positions.get(i - 1));
        }
    }

    @Test
    void onlyHeadlinesHaveAPositionWhenOnlyHeadlinesCount() {
        MarkdownTestRenderer renderer = renderer(WIDE, "# First", "words", "more words", "## Second", "words", "### Third", "#notaheadline");
        MarkdownTestRenderer withoutHeadlines = renderer(WIDE, "alpha", "beta");
        List<Double> positions = new ArrayList<>();
        List<Double> noPositions = new ArrayList<>();

        renderer.getLinePositions().forEach(true, positions::add);
        withoutHeadlines.getLinePositions().forEach(true, noPositions::add);

        assertEquals(List.of(positionOfLineWith(renderer, "First"), positionOfLineWith(renderer, "Second"), positionOfLineWith(renderer, "Third")), positions);
        assertTrue(noPositions.isEmpty());
    }

    @Test
    void positionsFollowTheTextWhenItChanges() {
        MarkdownTestRenderer renderer = renderer(WIDE, "alpha", "beta", "gamma");
        double before = renderer.getLinePositions().find("gamma");
        renderer.setText("alpha\nbeta\nmore\nlines\ngamma");

        // Nothing rendered since the text changed, so the positions have to lay the text out themselves
        assertTrue(renderer.getLinePositions().find("gamma") > before);
        assertEquals(renderer.getLinePositions().find(5), renderer.getLinePositions().find("gamma"));
    }

    private static MarkdownTestRenderer renderer(float optimalWidth, String... lines) {
        MarkdownTestRenderer renderer = new MarkdownTestRenderer(String.join("\n", lines), optimalWidth);
        renderer.setAutoLineBreakingEnabled(true);
        renderer.tick();
        return renderer;
    }

    private static MarkdownTestRenderer pixelRenderer(String text) {
        MarkdownTestRenderer renderer = new MarkdownTestRenderer(text, 400);
        renderer.setParentRenderScale(3.0F);
        renderer.getStyle().applyLook(MarkdownLook.PIXEL);
        renderer.tick();
        return renderer;
    }

    private static MarkdownTextLine line(MarkdownTestRenderer renderer, String text) {
        return renderer.fragmentContaining(text).parentLine;
    }

    private static MarkdownTextFragment firstFragmentOfLine(MarkdownTestRenderer renderer, String textInLine) {
        return line(renderer, textInLine).fragments.get(0);
    }

    /**
     * Returns the space between the given line and the last line in front of it that takes space.
     */
    private static float spaceAbove(MarkdownTestRenderer renderer, MarkdownTextLine line) {
        int index = renderer.lines.indexOf(line) - 1;
        while (renderer.lines.get(index).collapsed) index--;
        MarkdownTextLine previous = renderer.lines.get(index);
        return line.offsetY - (previous.offsetY + previous.getLineHeight());
    }

    /** Where the render line of the fragment with the given text is, the way the positions count. */
    private static double positionOfLineWith(MarkdownTestRenderer renderer, String text) {
        return positionOf(renderer, line(renderer, text));
    }

    /** The top of the line, without the room that stays above it: the padding of the text, or the space to the line in front of it if that is less. */
    private static double positionOf(MarkdownTestRenderer renderer, MarkdownTextLine line) {
        MarkdownTextLine previous = line.getPreviousLine();
        float endOfPrevious = (previous != null) ? (previous.offsetY + previous.getLineHeight()) : 0.0F;
        return line.offsetY - Math.min(renderer.scaling.padding(), Math.max(0.0F, line.offsetY - endOfPrevious));
    }

    private static void assertVisibleLinesMatchFullWalk(MarkdownTestRenderer renderer, float y, float top, float bottom) {
        renderer.setY(y);
        renderer.setVisibleVerticalRange(top, bottom);
        List<MarkdownTextLine> expected = new ArrayList<>();
        for (MarkdownTextLine line : renderer.lines) {
            if ((y + line.offsetY + line.getLineHeight()) < top) continue;
            if ((y + line.offsetY) > bottom) continue;
            expected.add(line);
        }
        assertEquals(expected, visibleLines(renderer));
    }

    private static List<MarkdownTextLine> visibleLines(MarkdownTestRenderer renderer) {
        renderer.layout.updateVisibleLines();
        List<MarkdownTextLine> visible = new ArrayList<>();
        for (int i = renderer.layout.firstVisibleLine; i < renderer.layout.visibleLinesEnd; i++) {
            MarkdownTextLine line = renderer.lines.get(i);
            if (renderer.layout.isLineVisible(line)) visible.add(line);
        }
        return visible;
    }

    /**
     * Returns the first fragments of the visible lines that draw the panel of their block.
     */
    private static List<MarkdownTextFragment> panelDrawers(MarkdownTestRenderer renderer, Panel panel) {
        List<MarkdownTextFragment> drawers = new ArrayList<>();
        for (MarkdownTextLine line : renderer.lines) {
            if (renderer.layout.isLineVisible(line) && panel.drawsPanel.test(line)) drawers.add(line.fragments.get(0));
        }
        return drawers;
    }

    private static String document(int sections) {
        StringBuilder text = new StringBuilder();
        for (int i = 0; i < sections; i++) {
            text.append("## Section ").append(i).append("\n\n");
            text.append("Paragraph ").append(i).append(" with **bold** words and `inline code` that wraps.\n\n");
            text.append("- item one\n  - nested item ").append(i).append("\n\n");
            if ((i % 3) == 0) text.append("> quote ").append(i).append("\n\n");
            if ((i % 3) == 1) text.append("```\ncode ").append(i).append("\nmore code\n```\n\n");
            if ((i % 3) == 2) text.append("| A | B |\n| --- | --- |\n| ").append(i).append(" | x |\n\n---\n\n");
        }
        return text.toString();
    }

    /**
     * Blocks with a panel that the first visible line of the block draws.
     */
    private enum Panel {

        CODE_BLOCK("before\n```\ncode one\ncode two\ncode three\ncode four\n```\nafter", "four", line -> (line.blockType == MarkdownBlockType.CODE_BLOCK) && line.drawsCodeBlockPanel()),
        QUOTE("before\n> quote one\nquote two\nquote three\n\nafter", "three", line -> (line.fragments.get(0).quoteContext != null) && line.drawsQuotePanel());

        private final String text;
        private final String lastWord;
        private final Predicate<MarkdownTextLine> drawsPanel;

        Panel(String text, String lastWord, Predicate<MarkdownTextLine> drawsPanel) {
            this.text = text;
            this.lastWord = lastWord;
            this.drawsPanel = drawsPanel;
        }

    }

}

package de.keksuccino.fancymenu.util.rendering.text.markdown;

import de.keksuccino.fancymenu.util.rendering.DrawableColor;
import de.keksuccino.fancymenu.util.rendering.text.color.DynamicTextColorFormatter;
import de.keksuccino.fancymenu.util.rendering.text.color.TextColorFormatterRegistry;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.stream.Stream;

import static de.keksuccino.fancymenu.util.rendering.text.markdown.MarkdownTestRenderer.rgb;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Covers how the renderer reacts to input and to changes: which fragments get clicked and hovered, when it parses its text and lays out its lines again,
 * and what it keeps in its caches.
 */
class MarkdownRendererTest {

    private static final String INTERACTIVE_TEXT = "plain words [two words](https://example.invalid) more\n\n[click me](click:click_id) and [hover me](hover:hover_id)\n\n| A | B |\n| --- | --- |\n| plain | cell |\n\n| A | B |\n| --- | --- |\n| [cell click](click:cell_id) | cell |\n\nlast line";
    private static final String TEXT = "# Headline\n\nSome words that are long enough to wrap around when the renderer gets narrow enough for it.\n\n- a bullet item\n\n> a quoted line\n\n| A | B |\n| --- | --- |\n| 1 | 2 |\n\nlast line";

    @Test
    void childrenAreTheFragmentsThatReactToInputAndFollowANewText() {
        MarkdownTestRenderer renderer = new MarkdownTestRenderer(INTERACTIVE_TEXT, 600);
        renderer.tick();

        List<MarkdownTextFragment> expected = new ArrayList<>();
        for (MarkdownTextFragment fragment : renderer.fragments) {
            if ((fragment.hyperlink != null) || (fragment.clickEvent != null) || (fragment.hoverEvent != null)) expected.add(fragment);
        }
        expected.add(renderer.tableFragment(1));

        assertEquals(7, expected.size());
        assertEquals(expected, renderer.children());
        assertFalse(renderer.children().contains(renderer.tableFragment(0)));
        assertFalse(renderer.children().contains(renderer.fragmentContaining("plain")));

        renderer.setText("only plain words");
        renderer.tick();
        assertTrue(renderer.children().isEmpty());

        renderer.setText("a [link](https://example.invalid)");
        renderer.tick();
        assertEquals(List.of(renderer.fragmentContaining("link")), renderer.children());
    }

    @Test
    void anyTextUnderTheMouseGetsFoundButOnlyInteractiveTextHandlesClicks() {
        MarkdownTestRenderer renderer = new MarkdownTestRenderer(INTERACTIVE_TEXT, 600);
        renderer.setX(30).setY(50);
        renderer.tick();
        MarkdownTextFragment plain = renderer.fragmentContaining("plain");
        MarkdownTextFragment last = renderer.fragmentContaining("last");

        assertSame(plain, renderer.getChildAt(plain.getTextX() + 1, plain.getTextY() + 1).orElse(null));
        assertSame(last, renderer.getChildAt(last.getTextX() + 1, last.getTextY() + 1).orElse(null));
        // Right of the text of the last line, and outside of the renderer
        assertTrue(renderer.getChildAt(last.getTextX() + last.getTextWidth() + 50, last.getTextY() + 1).isEmpty());
        assertTrue(renderer.getChildAt(0, 0).isEmpty());
        // In this Minecraft version, a click on a container only counts as handled when one of its children handles it
        assertFalse(renderer.mouseClicked(plain.getTextX() + 1, plain.getTextY() + 1, 0));
        assertFalse(renderer.mouseClicked(0, 0, 0));
    }

    @Test
    void linesOutsideTheVisibleRangeDoNotGetFoundUnderTheMouse() {
        MarkdownTestRenderer renderer = new MarkdownTestRenderer(INTERACTIVE_TEXT, 600);
        renderer.tick();
        MarkdownTextFragment plain = renderer.fragmentContaining("plain");
        MarkdownTextFragment last = renderer.fragmentContaining("last");

        renderer.setVisibleVerticalRange(last.y - 1, last.y + 100);

        assertTrue(renderer.getChildAt(plain.getTextX() + 1, plain.getTextY() + 1).isEmpty());
        assertSame(last, renderer.getChildAt(last.getTextX() + 1, last.getTextY() + 1).orElse(null));
    }

    @Test
    void clickFiresTheClickEventOfTheHoveredFragmentAlsoInsideATable() {
        MarkdownTestRenderer renderer = new MarkdownTestRenderer(INTERACTIVE_TEXT, 600);
        RecordingEventHandler events = new RecordingEventHandler();
        renderer.setTextEventHandler(events);
        renderer.tick();
        MarkdownTextFragment click = renderer.fragmentContaining("click");
        MarkdownTextFragment table = renderer.tableFragment(1);
        MarkdownTextFragment cellClick = MarkdownTestRenderer.fragmentContaining(table.tableContext.rows.get(1).cells.get(0).fragments, "cell");

        // Rendering sets the hover state of a fragment
        click.setHovered(true);
        assertTrue(renderer.mouseClicked(click.getTextX() + 1, click.getTextY() + 1, 0));
        click.setHovered(false);
        // Rendering a table positions the fragments of its cells and sets their hover state
        cellClick.x = table.x + renderer.getTableCellPadding();
        cellClick.y = table.y + renderer.getTableMargin() + table.tableContext.rows.get(0).height + renderer.getTableCellPadding();
        cellClick.setHovered(true);
        assertTrue(renderer.mouseClicked(cellClick.getTextX() + 1, cellClick.getTextY() + 1, 0));

        assertEquals(List.of("click_id", "cell_id"), events.clicked);
    }

    @Test
    void hoverEventFiresOnceEveryTimeTheMouseEntersIt() {
        MarkdownTestRenderer renderer = new MarkdownTestRenderer("[first second](hover:one) and [third](hover:two) and [fourth](hover:one)", 600);
        RecordingEventHandler events = new RecordingEventHandler();
        renderer.setTextEventHandler(events);
        renderer.tick();
        MarkdownTextFragment first = renderer.fragmentContaining("first");
        MarkdownTextFragment second = renderer.fragmentContaining("second");
        MarkdownTextFragment third = renderer.fragmentContaining("third");
        MarkdownTextFragment fourth = renderer.fragmentContaining("fourth");

        renderer.updateTextHoverEvents();
        assertTrue(events.hovered.isEmpty());

        first.setHovered(true);
        renderer.updateTextHoverEvents();
        renderer.updateTextHoverEvents();
        assertEquals(List.of("one"), events.hovered);

        // Moving on to another fragment of the same event or to an event with the same identifier is not a new hover
        first.setHovered(false);
        second.setHovered(true);
        renderer.updateTextHoverEvents();
        second.setHovered(false);
        fourth.setHovered(true);
        renderer.updateTextHoverEvents();
        assertEquals(List.of("one"), events.hovered);

        fourth.setHovered(false);
        third.setHovered(true);
        renderer.updateTextHoverEvents();
        assertEquals(List.of("one", "two"), events.hovered);

        third.setHovered(false);
        renderer.updateTextHoverEvents();
        first.setHovered(true);
        renderer.updateTextHoverEvents();
        assertEquals(List.of("one", "two", "one"), events.hovered);
    }

    @Test
    void hoverEventsInsideTablesFire() {
        MarkdownTestRenderer renderer = new MarkdownTestRenderer("| A |\n| --- |\n| [cell](hover:cell_hover) |", 600);
        RecordingEventHandler events = new RecordingEventHandler();
        renderer.setTextEventHandler(events);
        renderer.tick();
        MarkdownTextFragment cell = MarkdownTestRenderer.fragmentContaining(renderer.tableFragment(0).tableContext.rows.get(1).cells.get(0).fragments, "cell");

        cell.setHovered(true);
        renderer.updateTextHoverEvents();

        assertEquals(List.of("cell_hover"), events.hovered);
        assertEquals(List.of(renderer.tableFragment(0)), renderer.children());
    }

    @Test
    void resetHoveredMakesEveryFragmentForgetTheMouse() {
        MarkdownTestRenderer renderer = new MarkdownTestRenderer(INTERACTIVE_TEXT, 600);
        RecordingEventHandler events = new RecordingEventHandler();
        renderer.setTextEventHandler(events);
        renderer.tick();
        MarkdownTextFragment link = renderer.fragmentContaining("two");
        MarkdownTextFragment hover = renderer.fragmentContaining("hover");
        MarkdownTextFragment cellClick = MarkdownTestRenderer.fragmentContaining(renderer.tableFragment(1).tableContext.rows.get(1).cells.get(0).fragments, "cell");
        link.setHovered(true);
        hover.setHovered(true);
        cellClick.setHovered(true);
        renderer.updateTextHoverEvents();

        renderer.resetHovered();

        assertFalse(link.hovered);
        assertFalse(link.hyperlink.isHovered());
        assertFalse(hover.hoverEvent.isHovered());
        assertFalse(cellClick.hovered);
        assertFalse(cellClick.clickEvent.isHovered());

        // The mouse entering the event again is a new hover
        hover.setHovered(true);
        renderer.updateTextHoverEvents();
        assertEquals(List.of("hover_id", "hover_id"), events.hovered);
    }

    @Test
    void fragmentsThatLeaveTheVisibleRangeForgetTheMouse() {
        MarkdownTestRenderer renderer = new MarkdownTestRenderer("top [link words](https://example.invalid)\n\nmiddle\n\n[hover me](hover:hover_id) bottom", 600);
        RecordingEventHandler events = new RecordingEventHandler();
        renderer.setTextEventHandler(events);
        renderer.tick();
        MarkdownTextFragment link = renderer.fragmentContaining("link");
        MarkdownTextFragment middle = renderer.fragmentContaining("middle");
        MarkdownTextFragment hover = renderer.fragmentContaining("hover");
        renderer.layout.updateVisibleLines();
        // Rendering sets the hover state of a fragment
        link.setHovered(true);
        middle.setHovered(true);
        hover.setHovered(true);
        renderer.updateTextHoverEvents();

        // Only the middle line stays visible, like after scrolling
        renderer.setVisibleVerticalRange(middle.parentLine.offsetY, middle.parentLine.offsetY + 1);
        renderer.layout.updateVisibleLines();
        renderer.updateTextHoverEvents();

        assertFalse(link.hovered);
        assertFalse(link.hyperlink.isHovered());
        assertFalse(hover.hovered);
        assertFalse(hover.hoverEvent.isHovered());
        assertTrue(middle.hovered);

        // The mouse entering the event after it came back is a new hover
        renderer.setVisibleVerticalRange(Float.NEGATIVE_INFINITY, Float.POSITIVE_INFINITY);
        renderer.layout.updateVisibleLines();
        hover.setHovered(true);
        renderer.updateTextHoverEvents();

        assertEquals(List.of("hover_id", "hover_id"), events.hovered);
    }

    @Test
    void fragmentsInTablesThatLeaveTheVisibleRangeForgetTheMouse() {
        MarkdownTestRenderer renderer = new MarkdownTestRenderer(INTERACTIVE_TEXT, 600);
        renderer.tick();
        MarkdownTextFragment table = renderer.tableFragment(1);
        MarkdownTextFragment cellClick = MarkdownTestRenderer.fragmentContaining(table.tableContext.rows.get(1).cells.get(0).fragments, "cell");
        renderer.layout.updateVisibleLines();
        table.setHovered(true);
        cellClick.setHovered(true);

        renderer.setVisibleVerticalRange(renderer.fragmentContaining("last").parentLine.offsetY, 1000);
        renderer.layout.updateVisibleLines();

        assertFalse(table.hovered);
        assertFalse(cellClick.hovered);
        assertFalse(cellClick.clickEvent.isHovered());
    }

    @Test
    void fragmentsOutsideTheVisibleRangeForgetTheMouseAfterANewLayout() {
        MarkdownTestRenderer renderer = new MarkdownTestRenderer("top [link words](https://example.invalid)\n\nmiddle\n\nbottom", 600);
        renderer.tick();
        MarkdownTextFragment link = renderer.fragmentContaining("link");
        MarkdownTextFragment bottom = renderer.fragmentContaining("bottom");
        renderer.layout.updateVisibleLines();
        link.setHovered(true);
        bottom.setHovered(true);

        // The same fragments end up in new lines, and the visible range moved at the same time
        renderer.setOptimalWidth(500);
        renderer.tick();
        renderer.setVisibleVerticalRange(bottom.parentLine.offsetY, 1000);
        renderer.layout.updateVisibleLines();

        assertFalse(link.hovered);
        assertTrue(bottom.hovered);
    }

    @Test
    void settersBeforeTheFirstQueryCauseOneParseAndOneLayout() {
        MarkdownTestRenderer renderer = new MarkdownTestRenderer();
        renderer.setText(TEXT);
        renderer.setOptimalWidth(200);
        renderer.setTextBaseScale(1.5F);
        renderer.setBorder(4);
        renderer.setLineSpacing(3);
        renderer.setQuoteIndent(10);
        renderer.setBulletListIndent(10);
        renderer.setBulletListSpacing(4);
        renderer.setTableCellPadding(6);
        renderer.setParseMarkdown(false);
        renderer.setParseMarkdown(true);
        renderer.setAutoLineBreakingEnabled(false);
        renderer.refreshRenderer();

        assertEquals(0, renderer.parses);
        assertEquals(0, renderer.layouts);

        renderer.getRealHeight();
        renderer.getRealWidth();
        renderer.tick();

        assertEquals(1, renderer.parses);
        assertEquals(1, renderer.layouts);
    }

    @Test
    void widthChangeLaysOutAgainWithoutParsingAgain() {
        MarkdownTestRenderer renderer = new MarkdownTestRenderer(TEXT, 2000);
        renderer.tick();
        List<MarkdownTextFragment> fragmentsBefore = List.copyOf(renderer.fragments);
        int linesBefore = renderer.lines.size();
        float heightBefore = renderer.getRealHeight();

        renderer.setOptimalWidth(120);
        float heightAfter = renderer.getRealHeight();

        assertEquals(1, renderer.parses);
        assertEquals(2, renderer.layouts);
        assertEquals(fragmentsBefore.size(), renderer.fragments.size());
        for (int i = 0; i < fragmentsBefore.size(); i++) {
            assertSame(fragmentsBefore.get(i), renderer.fragments.get(i));
        }
        assertTrue(renderer.lines.size() > linesBefore);
        assertTrue(heightAfter > heightBefore);
        for (MarkdownTextLine line : renderer.lines) {
            for (MarkdownTextFragment fragment : line.fragments) assertSame(line, fragment.parentLine);
        }
    }

    static Stream<Arguments> layoutSettings() {
        return Stream.<Consumer<MarkdownRenderer>>of(
                renderer -> renderer.setOptimalWidth(150),
                renderer -> renderer.setTextBaseScale(2.0F),
                renderer -> renderer.setBorder(8),
                renderer -> renderer.setLineSpacing(7),
                renderer -> renderer.setQuoteIndent(20),
                renderer -> renderer.setBulletListIndent(20),
                renderer -> renderer.setBulletListSpacing(9),
                renderer -> renderer.setTableCellPadding(3),
                renderer -> renderer.setTableLineThickness(2),
                renderer -> renderer.setTableMargin(10),
                renderer -> renderer.setAutoLineBreakingEnabled(false)
        ).map(Arguments::of);
    }

    @ParameterizedTest
    @MethodSource("layoutSettings")
    void layoutSettingCausesOneLayoutAndNoParse(Consumer<MarkdownRenderer> setting) {
        MarkdownTestRenderer renderer = new MarkdownTestRenderer(TEXT, 200);
        renderer.tick();

        setting.accept(renderer);
        renderer.tick();
        renderer.getRealWidth();

        assertEquals(1, renderer.parses);
        assertEquals(2, renderer.layouts);

        // Setting the same value again changes nothing
        setting.accept(renderer);
        renderer.tick();

        assertEquals(2, renderer.layouts);
    }

    static Stream<Arguments> parseSettings() {
        return Stream.<Consumer<MarkdownRenderer>>of(
                renderer -> renderer.setParseMarkdown(false),
                renderer -> renderer.setTextCase(MarkdownRenderer.TextCase.ALL_UPPER),
                renderer -> renderer.setQuoteItalic(true),
                renderer -> renderer.setExtendedBulletListMarkersEnabled(true),
                renderer -> renderer.setNumberedListsEnabled(true),
                renderer -> renderer.setCalloutsEnabled(true)
        ).map(Arguments::of);
    }

    @ParameterizedTest
    @MethodSource("parseSettings")
    void parseSettingCausesOneParse(Consumer<MarkdownRenderer> setting) {
        MarkdownTestRenderer renderer = new MarkdownTestRenderer(TEXT, 200);
        renderer.tick();

        setting.accept(renderer);
        renderer.tick();

        assertEquals(2, renderer.parses);
        assertEquals(2, renderer.layouts);

        setting.accept(renderer);
        renderer.tick();

        assertEquals(2, renderer.parses);
    }

    @Test
    void settingsThatOnlyChangeDrawingCauseNoWork() {
        MarkdownTestRenderer renderer = new MarkdownTestRenderer(TEXT + " [link](https://example.invalid)", 200);
        renderer.tick();
        MarkdownTextFragment link = renderer.fragmentContaining("link");
        Component component = link.getRenderComponent();

        renderer.setX(50).setY(70);
        renderer.setTextBaseColor(DrawableColor.BLACK);
        renderer.setTextShadow(false);
        renderer.setTextOpacity(0.5F);
        renderer.setCodeBlockSingleLineColor(DrawableColor.BLACK);
        renderer.tick();
        assertSame(component, link.getRenderComponent());

        renderer.setQuoteColor(DrawableColor.BLACK);
        renderer.setCodeBlockMultiLineColor(DrawableColor.BLACK);
        renderer.setTableLineColor(DrawableColor.BLACK);
        renderer.setParentRenderScale(2.0F);
        renderer.setVisibleVerticalRange(0, 100);
        renderer.tick();
        renderer.getRealHeight();

        assertEquals(1, renderer.parses);
        assertEquals(1, renderer.layouts);
    }

    @Test
    void idleFramesAndSettingTheSameValuesAgainCauseNoWork() {
        MarkdownTestRenderer renderer = new MarkdownTestRenderer(TEXT, 200);
        for (int i = 0; i < 5; i++) {
            renderer.setText(TEXT);
            renderer.setOptimalWidth(200);
            // Owners sync their own border setting every frame, and theirs can be smaller than the minimum the renderer keeps
            renderer.setBorder(0);
            renderer.getRealWidth();
            renderer.getRealHeight();
            renderer.tick();
        }

        assertEquals(2.0F, renderer.getBorder());
        assertEquals(1, renderer.parses);
        assertEquals(1, renderer.layouts);
    }

    @Test
    void sizeQueryShowsANewTextWithoutWaitingForTheNextFrame() {
        MarkdownTestRenderer renderer = new MarkdownTestRenderer("one line", 200);
        float oneLineHeight = renderer.getRealHeight();

        renderer.setText("one line\nsecond line\nthird line");

        assertTrue(renderer.getRealHeight() > oneLineHeight);
        assertEquals(3, renderer.lines.size());
    }

    @Test
    void refreshRendererParsesAgain() {
        MarkdownTestRenderer renderer = new MarkdownTestRenderer(TEXT, 200);
        renderer.tick();
        MarkdownTextFragment fragmentBefore = renderer.fragments.get(0);

        renderer.refreshRenderer();
        renderer.tick();

        assertEquals(2, renderer.parses);
        assertEquals(2, renderer.layouts);
        assertNotSame(fragmentBefore, renderer.fragments.get(0));
    }

    @Test
    void skipRefreshKeepsFragmentsAndLinesUntilItGetsCleared() {
        MarkdownTestRenderer renderer = new MarkdownTestRenderer("before", 200);
        renderer.tick();

        renderer.skipRefresh = true;
        renderer.setText("after the change\nwith a second line");
        renderer.setOptimalWidth(400);
        renderer.refreshRenderer();
        renderer.tick();
        renderer.getRealHeight();

        assertEquals(1, renderer.parses);
        assertEquals(1, renderer.layouts);
        assertEquals("before", renderer.fragments.get(0).text);

        renderer.skipRefresh = false;
        renderer.getRealHeight();

        assertEquals(2, renderer.parses);
        assertEquals(2, renderer.layouts);
        assertEquals(2, renderer.lines.size());
    }

    @Test
    void changingHtmlBreakRemovalBuildsTheRenderTextAgain() {
        MarkdownTestRenderer renderer = new MarkdownTestRenderer("first<br>second", 200);
        renderer.tick();
        assertEquals("firstsecond", renderer.fragments.get(0).text);

        renderer.setRemoveHtmlBreaks(false);
        renderer.tick();

        assertEquals("first<br>second", renderer.fragments.get(0).text);
    }

    @Test
    void componentStaysCachedWhileNothingChanges() {
        MarkdownTestRenderer renderer = new MarkdownTestRenderer("plain **bold** [link](https://example.invalid)\n\n> quote", 400);
        renderer.tick();

        for (MarkdownTextFragment fragment : renderer.fragments) {
            Component component = fragment.getRenderComponent();
            assertSame(component, fragment.getRenderComponent());
            assertEquals(fragment.buildRenderComponent(false), component);
        }
    }

    @Test
    void settingsOfTheComponentRebuildIt() {
        MarkdownTestRenderer renderer = new MarkdownTestRenderer("> Quote", 400);
        renderer.tick();
        MarkdownTextFragment quote = renderer.fragmentContaining("Quote");
        Component component = quote.getRenderComponent();
        assertFalse(component.getStyle().isItalic());

        renderer.setQuoteColor(DrawableColor.of(1, 2, 3));
        Component recolored = quote.getRenderComponent();
        renderer.setQuoteItalic(true);
        Component italic = renderer.fragmentContaining("Quote").getRenderComponent();

        assertNotSame(component, recolored);
        assertEquals(0x010203, rgb(recolored));
        assertNotSame(recolored, italic);
        assertTrue(italic.getStyle().isItalic());

        renderer.setTextCase(MarkdownRenderer.TextCase.ALL_UPPER);
        assertEquals("QUOTE", renderer.fragmentContaining("Quote").getRenderComponent().getString());
        renderer.setTextCase(MarkdownRenderer.TextCase.ALL_LOWER);
        assertEquals("quote", renderer.fragmentContaining("Quote").getRenderComponent().getString());
    }

    @Test
    void colorChangeOfACustomFormatterRebuildsTheComponent() {
        DrawableColor[] color = {DrawableColor.of(1, 2, 3)};
        TextColorFormatterRegistry.register("markdown_component_cache_test", new DynamicTextColorFormatter('w', () -> color[0]));
        MarkdownTestRenderer renderer = new MarkdownTestRenderer("§wcolored", 400);
        renderer.tick();
        MarkdownTextFragment fragment = renderer.fragmentContaining("colored");
        Component component = fragment.getRenderComponent();
        assertEquals(0x010203, rgb(component));
        assertSame(component, fragment.getRenderComponent());

        color[0] = DrawableColor.of(4, 5, 6);

        assertNotSame(component, fragment.getRenderComponent());
        assertEquals(0x040506, rgb(fragment.getRenderComponent()));
    }

    @Test
    void parsingTheSameTextAgainMeasuresNothingAndCachedWidthsMatchAFreshMeasurement() {
        MarkdownTestRenderer renderer = new MarkdownTestRenderer("alpha **beta** gamma\n\n- [delta link](https://example.invalid) `epsilon` [gamma link](click:event) alpha **beta**", 400);
        renderer.tick();
        int measuredFragments = renderer.testFont().measuredFragmentTexts.size();
        assertTrue(measuredFragments > 0);

        renderer.refreshRenderer();
        renderer.tick();

        assertEquals(2, renderer.parses);
        assertEquals(measuredFragments, renderer.testFont().measuredFragmentTexts.size());
        for (MarkdownTextFragment fragment : renderer.fragments) {
            assertEquals(renderer.textFont.width(fragment.buildRenderComponent(true)), fragment.unscaledTextWidth);
        }
    }

    @Test
    void onlyNewWordsAndWordsInANewStyleGetMeasuredOnTheNextParse() {
        MarkdownTestRenderer renderer = new MarkdownTestRenderer("alpha beta gamma delta", 400);
        renderer.tick();
        List<String> measuredTexts = renderer.testFont().measuredFragmentTexts;
        int measuredFragments = measuredTexts.size();

        renderer.setText("alpha beta omega delta");
        renderer.tick();

        List<String> newlyMeasured = measuredTexts.subList(measuredFragments, measuredTexts.size());
        assertFalse(newlyMeasured.isEmpty());
        for (String text : newlyMeasured) assertTrue(text.contains("omega"));

        // The same word in another style gets measured on its own, and widths of words that left the text get forgotten
        measuredFragments = measuredTexts.size();
        renderer.setText("**alpha**");
        renderer.tick();
        assertTrue(measuredTexts.size() > measuredFragments);
        measuredFragments = measuredTexts.size();
        renderer.setText("alpha beta");
        renderer.tick();
        assertTrue(measuredTexts.subList(measuredFragments, measuredTexts.size()).stream().anyMatch(text -> text.contains("beta")));
    }

    @Test
    void differentTextMeasuringMakesEveryWordGetMeasuredAgain() {
        MarkdownTestRenderer renderer = new MarkdownTestRenderer("alpha beta gamma", 400);
        renderer.tick();
        int measuredFragments = renderer.testFont().measuredFragmentTexts.size();

        renderer.testFont().charWidth = 7;
        renderer.refreshRenderer();
        renderer.tick();

        assertEquals(measuredFragments * 2, renderer.testFont().measuredFragmentTexts.size());
        for (MarkdownTextFragment fragment : renderer.fragments) {
            assertEquals(fragment.text.length() * 7, fragment.unscaledTextWidth);
        }
    }

    @Test
    void updateWidthMeasuresTheFragmentWithoutKeepingItsWidthAndDropsItsComponent() {
        MarkdownTestRenderer renderer = new MarkdownTestRenderer("alpha", 400);
        renderer.tick();
        MarkdownTextFragment fragment = renderer.fragments.get(0);
        Component component = fragment.getRenderComponent();
        int measuredFragments = renderer.testFont().measuredFragmentTexts.size();

        fragment.text = "changed";
        fragment.bold = true;
        fragment.updateWidth();
        fragment.updateWidth();

        assertEquals(measuredFragments + 2, renderer.testFont().measuredFragmentTexts.size());
        assertEquals(7 * 6, fragment.unscaledTextWidth);
        assertNotSame(component, fragment.getRenderComponent());
        assertEquals("changed", fragment.getRenderComponent().getString());
        assertTrue(fragment.getRenderComponent().getStyle().isBold());
    }

    private static final class RecordingEventHandler implements MarkdownRenderer.TextEventHandler {

        private final List<String> clicked = new ArrayList<>();
        private final List<String> hovered = new ArrayList<>();

        @Override
        public void onTextClickEvent(@NotNull String eventId) {
            this.clicked.add(eventId);
        }

        @Override
        public void onTextHoverEvent(@NotNull String eventId) {
            this.hovered.add(eventId);
        }

    }

}

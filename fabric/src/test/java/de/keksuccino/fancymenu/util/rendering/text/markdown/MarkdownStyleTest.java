package de.keksuccino.fancymenu.util.rendering.text.markdown;

import de.keksuccino.fancymenu.util.rendering.DrawableColor;
import de.keksuccino.fancymenu.util.rendering.text.markdown.style.MarkdownHeadlineDecoration;
import de.keksuccino.fancymenu.util.rendering.text.markdown.style.MarkdownLook;
import de.keksuccino.fancymenu.util.rendering.text.markdown.style.MarkdownSeparatorStyle;
import de.keksuccino.fancymenu.util.rendering.text.markdown.style.MarkdownStyle;
import de.keksuccino.fancymenu.util.rendering.text.markdown.style.MarkdownStyleOption;
import de.keksuccino.fancymenu.util.rendering.text.markdown.style.MarkdownStyleOption.BooleanOption;
import de.keksuccino.fancymenu.util.rendering.text.markdown.style.MarkdownStyleOption.ColorOption;
import de.keksuccino.fancymenu.util.rendering.text.markdown.style.MarkdownStyleOption.EnumOption;
import de.keksuccino.fancymenu.util.rendering.text.markdown.style.MarkdownStyleOption.FloatOption;
import de.keksuccino.fancymenu.util.rendering.text.markdown.style.MarkdownStyleOption.FontOption;
import de.keksuccino.fancymenu.util.rendering.text.markdown.style.MarkdownStyleOption.Impact;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.Predicate;

import static de.keksuccino.fancymenu.util.rendering.text.markdown.MarkdownTestRenderer.rgb;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Covers the style of the renderer: its options and looks, what changed options make the renderer redo, the colors that follow the UI theme,
 * and how headlines, separators, struck through and underlined text look.
 */
class MarkdownStyleTest {

    private static final int CHAR_WIDTH = 6;
    private static final int LINE_HEIGHT = 9;
    private static final String TEXT = "# headline\nplain **bold** [link](https://example.invalid) `code`\n\n- item\n\n> quote\n\n| a | b |\n| --- | --- |\n| c | d |\n\n```\ncode\n```\n\n---";

    @Test
    void newStyleHasTheClassicLook() {
        MarkdownStyle style = new MarkdownTestRenderer().getStyle();

        assertEquals(MarkdownLook.CLASSIC, style.getLook());
        for (MarkdownStyleOption<?> option : style.getOptions()) {
            assertOptionHasLookValue(option, MarkdownLook.CLASSIC);
        }
    }

    @ParameterizedTest
    @EnumSource(MarkdownLook.class)
    void applyingALookGivesEveryOptionTheValueOfThatLook(MarkdownLook look) {
        MarkdownStyle style = new MarkdownTestRenderer().getStyle();
        // Starts from values no look has, so the look has to set every single option
        for (MarkdownStyleOption<?> option : style.getOptions()) changeValue(option);

        style.applyLook(look);

        assertEquals(look, style.getLook());
        for (MarkdownStyleOption<?> option : style.getOptions()) {
            assertOptionHasLookValue(option, look);
        }
    }

    @Test
    void everyOptionHasAUniqueKeyThatCanGetSaved() {
        MarkdownStyle style = new MarkdownTestRenderer().getStyle();
        Set<String> keys = new HashSet<>();

        for (MarkdownStyleOption<?> option : style.getOptions()) {
            assertTrue(option.getKey().matches("[a-z][a-z0-9_]*"), () -> "key is no plain identifier: " + option.getKey());
            assertTrue(keys.add(option.getKey()), () -> "duplicate key: " + option.getKey());
            assertSame(option, style.getOption(option.getKey()));
            assertNotNull(option.getGroup());
            assertNotNull(option.getType());
        }
        assertNull(style.getOption("no_such_option"));
    }

    @Test
    void changedOptionMakesTheRendererRedoWhatItsImpactSays() {
        MarkdownTestRenderer renderer = new MarkdownTestRenderer(TEXT, 300);
        // Rounding to screen pixels asks for the render scale, which only the running game knows otherwise
        renderer.setParentRenderScale(2.0F);
        renderer.tick();

        for (MarkdownStyleOption<?> option : renderer.getStyle().getOptions()) {
            int parses = renderer.parses;
            int layouts = renderer.layouts;
            int componentVersion = renderer.fragmentStyleVersion;

            changeValue(option);
            renderer.tick();

            Impact impact = option.getImpact();
            assertEquals(parses + ((impact == Impact.PARSE) ? 1 : 0), renderer.parses, () -> "parses after changing " + option.getKey());
            assertEquals(layouts + (((impact == Impact.PARSE) || (impact == Impact.LAYOUT)) ? 1 : 0), renderer.layouts, () -> "layouts after changing " + option.getKey());
            boolean componentsOutdated = (impact == Impact.PARSE) || (impact == Impact.COMPONENTS);
            assertEquals(componentsOutdated, componentVersion != renderer.fragmentStyleVersion, () -> "render components after changing " + option.getKey());
        }
    }

    @Test
    void settingAnOptionToTheValueItHasChangesNothing() {
        MarkdownTestRenderer renderer = new MarkdownTestRenderer(TEXT, 300);
        renderer.tick();
        int componentVersion = renderer.fragmentStyleVersion;

        for (MarkdownStyleOption<?> option : renderer.getStyle().getOptions()) {
            setSameValue(option);
        }
        renderer.getStyle().applyLook(MarkdownLook.CLASSIC);
        renderer.tick();

        assertEquals(1, renderer.parses);
        assertEquals(1, renderer.layouts);
        assertEquals(componentVersion, renderer.fragmentStyleVersion);
    }

    @Test
    void applyingALookTellsTheListenerOnceWithItsBiggestImpact() {
        List<Impact> impacts = new ArrayList<>();
        MarkdownStyle style = new MarkdownStyle(impacts::add, () -> new MarkdownTestRenderer().theme);

        style.applyLook(MarkdownLook.PIXEL);

        assertEquals(1, impacts.size());
        Impact biggest = Impact.DRAW;
        for (MarkdownStyleOption<?> option : style.getOptions()) {
            if (!optionHasLookValue(option, MarkdownLook.CLASSIC) && (option.getImpact().compareTo(biggest) > 0)) biggest = option.getImpact();
        }
        assertEquals(biggest, impacts.get(0));
    }

    @Test
    void sizeNeverGoesBelowItsMinimum() {
        MarkdownStyle style = new MarkdownTestRenderer().getStyle();

        style.padding.set(0.5F);

        assertEquals(style.padding.getMinimum(), style.padding.get());
    }

    @Test
    void settersOfTheRendererThatCoverSeveralOptionsSetAllOfThem() {
        MarkdownTestRenderer renderer = new MarkdownTestRenderer();
        MarkdownStyle style = renderer.getStyle();
        DrawableColor color = DrawableColor.of(1, 2, 3);

        renderer.setQuoteColor(color);
        renderer.setHeadlineLineColor(color);
        renderer.setBulletListDotColor(color);
        renderer.setBulletListSpacing(7);
        renderer.setTableMargin(9);
        renderer.setTableCellPadding(5);
        renderer.setTableLineThickness(3);
        renderer.setTableLineColor(color);

        assertSame(color, style.quoteTextColor.get());
        assertSame(color, style.quoteBarColor.get());
        assertSame(color, renderer.getQuoteColor());
        assertSame(color, renderer.getHeadlineUnderlineColor());
        assertSame(color, renderer.getBulletListDotColor());
        for (int level = 1; level <= 3; level++) {
            assertSame(color, style.headline(level).decorationColor.get());
            assertSame(color, style.listLevel(level).markerColor.get());
        }
        assertEquals(7, style.listItemSpacing.get());
        assertEquals(7, style.listSpaceAbove.get());
        assertEquals(7, renderer.getBulletListSpacing());
        assertEquals(9, style.tableSpaceAbove.get());
        assertEquals(9, style.tableSpaceBelow.get());
        assertEquals(9, renderer.getTableMargin());
        assertEquals(5, style.tableCellPaddingLeft.get());
        assertEquals(5, style.tableCellPaddingRight.get());
        assertEquals(5, style.tableCellPaddingTop.get());
        assertEquals(5, style.tableCellPaddingBottom.get());
        assertEquals(5, renderer.getTableCellPadding());
        assertEquals(3, style.tableLineThickness.get());
        assertEquals(6, style.tableHeaderSeparatorThickness.get());
        assertSame(color, style.tableLineColor.get());
        assertSame(color, style.tableHeaderSeparatorColor.get());
    }

    @Test
    void colorsOfTheNeutralLookFollowTheUiTheme() {
        MarkdownTestRenderer renderer = new MarkdownTestRenderer("plain [link](https://example.invalid)", 300);
        MarkdownStyle style = renderer.getStyle();
        style.applyLook(MarkdownLook.NEUTRAL);
        renderer.tick();
        MarkdownTextFragment link = renderer.fragmentContaining("link");
        Component component = link.getRenderComponent();
        assertTrue(style.textColor.isFollowing());
        assertEquals(renderer.theme.ui_interface_generic_text_color.getColorInt(), style.textColor.argb());

        renderer.tick();
        assertSame(component, link.getRenderComponent());

        renderer.theme.ui_interface_generic_text_color = DrawableColor.of(1, 2, 3);
        renderer.theme.input_field_suggestions_text_color_selected = DrawableColor.of(4, 5, 6);
        renderer.tick();

        assertEquals(0xFF010203, style.textColor.argb());
        assertEquals(0xFF010203, style.textColor.get().getColorInt());
        assertEquals(0xFF040506, style.hyperlinkColor.argb());
        assertNotSame(component, link.getRenderComponent());
        assertEquals(0x040506, rgb(link.getRenderComponent()));
        assertEquals(1, renderer.parses);
        assertEquals(1, renderer.layouts);
    }

    @Test
    void mutedTextOfTheNeutralLookSitsBetweenTheTextAndTheBackgroundOfTheUiTheme() {
        MarkdownTestRenderer renderer = new MarkdownTestRenderer();
        MarkdownStyle style = renderer.getStyle();
        style.applyLook(MarkdownLook.NEUTRAL);
        renderer.theme.ui_interface_generic_text_color = DrawableColor.of(250, 100, 0);
        renderer.theme.ui_interface_background_color = DrawableColor.of(50, 100, 200);
        renderer.tick();

        for (ColorOption muted : List.of(style.quoteTextColor, style.imageCaptionColor, style.listNumberColor)) {
            int color = muted.argb();
            assertEquals(0xFF, color >>> 24);
            int red = (color >> 16) & 0xFF;
            int blue = color & 0xFF;
            // Closer to the text than to the background, but not the text color itself
            assertTrue((red > 150) && (red < 250), "red " + red);
            assertEquals(100, (color >> 8) & 0xFF);
            assertTrue((blue > 0) && (blue < 100), "blue " + blue);
        }

        // A dark theme with light text gets a muted color between its own two colors
        renderer.theme.ui_interface_generic_text_color = DrawableColor.of(255, 255, 255);
        renderer.theme.ui_interface_background_color = DrawableColor.of(0, 0, 0);
        renderer.tick();
        int gray = style.quoteTextColor.argb() & 0xFF;
        assertTrue((gray > 127) && (gray < 255), "gray " + gray);
    }

    @Test
    void colorThatGetsSetStopsFollowingTheUiTheme() {
        MarkdownTestRenderer renderer = new MarkdownTestRenderer();
        MarkdownStyle style = renderer.getStyle();
        style.applyLook(MarkdownLook.NEUTRAL);
        DrawableColor color = DrawableColor.of(9, 8, 7);

        style.textColor.set(color);
        renderer.theme.ui_interface_generic_text_color = DrawableColor.of(1, 2, 3);
        renderer.tick();

        assertFalse(style.textColor.isFollowing());
        assertSame(color, style.textColor.get());
        assertEquals(0xFF090807, style.textColor.argb());
    }

    @Test
    void renderColorGetsTheOpacityOfTheTextUnlessItIsTranslucentOrInvisible() {
        MarkdownTestRenderer renderer = new MarkdownTestRenderer();
        ColorOption color = renderer.getStyle().separatorColor;

        color.set(DrawableColor.of(10, 20, 30));
        assertEquals(0xFF0A141E, renderer.getRenderColor(color));
        renderer.setTextOpacity(0.5F);
        assertEquals(0x7F0A141E, renderer.getRenderColor(color));
        renderer.setTextOpacity(0.0F);
        assertEquals(0x000A141E, renderer.getRenderColor(color));

        // A translucent color keeps its own alpha, and a fully transparent one stays invisible
        renderer.setTextOpacity(1.0F);
        color.set(DrawableColor.of(10, 20, 30, 128));
        assertEquals(0x800A141E, renderer.getRenderColor(color));
        renderer.setTextOpacity(0.5F);
        assertEquals(0x400A141E, renderer.getRenderColor(color));
        color.set(DrawableColor.FULLY_TRANSPARENT);
        assertEquals(0, renderer.getRenderColor(color) >>> 24);
        renderer.setTextOpacity(1.0F);
        assertEquals(0, renderer.getRenderColor(color) >>> 24);
    }

    @Test
    void boldTextGetsItsOwnColorExceptInHeadlines() {
        MarkdownTestRenderer renderer = new MarkdownTestRenderer("plain **bold** text\n# headline **strong**", 2000);
        renderer.tick();
        assertFalse(renderer.getStyle().boldTextColor.isSet());
        assertNull(renderer.fragmentContaining("bold").getRenderComponent().getStyle().getColor());

        renderer.getStyle().boldTextColor.set(DrawableColor.of(1, 2, 3));
        renderer.getStyle().headline(1).color.set(DrawableColor.of(4, 5, 6));

        assertEquals(0x010203, rgb(renderer.fragmentContaining("bold").getRenderComponent()));
        assertNull(renderer.fragmentContaining("plain").getRenderComponent().getStyle().getColor());
        assertEquals(0x040506, rgb(renderer.fragmentContaining("strong").getRenderComponent()));
        assertEquals(1, renderer.parses);
        assertEquals(1, renderer.layouts);
    }

    @Test
    void optionsOfOneHeadlineLevelLeaveTheOtherLevelsAlone() {
        MarkdownTestRenderer renderer = new MarkdownTestRenderer("# first\n## second\n### third\ntext", 400);
        renderer.tick();
        float firstScale = renderer.fragmentContaining("first").getScale();
        float firstHeight = renderer.fragmentContaining("first").parentLine.getLineHeight();
        float thirdScale = renderer.fragmentContaining("third").getScale();
        float thirdHeight = renderer.fragmentContaining("third").parentLine.getLineHeight();

        renderer.getStyle().headline(2).scale.set(3.0F);
        renderer.getStyle().headline(2).color.set(DrawableColor.of(1, 2, 3));
        renderer.getStyle().headline(2).decoration.set(MarkdownHeadlineDecoration.NONE);
        renderer.getStyle().headline(2).linePadding.set(0.0F);
        renderer.tick();

        MarkdownTextFragment second = renderer.fragmentContaining("second");
        assertEquals(3.0F, second.getScale());
        assertEquals("second".length() * CHAR_WIDTH * 3.0F, second.getTextRenderWidth(), 0.001F);
        assertEquals(LINE_HEIGHT * 3.0F, second.parentLine.getLineHeight(), 0.001F);
        // The text stays at the top of its line, above the room for the decoration
        assertEquals(second.y, second.getTextY());
        assertEquals(0x010203, rgb(second.getRenderComponent()));
        assertEquals(firstScale, renderer.fragmentContaining("first").getScale());
        assertEquals(firstHeight, renderer.fragmentContaining("first").parentLine.getLineHeight());
        assertEquals(thirdScale, renderer.fragmentContaining("third").getScale());
        assertEquals(thirdHeight, renderer.fragmentContaining("third").parentLine.getLineHeight());
        assertNull(renderer.fragmentContaining("first").getRenderComponent().getStyle().getColor());
    }

    @Test
    void underlineOfTheClassicLookTakesRoomBelowEveryLineOfAHeadlineAndTheRuleOfThePixelLookOnlyBelowItsLastLine() {
        MarkdownTestRenderer classic = new MarkdownTestRenderer("# one two three four five six", 100);
        classic.tick();
        MarkdownTestRenderer pixel = new MarkdownTestRenderer("# one two three four five six", 100);
        pixel.setParentRenderScale(3.0F);
        pixel.getStyle().applyLook(MarkdownLook.PIXEL);
        pixel.tick();

        assertTrue(classic.lines.size() > 2);
        float underline = classic.lines.get(0).paddingBottom;
        assertTrue(underline > 0);
        for (MarkdownTextLine line : classic.lines) {
            assertEquals(underline, line.paddingBottom);
            assertEquals((LINE_HEIGHT * 2) + underline, line.getLineHeight());
        }
        assertTrue(pixel.lines.size() > 2);
        for (int i = 0; i < pixel.lines.size(); i++) {
            boolean last = (i == (pixel.lines.size() - 1));
            assertEquals(last, pixel.lines.get(i).paddingBottom > 0, "padding below line " + i);
            // Lines of the same headline keep the line spacing between them
            if (i > 0) assertEquals(pixel.lines.get(i - 1).offsetY + (LINE_HEIGHT * 2) + pixel.getLineSpacing(), pixel.lines.get(i).offsetY);
        }
    }

    @Test
    void separatorIsAsTallAsItsLineOrItsOrnament() {
        MarkdownTestRenderer renderer = new MarkdownTestRenderer("before\n---\nafter", 400);
        renderer.tick();
        MarkdownTextFragment separator = renderer.fragmentContaining("---");
        float thickness = renderer.getStyle().separatorThickness.get();

        assertEquals(MarkdownBlockType.SEPARATOR, separator.parentLine.blockType);
        assertEquals(thickness, separator.parentLine.getLineHeight());
        // The line is as thick as a pixel of the text
        renderer.setTextBaseScale(3.0F);
        renderer.tick();
        assertEquals(thickness * 3, renderer.fragmentContaining("---").parentLine.getLineHeight());

        renderer.setTextBaseScale(1.0F);
        renderer.setParentRenderScale(3.0F);
        renderer.getStyle().applyLook(MarkdownLook.PIXEL);
        renderer.tick();
        assertEquals(MarkdownSeparatorStyle.ORNAMENT, renderer.getStyle().separatorStyle.get());
        assertEquals(renderer.getStyle().separatorOrnamentSize.get(), renderer.fragmentContaining("---").parentLine.getLineHeight());

        renderer.getStyle().separatorThickness.set(renderer.getStyle().separatorOrnamentSize.get() + 2.0F);
        renderer.tick();
        assertEquals(renderer.getStyle().separatorOrnamentSize.get() + 2.0F, renderer.fragmentContaining("---").parentLine.getLineHeight());

        renderer.getStyle().separatorStyle.set(MarkdownSeparatorStyle.LINE);
        renderer.getStyle().separatorThickness.set(2.0F);
        renderer.tick();
        assertEquals(2, renderer.fragmentContaining("---").parentLine.getLineHeight());
    }

    @Test
    void fadeOfTheLeftSeparatorLineMirrorsTheFadeOfTheRightLine() {
        for (MarkdownPixelArt.Pattern pattern : MarkdownPixelArt.Pattern.values()) {
            for (int start = 0; start < 9; start++) {
                for (int length = 1; length < 12; length++) {
                    int end = start + length;
                    // The right line counts its pixels away from the ornament, and so does the left line, which runs the other way on screen
                    int rightPhase = start % pattern.period;
                    int leftPhase = MarkdownSeparatorPainter.mirroredPhase(end, pattern);
                    for (int i = 0; i < length; i++) {
                        boolean right = ((rightPhase + i) % pattern.period) == 0;
                        boolean left = ((leftPhase + (length - 1 - i)) % pattern.period) == 0;
                        assertEquals(right, left, pattern + " from " + start + " to " + end + " at " + i);
                    }
                }
            }
        }
    }

    @ParameterizedTest
    @EnumSource(Decoration.class)
    void decorationEndsBehindTheLastWordAndRunsThroughTheSpacesBetweenItsWords(Decoration decoration) {
        MarkdownTestRenderer renderer = new MarkdownTestRenderer(decoration.wrap("a ", "first second", " b"), 400);
        renderer.tick();
        MarkdownTextFragment first = renderer.fragmentContaining("first");
        MarkdownTextFragment second = renderer.fragmentContaining("second");

        assertEquals("first ", decoratedText(first.getRenderComponent(), decoration));
        assertFalse(decoration.end.test(first));
        // The fragment keeps the space behind its word, which still gets drawn
        assertEquals("second ", second.text);
        assertEquals("second ", second.getRenderComponent().getString());
        assertEquals("second", decoratedText(second.getRenderComponent(), decoration));
        assertTrue(decoration.end.test(second));
        assertEquals("", decoratedText(renderer.fragmentContaining("b").getRenderComponent(), decoration));
    }

    @ParameterizedTest
    @EnumSource(Decoration.class)
    void decorationEndsBehindTheLastWordOfALineTheTextWrapsAt(Decoration decoration) {
        // The line has room for "a first" and the space behind it, but not for the second word
        MarkdownTestRenderer renderer = new MarkdownTestRenderer(decoration.wrap("a ", "first second", " b"), 80);
        renderer.setAutoLineBreakingEnabled(true);
        renderer.tick();
        MarkdownTextFragment first = renderer.fragmentContaining("first");

        assertTrue(first.autoLineBreakAfter);
        assertNotSame(first.parentLine, renderer.fragmentContaining("second").parentLine);
        assertEquals("first", first.getRenderComponent().getString());
        assertEquals("first", decoratedText(first.getRenderComponent(), decoration));
    }

    @ParameterizedTest
    @EnumSource(Decoration.class)
    void decorationInATableCellEndsBehindItsLastWord(Decoration decoration) {
        MarkdownTestRenderer renderer = new MarkdownTestRenderer("| Head |\n| --- |\n| " + decoration.wrap("", "old", " new") + " |", 400);
        renderer.tick();
        MarkdownTextFragment old = MarkdownTestRenderer.fragmentContaining(renderer.tableFragment(0).tableContext.rows.get(1).cells.get(0).fragments, "old");

        assertEquals("old ", old.getRenderComponent().getString());
        assertEquals("old", decoratedText(old.getRenderComponent(), decoration));
    }

    @ParameterizedTest
    @EnumSource(Decoration.class)
    void decoratedTextKeepsTheWidthOfThePlainText(Decoration decoration) {
        MarkdownTestRenderer plain = new MarkdownTestRenderer("a word b", 400);
        MarkdownTestRenderer decorated = new MarkdownTestRenderer(decoration.wrap("a ", "word", " b"), 400);
        plain.tick();
        decorated.tick();

        assertEquals(plain.fragmentContaining("word").unscaledTextWidth, decorated.fragmentContaining("word").unscaledTextWidth);
        assertEquals(plain.fragmentContaining("b").x, decorated.fragmentContaining("b").x);
    }

    @Test
    void struckThroughAndUnderlinedTextEachEndWhereTheirOwnTextEnds() {
        MarkdownTestRenderer renderer = new MarkdownTestRenderer("++~~struck~~ under++ b", 400);
        renderer.tick();
        MarkdownTextFragment struck = renderer.fragmentContaining("struck");

        assertTrue(struck.strikethroughEnd);
        assertFalse(struck.underlineEnd);
        assertTrue(renderer.fragmentContaining("under").underlineEnd);
    }

    @Test
    void fontDrawsTheStrikethroughLineUnlessTheStyleKeepsItOnThePixelGrid() {
        MarkdownTestRenderer renderer = new MarkdownTestRenderer("a ~~struck~~ b", 400);
        renderer.setParentRenderScale(3.0F);
        renderer.tick();
        MarkdownTextFragment struck = renderer.fragmentContaining("struck");

        assertFalse(MarkdownStrikethroughPainter.drawsLine(struck));
        assertEquals("struck", decoratedText(struck.getRenderComponent(), Decoration.STRIKETHROUGH));

        renderer.getStyle().applyLook(MarkdownLook.PIXEL);
        renderer.tick();
        struck = renderer.fragmentContaining("struck");

        assertTrue(MarkdownStrikethroughPainter.drawsLine(struck));
        assertEquals("", decoratedText(struck.getRenderComponent(), Decoration.STRIKETHROUGH));
        assertEquals("struck ", struck.getRenderComponent().getString());
        assertFalse(MarkdownStrikethroughPainter.drawsLine(renderer.fragmentContaining("b")));

        // Changing the option alone reaches the text without a new parse
        int parses = renderer.parses;
        renderer.getStyle().snapStrikethrough.set(false);
        renderer.tick();

        assertEquals(parses, renderer.parses);
        assertFalse(MarkdownStrikethroughPainter.drawsLine(struck));
        assertEquals("struck", decoratedText(struck.getRenderComponent(), Decoration.STRIKETHROUGH));
    }

    @Test
    void strikethroughLineOnThePixelGridIsAsWideAsTheStruckText() {
        MarkdownTestRenderer renderer = new MarkdownTestRenderer("a ~~first second~~ b", 400);
        renderer.setParentRenderScale(3.0F);
        renderer.getStyle().applyLook(MarkdownLook.PIXEL);
        renderer.tick();

        // The line runs through the space between two struck through words, and ends behind the last one
        assertEquals(6 * CHAR_WIDTH, MarkdownStrikethroughPainter.getLineWidth(renderer.fragmentContaining("first")));
        assertEquals(6 * CHAR_WIDTH, MarkdownStrikethroughPainter.getLineWidth(renderer.fragmentContaining("second")));

        renderer.setOptimalWidth(80);
        renderer.setAutoLineBreakingEnabled(true);
        renderer.tick();
        MarkdownTextFragment first = renderer.fragmentContaining("first");

        assertTrue(first.autoLineBreakAfter);
        assertEquals(5 * CHAR_WIDTH, MarkdownStrikethroughPainter.getLineWidth(first));

        renderer.setOptimalWidth(400);
        renderer.setTextBaseScale(2.0F);
        renderer.tick();

        assertEquals(6 * CHAR_WIDTH * 2, MarkdownStrikethroughPainter.getLineWidth(renderer.fragmentContaining("second")));
    }

    /**
     * Returns the parts of the component that have the decoration.
     */
    private static String decoratedText(Component component, Decoration decoration) {
        StringBuilder decorated = new StringBuilder();
        component.visit((style, text) -> {
            if (decoration.style.test(style)) decorated.append(text);
            return Optional.empty();
        }, Style.EMPTY);
        return decorated.toString();
    }

    private static void assertOptionHasLookValue(MarkdownStyleOption<?> option, MarkdownLook look) {
        assertTrue(optionHasLookValue(option, look), () -> option.getKey() + " has " + option.getValue() + " instead of the " + look + " value " + option.getLookValue(look));
    }

    private static boolean optionHasLookValue(MarkdownStyleOption<?> option, MarkdownLook look) {
        Object value = option.getValue();
        Object lookValue = option.getLookValue(look);
        if ((value instanceof DrawableColor color) && (lookValue instanceof DrawableColor lookColor)) return color.getColorInt() == lookColor.getColorInt();
        return (value == null) ? (lookValue == null) : value.equals(lookValue);
    }

    /**
     * Gives the option a value that differs from its current one and from the values all looks give it.
     */
    private static void changeValue(MarkdownStyleOption<?> option) {
        Object before = option.getValue();
        if (option instanceof BooleanOption bool) {
            bool.set(!bool.get());
        } else if (option instanceof FloatOption size) {
            size.set(size.get() + 1.25F);
        } else if (option instanceof ColorOption color) {
            color.set(DrawableColor.of(12, 34, (color.argb() & 0xFF) ^ 0x55, 200));
        } else if (option instanceof EnumOption<?> mode) {
            setNextValue(mode);
        } else if (option instanceof FontOption font) {
            font.set(ResourceLocation.fromNamespaceAndPath("test", (font.get() == null) ? "font" : (font.get().getPath() + "_other")));
        }
        assertNotEquals(before, option.getValue(), () -> "value of " + option.getKey() + " did not change");
    }

    private static <E extends Enum<E>> void setNextValue(EnumOption<E> option) {
        E[] values = option.getValues();
        option.set(values[(option.get().ordinal() + 1) % values.length]);
    }

    @SuppressWarnings("unchecked")
    private static <T> void setSameValue(MarkdownStyleOption<T> option) {
        Object value = option.getValue();
        if ((option instanceof ColorOption color) && (value != null)) {
            // An equal color in another object is the same value
            color.set(DrawableColor.of((color.argb() >> 16) & 0xFF, (color.argb() >> 8) & 0xFF, color.argb() & 0xFF, color.argb() >>> 24));
        } else if ((option instanceof FontOption font) && (value != null)) {
            // An equal identifier in another object is the same value
            font.set(ResourceLocation.fromNamespaceAndPath(font.get().getNamespace(), font.get().getPath()));
        } else {
            option.setValue((T) value);
        }
    }

    /**
     * The decorations that draw a line through or below text.
     */
    private enum Decoration {

        STRIKETHROUGH("~~", Style::isStrikethrough, fragment -> fragment.strikethroughEnd),
        UNDERLINE("++", Style::isUnderlined, fragment -> fragment.underlineEnd);

        private final String marker;
        private final Predicate<Style> style;
        /** If the fragment is the last one of the decorated text. */
        private final Predicate<MarkdownTextFragment> end;

        Decoration(String marker, Predicate<Style> style, Predicate<MarkdownTextFragment> end) {
            this.marker = marker;
            this.style = style;
            this.end = end;
        }

        private String wrap(String before, String decorated, String after) {
            return before + this.marker + decorated + this.marker + after;
        }

    }

}

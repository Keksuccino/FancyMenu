package de.keksuccino.fancymenu.util.rendering.text.markdown;

import de.keksuccino.fancymenu.util.rendering.text.markdown.style.MarkdownLook;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Covers the text scale and the render scale: what grows with the text, how text scales and positions snap to whole screen pixels,
 * and where the text of a fragment gets drawn.
 */
class MarkdownScalingTest {

    private static final int CHAR_WIDTH = 6;
    private static final int LINE_HEIGHT = 9;
    private static final float EPSILON = 0.0001F;
    private static final String TEXT = "# headline\nbefore\n```\nfirst\nmiddle\nlast\n```\n- bullet\n  - nested bullet\n- second bullet\n\n> quote\n\nafter `inline code` end";

    @ParameterizedTest
    @CsvSource({"1.0, 1.0", "1.0, 2.0", "1.0, 3.0", "1.6, 3.0", "1.2, 3.0", "0.5, 3.0", "0.1, 2.0", "1.3, 2.5", "2.0, 1.5", "0.75, 4.0", "3.7, 1.0"})
    void snappedTextScaleMakesOneFontPixelCoverAWholeNumberOfScreenPixels(float baseScale, float renderScale) {
        MarkdownTestRenderer renderer = new MarkdownTestRenderer("# headline\ntext", 2000);
        renderer.setParentRenderScale(renderScale);
        renderer.getStyle().snapTextScale.set(true);
        renderer.setTextBaseScale(baseScale);
        renderer.tick();

        for (MarkdownTextFragment fragment : renderer.fragments) {
            float screenPixelsPerFontPixel = fragment.getScale() * renderScale;
            assertEquals(Math.round(screenPixelsPerFontPixel), screenPixelsPerFontPixel, 0.0001F);
            assertTrue(screenPixelsPerFontPixel >= 1.0F, "a font pixel is smaller than a screen pixel");
            // Rounding moves the size by half a screen pixel at most, except where it keeps text from vanishing
            float wanted = ((fragment.headlineType == MarkdownTextFragment.HeadlineType.NONE) ? 1.0F : 2.0F) * baseScale * renderScale;
            assertTrue(Math.abs(screenPixelsPerFontPixel - Math.max(1.0F, wanted)) <= 0.5001F, "the scale got rounded too far");
        }
    }

    @Test
    void textScaleStaysAsItIsWithoutSnapping() {
        MarkdownTestRenderer renderer = new MarkdownTestRenderer("# headline\ntext", 2000);
        renderer.setTextBaseScale(1.3F);
        renderer.tick();

        assertEquals(1.3F, renderer.fragmentContaining("text").getScale());
        assertEquals(2.6F, renderer.fragmentContaining("headline").getScale());
    }

    @ParameterizedTest
    @ValueSource(floats = {0.0F, -0.5F, Float.NaN, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY})
    void brokenTextScaleHidesTheTextInsteadOfBreakingTheLayout(float scale) {
        for (boolean snap : new boolean[] {false, true}) {
            MarkdownTestRenderer renderer = new MarkdownTestRenderer(TEXT, 2000);
            renderer.setParentRenderScale(2.0F);
            renderer.getStyle().snapTextScale.set(snap);
            renderer.setTextBaseScale(scale);
            renderer.setX(7.25F).setY(7.25F);
            renderer.tick();

            for (MarkdownTextFragment fragment : renderer.fragments) {
                assertEquals(0.0F, fragment.getScale());
                // Room in front of text grows with the text, so text without a size has none
                assertEquals(fragment.x, fragment.getTextX());
                assertEquals(0.0F, fragment.getTextRenderX());
                assertEquals(0.0F, fragment.getTextRenderY());
            }
        }
    }

    @ParameterizedTest
    @ValueSource(floats = {0.5F, 0.75F, 1.2F, 1.6F, 2.0F})
    void roomInFrontOfTextGrowsWithTheTextAndRenderCoordinatesAreTheTextOriginDividedByTheTextScale(float scale) {
        MarkdownTestRenderer normal = new MarkdownTestRenderer(TEXT, 2000);
        normal.tick();
        MarkdownTestRenderer scaled = new MarkdownTestRenderer(TEXT, 2000);
        scaled.setTextBaseScale(scale);
        scaled.setX(17.375F).setY(-4.625F);
        scaled.tick();

        assertEquals(normal.fragments.size(), scaled.fragments.size());
        for (int i = 0; i < normal.fragments.size(); i++) {
            MarkdownTextFragment normalFragment = normal.fragments.get(i);
            MarkdownTextFragment fragment = scaled.fragments.get(i);
            assertEquals((normalFragment.getTextX() - normalFragment.x) * scale, fragment.getTextX() - fragment.x, EPSILON);
            assertEquals(fragment.getTextX() / fragment.getScale(), fragment.getTextRenderX(), EPSILON);
            assertEquals(fragment.getTextY() / fragment.getScale(), fragment.getTextRenderY(), EPSILON);
        }
        // List items and code blocks keep room in front of their text
        assertTrue(normal.fragmentContaining("bullet").getTextX() > normal.fragmentContaining("bullet").x);
        assertTrue(normal.fragmentContaining("first").getTextX() > normal.fragmentContaining("first").x);
        // Text without room in front of it starts exactly at the fractional position of its fragment
        MarkdownTextFragment plain = scaled.fragmentContaining("before");
        assertEquals(17.375F + scaled.scaling.padding(), plain.x);
        assertEquals(plain.x, plain.getTextX());
        assertEquals(plain.y, plain.getTextY());
    }

    @ParameterizedTest
    @ValueSource(floats = {0.5F, 1.0F, 1.5F, 2.0F, 3.0F})
    void textOfEveryFragmentStaysInsideItsLineAndItsOwnWidth(float scale) {
        MarkdownTestRenderer renderer = new MarkdownTestRenderer(TEXT, 2000);
        renderer.setTextBaseScale(scale);
        renderer.setX(10).setY(20);
        renderer.tick();

        for (MarkdownTextLine line : renderer.lines) {
            float lineTop = 20 + line.offsetY;
            float lineBottom = lineTop + line.getLineHeight();
            for (MarkdownTextFragment fragment : line.fragments) {
                assertTrue(fragment.getTextY() >= lineTop, () -> "text of '" + fragment.text + "' starts above its line");
                assertTrue((fragment.getTextY() + fragment.getTextHeight()) <= (lineBottom + 0.001F), () -> "text of '" + fragment.text + "' ends below its line");
                assertTrue(fragment.getTextX() >= fragment.x, () -> "text of '" + fragment.text + "' starts left of the fragment");
                assertTrue((fragment.getTextX() + fragment.getTextWidth()) <= (fragment.x + fragment.getRenderWidth() + 0.001F), () -> "text of '" + fragment.text + "' ends right of the fragment");
            }
        }
    }

    @Test
    void paddingsOfCodeAndTheSpacingOfListItemsGrowWithTheText() {
        MarkdownTestRenderer normal = new MarkdownTestRenderer(TEXT, 2000);
        normal.setBulletListSpacing(4);
        normal.tick();
        MarkdownTestRenderer scaled = new MarkdownTestRenderer(TEXT, 2000);
        scaled.setBulletListSpacing(4);
        scaled.setTextBaseScale(2.0F);
        scaled.tick();

        for (String text : new String[] {"first", "last"}) {
            assertEquals(2 * (normal.fragmentContaining(text).parentLine.getLineHeight() - LINE_HEIGHT), scaled.fragmentContaining(text).parentLine.getLineHeight() - (2 * LINE_HEIGHT), text);
        }
        assertEquals(2 * (normal.fragmentContaining("first").getTextY() - normal.fragmentContaining("first").y), scaled.fragmentContaining("first").getTextY() - scaled.fragmentContaining("first").y);
        for (String text : new String[] {"middle", "inline"}) {
            MarkdownTextFragment normalFragment = normal.fragmentContaining(text);
            MarkdownTextFragment scaledFragment = scaled.fragmentContaining(text);
            assertEquals(2 * (normalFragment.getRenderWidth() - (normalFragment.text.length() * CHAR_WIDTH)), scaledFragment.getRenderWidth() - (scaledFragment.text.length() * CHAR_WIDTH * 2), text);
        }
        // The line spacing stays as it is
        assertEquals(2 * (bulletGap(normal) - normal.getLineSpacing()), bulletGap(scaled) - scaled.getLineSpacing());
    }

    @Test
    void sizesOfTheStyleOnlyGrowWithTheTextIfTheStyleSaysSo() {
        MarkdownTestRenderer renderer = new MarkdownTestRenderer("one\ntwo", 2000);
        renderer.setBorder(5);
        renderer.setLineSpacing(3);
        renderer.setTextBaseScale(2.0F);
        renderer.tick();
        MarkdownTextLine one = renderer.fragmentContaining("one").parentLine;
        MarkdownTextLine two = renderer.fragmentContaining("two").parentLine;

        assertEquals(5, one.offsetY);
        assertEquals(5, one.offsetX);
        assertEquals(5 + (LINE_HEIGHT * 2) + 3, two.offsetY);

        renderer.getStyle().scaleSizesWithText.set(true);
        renderer.tick();
        one = renderer.fragmentContaining("one").parentLine;
        two = renderer.fragmentContaining("two").parentLine;

        assertEquals(10, one.offsetY);
        assertEquals(10, one.offsetX);
        assertEquals(10 + (LINE_HEIGHT * 2) + 6, two.offsetY);
        assertEquals(("one".length() * CHAR_WIDTH * 2) + 20, renderer.realWidth);
    }

    @Test
    void changedRenderScaleLaysTheLinesOutAgainOnlyWhileTextScalesGetSnapped() {
        MarkdownTestRenderer renderer = new MarkdownTestRenderer("text", 2000);
        renderer.setParentRenderScale(2.0F);
        renderer.tick();
        renderer.setParentRenderScale(3.0F);
        renderer.tick();
        assertEquals(1, renderer.layouts);

        renderer.getStyle().snapTextScale.set(true);
        renderer.setTextBaseScale(1.2F);
        renderer.tick();
        assertEquals(2, renderer.layouts);
        assertEquals(4.0F / 3.0F, renderer.fragmentContaining("text").getScale());

        renderer.setParentRenderScale(2.0F);
        renderer.tick();
        assertEquals(3, renderer.layouts);
        assertEquals(1.0F, renderer.fragmentContaining("text").getScale());

        renderer.tick();
        assertEquals(3, renderer.layouts);
    }

    @Test
    void snappedPositionsPutEveryLineOnWholeScreenPixels() {
        MarkdownTestRenderer renderer = new MarkdownTestRenderer("one\n^^^\ntwo\n^^^\n- item\n\n> quote", 201);
        renderer.setParentRenderScale(3.0F);
        renderer.getStyle().applyLook(MarkdownLook.PIXEL);
        renderer.setX(10.4F).setY(-37.77F);
        renderer.tick();

        for (MarkdownTextLine line : renderer.lines) {
            assertOnScreenPixel(renderer.getX() + renderer.scaling.lineOffsetX(line), 3.0F);
            assertOnScreenPixel(line.getRenderY(), 3.0F);
            for (MarkdownTextFragment fragment : line.fragments) {
                assertEquals(line.getRenderY(), fragment.getRenderLineY());
            }
            // Positions get rounded down, by less than one screen pixel
            float moved = (renderer.getY() + line.offsetY) - line.getRenderY();
            assertTrue((moved >= 0.0F) && (moved < (1.0F / 3.0F) + 0.0001F));
        }
    }

    @Test
    void snappedPositionsKeepCenteredLinesOnTheGridOfTheStyle() {
        // The line is 18 pixels wide, so it has half a pixel left over when it gets centered in a text area with an odd width
        MarkdownTestRenderer renderer = new MarkdownTestRenderer("^^^\nmid\n^^^", 109);
        renderer.setParentRenderScale(3.0F);
        renderer.getStyle().applyLook(MarkdownLook.PIXEL);
        renderer.tick();
        float padding = renderer.getStyle().padding.get();

        assertEquals(padding + 41, renderer.fragmentContaining("mid").parentLine.offsetX);

        renderer.getStyle().snapPositions.set(false);
        renderer.setOptimalWidth(110);
        renderer.setOptimalWidth(109);
        renderer.tick();

        assertEquals(padding + 41.5F, renderer.fragmentContaining("mid").parentLine.offsetX);
    }

    @Test
    void positionsStayAsTheyAreWithoutSnapping() {
        MarkdownTestRenderer renderer = new MarkdownTestRenderer("one\ntwo", 200);
        renderer.setX(10.4F).setY(-37.77F);
        renderer.tick();

        for (MarkdownTextLine line : renderer.lines) {
            assertEquals(renderer.getY() + line.offsetY, line.getRenderY());
            assertEquals(line.offsetX, renderer.scaling.lineOffsetX(line));
        }
    }

    /**
     * The space between the first list item and the second one of the same level.
     */
    private static float bulletGap(MarkdownTestRenderer renderer) {
        MarkdownTextLine nested = renderer.fragmentContaining("nested").parentLine;
        MarkdownTextLine second = renderer.fragmentContaining("second").parentLine;
        return second.offsetY - (nested.offsetY + nested.getLineHeight());
    }

    private static void assertOnScreenPixel(float guiPosition, float renderScale) {
        float screenPosition = guiPosition * renderScale;
        assertEquals(Math.round(screenPosition), screenPosition, 0.001F);
    }

}

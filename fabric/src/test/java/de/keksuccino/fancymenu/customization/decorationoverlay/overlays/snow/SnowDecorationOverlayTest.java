package de.keksuccino.fancymenu.customization.decorationoverlay.overlays.snow;

import de.keksuccino.fancymenu.util.properties.PropertyContainer;
import de.keksuccino.fancymenu.util.properties.PropertyContainerSet;
import de.keksuccino.fancymenu.util.rendering.overlay.CollisionAreaBounds;
import de.keksuccino.fancymenu.util.rendering.overlay.pixel.PixelRandom;
import de.keksuccino.fancymenu.util.rendering.overlay.pixel.PixelSurfaces;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SnowDecorationOverlayTest {

    private static final CollisionAreaBounds BUTTON = new CollisionAreaBounds(165, 92, 150, 18);
    /** Vanilla button columns leave only 4 pixels between two buttons */
    private static final CollisionAreaBounds UPPER = new CollisionAreaBounds(165, 68, 150, 20);
    private static final CollisionAreaBounds LOWER = new CollisionAreaBounds(165, 92, 150, 20);

    @Test
    void anOldLayoutKeepsItsSettings() {
        PropertyContainer serialized = new PropertyContainer("decoration_overlay");
        serialized.putProperty("overlay_type", "snowfall");
        serialized.putProperty("show_decoration_overlay", "true");
        serialized.putProperty("snow_intensity", "1.5");
        serialized.putProperty("snow_scale", "2.0");
        serialized.putProperty("snow_speed", "0.5");
        serialized.putProperty("snow_accumulation", "false");
        serialized.putProperty("snow_color_hex", "#FFC0CB");

        SnowDecorationOverlay overlay = deserialize(serialized);

        assertEquals(150, overlay.amount.getPercent());
        assertEquals(2, overlay.size.get());
        assertEquals(0.5F, overlay.snowSpeed.getFloat());
        assertFalse(overlay.snowAccumulation.tryGetNonNullElse(true));
        assertEquals("#FFC0CB", overlay.snowColorHex.get());
    }

    @Test
    void savedLayoutsWriteTheNewOptionsOnly() {
        SnowDecorationOverlay original = new SnowDecorationOverlay();
        original.amount.property.set(250);
        original.size.property.set(3);

        PropertyContainer written = new SnowDecorationOverlayBuilder()._serialize(original);

        assertEquals("250", written.getValue("amount"));
        assertEquals("3", written.getValue("size"));
        assertNull(written.getValue("snow_intensity"));
        assertNull(written.getValue("snow_scale"));
        SnowDecorationOverlay loaded = deserialize(written);
        assertEquals(250, loaded.amount.getPercent());
        assertEquals(3, loaded.size.get());
    }

    @Test
    void buryingACapInSnowNeverGoesPastItsLimits() {
        SnowPile pile = elementPile(1);
        for (int k = 0; k < 400; k++) pile.deposit(k % pile.columns, 1.2F);
        for (int i = 0; i < pile.columns; i++) assertTrue(pile.heights[i] <= pile.limit(i) + 1.0E-5F, "column " + i);
        assertEquals(SnowPile.ELEMENT_MAX_HEIGHT, pile.heights[75], 1.0E-4F);
    }

    @Test
    void steepStepsSlumpWithoutLosingSnow() {
        SnowPile pile = floorPile();
        Arrays.fill(pile.heights, 0.0F);
        pile.heights[200] = 5.0F;
        float before = sum(pile.heights);
        pile.deposit(200, 0.0F);
        // Slumping moves snow, it never adds or removes any
        assertEquals(before, sum(pile.heights), 1.0E-4F);
        assertTrue(pile.heights[200] - pile.heights[201] <= 1.1F + 1.0E-4F);
        assertTrue(pile.heights[201] > 0.0F);
    }

    @Test
    void capsMeltAwayAndIciclesGrowToTheirLengthUnderTheirElement() {
        SnowPile pile = elementPile(1);
        Arrays.fill(pile.heights, 1.0F);
        for (int k = 0; k < 210; k++) pile.advance(1.0F);
        assertEquals(0.0F, pile.heights[50], 0.0F);
        for (int k = 0; k < pile.icicleLength.length; k++) {
            assertTrue(pile.icicleLength[k] >= pile.icicleMaxLength[k]);
            assertTrue(pile.icicleLength[k] < pile.icicleMaxLength[k] + 1.0F);
            assertTrue((pile.icicleX[k] >= BUTTON.x()) && (pile.icicleX[k] < BUTTON.x() + BUTTON.width()));
        }
        assertEquals(0, floorPile().icicleX.length, "the floor has no icicles");
    }

    @Test
    void biggerSizesUseBiggerColumnsAndRows() {
        SnowPile pile = elementPile(3);
        assertEquals(50 + 2, pile.columns);
        Arrays.fill(pile.heights, 2.0F);
        assertEquals(92 - 6, pile.topY(10));
        assertEquals(1, pile.columnAt(165.0F));
    }

    @Test
    void thePileOnlyAsksToBeDrawnAgainWhenARoundedHeightChanged() {
        SnowPile pile = floorPile();
        pile.needsDraw = false;
        // Nothing drawn yet means every column counts as height 0
        Arrays.fill(pile.heights, 0.2F);
        pile.advance(0.0F);
        assertFalse(pile.needsDraw);
        pile.heights[5] = 0.6F;
        pile.advance(0.0F);
        assertTrue(pile.needsDraw);
    }

    @Test
    void capsStayOutOfTheElementRightAbove() {
        PixelSurfaces<Void> surfaces = new PixelSurfaces<>();
        surfaces.update(List.of(UPPER, LOWER), 480, 270);
        PixelSurfaces.Surface<Void> lowerSurface = surfaces.elements().get(1);
        SnowPile pile = new SnowPile(lowerSurface, 1, new PixelRandom(7));
        pile.fitBetweenElements(lowerSurface, surfaces.elements());
        for (int k = 0; k < 400; k++) pile.deposit(k % pile.columns, 1.2F);
        assertEquals(4.0F, pile.heights[75], 1.0E-4F);
        // The overhang columns reach past the upper button and keep their rounded ends
        assertEquals(elementPile(1).limit(0), pile.limit(0), 1.0E-5F);

        SnowPile big = new SnowPile(lowerSurface, 3, new PixelRandom(7));
        big.fitBetweenElements(lowerSurface, surfaces.elements());
        for (int k = 0; k < 400; k++) big.deposit(k % big.columns, 1.2F);
        assertEquals(1.0F, big.heights[20], 1.0E-4F);
        assertTrue(big.topY(20) >= UPPER.y() + UPPER.height());
    }

    @Test
    void iciclesStayOutOfTheElementRightBelow() {
        PixelSurfaces<Void> surfaces = new PixelSurfaces<>();
        surfaces.update(List.of(UPPER, LOWER), 480, 270);
        PixelSurfaces.Surface<Void> upperSurface = surfaces.elements().getFirst();
        for (int scale = 1; scale <= 3; scale++) {
            SnowPile pile = new SnowPile(upperSurface, scale, new PixelRandom(7));
            pile.fitBetweenElements(upperSurface, surfaces.elements());
            for (int k = 0; k < 200; k++) pile.advance(1.0F);
            for (int k = 0; k < pile.icicleLength.length; k++) {
                assertTrue((int)pile.icicleLength[k] * scale <= 4, "scale " + scale + " icicle " + k);
            }
        }
    }

    @NotNull
    private static SnowPile elementPile(int scale) {
        PixelSurfaces<Void> surfaces = new PixelSurfaces<>();
        surfaces.update(List.of(BUTTON), 480, 270);
        return new SnowPile(surfaces.elements().getFirst(), scale, new PixelRandom(7));
    }

    @NotNull
    private static SnowPile floorPile() {
        PixelSurfaces<Void> surfaces = new PixelSurfaces<>();
        surfaces.update(List.of(), 480, 270);
        return new SnowPile(surfaces.floor(), 1, new PixelRandom(7));
    }

    private static float sum(@NotNull float[] values) {
        float total = 0.0F;
        for (float value : values) total += value;
        return total;
    }

    private static SnowDecorationOverlay deserialize(PropertyContainer serialized) {
        PropertyContainerSet layout = new PropertyContainerSet("fancymenu_layout");
        layout.putContainer(serialized);
        List<SnowDecorationOverlay> instances = new SnowDecorationOverlayBuilder()._deserializeAll(layout);
        assertEquals(1, instances.size());
        return instances.getFirst();
    }

}

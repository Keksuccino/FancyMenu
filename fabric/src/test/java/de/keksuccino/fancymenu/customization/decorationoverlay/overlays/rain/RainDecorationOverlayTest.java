package de.keksuccino.fancymenu.customization.decorationoverlay.overlays.rain;

import de.keksuccino.fancymenu.util.properties.PropertyContainer;
import de.keksuccino.fancymenu.util.properties.PropertyContainerSet;
import de.keksuccino.fancymenu.util.rendering.overlay.CollisionAreaBounds;
import de.keksuccino.fancymenu.util.rendering.overlay.pixel.PixelCanvas;
import de.keksuccino.fancymenu.util.rendering.overlay.pixel.PixelRandom;
import de.keksuccino.fancymenu.util.rendering.overlay.pixel.PixelSurfaces;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RainDecorationOverlayTest {

    private static final CollisionAreaBounds UPPER = new CollisionAreaBounds(165, 68, 150, 20);
    private static final CollisionAreaBounds LOWER = new CollisionAreaBounds(165, 92, 150, 20);

    @Test
    void anOldLayoutKeepsItsSettings() {
        PropertyContainer serialized = new PropertyContainer("decoration_overlay");
        serialized.putProperty("overlay_type", "rainfall");
        serialized.putProperty("rain_intensity", "0.5");
        serialized.putProperty("rain_scale", "3.0");
        serialized.putProperty("rain_thunder", "true");
        serialized.putProperty("rain_thunder_brightness", "0.4");
        serialized.putProperty("rain_puddles", "false");
        serialized.putProperty("rain_drips", "false");
        serialized.putProperty("rain_color_hex", "#A0FFA0");

        RainDecorationOverlay overlay = deserialize(serialized);

        assertEquals(50, overlay.amount.getPercent());
        assertEquals(3, overlay.size.get());
        assertTrue(overlay.rainThunder.tryGetNonNullElse(false));
        assertEquals(0.4F, overlay.rainThunderBrightness.getFloat());
        assertFalse(overlay.rainPuddles.tryGetNonNullElse(true));
        assertFalse(overlay.rainDrips.tryGetNonNullElse(true));
        assertEquals("#A0FFA0", overlay.rainColorHex.get());
    }

    @Test
    void savedLayoutsWriteTheNewOptionsOnly() {
        RainDecorationOverlay original = new RainDecorationOverlay();
        original.amount.property.set(175);
        original.size.property.set(2);

        PropertyContainer written = new RainDecorationOverlayBuilder()._serialize(original);

        assertNull(written.getValue("rain_intensity"));
        assertNull(written.getValue("rain_scale"));
        RainDecorationOverlay loaded = deserialize(written);
        assertEquals(175, loaded.amount.getPercent());
        assertEquals(2, loaded.size.get());
    }

    @Test
    void streakSpritesGetBuiltOnceAndSlopesStayInRange() {
        assertSame(RainArt.nearStreak(10, 20), RainArt.nearStreak(10, 20));
        assertSame(RainArt.farStreak(4, 20), RainArt.farStreak(4, 20));
        assertEquals(0, RainArt.slopeIndex(-1.0F));
        assertEquals(RainArt.SLOPE_STEPS - 1, RainArt.slopeIndex(3.0F));
    }

    @Test
    void aStrikeRunsThroughItsStagesInOrderAndEnds() {
        RainBolt bolt = new RainBolt();
        assertEquals(RainBolt.STAGE_NONE, bolt.stage());
        bolt.strike(new PixelRandom(3), 480, 270, 1);
        List<Integer> stages = new ArrayList<>(List.of(bolt.stage()));
        for (int step = 0; bolt.isActive() && (step < 1000); step++) {
            bolt.advance(0.005F);
            if (bolt.stage() != stages.get(stages.size() - 1)) stages.add(bolt.stage());
        }
        assertEquals(List.of(RainBolt.STAGE_STRIKE, RainBolt.STAGE_GAP, RainBolt.STAGE_RESTRIKE, RainBolt.STAGE_AFTERGLOW, RainBolt.STAGE_AFTERGLOW_FAINT, RainBolt.STAGE_NONE), stages);
    }

    @Test
    void theCanvasShowsTheBoltOnlyWhileItIsVisibleAndIsClearAfterwards() {
        PixelCanvas canvas = new PixelCanvas("test");
        canvas.resize(480, 270);
        RainBolt bolt = new RainBolt();
        bolt.strike(new PixelRandom(5), 480, 270, 1);

        assertTrue(bolt.drawInto(canvas));
        assertNotEquals(0, canvas.get(bolt.mainX[5], bolt.mainY[5]));
        advanceTo(bolt, RainBolt.STAGE_GAP);
        assertFalse(bolt.drawInto(canvas));
        assertEquals(0, countVisible(canvas));
        advanceTo(bolt, RainBolt.STAGE_RESTRIKE);
        assertTrue(bolt.drawInto(canvas));
        assertTrue(countVisible(canvas) > 0);
        advanceTo(bolt, RainBolt.STAGE_NONE);
        assertFalse(bolt.drawInto(canvas));
        assertEquals(0, countVisible(canvas));

        // Bigger sizes draw every point as a block
        RainBolt big = new RainBolt();
        big.strike(new PixelRandom(5), 240, 135, 2);
        big.drawInto(canvas);
        int x = big.mainX[3] * 2;
        int y = big.mainY[3] * 2;
        assertNotEquals(0, canvas.get(x, y));
        assertNotEquals(0, canvas.get(x + 1, y + 1));
    }

    private static void advanceTo(@NotNull RainBolt bolt, int stage) {
        for (int step = 0; (bolt.stage() != stage) && (step < 1000); step++) bolt.advance(0.005F);
        assertEquals(stage, bolt.stage());
    }

    private static int countVisible(@NotNull PixelCanvas canvas) {
        int count = 0;
        for (int pixel : canvas.pixels()) if ((pixel >>> 24) != 0) count++;
        return count;
    }

    @Test
    void dripsHangUnderElementsOnly() {
        PixelSurfaces<RainSurface> surfaces = new PixelSurfaces<>(surface -> new RainSurface(surface, new PixelRandom(3)));
        surfaces.update(List.of(UPPER, new CollisionAreaBounds(10, 10, 30, 10)), 480, 270);
        assertEquals(0, surfaces.floor().state().drips.length);
        for (PixelSurfaces.Surface<RainSurface> element : surfaces.elements()) {
            RainSurface state = element.state();
            assertTrue(state.drips.length > 0);
            for (RainSurface.Drip drip : state.drips) {
                int x = state.dripX(drip, 1);
                assertTrue((x >= element.x()) && (x < element.right()), "drip at " + x);
            }
        }
    }

    @Test
    void dripsNeverHangIntoTheElementBelowAndStillLandOnIt() {
        PixelSurfaces<RainSurface> surfaces = new PixelSurfaces<>(surface -> new RainSurface(surface, new PixelRandom(3)));
        surfaces.update(List.of(UPPER, LOWER), 480, 270);
        PixelSurfaces.Surface<RainSurface> upper = surfaces.elements().get(0);
        for (int scale = 1; scale <= 3; scale++) {
            upper.state().fitDrips(upper, surfaces.elements(), scale);
            for (RainSurface.Drip drip : upper.state().drips) {
                drip.progress = 0.9F;
                assertTrue(drip.stage(scale) * scale <= 4, "scale " + scale);
                // The fall starts above the row a drip lands on when it reaches the lower button
                assertTrue(88 + drip.fallStartOffset(scale) < 92 - scale || drip.maxStage(scale) == 0, "scale " + scale);
            }
        }
    }

    private static RainDecorationOverlay deserialize(PropertyContainer serialized) {
        PropertyContainerSet layout = new PropertyContainerSet("fancymenu_layout");
        layout.putContainer(serialized);
        List<RainDecorationOverlay> instances = new RainDecorationOverlayBuilder()._deserializeAll(layout);
        assertEquals(1, instances.size());
        return instances.get(0);
    }

}

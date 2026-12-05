package de.keksuccino.fancymenu.customization.decorationoverlay.overlays.firefly;

import de.keksuccino.fancymenu.customization.decorationoverlay.DecorationOverlayLook;
import de.keksuccino.fancymenu.util.properties.PropertyContainer;
import de.keksuccino.fancymenu.util.properties.PropertyContainerSet;
import de.keksuccino.fancymenu.util.rendering.overlay.CollisionAreaBounds;
import de.keksuccino.fancymenu.util.rendering.overlay.pixel.PixelRandom;
import de.keksuccino.fancymenu.util.rendering.overlay.pixel.PixelSurfaces;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FireflyDecorationOverlayTest {

    @Test
    void olderLayoutsLoadInTheSimpleLookWithTheirSettings() {
        PropertyContainer serialized = new PropertyContainer("decoration_overlay");
        serialized.putProperty("overlay_type", "fireflies");
        serialized.putProperty("show_decoration_overlay", "true");
        serialized.putProperty("firefly_color_hex", "#80C0FF");
        serialized.putProperty("firefly_scale", "2.0");

        FireflyDecorationOverlay overlay = deserialize(serialized);
        overlay.refreshSettings();

        assertAll(() -> assertEquals(DecorationOverlayLook.SIMPLE, overlay.look.get()), () -> assertTrue(overlay.isSimple()), () -> assertEquals(0x80C0FF, overlay.getArt().color & 0xFFFFFF), () -> assertEquals(2, FireflyDecorationOverlay.snapScale(overlay.fireflyScale.getFloat())));
    }

    @Test
    void theColorDecidesTheArtAndItsAlphaTheTint() {
        FireflyArt art = FireflyArt.of(0xFF40A0FF);
        FireflyArt translucent = FireflyArt.of(0x8040A0FF);
        assertAll(() -> assertSame(FireflyArt.DEFAULT, FireflyArt.of(0xFFFFE08A)), () -> assertSame(FireflyArt.DEFAULT, FireflyArt.of(0x00FFE08A)), () -> assertEquals(-1, FireflyArt.DEFAULT.tint), () -> assertEquals(0xFF40A0FF, art.simple[2].color('c')), () -> assertEquals(-1, art.tint), () -> assertEquals(0x80FFFFFF, translucent.tint));
    }

    @Test
    void flashesEndAndComeBackLater() {
        PixelRandom random = new PixelRandom(5);
        Firefly firefly = new Firefly();
        firefly.nextFlash = 0.05F;
        assertFalse(firefly.advanceFlash(0.04F, random, true));
        assertTrue(firefly.advanceFlash(0.04F, random, true), "the flash starts once its time is up");
        int steps = 0;
        while ((firefly.flashTime >= 0.0F) && (steps++ < 100)) firefly.advanceFlash(0.05F, random, true);
        assertAll(() -> assertEquals(-1.0F, firefly.flashTime), () -> assertTrue(firefly.nextFlash > 0.0F));
    }

    @Test
    void aFlashNearbyPullsDarkFirefliesForward() {
        Firefly waiting = new Firefly();
        waiting.nextFlash = 2.0F;
        Firefly almost = new Firefly();
        almost.nextFlash = 0.3F;
        Firefly glowing = new Firefly();
        glowing.flashTime = 0.2F;
        glowing.nextFlash = 3.0F;

        waiting.nudge();
        almost.nudge();
        glowing.nudge();

        assertAll(() -> assertTrue(waiting.nextFlash < 2.0F), () -> assertEquals(0.3F, almost.nextFlash), () -> assertEquals(3.0F, glowing.nextFlash));
    }

    @Test
    void firefliesRestingOnElementsAreElementContentAndOnTheFloorScreenContent() {
        FireflyDecorationOverlay overlay = new FireflyDecorationOverlay();
        PixelSurfaces<Void> surfaces = new PixelSurfaces<>();
        surfaces.update(List.of(new CollisionAreaBounds(100, 80, 60, 20)), 480, 270);
        Firefly onElement = new Firefly();
        Firefly onFloor = new Firefly();

        for (int i = 0; i < 20; i++) {
            overlay.aimAt(onElement, surfaces.elements().getFirst(), 270);
            float x = onElement.targetX;
            float y = onElement.targetY;
            // On one of the four edges of the element
            assertTrue((x >= 100.0F) && (x < 160.0F) && (y >= 79.0F) && (y <= 100.0F), "spot " + x + "," + y);
            assertTrue(onElement.targetOnElement);
        }
        overlay.aimAt(onFloor, surfaces.floor(), 270);
        assertAll(() -> assertFalse(onFloor.targetOnElement), () -> assertEquals(269.0F, onFloor.targetY));

        onElement.state = Firefly.LANDING;
        assertFalse(FireflyDecorationOverlay.isRestingOnElement(onElement), "still flying to the element");
        onElement.state = Firefly.LANDED;
        onFloor.state = Firefly.LANDED;
        assertAll(() -> assertTrue(FireflyDecorationOverlay.isRestingOnElement(onElement)), () -> assertFalse(FireflyDecorationOverlay.isRestingOnElement(onFloor)));
    }

    @Test
    void scaleSnapsToWholeNumbers() {
        assertAll(() -> assertEquals(1, FireflyDecorationOverlay.snapScale(1.0F)), () -> assertEquals(1, FireflyDecorationOverlay.snapScale(1.4F)), () -> assertEquals(2, FireflyDecorationOverlay.snapScale(1.5F)), () -> assertEquals(4, FireflyDecorationOverlay.snapScale(9.0F)), () -> assertEquals(1, FireflyDecorationOverlay.snapScale(0.2F)), () -> assertEquals(1, FireflyDecorationOverlay.snapScale(Float.NaN)));
    }

    private static FireflyDecorationOverlay deserialize(PropertyContainer serialized) {
        PropertyContainerSet layout = new PropertyContainerSet("fancymenu_layout");
        layout.putContainer(serialized);
        List<FireflyDecorationOverlay> instances = new FireflyDecorationOverlayBuilder()._deserializeAll(layout);
        assertEquals(1, instances.size());
        return instances.getFirst();
    }

}

package de.keksuccino.fancymenu.customization.decorationoverlay.overlays.fireworks;

import de.keksuccino.fancymenu.util.properties.PropertyContainer;
import de.keksuccino.fancymenu.util.properties.PropertyContainerSet;
import de.keksuccino.fancymenu.util.rendering.overlay.pixel.PixelRandom;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FireworksDecorationOverlayTest {

    private static final float STEP = 1.0F / 60.0F;

    @Test
    void anOldLayoutKeepsItsSettings() {
        PropertyContainer serialized = new PropertyContainer("decoration_overlay");
        serialized.putProperty("overlay_type", "fireworks");
        serialized.putProperty("fireworks_amount", "0.1");
        serialized.putProperty("fireworks_scale", "2.0");
        serialized.putProperty("fireworks_explosion_size", "1.5");
        serialized.putProperty("fireworks_show_rockets", "false");

        FireworksDecorationOverlay overlay = deserialize(serialized);

        assertEquals(25, overlay.amount.getPercent());
        assertEquals(2, overlay.size.get());
        assertEquals(1.5F, overlay.fireworksExplosionSize.getFloat());
        assertFalse(overlay.fireworksShowRockets.tryGetNonNullElse(true));
    }

    @Test
    void savedLayoutsWriteTheNewOptionsOnly() {
        FireworksDecorationOverlay original = new FireworksDecorationOverlay();
        original.amount.property.set(300);

        PropertyContainer written = new FireworksDecorationOverlayBuilder()._serialize(original);

        assertNull(written.getValue("fireworks_amount"));
        assertNull(written.getValue("fireworks_scale"));
        assertEquals(300, deserialize(written).amount.getPercent());
    }

    @Test
    void rocketsLaunchAtTheirRateAndBurstOnTheScreen() {
        FireworksShow show = new FireworksShow();
        PixelRandom random = new PixelRandom(11);
        int bursts = 0;
        for (int frame = 0; frame < 60 * 30; frame++) {
            int flashesBefore = show.flashCount;
            show.update(STEP, random, 480, 270, 0.8F, 1.0F, true);
            if (show.flashCount > flashesBefore) {
                bursts++;
                FireworksShow.Flash flash = show.flashes[show.flashCount - 1];
                assertTrue((flash.x >= 0.0F) && (flash.x <= 480.0F) && (flash.y >= 0.0F) && (flash.y <= 270.0F), "burst at " + flash.x + "," + flash.y);
            }
        }
        // 0.8 rockets per second over 30 seconds
        assertTrue((bursts >= 22) && (bursts <= 25), bursts + " bursts");
    }

    @Test
    void starsBurnOutAndTheirObjectsGetReused() {
        FireworksShow show = new FireworksShow();
        show.burst(240.0F, 80.0F, FireworksShow.SHAPE_DOUBLE_RING, new PixelRandom(6), 1.0F);
        FireworksShow.Star first = show.stars[0];
        PixelRandom random = new PixelRandom(1);
        for (int frame = 0; frame < 60 * 3; frame++) show.update(STEP, random, 480, 270, 0.0F, 1.0F, true);
        assertEquals(0, show.starCount);
        assertEquals(0, show.flashCount);
        show.burst(100.0F, 50.0F, FireworksShow.SHAPE_GLITTER, random, 1.0F);
        boolean reused = false;
        for (int i = 0; i < show.starCount; i++) reused |= show.stars[i] == first;
        assertTrue(reused);
    }

    @Test
    void hiddenRocketsLeaveNoSparks() {
        FireworksShow show = new FireworksShow();
        PixelRandom random = new PixelRandom(2);
        show.launch(random, 480, 270);
        // Rockets climb for at least 0.9 seconds, so this one is still on its way after 40 frames
        for (int frame = 0; frame < 30; frame++) show.update(STEP, random, 480, 270, 0.0F, 1.0F, false);
        assertEquals(0, show.sparkCount);
        assertEquals(1, show.rocketCount);
        for (int frame = 0; frame < 10; frame++) show.update(STEP, random, 480, 270, 0.0F, 1.0F, true);
        assertTrue(show.sparkCount > 0);
        assertEquals(1, show.rocketCount);
    }

    private static FireworksDecorationOverlay deserialize(PropertyContainer serialized) {
        PropertyContainerSet layout = new PropertyContainerSet("fancymenu_layout");
        layout.putContainer(serialized);
        List<FireworksDecorationOverlay> instances = new FireworksDecorationOverlayBuilder()._deserializeAll(layout);
        assertEquals(1, instances.size());
        return instances.getFirst();
    }

}

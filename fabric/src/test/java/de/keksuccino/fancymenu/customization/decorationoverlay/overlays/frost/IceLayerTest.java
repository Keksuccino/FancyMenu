package de.keksuccino.fancymenu.customization.decorationoverlay.overlays.frost;

import de.keksuccino.fancymenu.util.rendering.overlay.pixel.PixelRandom;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class IceLayerTest {

    @Test
    void freezingASpotTwiceKeepsTheEarlierTimeAndTheStrongerIceAndIceOutsideOfTheScreenGetsDropped() {
        IceLayer layer = new IceLayer(20, 20);
        layer.glaze(5, 5, 2.0, 0);
        layer.glaze(5, 5, 1.0, 2);
        layer.glaze(5, 5, 3.0, 1);
        layer.crystal(6, 5, 1.0, 3);
        layer.crystal(6, 5, 2.0, 1);

        assertEquals(1, layer.glaze.count);
        int glaze = layer.glazeAt(layer.pixelIndex(5, 5));
        assertEquals(1.0F, layer.glaze.birth[glaze]);
        assertEquals(2, layer.glaze.value[glaze]);
        int crystal = layer.crystalAt(layer.pixelIndex(6, 5));
        assertEquals(1.0F, layer.crystals.birth[crystal]);
        assertEquals(1, layer.crystals.value[crystal]);

        layer.glaze(-1, 5, 0.0, 1);
        layer.glaze(20, 5, 0.0, 1);
        layer.crystal(5, 20, 0.0, 1);
        layer.crystal(5, -3, 0.0, 1);
        assertEquals(1, layer.glaze.count);
        assertEquals(1, layer.crystals.count);
    }

    @Test
    void newIceShowsFreshAndThenSettles() {
        IceLayer layer = new IceLayer(20, 20);
        layer.crystal(3, 3, 1.0, 2);
        layer.glaze(4, 3, 1.0, 1);
        layer.glaze.markAllPending();
        layer.crystals.markAllPending();
        List<int[]> changed = new ArrayList<>();

        layer.settle(0.5F, (x, y) -> changed.add(new int[]{x, y}));
        assertTrue(changed.isEmpty());

        layer.settle(1.1F, (x, y) -> changed.add(new int[]{x, y}));
        assertEquals(2, changed.size());
        assertEquals(IceLayer.FRESH, layer.crystals.shown[0]);
        assertEquals(IceLayer.FRESH, layer.glaze.shown[0]);

        layer.settle(20.0F, (x, y) -> changed.add(new int[]{x, y}));
        assertEquals(IceLayer.SETTLED, layer.crystals.shown[0]);
        assertEquals(IceLayer.SETTLED, layer.glaze.shown[0]);
        assertEquals(0, layer.glaze.pendingCount + layer.crystals.pendingCount);
        assertEquals(4, changed.size());
    }

    @Test
    void aBlowKnocksTheIceOutAndTheHoleFreezesOverAgain() {
        int width = 40;
        IceLayer layer = new IceLayer(width, 40);
        for (int y = 0; y < 40; y++) {
            for (int x = 0; x < width; x++) layer.glaze(x, y, 0.0, 1);
        }
        layer.glaze.markAllPending();
        layer.settle(10.0F, (x, y) -> {
        });
        int hitX = 20;
        int hitY = 20;
        double limit = 15.0;
        float clock = 10.0F;
        List<Integer> knocked = new ArrayList<>();
        for (int y = 0; y < 40; y++) {
            for (int x = 0; x < width; x++) {
                double distance = Math.hypot(x - hitX, y - hitY);
                if (distance >= limit) continue;
                int index = layer.glazeAt(layer.pixelIndex(x, y));
                assertTrue(layer.glaze.knock(index, clock, distance, limit));
                knocked.add(index);
            }
        }
        // Knocked out ice is no ice to knock out again
        assertFalse(layer.glaze.knock(knocked.getFirst(), clock, 0.0, limit));
        layer.settle(clock, (x, y) -> {
        });
        for (int index : knocked) assertEquals(IceLayer.HIDDEN, layer.glaze.shown[index]);

        layer.settle(clock + 1000.0F, (x, y) -> {
        });
        for (int index : knocked) assertEquals(IceLayer.SETTLED, layer.glaze.shown[index]);
    }

    @Test
    void teethStayWithinTheirHeights() {
        for (int depth : FrostArt.teeth(new PixelRandom(5), 300, 1, 9)) assertTrue((depth >= 0) && (depth <= 9));
    }

    @Test
    void theScreenFreezesTheSameWayEveryTime() {
        IceLayer first = new IceLayer(480, 270);
        IceLayer second = new IceLayer(480, 270);
        FrostShaper.edges(first, new PixelRandom(4242), 480, 270);
        FrostShaper.edges(second, new PixelRandom(4242), 480, 270);
        assertTrue(first.glaze.count > 0);
        for (IceLayer.Pixels[] pixels : new IceLayer.Pixels[][]{{first.glaze, second.glaze}, {first.crystals, second.crystals}}) {
            int count = pixels[0].count;
            assertEquals(count, pixels[1].count);
            assertArrayEquals(Arrays.copyOf(pixels[0].x, count), Arrays.copyOf(pixels[1].x, count));
            assertArrayEquals(Arrays.copyOf(pixels[0].y, count), Arrays.copyOf(pixels[1].y, count));
            assertArrayEquals(Arrays.copyOf(pixels[0].birth, count), Arrays.copyOf(pixels[1].birth, count));
            assertArrayEquals(Arrays.copyOf(pixels[0].value, count), Arrays.copyOf(pixels[1].value, count));
        }
    }

    @Test
    void elementIceStaysWithinTheFreeRows() {
        IceLayer layer = new IceLayer(480, 270);
        FrostShaper.element(layer, new PixelRandom(1), 165, 100, 150, 18, 3, 4);
        for (int i = 0; i < layer.crystals.count; i++) {
            assertTrue(layer.crystals.y[i] >= 100 - 3, "above at " + layer.crystals.y[i]);
            assertTrue(layer.crystals.y[i] < 118 + 4, "below at " + layer.crystals.y[i]);
        }
        // The label in the middle of the element stays clear
        assertEquals(-1, layer.glazeAt(layer.pixelIndex(240, 109)));
        assertEquals(-1, layer.crystalAt(layer.pixelIndex(240, 109)));
    }

}

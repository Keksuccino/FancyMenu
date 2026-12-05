package de.keksuccino.fancymenu.customization.decorationoverlay.overlays.embers;

import de.keksuccino.fancymenu.customization.decorationoverlay.overlays.canvas.CanvasPainter;
import de.keksuccino.fancymenu.customization.decorationoverlay.overlays.canvas.TiledCanvas;
import de.keksuccino.fancymenu.util.rendering.overlay.pixel.PixelRandom;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;

import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AshDriftTest {

    private static final int WIDTH = 300;
    private static final int HEIGHT = 100;

    @Test
    void aBigDepositSlumpsToTheSidesWithoutLosingAsh() {
        AshDrift drift = new AshDrift(new PixelRandom(1), true, 100, 50, 200);
        Arrays.fill(drift.heights, 0.0F);
        drift.deposit(100, 6.0F);
        // Without slumping the middle would be 3 high and nothing would reach two columns away
        assertTrue(drift.heights[100] < 3.0F);
        assertTrue((drift.heights[98] > 0.0F) && (drift.heights[102] > 0.0F));
        float total = 0.0F;
        for (float h : drift.heights) total += h;
        assertEquals(6.0F, total, 1.0E-4F);
    }

    @Test
    void freshAshSinksBackToTheSettledShape() {
        AshDrift drift = new AshDrift(new PixelRandom(1), false, 100, 50, 40);
        drift.sink(10_000.0F);
        float[] settled = drift.heights.clone();
        drift.deposit(20, 2.0F);
        assertTrue(drift.heights[20] > settled[20]);
        drift.sink(10_000.0F);
        assertArrayEquals(settled, drift.heights);
    }

    @Test
    void paintingOnlyChangedColumnsGivesTheSamePictureAsPaintingEverything() {
        AshDrift drift = new AshDrift(new PixelRandom(1), false, 100, 50, 40);
        TiledCanvas canvas = new TiledCanvas("test");
        canvas.resizeToScreen(WIDTH, HEIGHT);
        CanvasPainter painter = new CanvasPainter();

        drift.sync(true, canvas);
        assertTrue(drift.isVisible());
        assertTrue(canvas.hasPending());
        canvas.repaint(painter, drift::paint);
        drift.sync(true, canvas);
        assertFalse(canvas.hasPending(), "nothing changed, so nothing gets painted again");

        drift.deposit(20, 2.0F);
        drift.sync(true, canvas);
        assertTrue(canvas.hasPending());
        canvas.repaint(painter, drift::paint);
        TiledCanvas full = new TiledCanvas("full");
        full.resizeToScreen(WIDTH, HEIGHT);
        full.invalidateAll();
        full.repaint(painter, drift::paint);
        assertArrayEquals(pixels(full), pixels(canvas));

        drift.sync(false, canvas);
        canvas.repaint(painter, drift::paint);
        assertArrayEquals(new int[WIDTH * HEIGHT], pixels(canvas), "a hidden drift leaves nothing behind");
    }

    @NotNull
    private static int[] pixels(@NotNull TiledCanvas canvas) {
        int[] pixels = new int[WIDTH * HEIGHT];
        for (int y = 0; y < HEIGHT; y++) {
            for (int x = 0; x < WIDTH; x++) pixels[y * WIDTH + x] = canvas.get(x, y);
        }
        return pixels;
    }

}

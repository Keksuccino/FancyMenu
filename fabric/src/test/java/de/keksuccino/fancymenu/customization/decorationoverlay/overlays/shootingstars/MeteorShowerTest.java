package de.keksuccino.fancymenu.customization.decorationoverlay.overlays.shootingstars;

import de.keksuccino.fancymenu.util.rendering.overlay.pixel.PixelRandom;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MeteorShowerTest {

    private static final float STEP = 1.0F / 60.0F;
    private static final int WIDTH = 480;
    private static final int HEIGHT = 270;

    @Test
    void aShowerSendsItsMeteorsFromOneDirectionAndEnds() {
        for (int seed = 1; seed <= 10; seed++) {
            MeteorShower shower = new MeteorShower();
            PixelRandom random = new PixelRandom(seed);
            int steps = 0;
            while (!shower.isShowerActive() && (steps++ < 60 * 60)) shower.update(STEP, random, WIDTH, HEIGHT);
            assertTrue(shower.isShowerActive(), "seed " + seed + ": no shower started");
            // The launches of the update that started the shower and of the one that ended it with its last meteor count too
            List<Float> launchDirections = new ArrayList<>();
            addLaunches(shower, launchDirections);
            while (shower.isShowerActive() && (steps++ < 2 * 60 * 60)) {
                shower.update(STEP, random, WIDTH, HEIGHT);
                addLaunches(shower, launchDirections);
            }
            assertFalse(shower.isShowerActive(), "seed " + seed + ": the shower never ended");
            int direction = shower.getShowerDirection();
            long sameWay = launchDirections.stream().filter(dirX -> Math.signum(dirX) == direction).count();
            // A single meteor can fly the shower's way during it, at most three fit into the longest shower
            assertTrue((sameWay >= MeteorShower.SHOWER_MIN_METEORS) && (sameWay <= MeteorShower.SHOWER_MAX_METEORS + 3), "seed " + seed + " sent " + sameWay);
        }
    }

    /**
     * Adds the directions of the meteors that launched in the last update: they moved exactly one update, pooled meteors start over at a life of 0.
     */
    private static void addLaunches(@NotNull MeteorShower shower, @NotNull List<Float> directions) {
        for (int m = 0; m < shower.count; m++) {
            if (shower.meteors[m].life == STEP) directions.add(shower.meteors[m].dirX);
        }
    }

    @Test
    void meteorsBurnOutAfterTheirLife() {
        MeteorShower shower = new MeteorShower();
        PixelRandom random = new PixelRandom(9);
        for (int i = 0; i < 6000; i++) {
            shower.update(STEP, random, WIDTH, HEIGHT);
            assertTrue(shower.count <= MeteorShower.CAPACITY);
            for (int m = 0; m < shower.count; m++) assertTrue(shower.meteors[m].life <= shower.meteors[m].maxLife);
        }
    }

}

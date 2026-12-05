package de.keksuccino.fancymenu.customization.decorationoverlay.overlays.sunbeams;

import de.keksuccino.fancymenu.util.properties.PropertyContainer;
import de.keksuccino.fancymenu.util.properties.PropertyContainerSet;
import de.keksuccino.fancymenu.util.rendering.overlay.CollisionAreaBounds;
import de.keksuccino.fancymenu.util.rendering.overlay.pixel.PixelMath;
import de.keksuccino.fancymenu.util.rendering.overlay.pixel.PixelRandom;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SunbeamsDecorationOverlayTest {

    private static final int WIDTH = 480;
    private static final int HEIGHT = 270;
    /** A sun just outside the top left corner, like the default one */
    private static final float SUN_X = -70.0F;
    private static final float SUN_Y = -120.0F;
    private static final float MARGIN = 0.343F * (float)Math.hypot(WIDTH, HEIGHT);
    private static final CollisionAreaBounds BUTTON = new CollisionAreaBounds(165, 92, 150, 18);

    @Test
    void optionsSurviveSavingAndLoading() {
        SunbeamsDecorationOverlay original = new SunbeamsDecorationOverlay();
        original.sunSide.set(SunbeamsSide.LEFT);
        original.sunAngle.set(35);
        original.sunColor.set("#A0C8FF");
        original.sunIntensity.set(150);
        original.sunGlow.set(false);
        original.dust.set(false);
        original.hitElements.set(false);
        PropertyContainer saved = new SunbeamsDecorationOverlayBuilder()._serialize(original);
        assertEquals("left", saved.getValue("sun_side"));
        PropertyContainerSet layout = new PropertyContainerSet("fancymenu_layout");
        layout.putContainer(saved);
        List<SunbeamsDecorationOverlay> loaded = new SunbeamsDecorationOverlayBuilder()._deserializeAll(layout);
        assertEquals(1, loaded.size());
        SunbeamsDecorationOverlay overlay = loaded.getFirst();
        assertEquals(SunbeamsSide.LEFT, overlay.sunSide.get());
        assertEquals(35, overlay.sunAngle.getInteger());
        assertEquals("#A0C8FF", overlay.sunColor.get());
        assertEquals(150, overlay.sunIntensity.getInteger());
        assertEquals(false, overlay.sunGlow.get());
        assertEquals(false, overlay.dust.get());
        assertEquals(false, overlay.hitElements.get());
    }

    @Test
    void anotherSunlightKeepsItsHueAndTheNaturalOneItsOwnPalette() {
        assertSame(SunbeamsPalette.NATURAL, SunbeamsPalette.of(0xFFFFE9A6));
        assertEquals(0xFFF2C4, SunbeamsPalette.tint(0xFFF2C4, SunbeamsPalette.NATURAL_LIGHT));
        // White light only gets white tones
        assertEquals(0xFFFFFF, SunbeamsPalette.tint(0xFFE08A, 0xFFFFFF) & 0xFFFFFF);

        int blue = 0x9EC4FF;
        SunbeamsPalette palette = SunbeamsPalette.of(blue);
        float[] reference = hsv(blue);
        for (int l = 2; l <= 5; l++) {
            float[] tone = hsv(palette.light[l]);
            assertEquals(reference[0], tone[0], 3.0F, "level " + l);
            assertEquals(reference[2], tone[2], 0.01F, "level " + l);
        }
        assertEquals(reference[0], hsv(palette.rim[5])[0], 3.0F);
    }

    @NotNull
    private static float[] hsv(int argb) {
        float r = PixelMath.red(argb) / 255.0F;
        float g = PixelMath.green(argb) / 255.0F;
        float b = PixelMath.blue(argb) / 255.0F;
        float max = Math.max(r, Math.max(g, b));
        float min = Math.min(r, Math.min(g, b));
        float delta = max - min;
        float hue = 0.0F;
        if (delta > 0.0F) {
            if (max == r) hue = 60.0F * (((g - b) / delta) % 6.0F);
            else if (max == g) hue = 60.0F * ((b - r) / delta + 2.0F);
            else hue = 60.0F * ((r - g) / delta + 4.0F);
        }
        if (hue < 0.0F) hue += 360.0F;
        return new float[]{hue, (max > 0.0F) ? delta / max : 0.0F, max};
    }

    @Test
    void theSunAlwaysSitsOutsideOfTheScreenOnItsSide() {
        float[] sun = new float[2];
        for (SunbeamsSide side : SunbeamsSide.values()) {
            for (int angle = -80; angle <= 80; angle += 10) {
                SunbeamsRig.placeSun(side, angle, WIDTH, HEIGHT, MARGIN, sun);
                boolean outside = (sun[0] < 0) || (sun[0] > WIDTH) || (sun[1] < 0) || (sun[1] > HEIGHT);
                assertTrue(outside, side + " " + angle);
                // At 0 degrees it sits straight behind the middle of its side
                if (angle == 0) {
                    if (side.outwardX == 0) assertEquals(WIDTH / 2.0F, sun[0], 0.01F);
                    else assertEquals(HEIGHT / 2.0F, sun[1], 0.01F);
                }
            }
        }
        // Positive angles turn the sun clockwise: from the top toward the right
        SunbeamsRig.placeSun(SunbeamsSide.TOP, 30.0F, WIDTH, HEIGHT, MARGIN, sun);
        assertTrue(sun[0] > WIDTH / 2.0F);
        SunbeamsRig.placeSun(SunbeamsSide.LEFT, 30.0F, WIDTH, HEIGHT, MARGIN, sun);
        assertTrue(sun[1] < HEIGHT / 2.0F);
    }

    @Test
    void theFanOfDirectionsCoversTheScreenFromEverySide() {
        SunbeamsRig rig = new SunbeamsRig(SUN_X, SUN_Y, WIDTH, HEIGHT);
        // The top right and bottom left corners are the ends of the fan. The fan runs to the corners of the screen, pixels are
        // measured at their centers, so the corner pixels sit a few bins inside of it.
        assertTrue(rig.bins[WIDTH - 1] <= 8, "top right " + (int)rig.bins[WIDTH - 1]);
        assertTrue(rig.bins[(HEIGHT - 1) * WIDTH] >= SunbeamsRig.BINS - 9, "bottom left " + (int)rig.bins[(HEIGHT - 1) * WIDTH]);
        // Directions turn clockwise from the top right to the bottom left
        for (int x = 1; x < WIDTH; x++) assertTrue(rig.bins[100 * WIDTH + x] <= rig.bins[100 * WIDTH + x - 1]);
        for (int y = 1; y < HEIGHT; y++) assertTrue(rig.bins[y * WIDTH + 200] >= rig.bins[(y - 1) * WIDTH + 200]);
        int j = 50 * WIDTH + 30;
        assertEquals(Math.hypot(30.5 - SUN_X, 50.5 - SUN_Y), rig.distances[j], 0.01);

        float[] sun = new float[2];
        for (SunbeamsSide side : SunbeamsSide.values()) {
            for (int angle = -80; angle <= 80; angle += 40) {
                SunbeamsRig.placeSun(side, angle, WIDTH, HEIGHT, MARGIN, sun);
                SunbeamsRig other = new SunbeamsRig(sun[0], sun[1], WIDTH, HEIGHT);
                assertTrue((other.fanWidth > 0.2F) && (other.fanWidth < Math.PI), side + " " + angle);
                int min = Integer.MAX_VALUE;
                int max = Integer.MIN_VALUE;
                for (char bin : other.bins) {
                    min = Math.min(min, bin);
                    max = Math.max(max, bin);
                }
                assertTrue((min <= 8) && (max >= SunbeamsRig.BINS - 9), side + " " + angle + ": " + min + " to " + max);
            }
        }
    }

    @Test
    void elementsCastPointedShadesAndKeepTheirFacesDark() {
        SunbeamsRig rig = new SunbeamsRig(SUN_X, SUN_Y, WIDTH, HEIGHT);
        rig.buildShade(List.of(BUTTON));
        assertEquals(SunbeamsRig.SHADE_FACE, rig.shade[100 * WIDTH + 200]);
        // Between the sun and the element there is no shade
        assertEquals(SunbeamsRig.SHADE_LIT, rig.shade[60 * WIDTH + 150]);
        // Right behind the middle of the element, away from the sun, is its core shade
        float cx = 240.5F;
        float cy = 101.5F;
        float dx = cx - SUN_X;
        float dy = cy - SUN_Y;
        float length = (float)Math.hypot(dx, dy);
        int bx = Math.round(cx + dx / length * 30.0F);
        int by = Math.round(cy + dy / length * 30.0F);
        assertEquals(SunbeamsRig.SHADE_UMBRA, rig.shade[by * WIDTH + bx]);
        // Far behind it the shade has run out into its point
        int fx = Math.round(cx + dx / length * 220.0F);
        int fy = Math.round(cy + dy / length * 220.0F);
        assertEquals(SunbeamsRig.SHADE_LIT, rig.shade[fy * WIDTH + fx]);
        // The shade narrows: its width right behind the element is bigger than further away
        assertTrue(shadeWidth(rig, cx, cy, dx / length, dy / length, 20.0F) > shadeWidth(rig, cx, cy, dx / length, dy / length, 120.0F));
    }

    private static int shadeWidth(SunbeamsRig rig, float cx, float cy, float ux, float uy, float distance) {
        float px = cx + ux * distance;
        float py = cy + uy * distance;
        int width = 0;
        for (float t = -80.0F; t <= 80.0F; t += 1.0F) {
            int x = Math.round(px - uy * t);
            int y = Math.round(py + ux * t);
            if ((x < 0) || (y < 0) || (x >= WIDTH) || (y >= HEIGHT)) continue;
            if (rig.shade[y * WIDTH + x] < SunbeamsRig.SHADE_LIT) width++;
        }
        return width;
    }

    @Test
    void theEdgesThatFaceTheSunLightUp() {
        SunbeamsRig rig = new SunbeamsRig(SUN_X, SUN_Y, WIDTH, HEIGHT);
        rig.buildShade(List.of(BUTTON));
        // The top row and the left column without the corner
        assertEquals(150 + 17, rig.rimCount);
        for (int k = 0; k < rig.rimCount; k++) {
            boolean top = (rig.rimY[k] == 92) && (rig.rimBevelX[k] == rig.rimX[k]) && (rig.rimBevelY[k] == 93);
            boolean left = (rig.rimX[k] == 165) && (rig.rimBevelX[k] == 166) && (rig.rimBevelY[k] == rig.rimY[k]) && (rig.rimY[k] > 92);
            assertTrue(top || left, rig.rimX[k] + "," + rig.rimY[k]);
            assertEquals(rig.rimY[k] * WIDTH + rig.rimX[k], rig.rimIndex[k]);
        }
        assertEquals(165, rig.rimLeft);
        assertEquals(92, rig.rimTop);
        assertEquals(315, rig.rimRight);
        assertEquals(110, rig.rimBottom);

        // A sun below and right of the screen lights the bottom and right edges
        SunbeamsRig below = new SunbeamsRig(WIDTH + 70.0F, HEIGHT + 120.0F, WIDTH, HEIGHT);
        below.buildShade(List.of(new CollisionAreaBounds(100, 50, 40, 10)));
        assertEquals(40 + 9, below.rimCount);
        for (int k = 0; k < below.rimCount; k++) {
            boolean bottom = (below.rimY[k] == 59) && (below.rimBevelY[k] == 58);
            boolean right = (below.rimX[k] == 139) && (below.rimBevelX[k] == 138) && (below.rimY[k] < 59);
            assertTrue(bottom || right, below.rimX[k] + "," + below.rimY[k]);
        }
    }

    @Test
    void edgesHiddenBehindAnotherElementStayDark() {
        SunbeamsRig rig = new SunbeamsRig(SUN_X, SUN_Y, WIDTH, HEIGHT);
        CollisionAreaBounds front = new CollisionAreaBounds(165, 92, 150, 18);
        CollisionAreaBounds behind = new CollisionAreaBounds(165, 116, 150, 18);
        rig.buildShade(List.of(front, behind));
        // The light toward the middle of the lower element's top edge passes through the upper element first
        assertFalse(hasRim(rig, 250, 116));
        // Its left edge gets light past the upper element
        assertTrue(hasRim(rig, 165, 120));
        assertTrue(hasRim(rig, 250, 92));
    }

    private static boolean hasRim(SunbeamsRig rig, int x, int y) {
        for (int k = 0; k < rig.rimCount; k++) {
            if ((rig.rimX[k] == x) && (rig.rimY[k] == y)) return true;
        }
        return false;
    }

    @Test
    void hitsFindTheEntryAndExitOfABox() {
        float[] hit = new float[2];
        assertTrue(SunbeamsRig.hitBox(10, 0, 10, 10, 0.0F, 5.0F, 1.0F, 0.0F, hit));
        assertEquals(10.0F, hit[0], 1.0E-5F);
        assertEquals(20.0F, hit[1], 1.0E-5F);
        assertFalse(SunbeamsRig.hitBox(10, 0, 10, 10, 0.0F, 5.0F, -1.0F, 0.0F, hit));
        assertFalse(SunbeamsRig.hitBox(10, 20, 10, 10, 0.0F, 5.0F, 1.0F, 0.0F, hit));
    }

    @Test
    void aNewShadeSharesTheDirectionsAndRemembersItsBoxes() {
        SunbeamsRig geometry = new SunbeamsRig(SUN_X, SUN_Y, WIDTH, HEIGHT);
        List<CollisionAreaBounds> boxes = List.of(BUTTON);
        assertFalse(geometry.hasShadeFor(List.of()), "a rig without shade has none for any boxes");
        SunbeamsRig shaded = new SunbeamsRig(geometry);
        shaded.buildShade(boxes);
        assertSame(geometry.bins, shaded.bins);
        assertSame(geometry.distances, shaded.distances);
        assertNotSame(geometry.shade, shaded.shade);
        assertEquals(SunbeamsRig.SHADE_LIT, geometry.shade[100 * WIDTH + 200], "the first rig keeps its own shade");
        assertEquals(SunbeamsRig.SHADE_FACE, shaded.shade[100 * WIDTH + 200]);
        assertTrue(shaded.hasShadeFor(List.of(new CollisionAreaBounds(165, 92, 150, 18))), "boxes count as the same by their bounds");
        assertFalse(shaded.hasShadeFor(List.of(new CollisionAreaBounds(165, 93, 150, 18))));
        assertFalse(shaded.hasShadeFor(List.of()));
        SunbeamsRig fresh = new SunbeamsRig(SUN_X, SUN_Y, WIDTH, HEIGHT);
        fresh.buildShade(boxes);
        assertArrayEquals(fresh.shade, shaded.shade);
        assertEquals(fresh.rimCount, shaded.rimCount);
    }

    @NotNull
    private static SunbeamsRig rigWithGlow() {
        SunbeamsRig rig = new SunbeamsRig(SUN_X, SUN_Y, WIDTH, HEIGHT);
        rig.setGlow(0.75F, 330.0F);
        return rig;
    }

    @NotNull
    private static SunbeamsRays rays(@NotNull SunbeamsRig rig, float seconds) {
        SunbeamsRays rays = new SunbeamsRays();
        PixelRandom random = new PixelRandom(7);
        rays.setup(rig.fanWidth, 1.0F, random);
        for (float t = 0.0F; t < seconds; t += 1.0F / 60.0F) rays.update(1.0F / 60.0F, t, rig, 1.0F, 1.0F, random);
        return rays;
    }

    @Test
    void theGlowLightsTheCornerNearTheSun() {
        SunbeamsRig rig = rigWithGlow();
        SunbeamsRays rays = new SunbeamsRays();
        assertTrue(SunbeamsRays.step(rays.lightAt(rig, 0)) >= 1);
        assertEquals(0, SunbeamsRays.step(rays.lightAt(rig, WIDTH * HEIGHT - 1)));
        // Without rays and glow there is no light at all
        assertEquals(0.0F, new SunbeamsRays().lightAt(new SunbeamsRig(SUN_X, SUN_Y, WIDTH, HEIGHT), 0));
    }

    @Test
    void paintedStepsMatchTheLightAndTheShade() {
        SunbeamsRig rig = rigWithGlow();
        rig.buildShade(List.of(BUTTON));
        SunbeamsRays rays = rays(rig, 4.0F);
        int[] colors = SunbeamsPalette.NATURAL.light;
        byte[] levels = new byte[WIDTH * HEIGHT];
        int[] pixels = new int[WIDTH * HEIGHT];
        rays.paint(rig, 0, WIDTH * HEIGHT, true, levels, pixels, colors);
        for (int j = 0; j < WIDTH * HEIGHT; j++) {
            int expected = SunbeamsRays.step(rays.lightAt(rig, j) * SunbeamsRig.SHADE_LIGHT[rig.shade[j]]);
            assertEquals(expected, levels[j]);
            assertEquals(colors[expected], pixels[j]);
        }
        // No light on the face of the element, so its label stays clean
        assertEquals(0, levels[100 * WIDTH + 240]);
        assertEquals(0, pixels[100 * WIDTH + 240]);
        rays.paint(rig, 0, WIDTH * HEIGHT, false, levels, pixels, colors);
        assertEquals(SunbeamsRays.step(rays.lightAt(rig, 100 * WIDTH + 240)), levels[100 * WIDTH + 240]);
    }

    @Test
    void raysComeBackAtNewAnglesAfterTheyFadedOut() {
        SunbeamsRig rig = rigWithGlow();
        SunbeamsRays early = rays(rig, 1.0F);
        float[] before = early.strength.clone();
        SunbeamsRays late = rays(rig, 40.0F);
        int different = 0;
        for (int b = 0; b < SunbeamsRig.BINS; b++) {
            if ((before[b] > 0.0F) != (late.strength[b] > 0.0F)) different++;
        }
        assertTrue(different > 0, "changed bins " + different);
    }

}

package de.keksuccino.fancymenu.customization.decorationoverlay.overlays.aurora;

import de.keksuccino.fancymenu.util.rendering.overlay.pixel.PixelMath;
import org.junit.jupiter.api.Test;

import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AuroraDecorationOverlayTest {

    private static final int WIDTH = 480;
    private static final AuroraCurtain CURTAIN = new AuroraCurtain(79.0F, 10.0F, 0.011F, 0.17F, 72.0F, 0.0F, 1, 1.0F);

    private static int rows(float scaleY) {
        return (int)Math.ceil(CURTAIN.lowestStageRow() * scaleY) + 3;
    }

    @Test
    void theCurtainFitsIntoItsRows() {
        for (float scaleY : new float[]{240.0F / 270.0F, 1.0F, 2.0F}) {
            int rows = rows(scaleY);
            // One row more than the curtain needs, which has to stay empty
            int[] pixels = new int[WIDTH * (rows + 1)];
            for (float time = 0.0F; time < 60.0F; time += 2.5F) {
                CURTAIN.render(pixels, WIDTH, rows + 1, time, scaleY, AuroraPalette.NATURAL);
                for (int x = 0; x < WIDTH; x++) assertEquals(0, pixels[rows * WIDTH + x], "scale " + scaleY + " time " + time);
            }
        }
    }

    @Test
    void renderingIsRepeatableAndClearsWhatWasThere() {
        int rows = rows(1.0F);
        int[] first = new int[WIDTH * rows];
        CURTAIN.render(first, WIDTH, rows, 12.0F, 1.0F, AuroraPalette.NATURAL);
        int[] second = new int[WIDTH * rows];
        Arrays.fill(second, 0xFF123456);
        CURTAIN.render(second, WIDTH, rows, 12.0F, 1.0F, AuroraPalette.NATURAL);
        assertArrayEquals(first, second);
    }

    @Test
    void hsvRoundTripsEveryColor() {
        for (int r = 0; r < 256; r += 15) {
            for (int g = 0; g < 256; g += 15) {
                for (int b = 0; b < 256; b += 15) {
                    int rgb = (r << 16) | (g << 8) | b;
                    float[] hsv = AuroraPalette.toHsv(rgb);
                    assertEquals(rgb, AuroraPalette.fromHsv(hsv[0], hsv[1], hsv[2]), Integer.toHexString(rgb));
                }
            }
        }
    }

    @Test
    void customColorsLandOnTheEdgeAndTheTipOfTheRamp() {
        assertSame(AuroraPalette.NATURAL, AuroraPalette.of(0xFF58F2A2, 0xFFAA52BC));
        int edge = 0xFF4060;
        int tip = 0x3050FF;
        AuroraPalette palette = AuroraPalette.of(edge, tip);
        assertClose(edge, palette.ramp[2]);
        assertClose(tip, palette.ramp[8]);
        // Red to violet goes the shorter way around the color wheel, through magenta, never through green
        AuroraPalette redToViolet = AuroraPalette.of(0xFF2020, 0x9020FF);
        for (int i = 2; i <= 8; i++) {
            float hue = AuroraPalette.toHsv(redToViolet.ramp[i])[0];
            assertTrue((hue >= 265.0F) || (hue <= 5.0F), "tone " + i + " has hue " + hue);
        }
    }

    private static void assertClose(int expected, int actual) {
        assertTrue(Math.abs(PixelMath.red(expected) - PixelMath.red(actual)) <= 1, Integer.toHexString(actual));
        assertTrue(Math.abs(PixelMath.green(expected) - PixelMath.green(actual)) <= 1, Integer.toHexString(actual));
        assertTrue(Math.abs(PixelMath.blue(expected) - PixelMath.blue(actual)) <= 1, Integer.toHexString(actual));
    }

}

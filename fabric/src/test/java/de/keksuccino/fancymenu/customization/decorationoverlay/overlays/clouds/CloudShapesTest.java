package de.keksuccino.fancymenu.customization.decorationoverlay.overlays.clouds;

import de.keksuccino.fancymenu.util.rendering.overlay.pixel.PixelRandom;
import de.keksuccino.fancymenu.util.rendering.overlay.pixel.PixelSprite;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CloudShapesTest {

    @Test
    void theSameSeedBuildsTheSameCloud() {
        PixelSprite first = CloudShapes.cumulus(new PixelRandom(77), 120, 44, 5);
        PixelSprite second = CloudShapes.cumulus(new PixelRandom(77), 120, 44, 5);
        assertEquals(codes(first), codes(second));
    }

    @Test
    void cloudsAndWispsOnlyUseTheTonesOfTheirPalette() {
        for (int tones = 3; tones <= 5; tones++) {
            for (int seed = 0; seed < 12; seed++) {
                String cloud = codes(CloudShapes.cumulus(new PixelRandom(seed), 40 + seed * 9, 14 + seed * 3, tones));
                for (char c : cloud.toCharArray()) assertTrue((c == '\n') || (c == '.') || ((c >= 'a') && (c < 'a' + tones)), "tones " + tones + " code " + c);
            }
        }
        for (int seed = 0; seed < 12; seed++) {
            PixelSprite wisp = CloudShapes.wisp(new PixelRandom(seed), 36 + seed * 3);
            assertEquals(CloudShapes.WISP_HEIGHT, wisp.height());
            for (char c : codes(wisp).toCharArray()) assertTrue((c == '\n') || (c == '.') || (c == 'a') || (c == 'b'), "wisp code " + c);
        }
    }

    private static String codes(PixelSprite sprite) {
        StringBuilder builder = new StringBuilder();
        for (int y = 0; y < sprite.height(); y++) {
            for (int x = 0; x < sprite.width(); x++) builder.append(sprite.codeAt(x, y));
            builder.append('\n');
        }
        return builder.toString();
    }

}

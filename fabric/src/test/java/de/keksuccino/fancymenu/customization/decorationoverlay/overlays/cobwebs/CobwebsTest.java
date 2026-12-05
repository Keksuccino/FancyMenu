package de.keksuccino.fancymenu.customization.decorationoverlay.overlays.cobwebs;

import de.keksuccino.fancymenu.util.rendering.overlay.pixel.PixelRandom;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CobwebsTest {

    @Test
    void aClosedFrontHasARimAndNothingSticksOut() {
        assertTrue(hasCode(CobwebShape.CLOSED, 'b'));
        assertFalse(hasCode(CobwebShape.OPEN, 'b'));
        // Open, the radial threads run on past the outermost ring. Closed, they end at the rim.
        assertTrue(farthest(CobwebShape.OPEN) > farthest(CobwebShape.CLOSED));
    }

    private static boolean hasCode(CobwebShape shape, char code) {
        for (int y = 0; y < shape.sprite.height(); y++) {
            for (int x = 0; x < shape.sprite.width(); x++) {
                if (shape.sprite.codeAt(x, y) == code) return true;
            }
        }
        return false;
    }

    private static double farthest(CobwebShape shape) {
        double farthest = 0.0;
        for (int i = 0; i < shape.pixelCount(); i++) farthest = Math.max(farthest, Math.hypot(shape.xs[i], shape.ys[i]));
        return farthest;
    }

    @Test
    void aSpiderDropsHangsAndClimbsBack() {
        PixelRandom random = new PixelRandom(3);
        CobwebSpider spider = new CobwebSpider(0, 24, 20, 1.0F);
        spider.advance(0.5F, false, random);
        assertEquals(CobwebSpider.WAITING, spider.state);
        spider.advance(0.6F, false, random);
        assertEquals(CobwebSpider.DROPPING, spider.state);
        assertTrue(spider.isMoving());

        int frames = 0;
        while ((spider.state == CobwebSpider.DROPPING) && (frames++ < 1000)) spider.advance(0.05F, false, random);
        assertEquals(CobwebSpider.HANGING, spider.state);
        assertFalse(spider.isMoving());
        assertTrue(spider.drop > 0.0F);

        frames = 0;
        while ((spider.state != CobwebSpider.WAITING) && (frames++ < 1000)) spider.advance(0.05F, false, random);
        assertEquals(CobwebSpider.WAITING, spider.state);
        assertEquals(0.0F, spider.drop);
    }

    @Test
    void aScaredSpiderScurriesBackUp() {
        PixelRandom random = new PixelRandom(3);
        CobwebSpider spider = new CobwebSpider(0, 24, 20, 0.01F);
        spider.advance(0.02F, false, random);
        for (int i = 0; i < 40; i++) spider.advance(0.05F, false, random);
        float drop = spider.drop;
        assertTrue(drop > 0.0F);

        spider.advance(0.1F, true, random);
        assertEquals(CobwebSpider.SCURRYING, spider.state);
        assertTrue(spider.drop < drop);
        // It keeps going once it got scared
        int frames = 0;
        while ((spider.drop > 0.0F) && (frames++ < 100)) spider.advance(0.05F, false, random);
        assertEquals(CobwebSpider.WAITING, spider.state);
    }

}

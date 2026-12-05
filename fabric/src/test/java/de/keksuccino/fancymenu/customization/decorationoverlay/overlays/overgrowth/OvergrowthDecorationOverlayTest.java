package de.keksuccino.fancymenu.customization.decorationoverlay.overlays.overgrowth;

import de.keksuccino.fancymenu.customization.decorationoverlay.overlays.canvas.CanvasPainter;
import de.keksuccino.fancymenu.customization.decorationoverlay.overlays.canvas.TiledCanvas;
import de.keksuccino.fancymenu.util.rendering.overlay.pixel.PixelRandom;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OvergrowthDecorationOverlayTest {

    private static final int WIDTH = 480;
    private static final int HEIGHT = 270;
    private static final float NORMAL_FLOWERS = 1.0F / 3.0F;

    @NotNull
    private static List<Creeper> grow(boolean right, int seed) {
        return CreeperGrower.grow(new PixelRandom(606), seed, right, WIDTH, HEIGHT);
    }

    @NotNull
    private static ElementGrowth button() {
        ElementGrowth growth = new ElementGrowth(165, 92, 150, 18);
        growth.build(0);
        return growth;
    }

    @NotNull
    private static GrassBed ground() {
        GrassBed ground = new GrassBed();
        ground.build(new PixelRandom(607), 808, WIDTH, HEIGHT);
        return ground;
    }

    @NotNull
    private static TiledCanvas canvas() {
        TiledCanvas canvas = new TiledCanvas("test");
        canvas.resizeToScreen(WIDTH, HEIGHT);
        return canvas;
    }

    @Test
    void theSameScreenAlwaysGrowsTheSameWay() {
        List<Creeper> first = grow(false, 5353);
        List<Creeper> second = grow(false, 5353);
        assertEquals(first.size(), second.size());
        for (int i = 0; i < first.size(); i++) {
            assertArrayEquals(first.get(i).xs, second.get(i).xs);
            assertArrayEquals(first.get(i).ys, second.get(i).ys);
        }
        ElementGrowth firstGrowth = button();
        ElementGrowth secondGrowth = button();
        assertEquals(firstGrowth.flowerCount(), secondGrowth.flowerCount());
        for (int f = 0; f < firstGrowth.flowerCount(); f++) {
            assertEquals(firstGrowth.flower(f).position, secondGrowth.flower(f).position);
            assertEquals(firstGrowth.flower(f).kind, secondGrowth.flower(f).kind);
        }
    }

    @Test
    void theRightSideIsTheMirrorImageOfTheLeft() {
        List<Creeper> left = grow(false, 5353);
        List<Creeper> right = grow(true, 5353);
        assertEquals(left.size(), right.size());
        for (int i = 0; i < left.size(); i++) {
            Creeper l = left.get(i);
            Creeper r = right.get(i);
            for (int p = 0; p < l.length(); p++) {
                assertEquals(WIDTH - 1 - l.xs[p], r.xs[p]);
                assertEquals(l.ys[p], r.ys[p]);
                assertEquals(-l.thickX[p], r.thickX[p]);
            }
            for (int f = 0; f < l.leafFlip.length; f++) assertEquals(!l.leafFlip[f], r.leafFlip[f]);
        }
    }

    @Test
    void vinesGrowAPixelAtATimeAndOldStemsTurnWoody() {
        Creeper frame = grow(false, 5353).getFirst();
        TiledCanvas canvas = canvas();

        frame.update(1.0F, 0.0F, true, 0.0F, canvas);
        assertEquals((int)Math.floor((1.0F - frame.birth) * frame.speed), frame.grownPixels());
        assertEquals(0, frame.woodyPixels());
        assertTrue(canvas.hasPending());

        frame.update(8.0F, 0.0F, true, 0.0F, canvas);
        assertTrue(frame.woodyPixels() > 0);
        assertTrue(frame.woodyPixels() < frame.grownPixels());

        frame.update(100.0F, 0.0F, true, 0.0F, canvas);
        assertEquals(frame.length(), frame.grownPixels());
        assertEquals(frame.length(), frame.woodyPixels());
        canvas.repaint(new CanvasPainter(), frame::paintStem);
        // A stem that doesn't sway and is done growing doesn't change anymore
        frame.update(101.0F, 1.0F, true, 0.0F, canvas);
        assertFalse(canvas.hasPending());

        frame.update(101.0F, 1.0F, false, 0.0F, canvas);
        assertEquals(0, frame.grownPixels());
        assertFalse(frame.isVisible());
        assertTrue(canvas.hasPending());
    }

    @Test
    void growthOnElementsComesAndGoesWithThePart() {
        ElementGrowth growth = button();
        TiledCanvas canvas = canvas();

        growth.update(0.0F, 0.0F, true, NORMAL_FLOWERS, canvas);
        assertFalse(canvas.hasPending());

        growth.update(40.0F, 0.0F, true, NORMAL_FLOWERS, canvas);
        assertTrue(canvas.hasPending());
        assertTrue(growth.isSettled(40.0F));
        canvas.repaint(new CanvasPainter(), growth::paint);
        assertTrue(canvas.tileCount() > 0);

        growth.update(40.0F, 0.0F, false, NORMAL_FLOWERS, canvas);
        for (int i = 0; i < growth.mossColumns(); i++) assertEquals(0, growth.shownMossHeight(i));
        for (int f = 0; f < growth.flowerCount(); f++) assertEquals(OvergrowthArt.BLOOM_HIDDEN, growth.flowerStage(f));
        canvas.repaint(new CanvasPainter(), growth::paint);
        // Everything got erased again
        for (int y = 0; y < HEIGHT; y++) {
            for (int x = 0; x < WIDTH; x++) assertEquals(0, canvas.get(x, y), "pixel " + x + "," + y);
        }

        // An element that shows up later grows in from scratch
        ElementGrowth late = button();
        late.startClock = 50.0F;
        late.update(50.5F, 0.0F, true, NORMAL_FLOWERS, canvas());
        assertFalse(late.isSettled(50.5F));
        for (int i = 0; i < late.mossColumns(); i++) assertTrue(late.shownMossHeight(i) <= 2);
    }

    @Test
    void grassAndFlowersInTheGrassCanBeSwitchedOffOnTheirOwn() {
        assertTrue(ground().update(0.0F, 50.0F, 0.0F, false, true, NORMAL_FLOWERS), "flowers without grass still show");
        assertFalse(ground().update(0.0F, 0.0F, 0.0F, false, false, NORMAL_FLOWERS));
    }

    @Test
    void theFlowerAmountLetsFlowersIn() {
        List<Creeper> creepers = grow(false, 5353);
        TiledCanvas canvas = canvas();
        int vinesNone = countBlooms(creepers, 0.0F, canvas);
        int vinesQuarter = countBlooms(creepers, NORMAL_FLOWERS / 4.0F, canvas);
        int vinesNormal = countBlooms(creepers, NORMAL_FLOWERS, canvas);
        int vinesTriple = countBlooms(creepers, 1.0F, canvas);
        assertEquals(0, vinesNone);
        assertTrue((vinesQuarter > 0) && (vinesQuarter < vinesNormal) && (vinesNormal < vinesTriple), vinesQuarter + " < " + vinesNormal + " < " + vinesTriple);

        // The first flowers of an element open at 100 %, the spare ones too at 300 %
        ElementGrowth growth = button();
        assertEquals(0, countFlowers(growth, 0.0F, canvas));
        int first = 0;
        for (int f = 0; f < growth.flowerCount(); f++) {
            if (!growth.flower(f).spare) first++;
        }
        assertEquals(first, countFlowers(growth, NORMAL_FLOWERS, canvas));
        assertEquals(growth.flowerCount(), countFlowers(growth, 1.0F, canvas));
        assertTrue(growth.flowerCount() > first);

        GrassBed ground = ground();
        int grassNormal = countFlowers(ground, NORMAL_FLOWERS);
        int grassQuarter = countFlowers(ground, NORMAL_FLOWERS / 4.0F);
        int grassTriple = countFlowers(ground, 1.0F);
        assertTrue((grassQuarter > 0) && (grassQuarter < grassNormal) && (grassNormal < grassTriple), grassQuarter + " < " + grassNormal + " < " + grassTriple);
    }

    private static int countBlooms(@NotNull List<Creeper> creepers, float threshold, @NotNull TiledCanvas canvas) {
        int count = 0;
        for (Creeper creeper : creepers) {
            // Long enough for every flower to open, whenever it got let in
            creeper.update(300.0F, 0.0F, true, threshold, canvas);
            creeper.update(400.0F, 0.0F, true, threshold, canvas);
            for (int f = 0; f < creeper.blooms.length; f++) {
                if (creeper.bloomStage(f) != OvergrowthArt.BLOOM_HIDDEN) count++;
            }
        }
        return count;
    }

    private static int countFlowers(@NotNull ElementGrowth growth, float threshold, @NotNull TiledCanvas canvas) {
        growth.update(100.0F, 0.0F, true, threshold, canvas);
        growth.update(200.0F, 0.0F, true, threshold, canvas);
        int count = 0;
        for (int f = 0; f < growth.flowerCount(); f++) {
            if (growth.flowerStage(f) != OvergrowthArt.BLOOM_HIDDEN) count++;
        }
        return count;
    }

    private static int countFlowers(@NotNull GrassBed ground, float threshold) {
        ground.update(50.0F, 50.0F, 0.0F, true, true, threshold);
        int count = 0;
        for (int i = 0; i < ground.stemCount(); i++) {
            if (ground.stemAge(i) > 0.0F) count++;
        }
        return count;
    }

    @Test
    void theFirstFlowersShareTheLowestThirdOfTheRanksAndGetLetInEvenly() {
        List<OvergrowthFlower> flowers = new ArrayList<>();
        for (int i = 0; i < 40; i++) flowers.add(flower(i, 0.0F, false));
        for (int i = 0; i < 40; i++) flowers.add(flower(i, 0.0F, true));
        OvergrowthArt.rank(flowers);

        for (OvergrowthFlower flower : flowers) {
            if (flower.spare) {
                assertTrue((flower.rank >= NORMAL_FLOWERS) && (flower.rank < 1.0F), "spare rank " + flower.rank);
            } else {
                assertTrue((flower.rank >= 0.0F) && (flower.rank < NORMAL_FLOWERS), "first rank " + flower.rank);
            }
        }
        // 25 %, 100 % and 300 %: the threshold is a third of the amount
        assertEquals(40, countLetIn(flowers, NORMAL_FLOWERS, false));
        assertEquals(0, countLetIn(flowers, NORMAL_FLOWERS, true));
        assertEquals(80, countLetIn(flowers, 1.0F, false) + countLetIn(flowers, 1.0F, true));
        int quarter = countLetIn(flowers, NORMAL_FLOWERS / 4.0F, false);
        assertTrue((quarter >= 8) && (quarter <= 12), "flowers at 25 %: " + quarter);
        // The golden ratio steps spread them along the list instead of letting in one clump
        int lastIn = -1;
        int widestGap = 0;
        for (int i = 0; i < 40; i++) {
            if (!flowers.get(i).isLetIn(NORMAL_FLOWERS / 4.0F)) continue;
            if (lastIn >= 0) widestGap = Math.max(widestGap, i - lastIn);
            lastIn = i;
        }
        assertTrue(widestGap <= 6, "widest gap " + widestGap);
    }

    private static int countLetIn(@NotNull List<OvergrowthFlower> flowers, float threshold, boolean spare) {
        int count = 0;
        for (OvergrowthFlower flower : flowers) {
            if ((flower.spare == spare) && flower.isLetIn(threshold)) count++;
        }
        return count;
    }

    @Test
    void flowersKeepTheirAgeOrStartOverAsBuds() {
        // The first check takes over the state without restarting the flower
        assertEquals(8.0F, flower(0, 2.0F, false).age(10.0F, true), 1.0E-4F);

        // A flower let in later starts over as a bud
        OvergrowthFlower later = flower(0, 2.0F, false);
        assertEquals(0.0F, later.age(10.0F, false));
        assertEquals(OvergrowthArt.BLOOM_BUD, OvergrowthArt.bloomStage(later.age(11.0F, true), false));
        assertEquals(OvergrowthArt.BLOOM_FULL, OvergrowthArt.bloomStage(later.age(14.0F, true), false));

        // A clock that started over grows the flower again
        OvergrowthFlower restarted = flower(0, 2.0F, false);
        restarted.age(20.0F, true);
        assertTrue(restarted.age(1.0F, true) <= 0.0F);
        assertEquals(1.0F, restarted.age(3.0F, true), 1.0E-4F);
    }

    @NotNull
    private static OvergrowthFlower flower(int position, float birth, boolean spare) {
        return new OvergrowthFlower(position, 0, false, birth, spare, 0, 0, 1, 0.0F, false);
    }

    @Test
    void paintingOnlyWhatChangedGivesTheSamePictureAsPaintingEverything() {
        List<Creeper> left = grow(false, 5353);
        List<Creeper> right = grow(true, 7171);
        ElementGrowth upper = new ElementGrowth(165, 92, 150, 18);
        upper.build(0);
        ElementGrowth lower = new ElementGrowth(165, 116, 150, 18);
        lower.build(1);
        TiledCanvas creeperCanvas = canvas();
        TiledCanvas elementCanvas = canvas();
        CanvasPainter painter = new CanvasPainter();
        TiledCanvas.Content creeperContent = p -> {
            for (List<Creeper> side : List.of(left, right)) {
                for (Creeper creeper : side) creeper.paintStem(p);
                for (Creeper creeper : side) creeper.paintDecor(p);
            }
        };
        TiledCanvas.Content elementContent = p -> {
            upper.paint(p);
            lower.paint(p);
        };
        // Growing, blooming at a changing flower amount, swaying, and parts that go away and grow back
        for (int frame = 0; frame < 1800; frame++) {
            float time = frame / 30.0F;
            float clock = time * 1.25F;
            float threshold = (frame < 900) ? NORMAL_FLOWERS : 1.0F;
            boolean leftOn = (frame < 1200) || (frame > 1300);
            float leftClock = (frame > 1300) ? ((frame - 1300) / 30.0F * 1.25F) : clock;
            boolean elementsOn = (frame < 700) || (frame > 760);
            float elementClock = (frame > 760) ? ((frame - 760) / 30.0F * 1.25F) : clock;
            for (Creeper creeper : left) creeper.update(leftClock, time, leftOn, threshold, creeperCanvas);
            for (Creeper creeper : right) creeper.update(clock, time, true, threshold, creeperCanvas);
            upper.update(elementClock, time, elementsOn, threshold, elementCanvas);
            lower.update(elementClock, time, elementsOn, threshold, elementCanvas);
            creeperCanvas.repaint(painter, creeperContent);
            elementCanvas.repaint(painter, elementContent);
        }
        assertSamePicture(creeperCanvas, creeperContent);
        assertSamePicture(elementCanvas, elementContent);
    }

    private static void assertSamePicture(@NotNull TiledCanvas incremental, @NotNull TiledCanvas.Content content) {
        TiledCanvas full = canvas();
        full.invalidateAll();
        full.repaint(new CanvasPainter(), content);
        for (int y = 0; y < HEIGHT; y++) {
            for (int x = 0; x < WIDTH; x++) assertEquals(full.get(x, y), incremental.get(x, y), "pixel " + x + "," + y);
        }
    }

}

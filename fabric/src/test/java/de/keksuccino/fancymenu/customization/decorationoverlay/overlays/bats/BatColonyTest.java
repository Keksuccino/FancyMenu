package de.keksuccino.fancymenu.customization.decorationoverlay.overlays.bats;

import de.keksuccino.fancymenu.customization.decorationoverlay.overlays.creatures.CreatureTestScene;
import de.keksuccino.fancymenu.util.rendering.overlay.CollisionAreaBounds;
import de.keksuccino.fancymenu.util.rendering.overlay.pixel.PixelSurfaces;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BatColonyTest {

    @Test
    void roostsSpreadOverAnyLayoutAndSkipSpotsThatDoNotWork() {
        PixelSurfaces<Void> surfaces = new PixelSurfaces<>();
        BatRoosts roosts = new BatRoosts();

        // One wide element gets all six spots, a bat width apart
        surfaces.update(List.of(new CollisionAreaBounds(40, 50, 400, 20)), 480, 270);
        roosts.layout(surfaces, 480, 270, 3);
        assertEquals(6, roosts.count());
        for (int a = 0; a < 6; a++) {
            for (int b = a + 1; b < 6; b++) assertTrue(Math.abs(roosts.x(a) - roosts.x(b)) >= 17);
        }

        // No elements, elements too narrow for a bat, elements without room below and elements with another one right below get none
        surfaces.update(List.of(), 480, 270);
        roosts.layout(surfaces, 480, 270, 1);
        assertEquals(0, roosts.count());
        surfaces.update(List.of(new CollisionAreaBounds(100, 50, 4, 20), new CollisionAreaBounds(100, 260, 200, 8)), 480, 270);
        roosts.layout(surfaces, 480, 270, 1);
        assertEquals(0, roosts.count());
        surfaces.update(List.of(new CollisionAreaBounds(100, 50, 200, 20), new CollisionAreaBounds(100, 70, 200, 20)), 480, 270);
        roosts.layout(surfaces, 480, 270, 1);
        for (int k = 0; k < roosts.count(); k++) assertEquals(90, roosts.surface(k).bottom(), "a bat hangs between two stacked elements");

        // Bats always hang completely under their element, also at the ends of it and on screens that cut it off
        surfaces.update(List.of(new CollisionAreaBounds(-30, 50, 60, 20), new CollisionAreaBounds(460, 80, 60, 20)), 480, 270);
        for (int scale = 1; scale <= 3; scale++) {
            roosts.layout(surfaces, 480, 270, scale);
            assertTrue(roosts.count() > 0);
            int offset = (5 * (scale - 1)) >> 1;
            for (int k = 0; k < roosts.count(); k++) {
                PixelSurfaces.Surface<?> surface = roosts.surface(k);
                int left = roosts.x(k) - offset;
                assertTrue(left >= Math.max(0, surface.x()), "bat sticks out on the left");
                assertTrue(left + 5 * scale <= Math.min(480, surface.right()), "bat sticks out on the right");
            }
        }
    }

    @Test
    void moreBatsFlyInAtAHigherAmountAndSurplusOnesDropOffRightAway() {
        CreatureTestScene test = new CreatureTestScene(7, CreatureTestScene.MOCKUP_BUTTONS);
        BatColony colony = new BatColony(test.scene);
        test.frame(colony, CreatureTestScene.FRAME);
        int hanging = colony.hangingBats();
        assertTrue(hanging > 0);

        test.setAmount(3.0F);
        int most = 0;
        for (int frame = 0; frame < 20 * 60; frame++) {
            test.frame(colony, CreatureTestScene.FRAME);
            most = Math.max(most, colony.hangingBats());
        }
        assertTrue(most > hanging, "only " + most + " bats hung at 300%");
        test.setAmount(0.25F);
        test.frame(colony, CreatureTestScene.FRAME);
        assertTrue(colony.hangingBats() <= BatColony.hangingCount(0.25F));
    }

    @Test
    void aSleepingBatOpensItsEyesThenDropsOffAndAnotherOneComesBack() {
        CreatureTestScene test = new CreatureTestScene(13, CreatureTestScene.MOCKUP_BUTTONS);
        BatColony colony = new BatColony(test.scene);
        test.frame(colony, CreatureTestScene.FRAME);
        BatColony.Roost roost = colony.roost(0);
        assertEquals(BatColony.HANGING_STATE, roost.state);
        float batX = colony.roostX(0) + 2.0F;
        float batY = roost.surface.bottom() + 3.0F;
        roost.timer = 0.0F;

        test.movePointer(batX + 60.0F, batY);
        test.frame(colony, CreatureTestScene.FRAME);
        assertEquals(BatColony.HANGING_STATE, roost.state);
        assertTrue(roost.awake, "the bat should open its eyes");

        int freeBefore = colony.freeBatCount();
        test.movePointer(batX + 20.0F, batY);
        test.frame(colony, CreatureTestScene.FRAME);
        assertEquals(BatColony.EMPTY, roost.state);
        assertEquals(freeBefore + 1, colony.freeBatCount());

        test.hidePointer();
        boolean back = false;
        for (int frame = 0; (frame < 30 * 60) && !back; frame++) {
            test.frame(colony, CreatureTestScene.FRAME);
            back = roost.state == BatColony.HANGING_STATE;
        }
        assertTrue(back, "no bat came back");
        assertFalse(roost.awake);
    }

    @Test
    void batsDodgeThePointerAndFindBackIntoTheirGroup() {
        CreatureTestScene test = new CreatureTestScene(31, List.of());
        BatColony colony = new BatColony(test.scene);
        BatColony.Group group = null;
        for (int frame = 0; (frame < 60 * 60) && (group == null); frame++) {
            test.frame(colony, CreatureTestScene.FRAME);
            for (int i = 0; i < colony.groupCount(); i++) {
                BatColony.Group g = colony.group(i);
                if (!g.far && (g.x > 150.0F) && (g.x < 330.0F)) group = g;
            }
        }
        assertTrue(group != null, "no near group crossed");
        BatColony.Bat bat = group.bats[0];
        // The pointer comes from below, so the bat dodges upwards
        for (int frame = 0; frame < 15; frame++) {
            float x = group.x - group.dir * bat.offsetX;
            float y = group.y + bat.offsetY + (float)Math.sin(test.scene.time() * 2.0F + bat.phase) * 14.0F + bat.dodgeY;
            test.movePointer(x, y + 6.0F);
            test.frame(colony, CreatureTestScene.FRAME);
        }
        assertTrue(bat.dodgeY < -2.0F, "the bat did not dodge: " + bat.dodgeY);
        test.hidePointer();
        test.run(colony, 3.0F);
        assertEquals(0.0F, bat.dodgeY, 0.5F);
    }

    @Test
    void hangingBatsDropOffWhenTheirElementGoesAway() {
        CreatureTestScene test = new CreatureTestScene(23, CreatureTestScene.MOCKUP_BUTTONS);
        BatColony colony = new BatColony(test.scene);
        test.frame(colony, CreatureTestScene.FRAME);
        int hanging = colony.hangingBats();
        assertTrue(hanging > 0);
        int freeBefore = colony.freeBatCount();
        test.setBoxes(List.of());
        test.frame(colony, CreatureTestScene.FRAME);
        assertEquals(0, colony.roostCount());
        assertEquals(0, colony.hangingBats());
        assertEquals(freeBefore + hanging, colony.freeBatCount());
    }

}

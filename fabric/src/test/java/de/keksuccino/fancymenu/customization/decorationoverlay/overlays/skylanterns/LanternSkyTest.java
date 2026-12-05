package de.keksuccino.fancymenu.customization.decorationoverlay.overlays.skylanterns;

import de.keksuccino.fancymenu.customization.decorationoverlay.overlays.creatures.CreatureTestScene;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertTrue;

class LanternSkyTest {

    @Test
    void theAmountAndTheScreenSetHowManyLanternsFloatUp() {
        CreatureTestScene test = new CreatureTestScene(3, List.of());
        LanternSky sky = new LanternSky(test.scene);
        test.frame(sky, CreatureTestScene.FRAME);
        int[] normal = layers(sky);

        test.setAmount(3.0F);
        test.frame(sky, CreatureTestScene.FRAME);
        assertMore(layers(sky), normal);

        test.setAmount(0.25F);
        test.frame(sky, CreatureTestScene.FRAME);
        assertMore(normal, layers(sky));

        test.setAmount(1.0F);
        test.setSize(960, 540);
        test.frame(sky, CreatureTestScene.FRAME);
        assertMore(layers(sky), normal);
    }

    @NotNull
    private static int[] layers(@NotNull LanternSky sky) {
        return new int[]{sky.layerCount(0), sky.layerCount(1), sky.layerCount(2)};
    }

    private static void assertMore(@NotNull int[] more, @NotNull int[] fewer) {
        for (int depth = 0; depth < 3; depth++) assertTrue(more[depth] > fewer[depth], "layer " + depth + ": " + more[depth] + " should be more than " + fewer[depth]);
    }

    @Test
    void groupsGetReleasedTogetherFromOneSpotAndAreGoneOnceTheyLeave() {
        CreatureTestScene test = new CreatureTestScene(5, List.of());
        LanternSky sky = new LanternSky(test.scene);
        int released = runUntilReleased(test, sky);
        assertTrue(released > 1, "released " + released);
        float min = Float.MAX_VALUE;
        float max = -Float.MAX_VALUE;
        for (int i = 0; i < released; i++) {
            LanternSky.Lantern l = sky.releasedLantern(i);
            assertTrue((l.depth == 1) || (l.depth == LanternSky.NEAR), "released lanterns are middle or near ones");
            assertTrue(l.y > 270.0F);
            min = Math.min(min, l.x);
            max = Math.max(max, l.x);
        }
        assertTrue(max - min <= 120.0F, "the group spreads over " + (max - min) + " pixels");

        // Groups are bigger at a higher amount
        CreatureTestScene many = new CreatureTestScene(5, List.of());
        many.setAmount(3.0F);
        assertTrue(runUntilReleased(many, new LanternSky(many.scene)) > released);

        // Released lanterns are gone as soon as they rise out of the screen
        for (int frame = 0; frame < 120 * 60; frame++) {
            test.frame(sky, CreatureTestScene.FRAME);
            for (int i = 0; i < sky.releasedCount(); i++) assertTrue(sky.releasedLantern(i).y >= -12.0F);
        }
    }

    private static int runUntilReleased(@NotNull CreatureTestScene test, @NotNull LanternSky sky) {
        for (int frame = 0; (frame < 60 * 60) && (sky.releasedCount() == 0); frame++) test.frame(sky, CreatureTestScene.FRAME);
        return sky.releasedCount();
    }

}

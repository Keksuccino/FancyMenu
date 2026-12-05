package de.keksuccino.fancymenu.customization.decorationoverlay.overlays.leaves;

import de.keksuccino.fancymenu.util.properties.PropertyContainer;
import de.keksuccino.fancymenu.util.properties.PropertyContainerSet;
import de.keksuccino.fancymenu.util.rendering.overlay.CollisionAreaBounds;
import de.keksuccino.fancymenu.util.rendering.overlay.pixel.PixelRandom;
import de.keksuccino.fancymenu.util.rendering.overlay.pixel.PixelSurfaces;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LeavesDecorationOverlayTest {

    @Test
    void leavesSwitchedOnInAnOlderLayoutKeepTheirColorsThroughTheCustomRange() {
        PropertyContainer serialized = legacyContainer();
        serialized.putProperty("show_decoration_overlay", "true");
        serialized.putProperty("leaves_color_start_hex", "#FFD6E4");
        serialized.putProperty("leaves_color_end_hex", "#F48FB1");

        LeavesDecorationOverlay overlay = deserialize(serialized);
        overlay.refreshSettings();

        assertEquals(LeavesColorMode.CUSTOM_RANGE, overlay.leavesColors.get());
        assertRangeEnds(0xFFD6E4, 0xF48FB1, overlay.getArt());
    }

    @Test
    void leavesNeverSwitchedOnInAnOlderLayoutStartInAutumnMix() {
        PropertyContainer hidden = legacyContainer();
        hidden.putProperty("show_decoration_overlay", "false");
        hidden.putProperty("leaves_color_start_hex", "#FFD6E4");

        LeavesDecorationOverlay overlay = deserialize(hidden);
        overlay.refreshSettings();

        assertAll(() -> assertEquals(LeavesColorMode.AUTUMN_MIX, overlay.leavesColors.get()), () -> assertSame(LeafArt.AUTUMN, overlay.getArt()));
    }

    @Test
    void savedColorModesAreKept() {
        PropertyContainer serialized = legacyContainer();
        serialized.putProperty("show_decoration_overlay", "true");
        serialized.putProperty("leaves_colors", "autumn_mix");
        assertEquals(LeavesColorMode.AUTUMN_MIX, deserialize(serialized).leavesColors.get());

        LeavesDecorationOverlay original = new LeavesDecorationOverlay();
        original.showOverlay.set(true);
        LeavesDecorationOverlay loaded = deserialize(new LeavesDecorationOverlayBuilder()._serialize(original));
        assertEquals(LeavesColorMode.AUTUMN_MIX, loaded.leavesColors.get());
    }

    @Test
    void changingTheColorsRebuildsTheCustomRange() {
        LeavesDecorationOverlay overlay = new LeavesDecorationOverlay();
        overlay.leavesColors.set(LeavesColorMode.CUSTOM_RANGE);
        overlay.refreshSettings();
        assertRangeEnds(0x7BA84F, 0xD58A3B, overlay.getArt());

        overlay.leavesColorStartHex.set("#FFD6E4");
        overlay.leavesColorEndHex.set("#F48FB1");
        overlay.refreshSettings();
        assertRangeEnds(0xFFD6E4, 0xF48FB1, overlay.getArt());

        overlay.leavesColors.set(LeavesColorMode.AUTUMN_MIX);
        overlay.refreshSettings();
        assertSame(LeafArt.AUTUMN, overlay.getArt());
    }

    @Test
    void leavesLyingOnElementsAreElementContentAndOnTheFloorScreenContent() {
        LeavesDecorationOverlay overlay = new LeavesDecorationOverlay();
        PixelSurfaces<Void> surfaces = new PixelSurfaces<>();
        surfaces.update(List.of(new CollisionAreaBounds(100, 80, 60, 20)), 480, 270);
        Leaf onElement = new Leaf();
        Leaf onFloor = new Leaf();

        overlay.land(onElement, surfaces.elements().getFirst(), 157.0F);
        overlay.land(onFloor, surfaces.floor(), 30.0F);

        assertAll(() -> assertTrue(onElement.landed), () -> assertTrue(onElement.landedOnElement), () -> assertEquals(153, onElement.landX, "kept fully on the element"), () -> assertEquals(77, onElement.landY, "lies on top of the element"), () -> assertTrue(onFloor.landed), () -> assertFalse(onFloor.landedOnElement), () -> assertEquals(30, onFloor.landX), () -> assertEquals(267, onFloor.landY));
    }

    @Test
    void scaleSnapsToWholeNumbers() {
        assertAll(() -> assertEquals(1, LeavesDecorationOverlay.snapScale(1.2F)), () -> assertEquals(3, LeavesDecorationOverlay.snapScale(2.5F)), () -> assertEquals(5, LeavesDecorationOverlay.snapScale(8.0F)), () -> assertEquals(1, LeavesDecorationOverlay.snapScale(-1.0F)));
    }

    @Test
    void respawnedLeavesStartAboveTheScreenAndFarLeavesAreNeverBig() {
        PixelRandom random = new PixelRandom(11);
        Leaf leaf = new Leaf();
        for (int i = 0; i < 200; i++) {
            leaf.respawn(false, true, 480, 270, random);
            assertAll(() -> assertTrue(leaf.y < 0.0F), () -> assertFalse(leaf.big), () -> assertTrue((leaf.ramp >= 0) && (leaf.ramp < LeafArt.RAMP_COUNT)));
        }
    }

    @Test
    void gustsCrossTheScreenAndEndPastIt() {
        Gust gust = new Gust();
        PixelRandom random = new PixelRandom(3);
        gust.start(-1, 520.0F, 270, random);
        int firstId = gust.id();
        int frames = 0;
        while (gust.isActive() && (frames++ < 1000)) gust.advance(0.05F, 480, 130.0F);
        assertAll(() -> assertFalse(gust.isActive()), () -> assertTrue(gust.x() < -130.0F), () -> assertEquals(-1, gust.direction()));
        gust.start(1, -40.0F, 270, random);
        assertAll(() -> assertTrue(gust.isActive()), () -> assertEquals(firstId + 1, gust.id()), () -> assertEquals(0.0F, gust.time()));
    }

    /**
     * The custom range runs from the start color in its first ramp to the end color in its last one.
     */
    private static void assertRangeEnds(int start, int end, LeafArt art) {
        assertEquals(0xFF000000 | start, art.face[0].color('b'));
        assertEquals(0xFF000000 | end, art.face[LeafArt.RAMP_COUNT - 1].color('b'));
    }

    private static PropertyContainer legacyContainer() {
        PropertyContainer serialized = new PropertyContainer("decoration_overlay");
        serialized.putProperty("overlay_type", "leaves");
        return serialized;
    }

    private static LeavesDecorationOverlay deserialize(PropertyContainer serialized) {
        PropertyContainerSet layout = new PropertyContainerSet("fancymenu_layout");
        layout.putContainer(serialized);
        List<LeavesDecorationOverlay> instances = new LeavesDecorationOverlayBuilder()._deserializeAll(layout);
        assertEquals(1, instances.size());
        return instances.getFirst();
    }

}

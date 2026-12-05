package de.keksuccino.fancymenu.customization.decorationoverlay.overlays;

import de.keksuccino.fancymenu.customization.decorationoverlay.AbstractDecorationOverlay;
import de.keksuccino.fancymenu.customization.decorationoverlay.AbstractDecorationOverlayBuilder;
import de.keksuccino.fancymenu.customization.decorationoverlay.DecorationOverlayLook;
import de.keksuccino.fancymenu.customization.decorationoverlay.DecorationOverlayOptions;
import de.keksuccino.fancymenu.customization.decorationoverlay.overlays.cherryblossoms.CherryBlossomsDecorationOverlayBuilder;
import de.keksuccino.fancymenu.customization.decorationoverlay.overlays.cobwebs.CobwebsDecorationOverlayBuilder;
import de.keksuccino.fancymenu.customization.decorationoverlay.overlays.confetti.ConfettiDecorationOverlay;
import de.keksuccino.fancymenu.customization.decorationoverlay.overlays.confetti.ConfettiDecorationOverlayBuilder;
import de.keksuccino.fancymenu.customization.decorationoverlay.overlays.embers.EmbersDecorationOverlayBuilder;
import de.keksuccino.fancymenu.customization.decorationoverlay.overlays.firefly.FireflyDecorationOverlayBuilder;
import de.keksuccino.fancymenu.customization.decorationoverlay.overlays.frost.FrostDecorationOverlayBuilder;
import de.keksuccino.fancymenu.customization.decorationoverlay.overlays.leaves.LeavesColorMode;
import de.keksuccino.fancymenu.customization.decorationoverlay.overlays.leaves.LeavesDecorationOverlayBuilder;
import de.keksuccino.fancymenu.customization.decorationoverlay.overlays.overgrowth.OvergrowthDecorationOverlayBuilder;
import de.keksuccino.fancymenu.customization.decorationoverlay.overlays.rain.RainDecorationOverlayBuilder;
import de.keksuccino.fancymenu.customization.decorationoverlay.overlays.snow.SnowDecorationOverlayBuilder;
import de.keksuccino.fancymenu.customization.decorationoverlay.overlays.stringlights.StringLightsDecorationOverlayBuilder;
import de.keksuccino.fancymenu.customization.decorationoverlay.overlays.stringlights.StringLightsProgram;
import de.keksuccino.fancymenu.customization.decorationoverlay.overlays.sunbeams.SunbeamsDecorationOverlayBuilder;
import de.keksuccino.fancymenu.customization.decorationoverlay.overlays.sunbeams.SunbeamsSide;
import de.keksuccino.fancymenu.util.properties.Property;
import de.keksuccino.fancymenu.util.properties.PropertyContainer;
import de.keksuccino.fancymenu.util.properties.PropertyContainerSet;
import de.keksuccino.fancymenu.util.properties.PropertyHolder;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * Loading layouts of older versions: layouts only hold the options that were saved, so options keep their keys to load saved values
 * and their defaults to load layouts saved before an option existed.
 */
class DecorationOverlaysTest {

    private static Stream<Arguments> optionDefaults() {
        Map<String, Object> stringLights = new LinkedHashMap<>(Map.of("look", DecorationOverlayLook.SIMPLE, "string_lights_pine_garland", false, "string_lights_program", StringLightsProgram.ON, "string_lights_scale", 1.0F, "string_lights_wind_strength", 1.0F, "string_lights_flicker_speed", 1.0F));
        for (String position : List.of("left_center_to_top_center", "right_center_to_top_center", "bottom_left_to_top_center", "bottom_right_to_top_center", "top_left_to_top_right", "bottom_left_to_bottom_right", "loose_left_top", "loose_right_top")) {
            String keyBase = "string_lights_" + position;
            boolean shownByDefault = List.of("left_center_to_top_center", "right_center_to_top_center", "top_left_to_top_right").contains(position);
            stringLights.putAll(Map.of(keyBase, shownByDefault, keyBase + "_christmas_mode", false, keyBase + "_color_hex", "#FFD27A", keyBase + "_light_count", 0, keyBase + "_string_color_hex", "#2B2B2BD2", keyBase + "_light_sizes", "", keyBase + "_light_colors", ""));
        }
        return Stream.of(
                Arguments.of(new CherryBlossomsDecorationOverlayBuilder(), Map.of("look", DecorationOverlayLook.DETAILED, "cherry_blossoms_left_branch", true, "cherry_blossoms_right_branch", true, "amount", 100)),
                Arguments.of(new CobwebsDecorationOverlayBuilder(), Map.of("left_web", true, "right_web", true, "spiders", true, "closed_front", false)),
                Arguments.of(new ConfettiDecorationOverlayBuilder(), Map.of("confetti_poppers", true, "confetti_click_bursts", true, "confetti_particle_cap", ConfettiDecorationOverlay.DEFAULT_LITTER_CAP)),
                Arguments.of(new EmbersDecorationOverlayBuilder(), Map.of("ash_on_floor", true, "ash_on_elements", true)),
                Arguments.of(new FireflyDecorationOverlayBuilder(), Map.of("look", DecorationOverlayLook.SIMPLE, "firefly_unlit_bodies", false, "firefly_group_density", 1.0F, "firefly_group_amount", 1.0F, "firefly_group_size", 1.0F, "firefly_scale", 1.0F, "firefly_follow_mouse", true, "firefly_landing", true, "firefly_color_hex", "#FFE08A")),
                Arguments.of(new FrostDecorationOverlayBuilder(), Map.of("screen_edges", true, "corners", true, "on_elements", true)),
                Arguments.of(new LeavesDecorationOverlayBuilder(), Map.of("look", DecorationOverlayLook.DETAILED, "leaves_colors", LeavesColorMode.AUTUMN_MIX, "leaves_density", 1.0F, "leaves_wind_intensity", 1.0F, "leaves_wind_blows", true, "leaves_fall_speed", 1.0F, "leaves_scale", 1.0F, "leaves_color_start_hex", "#7BA84F", "leaves_color_end_hex", "#D58A3B")),
                Arguments.of(new OvergrowthDecorationOverlayBuilder(), Map.of("grass", true, "left_vines", true, "right_vines", true, "on_elements", true, "flowers_on_vines", true, "flowers_on_elements", true, "flowers_in_grass", true, "flower_amount", 25)),
                Arguments.of(new RainDecorationOverlayBuilder(), Map.of("amount", 100, "size", 1, "rain_thunder", false)),
                Arguments.of(new SnowDecorationOverlayBuilder(), Map.of("amount", 100, "size", 1)),
                Arguments.of(new StringLightsDecorationOverlayBuilder(), stringLights),
                Arguments.of(new SunbeamsDecorationOverlayBuilder(), Map.of("sun_side", SunbeamsSide.TOP, "sun_angle", -50, "sun_color", "#FFE9A6", "sun_intensity", 100, "sun_glow", true, "dust", true, "hit_elements", true)));
    }

    @ParameterizedTest
    @MethodSource("optionDefaults")
    void optionsMissingInALayoutLoadWithTheirDefaults(@NotNull AbstractDecorationOverlayBuilder<?> builder, @NotNull Map<String, Object> defaults) {
        PropertyContainer serialized = new PropertyContainer("decoration_overlay");
        serialized.putProperty("overlay_type", builder.getIdentifier());
        PropertyContainerSet layout = new PropertyContainerSet("fancymenu_layout");
        layout.putContainer(serialized);
        List<? extends AbstractDecorationOverlay<?>> loaded = builder._deserializeAll(layout);
        assertEquals(1, loaded.size());
        AbstractDecorationOverlay<?> overlay = loaded.getFirst();
        defaults.forEach((key, value) -> {
            Property<?> property = overlay.getProperty(key);
            assertNotNull(property, key);
            assertEquals(value, property.getDefault(), key);
            assertEquals(value, property.get(), key);
        });
    }

    @Test
    void legacyMultipliersAndScalesBecomeAmountsAndSizesWithinTheirRange() {
        assertEquals(100, LegacyOverlayOptions.toAmountPercent(1.0F));
        assertEquals(130, LegacyOverlayOptions.toAmountPercent(1.3F));
        assertEquals(DecorationOverlayOptions.Amount.MIN_PERCENT, LegacyOverlayOptions.toAmountPercent(-2.0F));
        assertEquals(DecorationOverlayOptions.Amount.MAX_PERCENT, LegacyOverlayOptions.toAmountPercent(5.0F));
        assertEquals(1, LegacyOverlayOptions.toSize(0.25F));
        assertEquals(1, LegacyOverlayOptions.toSize(1.4F));
        assertEquals(2, LegacyOverlayOptions.toSize(1.5F));
        assertEquals(3, LegacyOverlayOptions.toSize(6.0F));

        PropertyContainer from = new PropertyContainer("decoration_overlay");
        from.putProperty("number", " 1.75 ");
        from.putProperty("text", "much");
        from.putProperty("infinite", "Infinity");
        assertEquals(1.75F, LegacyOverlayOptions.readFloat(from, "number"));
        assertNull(LegacyOverlayOptions.readFloat(from, "text"));
        assertNull(LegacyOverlayOptions.readFloat(from, "infinite"));
        assertNull(LegacyOverlayOptions.readFloat(from, "missing"));
    }

    @Test
    void legacyValuesOnlyCountWhileTheNewOptionHasNoSavedValue() {
        TestHolder holder = new TestHolder();
        DecorationOverlayOptions.Amount amount = new DecorationOverlayOptions.Amount(holder);
        DecorationOverlayOptions.Size size = new DecorationOverlayOptions.Size(holder);

        PropertyContainer old = new PropertyContainer("decoration_overlay");
        old.putProperty("old_intensity", "2.0");
        old.putProperty("old_scale", "3.0");
        LegacyOverlayOptions.migrateAmount(old, amount, "old_intensity");
        LegacyOverlayOptions.migrateSize(old, size, "old_scale");
        assertEquals(200, amount.getPercent());
        assertEquals(3, size.get());

        PropertyContainer both = new PropertyContainer("decoration_overlay");
        both.putProperty("old_intensity", "2.0");
        both.putProperty("old_scale", "3.0");
        both.putProperty(DecorationOverlayOptions.Amount.DEFAULT_KEY, "75");
        both.putProperty(DecorationOverlayOptions.Size.DEFAULT_KEY, "1");
        amount.property.deserialize(both);
        size.property.deserialize(both);
        LegacyOverlayOptions.migrateAmount(both, amount, "old_intensity");
        LegacyOverlayOptions.migrateSize(both, size, "old_scale");
        assertEquals(75, amount.getPercent());
        assertEquals(1, size.get());
    }

    private static final class TestHolder implements PropertyHolder {

        private final Map<String, Property<?>> properties = new LinkedHashMap<>();

        @Override
        public Map<String, Property<?>> getPropertyMap() {
            return this.properties;
        }

    }

}

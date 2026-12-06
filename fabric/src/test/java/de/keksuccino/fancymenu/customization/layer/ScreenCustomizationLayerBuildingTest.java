package de.keksuccino.fancymenu.customization.layer;

import de.keksuccino.fancymenu.customization.layout.Layout;
import de.keksuccino.fancymenu.customization.placeholder.PlaceholderParser;
import de.keksuccino.fancymenu.testing.TestPlaceholderCaching;
import de.keksuccino.fancymenu.testing.TestPlaceholders;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * Elements read values while the layer builds them, when the other elements can't be found yet.
 * Caching is on with a caching duration of a minute, so a value that comes from the cache after building would stay the same.
 */
@ExtendWith(TestPlaceholderCaching.class)
class ScreenCustomizationLayerBuildingTest {

    private final ScreenCustomizationLayer layer = new ScreenCustomizationLayer("fancymenu_test_layer_building");

    @BeforeEach
    void setUp() {
        TestPlaceholderCaching.on();
    }

    @Test
    void valuesReadWhileBuildingDontComeFromTheCacheAfterwards() {
        String text = TestPlaceholders.counter("layer_building_values");
        List<String> readWhileBuilding = new ArrayList<>();

        this.layer.constructElementInstances(null, null, List.of(readingLayout(text, readWhileBuilding, false)), new Layout.OrderedElementCollection(), null);

        assertEquals(List.of("1"), readWhileBuilding);
        assertEquals("2", PlaceholderParser.replacePlaceholders(text));
    }

    @Test
    void valuesReadBeforeBuildingFailedDontComeFromTheCacheAfterwards() {
        String text = TestPlaceholders.counter("layer_building_values_failure");
        List<String> readWhileBuilding = new ArrayList<>();

        assertThrows(IllegalStateException.class, () -> this.layer.constructElementInstances(null, null, List.of(readingLayout(text, readWhileBuilding, true)), new Layout.OrderedElementCollection(), null));

        assertEquals(List.of("1"), readWhileBuilding);
        assertEquals("2", PlaceholderParser.replacePlaceholders(text));
    }

    /** A layout that reads the text while it builds its elements, like an element that reads the size of another one, and builds no elements. */
    @NotNull
    private static Layout readingLayout(@NotNull String text, @NotNull List<String> readWhileBuilding, boolean failAfterReading) {
        return new Layout() {
            @Override
            public OrderedElementCollection buildElementInstances() {
                readWhileBuilding.add(PlaceholderParser.replacePlaceholders(text));
                if (failAfterReading) throw new IllegalStateException("Test layout failure");
                return new OrderedElementCollection();
            }
        };
    }

}

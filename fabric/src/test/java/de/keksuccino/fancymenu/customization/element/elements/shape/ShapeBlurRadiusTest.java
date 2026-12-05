package de.keksuccino.fancymenu.customization.element.elements.shape;

import de.keksuccino.fancymenu.customization.placeholder.PlaceholderParser;
import de.keksuccino.fancymenu.testing.TestPlaceholderCaching;
import de.keksuccino.fancymenu.util.properties.Property;
import de.keksuccino.fancymenu.util.properties.PropertyContainer;
import de.keksuccino.fancymenu.util.rendering.GuiBlurRadius;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;

@ExtendWith(TestPlaceholderCaching.class)
class ShapeBlurRadiusTest {

    private static final String PLACEHOLDER_INPUT = "shape_blur_radius_test_placeholder";

    @Test
    void typedAndImportedValuesGetSanitized() {
        Property.FloatProperty property = ShapeBlurRadius.createProperty();
        property.set(-1.0F);
        assertEquals(0.0F, property.getFloat());
        property.set(Float.NaN);
        assertEquals(0.0F, property.getFloat());
        property.set(GuiBlurRadius.MAX_RADIUS + 1.0F);
        assertEquals(GuiBlurRadius.MAX_RADIUS, property.getFloat());

        PropertyContainer serialized = new PropertyContainer("shape_test");
        serialized.putProperty("blur_radius", Float.toString(Float.MAX_VALUE));
        property.deserialize(serialized);
        assertEquals(GuiBlurRadius.MAX_RADIUS, property.getFloat());
        assertEquals(GuiBlurRadius.MAX_RADIUS, ShapeBlurRadius.resolve(property));
    }

    @Test
    void resolutionProtectsSnapshotPathsThatIntentionallyBypassSetProcessors() {
        Property.FloatProperty property = ShapeBlurRadius.createProperty();
        property.applyValueSnapshot(new Property.ManualInputProperty.ManualInputSnapshot<>(null, Float.MAX_VALUE));

        assertEquals(Float.MAX_VALUE, property.getFloat());
        assertEquals(GuiBlurRadius.MAX_RADIUS, ShapeBlurRadius.resolve(property));
    }

    @Test
    void placeholderValuesAreSanitizedAfterEveryResolution() {
        AtomicReference<String> resolvedValue = new AtomicReference<>("4.0");
        long processorId = PlaceholderParser.addParsingProcessor(PlaceholderParser.ParsingProcessorTiming.BEFORE_REPLACING_PLACEHOLDERS, input -> PLACEHOLDER_INPUT.equals(input) ? resolvedValue.get() : input);
        try {
            Property.FloatProperty property = ShapeBlurRadius.createProperty();
            property.setManualInput(PLACEHOLDER_INPUT);

            assertEquals(4.0F, ShapeBlurRadius.resolve(property));
            resolvedValue.set(Float.toString(Float.MAX_VALUE));
            assertEquals(GuiBlurRadius.MAX_RADIUS, ShapeBlurRadius.resolve(property));
            resolvedValue.set("-1.0");
            assertEquals(0.0F, ShapeBlurRadius.resolve(property));
            resolvedValue.set("NaN");
            assertEquals(0.0F, ShapeBlurRadius.resolve(property));
        } finally {
            PlaceholderParser.removeParsingProcessor(processorId);
        }
    }

}

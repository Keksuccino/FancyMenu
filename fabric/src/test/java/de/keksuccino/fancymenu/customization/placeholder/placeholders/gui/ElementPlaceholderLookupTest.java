package de.keksuccino.fancymenu.customization.placeholder.placeholders.gui;

import de.keksuccino.fancymenu.customization.element.AbstractElement;
import de.keksuccino.fancymenu.customization.element.elements.button.custombutton.ButtonElement;
import de.keksuccino.fancymenu.customization.element.elements.button.custombutton.ButtonElementBuilder;
import de.keksuccino.fancymenu.customization.layer.ScreenCustomizationLayer;
import de.keksuccino.fancymenu.customization.layer.ScreenCustomizationLayerHandler;
import de.keksuccino.fancymenu.customization.layout.Layout;
import de.keksuccino.fancymenu.customization.screen.identifier.ScreenIdentifierHandler;
import de.keksuccino.fancymenu.test.ScreenTestFactory;
import de.keksuccino.fancymenu.util.resource.resources.texture.LogCapture;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ElementPlaceholderLookupTest {

    private static final String MISSING_IDENTIFIER = "fancymenu_test_missing_element";

    private final LookupTestScreen screen = ScreenTestFactory.allocateScreen(LookupTestScreen.class);
    private final ScreenCustomizationLayer layer = registerLayerOf(this.screen);

    @Test
    void missingElementGetsReportedOnlyOnceTheLayerBuiltItsElements() {
        List<AbstractElement> foundWhileBuilding = new ArrayList<>();
        Layout layout = new Layout() {
            @Override
            public OrderedElementCollection buildElementInstances() {
                foundWhileBuilding.add(ElementPlaceholderLookup.findElement(screen, MISSING_IDENTIFIER, "width"));
                return new OrderedElementCollection();
            }
        };

        try (LogCapture log = LogCapture.problemsOf(ElementPlaceholderLookup.class)) {
            this.layer.constructElementInstances(null, null, List.of(layout), new Layout.OrderedElementCollection(), null);
            assertEquals(1, foundWhileBuilding.size());
            assertNull(foundWhileBuilding.get(0));
            assertTrue(log.messages().isEmpty());

            assertNull(ElementPlaceholderLookup.findElement(this.screen, MISSING_IDENTIFIER, "width"));
            assertEquals(1, log.messages().size());
        }
    }

    @Test
    void layerStopsBuildingElementsWhenBuildingThemFails() {
        Layout layout = new Layout() {
            @Override
            public OrderedElementCollection buildElementInstances() {
                throw new IllegalStateException("Test layout failure");
            }
        };

        assertThrows(IllegalStateException.class, () -> this.layer.constructElementInstances(null, null, List.of(layout), new Layout.OrderedElementCollection(), null));

        assertFalse(this.layer.isBuildingElements());
        try (LogCapture log = LogCapture.problemsOf(ElementPlaceholderLookup.class)) {
            assertNull(ElementPlaceholderLookup.findElement(this.screen, MISSING_IDENTIFIER, "width"));
            assertEquals(1, log.messages().size());
        }
    }

    @Test
    void elementOfTheLayerGetsFound() {
        ButtonElement element = new ButtonElement(new ButtonElementBuilder());
        element.setInstanceIdentifier("fancymenu_test_existing_element");
        this.layer.allElements.add(element);

        try (LogCapture log = LogCapture.problemsOf(ElementPlaceholderLookup.class)) {
            assertSame(element, ElementPlaceholderLookup.findElement(this.screen, "fancymenu_test_existing_element", "width"));
            assertTrue(log.messages().isEmpty());
        }
    }

    @Test
    void nothingGetsReportedWithoutScreen() {
        try (LogCapture log = LogCapture.problemsOf(ElementPlaceholderLookup.class)) {
            assertNull(ElementPlaceholderLookup.findElement(null, MISSING_IDENTIFIER, "width"));
            assertTrue(log.messages().isEmpty());
        }
    }

    /** Every test gets a new layer for the screen, which replaces the one of the test before. */
    @NotNull
    private static ScreenCustomizationLayer registerLayerOf(@NotNull Screen screen) {
        ScreenCustomizationLayer layer = new ScreenCustomizationLayer(ScreenIdentifierHandler.getIdentifierOfScreen(screen));
        ScreenCustomizationLayerHandler.registerLayer(layer);
        return layer;
    }

    /** A screen of its own, so the layers of these tests never belong to a screen of the game. Gets allocated without its constructor. */
    private static final class LookupTestScreen extends Screen {

        private LookupTestScreen() {
            super(Component.empty());
        }

    }

}

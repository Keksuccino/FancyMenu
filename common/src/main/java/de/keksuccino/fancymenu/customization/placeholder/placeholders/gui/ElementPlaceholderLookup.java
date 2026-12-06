package de.keksuccino.fancymenu.customization.placeholder.placeholders.gui;

import de.keksuccino.fancymenu.customization.element.AbstractElement;
import de.keksuccino.fancymenu.customization.element.editor.AbstractEditorElement;
import de.keksuccino.fancymenu.customization.layer.ScreenCustomizationLayer;
import de.keksuccino.fancymenu.customization.layer.ScreenCustomizationLayerHandler;
import de.keksuccino.fancymenu.customization.layout.editor.LayoutEditorScreen;
import net.minecraft.client.gui.screens.Screen;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Finds the element that the placeholders for the size and the position of an element read their value from.
 */
final class ElementPlaceholderLookup {

    private static final Logger LOGGER = LogManager.getLogger();

    private ElementPlaceholderLookup() {
    }

    /**
     * Returns the element with the given identifier, from the layout editor if it is the screen, or from the layer of the screen.
     * Returns NULL and logs an error if there is no such element.<br>
     * Elements can't be found while a layer or an editor builds them, but some elements read their size and position
     * while they get built already. Nothing gets logged then, because these elements read them again once all elements are there.
     *
     * @param screen The current screen. Returns NULL without logging anything if there is none.
     * @param readValue What the placeholder reads of the element, like "width". Only for the error.
     */
    @Nullable
    static AbstractElement findElement(@Nullable Screen screen, @NotNull String identifier, @NotNull String readValue) {
        if (screen == null) return null;
        boolean buildingElements = LayoutEditorScreen.isBuildingElements();
        if (screen instanceof LayoutEditorScreen editor) {
            AbstractEditorElement<?, ?> editorElement = editor.getElementByInstanceIdentifier(identifier);
            if (editorElement != null) return editorElement.element;
        } else {
            ScreenCustomizationLayer layer = ScreenCustomizationLayerHandler.getLayerOfScreen(screen);
            AbstractElement element = (layer != null) ? layer.getElementByInstanceIdentifier(identifier) : null;
            if (element != null) return element;
            if ((layer != null) && layer.isBuildingElements()) buildingElements = true;
        }
        if (!buildingElements) LOGGER.error("[FANCYMENU] Unable to get " + readValue + " of element via placeholder! Element not found: " + identifier);
        return null;
    }

}

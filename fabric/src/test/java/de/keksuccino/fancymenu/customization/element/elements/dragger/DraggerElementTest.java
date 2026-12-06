package de.keksuccino.fancymenu.customization.element.elements.dragger;

import de.keksuccino.fancymenu.customization.element.SerializedElement;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Covers the saved drag offset of rebuilt Draggers. Elements get rebuilt every time their screen gets resized, and the screen behind
 * a Custom GUI in popup mode gets resized without ever ticking while the popup is open, so a rebuilt Dragger needs its saved offset right away.
 */
class DraggerElementTest {

    private static final DraggerElementBuilder BUILDER = new DraggerElementBuilder();
    private static final String SAVED_IDENTIFIER = "dragger_element_test_saved";
    private static final String NEVER_SAVED_IDENTIFIER = "dragger_element_test_never_saved";

    @Test
    void rebuiltDraggerHasItsSavedOffsetBeforeItTicks() {
        DraggerElementHandler.putMeta(SAVED_IDENTIFIER, 42, -17);

        DraggerElement rebuilt = rebuild(SAVED_IDENTIFIER, true);

        assertEquals(42, rebuilt.userDragOffsetX);
        assertEquals(-17, rebuilt.userDragOffsetY);
    }

    @Test
    void rebuiltDraggerThatDoesNotSaveItsOffsetStartsAtItsLayoutPosition() {
        DraggerElementHandler.putMeta(SAVED_IDENTIFIER, 42, -17);

        DraggerElement rebuilt = rebuild(SAVED_IDENTIFIER, false);

        assertEquals(0, rebuilt.userDragOffsetX);
        assertEquals(0, rebuilt.userDragOffsetY);
    }

    @Test
    void rebuiltDraggerWithoutSavedOffsetStartsAtItsLayoutPosition() {
        DraggerElement rebuilt = rebuild(NEVER_SAVED_IDENTIFIER, true);

        assertEquals(0, rebuilt.userDragOffsetX);
        assertEquals(0, rebuilt.userDragOffsetY);
    }

    /**
     * Builds the Dragger from its saved layout data, like a layout does every time its screen gets initialized or resized.
     */
    @NotNull
    private static DraggerElement rebuild(@NotNull String identifier, boolean saveDragOffset) {
        DraggerElement dragger = BUILDER.buildDefaultInstance();
        dragger.setInstanceIdentifier(identifier);
        dragger.saveDragOffset = saveDragOffset;
        SerializedElement serialized = BUILDER.serializeElementInternal(dragger);
        assertNotNull(serialized);
        DraggerElement rebuilt = BUILDER.deserializeElementInternal(serialized);
        assertNotNull(rebuilt);
        return rebuilt;
    }

}

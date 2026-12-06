package de.keksuccino.fancymenu.util.rendering.ui.pipwindow;

import de.keksuccino.fancymenu.util.rendering.ui.contextmenu.v2.ContextMenu;
import de.keksuccino.fancymenu.util.rendering.ui.contextmenu.v2.ContextMenuHandler;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import sun.misc.Unsafe;

import java.lang.reflect.Field;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PiPWindowHandlerTest {

    @AfterEach
    void clearHandlers() {
        PiPWindowHandler.INSTANCE.forceCloseAllWindows();
        ContextMenuHandler.INSTANCE.removeCurrent();
    }

    @Test
    void openingAWindowClosesTheOpenContextMenu() throws ReflectiveOperationException {
        RecordingContextMenu menu = allocate(RecordingContextMenu.class);
        ContextMenuHandler.INSTANCE.setAndOpen(menu, 0.0F, 0.0F);

        PiPWindowHandler.INSTANCE.openWindow(allocate(StubWindow.class), null);

        assertEquals(1, menu.closeChainCalls);
        assertNull(ContextMenuHandler.INSTANCE.getCurrent());
    }

    @Test
    void bringingAnOpenWindowBackToTheFrontClosesTheOpenContextMenu() throws ReflectiveOperationException {
        StubWindow window = allocate(StubWindow.class);
        PiPWindowHandler.INSTANCE.openWindow(window, null);
        RecordingContextMenu menu = allocate(RecordingContextMenu.class);
        ContextMenuHandler.INSTANCE.setAndOpen(menu, 0.0F, 0.0F);

        PiPWindowHandler.INSTANCE.openWindow(window, null);

        assertEquals(1, menu.closeChainCalls);
        assertNull(ContextMenuHandler.INSTANCE.getCurrent());
        assertTrue(PiPWindowHandler.INSTANCE.getOpenWindows().contains(window));
    }

    /**
     * Skips the constructor, because the field initializers of {@link ContextMenu} read the UI scale from FancyMenu's options
     * and those of {@link PiPWindow} size the window to the game window, which don't exist in unit tests.
     */
    private static <T> T allocate(Class<T> type) throws ReflectiveOperationException {
        Field unsafeField = Unsafe.class.getDeclaredField("theUnsafe");
        unsafeField.setAccessible(true);
        return type.cast(((Unsafe) unsafeField.get(null)).allocateInstance(type));
    }

    private static class RecordingContextMenu extends ContextMenu {

        private int closeChainCalls;

        @Override
        public ContextMenu openMenuAt(float x, float y, @Nullable List<String> entryPath) {
            return this;
        }

        @Override
        public ContextMenu closeMenuChain() {
            this.closeChainCalls++;
            return this;
        }

    }

    /**
     * Has no child window list, because it skips the constructor.
     */
    private static class StubWindow extends PiPWindow {

        @Override
        public List<PiPWindow> getChildWindows() {
            return List.of();
        }

        @Override
        public void handleClosed() {
        }

    }

}

package de.keksuccino.fancymenu.customization.layout.editor;

import de.keksuccino.fancymenu.customization.overlay.CustomizationOverlay;
import de.keksuccino.fancymenu.customization.overlay.ScreenOverlays;
import de.keksuccino.fancymenu.test.RecordingContextMenu;
import de.keksuccino.fancymenu.test.ScreenTestFactory;
import de.keksuccino.fancymenu.util.rendering.ui.contextmenu.v2.ContextMenuHandler;
import de.keksuccino.fancymenu.util.rendering.ui.menubar.v2.MenuBar;
import de.keksuccino.fancymenu.util.rendering.ui.screen.ScreenOverlayHandler;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import sun.misc.Unsafe;

import java.lang.reflect.Field;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LayoutEditorScreenMenuBarTest {

    private final LayoutEditorScreen editor = ScreenTestFactory.allocateScreen(LayoutEditorScreen.class);

    @AfterEach
    void resetMenus() {
        ContextMenuHandler.INSTANCE.removeCurrent();
        ScreenOverlayHandler.INSTANCE.removeOverlay(ScreenOverlays.LAYOUT_EDITOR_MENU_BAR, true, false);
    }

    @Test
    void refreshWhileKeepingMenuBarKeepsMenuBarAndOpenDropdown() throws ReflectiveOperationException {
        MenuBar menuBar = this.showMenuBar();
        RecordingContextMenu dropdown = RecordingContextMenu.create();
        ContextMenuHandler.INSTANCE.setAndOpen(dropdown, 0.0F, 0.0F);

        this.editor.runKeepingMenuBar(this.editor::refreshMenuBar);

        assertSame(menuBar, this.editor.getCurrentMenuBar());
        assertSame(dropdown, ContextMenuHandler.INSTANCE.getCurrent());
        assertEquals(0, dropdown.getCloseChainCalls());
    }

    @Test
    void menuBarIsOnlyKeptWhileTheTaskRuns() throws ReflectiveOperationException {
        this.showMenuBar();

        assertFalse(this.editor.shouldKeepMenuBar());
        this.editor.runKeepingMenuBar(() -> assertTrue(this.editor.shouldKeepMenuBar()));
        assertFalse(this.editor.shouldKeepMenuBar());
    }

    @Test
    void nestedTaskKeepsMenuBarUntilOuterTaskEnds() throws ReflectiveOperationException {
        this.showMenuBar();

        this.editor.runKeepingMenuBar(() -> {
            this.editor.runKeepingMenuBar(() -> assertTrue(this.editor.shouldKeepMenuBar()));
            assertTrue(this.editor.shouldKeepMenuBar());
        });
        assertFalse(this.editor.shouldKeepMenuBar());
    }

    @Test
    void failingTaskStopsKeepingMenuBar() throws ReflectiveOperationException {
        this.showMenuBar();
        IllegalStateException failure = new IllegalStateException("task failed");

        IllegalStateException thrown = assertThrows(IllegalStateException.class, () -> this.editor.runKeepingMenuBar(() -> {
            throw failure;
        }));

        assertSame(failure, thrown);
        assertFalse(this.editor.shouldKeepMenuBar());
        assertFalse(isCustomizationOverlayKeepingMenuBar());
    }

    @Test
    void missingMenuBarIsNotKept() {
        this.editor.runKeepingMenuBar(() -> assertFalse(this.editor.shouldKeepMenuBar()));
    }

    /**
     * Re-inits of the editor through ScreenCustomization#reInitCurrentScreen() also refresh the menu bar of the customization overlay,
     * which would close the open dropdown of the editor's menu bar.
     */
    @Test
    void keepingMenuBarAlsoKeepsCustomizationOverlayMenuBar() {
        AtomicBoolean keptInsideTask = new AtomicBoolean();

        this.editor.runKeepingMenuBar(() -> keptInsideTask.set(isCustomizationOverlayKeepingMenuBar()));

        assertTrue(keptInsideTask.get());
        assertFalse(isCustomizationOverlayKeepingMenuBar());
    }

    private MenuBar showMenuBar() throws ReflectiveOperationException {
        Field unsafeField = Unsafe.class.getDeclaredField("theUnsafe");
        unsafeField.setAccessible(true);
        // Skips the constructor, because it reads the UI scale from FancyMenu's options, which don't exist in unit tests
        MenuBar menuBar = (MenuBar) ((Unsafe) unsafeField.get(null)).allocateInstance(MenuBar.class);
        ScreenOverlayHandler.INSTANCE.addOverlayWithId(ScreenOverlays.LAYOUT_EDITOR_MENU_BAR, menuBar);
        return menuBar;
    }

    private static boolean isCustomizationOverlayKeepingMenuBar() {
        try {
            Field field = CustomizationOverlay.class.getDeclaredField("keepMenuBar");
            field.setAccessible(true);
            return field.getBoolean(null);
        } catch (ReflectiveOperationException ex) {
            throw new IllegalStateException(ex);
        }
    }

}

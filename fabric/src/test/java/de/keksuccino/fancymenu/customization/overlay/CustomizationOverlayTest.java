package de.keksuccino.fancymenu.customization.overlay;

import de.keksuccino.fancymenu.test.RecordingContextMenu;
import de.keksuccino.fancymenu.test.ScreenTestFactory;
import de.keksuccino.fancymenu.util.rendering.ui.contextmenu.v2.ContextMenuHandler;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import sun.misc.Unsafe;

import java.lang.reflect.Field;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CustomizationOverlayTest {

    @AfterEach
    void resetOverlayState() throws ReflectiveOperationException {
        ContextMenuHandler.INSTANCE.removeCurrent();
        setMenuBar(null, null);
    }

    @Test
    void refreshWhileKeepingMenuBarKeepsMenuBarAndOpenDropdown() throws ReflectiveOperationException {
        Screen screen = ScreenTestFactory.allocateScreen(TestScreen.class);
        CustomizationOverlayMenuBar menuBar = allocate(CustomizationOverlayMenuBar.class);
        setMenuBar(menuBar, screen);
        RecordingContextMenu dropdown = RecordingContextMenu.create();
        ContextMenuHandler.INSTANCE.setAndOpen(dropdown, 0.0F, 0.0F);

        withCurrentScreen(screen, () -> CustomizationOverlay.runKeepingMenuBar(CustomizationOverlay::refreshMenuBar));

        assertSame(menuBar, CustomizationOverlay.getCurrentMenuBarInstance());
        assertSame(dropdown, ContextMenuHandler.INSTANCE.getCurrent());
        assertEquals(0, dropdown.getCloseChainCalls());
    }

    @Test
    void menuBarIsOnlyKeptWhileTheTaskRuns() throws ReflectiveOperationException {
        Screen screen = ScreenTestFactory.allocateScreen(TestScreen.class);
        setMenuBar(allocate(CustomizationOverlayMenuBar.class), screen);

        assertFalse(CustomizationOverlay.shouldKeepMenuBar(screen));
        CustomizationOverlay.runKeepingMenuBar(() -> assertTrue(CustomizationOverlay.shouldKeepMenuBar(screen)));
        assertFalse(CustomizationOverlay.shouldKeepMenuBar(screen));
    }

    @Test
    void nestedTaskKeepsMenuBarUntilOuterTaskEnds() throws ReflectiveOperationException {
        Screen screen = ScreenTestFactory.allocateScreen(TestScreen.class);
        setMenuBar(allocate(CustomizationOverlayMenuBar.class), screen);

        CustomizationOverlay.runKeepingMenuBar(() -> {
            CustomizationOverlay.runKeepingMenuBar(() -> assertTrue(CustomizationOverlay.shouldKeepMenuBar(screen)));
            assertTrue(CustomizationOverlay.shouldKeepMenuBar(screen));
        });
        assertFalse(CustomizationOverlay.shouldKeepMenuBar(screen));
    }

    @Test
    void failingTaskStopsKeepingMenuBar() throws ReflectiveOperationException {
        Screen screen = ScreenTestFactory.allocateScreen(TestScreen.class);
        setMenuBar(allocate(CustomizationOverlayMenuBar.class), screen);
        IllegalStateException failure = new IllegalStateException("task failed");

        IllegalStateException thrown = assertThrows(IllegalStateException.class, () -> CustomizationOverlay.runKeepingMenuBar(() -> {
            throw failure;
        }));

        assertSame(failure, thrown);
        assertFalse(CustomizationOverlay.shouldKeepMenuBar(screen));
    }

    @Test
    void menuBarOfAnotherScreenIsNotKept() throws ReflectiveOperationException {
        Screen menuBarScreen = ScreenTestFactory.allocateScreen(TestScreen.class);
        Screen otherScreen = ScreenTestFactory.allocateScreen(TestScreen.class);
        setMenuBar(allocate(CustomizationOverlayMenuBar.class), menuBarScreen);

        CustomizationOverlay.runKeepingMenuBar(() -> {
            assertFalse(CustomizationOverlay.shouldKeepMenuBar(otherScreen));
            assertFalse(CustomizationOverlay.shouldKeepMenuBar(null));
        });
    }

    @Test
    void missingMenuBarIsNotKept() {
        CustomizationOverlay.runKeepingMenuBar(() -> assertFalse(CustomizationOverlay.shouldKeepMenuBar(null)));
    }

    private static void setMenuBar(@Nullable CustomizationOverlayMenuBar menuBar, @Nullable Screen screen) throws ReflectiveOperationException {
        setStaticField(CustomizationOverlay.class, "overlayMenuBar", menuBar);
        setStaticField(CustomizationOverlay.class, "overlayMenuBarScreen", screen);
    }

    /**
     * Makes {@link de.keksuccino.fancymenu.util.ScreenUtils#getScreen()} return the screen, with a {@link Minecraft} instance
     * that skipped its constructor, so no game systems start.
     */
    private static void withCurrentScreen(Screen screen, Runnable action) throws ReflectiveOperationException {
        Gui gui = allocate(Gui.class);
        Field screenField = Gui.class.getDeclaredField("screen");
        screenField.setAccessible(true);
        screenField.set(gui, screen);
        Minecraft minecraft = allocate(Minecraft.class);
        Field guiField = Minecraft.class.getDeclaredField("gui");
        guiField.setAccessible(true);
        guiField.set(minecraft, gui);
        Field instanceField = Minecraft.class.getDeclaredField("instance");
        instanceField.setAccessible(true);
        Object previousInstance = instanceField.get(null);
        instanceField.set(null, minecraft);
        try {
            action.run();
        } finally {
            instanceField.set(null, previousInstance);
        }
    }

    private static void setStaticField(Class<?> owner, String name, @Nullable Object value) throws ReflectiveOperationException {
        Field field = owner.getDeclaredField(name);
        field.setAccessible(true);
        field.set(null, value);
    }

    /**
     * Skips constructors, because menu bars read the UI scale from FancyMenu's options and the game window
     * in their field initializers, which don't exist in unit tests.
     */
    @SuppressWarnings("unchecked")
    private static <T> T allocate(Class<T> type) throws ReflectiveOperationException {
        Field unsafeField = Unsafe.class.getDeclaredField("theUnsafe");
        unsafeField.setAccessible(true);
        return (T) ((Unsafe) unsafeField.get(null)).allocateInstance(type);
    }

    /**
     * Gets allocated through {@link ScreenTestFactory}, so its constructor never runs.
     */
    private static class TestScreen extends Screen {

        private TestScreen() {
            super(Component.empty());
        }

    }

}

package de.keksuccino.fancymenu.util.rendering.ui.screen;

import de.keksuccino.fancymenu.test.ScreenTestFactory;
import de.keksuccino.fancymenu.util.VanillaEvents;
import de.keksuccino.fancymenu.util.rendering.ui.Tickable;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Renderable;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.MouseButtonInfo;
import net.minecraft.network.chat.Component;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import java.util.function.Predicate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ScreenOverlayHandlerTest {

    private static final Screen SCREEN = ScreenTestFactory.allocateScreen(TestScreen.class);
    private static final Screen OTHER_SCREEN = ScreenTestFactory.allocateScreen(TestScreen.class);
    private static final int SPACE_KEY = 32;

    @BeforeEach
    void cacheMouseButtonInfo() {
        VanillaEvents.updateLatestVanillaMouseButtonInfo(new MouseButtonInfo(0, VanillaEvents.GLFW_NO_MODIFIERS));
    }

    @Test
    void removedClickConsumerOwnsDragAndReleaseUntilRelease() {
        ScreenOverlayHandler handler = createHandler();
        TestOverlay lower = new TestOverlay();
        TestOverlay consumer = new TestOverlay();
        AtomicLong consumerId = new AtomicLong();
        consumer.clickHandler = event -> {
            handler.removeOverlay(consumerId.get(), false, true);
            return true;
        };
        handler.addOverlay(lower);
        consumerId.set(handler.addOverlay(consumer));

        assertTrue(handler.mouseClicked(10.0D, 10.0D, 0));
        assertTrue(handler.mouseDragged(11.0D, 11.0D, 0, 1.0D, 1.0D));
        assertTrue(handler.mouseReleased(11.0D, 11.0D, 0));

        assertEquals(1, consumer.dragCount);
        assertEquals(1, consumer.releaseCount);
        assertEquals(0, lower.dragCount);
        assertEquals(0, lower.releaseCount);
        assertFalse(handler.mouseDragged(12.0D, 12.0D, 0, 1.0D, 1.0D));
        assertEquals(1, lower.dragCount);
    }

    @Test
    void globalResetDuringClickDetachesPendingCapture() {
        ScreenOverlayHandler handler = createHandler();
        TestOverlay consumer = new TestOverlay();
        consumer.clickHandler = event -> {
            handler.clearOverlays();
            return false;
        };
        handler.addOverlay(consumer);

        assertTrue(handler.mouseClicked(10.0D, 10.0D, 0));
        assertTrue(handler.mouseDragged(11.0D, 11.0D, 0, 1.0D, 1.0D));
        assertTrue(handler.mouseReleased(11.0D, 11.0D, 0));

        assertEquals(0, consumer.dragCount);
        assertEquals(0, consumer.releaseCount);
        assertFalse(handler.mouseDragged(12.0D, 12.0D, 0, 1.0D, 1.0D));
    }

    @Test
    void releaseClearsCaptureBeforeReentrantPress() {
        ScreenOverlayHandler handler = createHandler();
        TestOverlay first = new TestOverlay();
        TestOverlay second = new TestOverlay();
        AtomicLong firstId = new AtomicLong();
        first.clickHandler = event -> true;
        first.releaseHandler = event -> {
            handler.removeOverlay(firstId.get(), false, true);
            second.clickHandler = nestedEvent -> true;
            handler.addOverlay(second);
            assertTrue(handler.mouseClicked(event.x(), event.y(), event.button()));
        };
        firstId.set(handler.addOverlay(first));

        assertTrue(handler.mouseClicked(10.0D, 10.0D, 0));
        assertTrue(handler.mouseReleased(10.0D, 10.0D, 0));
        assertTrue(handler.mouseDragged(11.0D, 11.0D, 0, 1.0D, 1.0D));
        assertTrue(handler.mouseReleased(11.0D, 11.0D, 0));

        assertEquals(1, first.releaseCount);
        assertEquals(1, second.dragCount);
        assertEquals(1, second.releaseCount);
    }

    @Test
    void capturesAreIndependentPerMouseButton() {
        ScreenOverlayHandler handler = createHandler();
        TestOverlay left = new TestOverlay();
        TestOverlay right = new TestOverlay();
        left.clickHandler = event -> event.button() == 0;
        right.clickHandler = event -> event.button() == 1;
        handler.addOverlay(left);
        handler.addOverlay(right);

        assertTrue(handler.mouseClicked(10.0D, 10.0D, 0));
        assertTrue(handler.mouseClicked(10.0D, 10.0D, 1));
        assertTrue(handler.mouseReleased(10.0D, 10.0D, 0));
        assertTrue(handler.mouseDragged(11.0D, 11.0D, 1, 1.0D, 1.0D));
        assertTrue(handler.mouseReleased(11.0D, 11.0D, 1));

        assertEquals(1, left.releaseCount);
        assertEquals(0, left.dragCount);
        assertEquals(1, right.dragCount);
        assertEquals(1, right.releaseCount);
    }

    @Test
    void uncapturedEventsKeepReverseOverlayOrder() {
        ScreenOverlayHandler handler = createHandler();
        List<String> calls = new ArrayList<>();
        TestOverlay lower = new TestOverlay();
        TestOverlay upper = new TestOverlay();
        lower.dragHandler = event -> {
            calls.add("lower");
            return true;
        };
        upper.dragHandler = event -> {
            calls.add("upper");
            return false;
        };
        handler.addOverlay(lower);
        handler.addOverlay(upper);

        assertTrue(handler.mouseDragged(10.0D, 10.0D, 0, 1.0D, 1.0D));
        assertEquals(List.of("upper", "lower"), calls);
    }

    @Test
    void detachedCaptureConsumesRemainderWithoutRetainingListener() {
        ScreenOverlayHandler handler = createHandler();
        TestOverlay consumer = new TestOverlay();
        consumer.clickHandler = event -> true;
        handler.addOverlay(consumer);

        assertTrue(handler.mouseClicked(10.0D, 10.0D, 0));
        handler.detachMouseCaptures();
        assertTrue(handler.mouseDragged(11.0D, 11.0D, 0, 1.0D, 1.0D));
        assertTrue(handler.mouseReleased(11.0D, 11.0D, 0));

        assertEquals(0, consumer.dragCount);
        assertEquals(0, consumer.releaseCount);
        assertFalse(handler.mouseReleased(11.0D, 11.0D, 0));
    }

    @Test
    void focusCancellationAndNewPressCannotLeaveStaleCapture() {
        ScreenOverlayHandler handler = createHandler();
        TestOverlay first = new TestOverlay();
        TestOverlay second = new TestOverlay();
        first.clickHandler = event -> true;
        second.clickHandler = event -> true;
        handler.addOverlay(first);

        assertTrue(handler.mouseClicked(10.0D, 10.0D, 0));
        handler.cancelMouseCaptures();
        assertTrue(handler.mouseDragged(11.0D, 11.0D, 0, 1.0D, 1.0D));
        assertEquals(0, first.dragCount);
        handler.addOverlay(second);
        assertTrue(handler.mouseClicked(10.0D, 10.0D, 0));
        assertTrue(handler.mouseReleased(10.0D, 10.0D, 0));

        assertEquals(0, first.releaseCount);
        assertEquals(1, second.releaseCount);
    }

    @Test
    void newPressReplacesCaptureWhenPreviousReleaseWasMissing() {
        ScreenOverlayHandler handler = createHandler();
        TestOverlay first = new TestOverlay();
        TestOverlay second = new TestOverlay();
        first.clickHandler = event -> true;
        second.clickHandler = event -> true;
        handler.addOverlay(first);

        assertTrue(handler.mouseClicked(10.0D, 10.0D, 0));
        handler.addOverlay(second);
        assertTrue(handler.mouseClicked(10.0D, 10.0D, 0));
        assertTrue(handler.mouseReleased(10.0D, 10.0D, 0));

        assertEquals(0, first.releaseCount);
        assertEquals(1, second.releaseCount);
    }

    @Test
    void preCanceledNewPressSupersedesDetachedCaptureBeforeDrag() {
        ScreenOverlayHandler handler = createHandler();
        TestOverlay oldOwner = new TestOverlay();
        TestOverlay replacement = new TestOverlay();
        oldOwner.clickHandler = event -> true;
        replacement.dragHandler = event -> true;
        long overlayId = handler.addOverlay(oldOwner);

        assertTrue(handler.mouseClicked(10.0D, 10.0D, 0));
        handler.addOverlayWithId(overlayId, replacement);
        handler.prepareMousePress(0);
        assertTrue(handler.mouseDragged(11.0D, 11.0D, 0, 1.0D, 1.0D));

        assertEquals(0, oldOwner.dragCount);
        assertEquals(1, replacement.dragCount);
    }

    @Test
    void removingOneCapturedOverlayDoesNotDetachAnotherButton() {
        ScreenOverlayHandler handler = createHandler();
        TestOverlay left = new TestOverlay();
        TestOverlay right = new TestOverlay();
        left.clickHandler = event -> event.button() == 0;
        right.clickHandler = event -> event.button() == 1;
        long leftId = handler.addOverlay(left);
        handler.addOverlay(right);

        assertTrue(handler.mouseClicked(10.0D, 10.0D, 0));
        assertTrue(handler.mouseClicked(10.0D, 10.0D, 1));
        handler.removeOverlay(leftId, false, true);
        assertTrue(handler.mouseReleased(10.0D, 10.0D, 0));
        assertTrue(handler.mouseReleased(10.0D, 10.0D, 1));

        assertEquals(0, left.releaseCount);
        assertEquals(1, right.releaseCount);
    }

    @Test
    void overlaysGetNoInputWhileNoScreenIsOpen() {
        AtomicReference<Screen> currentScreen = new AtomicReference<>();
        ScreenOverlayHandler handler = new ScreenOverlayHandler(currentScreen::get);
        TestOverlay overlay = new TestOverlay();
        overlay.clickHandler = event -> true;
        handler.addOverlay(overlay);

        assertFalse(handler.keyPressed(SPACE_KEY, 0, 0));
        assertFalse(handler.keyReleased(SPACE_KEY, 0, 0));
        assertFalse(handler.charTyped(' ', 0));
        assertFalse(handler.mouseScrolled(10.0D, 10.0D, 0.0D, 1.0D));
        handler.mouseMoved(10.0D, 10.0D);
        assertFalse(handler.mouseClicked(10.0D, 10.0D, 0));
        assertFalse(handler.mouseDragged(11.0D, 11.0D, 0, 1.0D, 1.0D));
        assertFalse(handler.mouseReleased(11.0D, 11.0D, 0));
        assertEquals(List.of(), overlay.inputs);

        currentScreen.set(SCREEN);
        assertTrue(handler.keyPressed(SPACE_KEY, 0, 0));
        assertTrue(handler.keyReleased(SPACE_KEY, 0, 0));
        assertTrue(handler.charTyped(' ', 0));
        assertTrue(handler.mouseScrolled(10.0D, 10.0D, 0.0D, 1.0D));
        handler.mouseMoved(10.0D, 10.0D);
        assertTrue(handler.mouseClicked(10.0D, 10.0D, 0));
        assertEquals(List.of("key_pressed", "key_released", "char_typed", "mouse_scrolled", "mouse_moved", "mouse_clicked"), overlay.inputs);
    }

    @Test
    void overlayShownOnlyOnOneScreenGetsNoInputWhileNoScreenIsOpen() {
        AtomicReference<Screen> currentScreen = new AtomicReference<>(SCREEN);
        ScreenOverlayHandler handler = new ScreenOverlayHandler(currentScreen::get);
        TestOverlay overlay = new TestOverlay();
        long overlayId = handler.addOverlay(overlay);
        handler.setVisibilityControllerFor(overlayId, screen -> screen == SCREEN);

        assertTrue(handler.keyPressed(SPACE_KEY, 0, 0));
        currentScreen.set(null);
        assertFalse(handler.keyPressed(SPACE_KEY, 0, 0));
        currentScreen.set(OTHER_SCREEN);
        assertFalse(handler.keyPressed(SPACE_KEY, 0, 0));

        assertEquals(List.of("key_pressed"), overlay.inputs);
    }

    @Test
    void capturedPressKeepsItsOwnerAfterTheScreenCloses() {
        AtomicReference<Screen> currentScreen = new AtomicReference<>(SCREEN);
        ScreenOverlayHandler handler = new ScreenOverlayHandler(currentScreen::get);
        TestOverlay overlay = new TestOverlay();
        overlay.clickHandler = event -> true;
        handler.addOverlay(overlay);

        assertTrue(handler.mouseClicked(10.0D, 10.0D, 0));
        currentScreen.set(null);
        assertTrue(handler.mouseDragged(11.0D, 11.0D, 0, 1.0D, 1.0D));
        assertTrue(handler.mouseReleased(11.0D, 11.0D, 0));

        assertEquals(1, overlay.dragCount);
        assertEquals(1, overlay.releaseCount);
    }

    @Test
    void overlaysKeepTickingWhileNoScreenIsOpen() {
        ScreenOverlayHandler handler = new ScreenOverlayHandler(() -> null);
        TestOverlay overlay = new TestOverlay();
        long overlayId = handler.addOverlay(overlay);
        handler.setVisibilityControllerFor(overlayId, screen -> false);

        handler.tick();

        assertEquals(1, overlay.tickCount);
    }

    private static ScreenOverlayHandler createHandler() {
        return new ScreenOverlayHandler(() -> SCREEN);
    }

    /**
     * Consumes every keyboard and scroll event, like a vanilla button consuming Space without checking focus.
     */
    private static class TestOverlay implements Renderable, GuiEventListener, Tickable {

        private final List<String> inputs = new ArrayList<>();
        private Predicate<MouseButtonEvent> clickHandler = event -> false;
        private Predicate<MouseButtonEvent> dragHandler = event -> false;
        private Consumer<MouseButtonEvent> releaseHandler = event -> {};
        private int dragCount;
        private int releaseCount;
        private int tickCount;

        @Override
        public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        }

        @Override
        public void tick() {
            this.tickCount++;
        }

        @Override
        public boolean mouseClicked(MouseButtonEvent event, boolean isDoubleClick) {
            this.inputs.add("mouse_clicked");
            return this.clickHandler.test(event);
        }

        @Override
        public boolean mouseDragged(MouseButtonEvent event, double dragX, double dragY) {
            this.dragCount++;
            return this.dragHandler.test(event);
        }

        @Override
        public boolean mouseReleased(MouseButtonEvent event) {
            this.releaseCount++;
            this.releaseHandler.accept(event);
            return false;
        }

        @Override
        public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
            this.inputs.add("mouse_scrolled");
            return true;
        }

        @Override
        public void mouseMoved(double mouseX, double mouseY) {
            this.inputs.add("mouse_moved");
        }

        @Override
        public boolean keyPressed(KeyEvent event) {
            this.inputs.add("key_pressed");
            return true;
        }

        @Override
        public boolean keyReleased(KeyEvent event) {
            this.inputs.add("key_released");
            return true;
        }

        @Override
        public boolean charTyped(CharacterEvent event) {
            this.inputs.add("char_typed");
            return true;
        }

        @Override
        public void setFocused(boolean focused) {
        }

        @Override
        public boolean isFocused() {
            return false;
        }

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

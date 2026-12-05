package de.keksuccino.fancymenu.customization.listener.listeners;

import de.keksuccino.fancymenu.customization.listener.ListenerInstance;
import de.keksuccino.fancymenu.util.threading.MainThreadTaskExecutor;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.File;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;

class OnScreenshotTakenListenerTest {

    private static final File SCREENSHOT_FILE = new File("instance/screenshots/2026-10-29_14.30.00.png");
    private static final String SCREENSHOT_PATH = "/screenshots/2026-10-29_14.30.00.png";

    @BeforeEach
    @AfterEach
    void clearMainThreadQueue() {
        MainThreadTaskExecutor.getAndClearQueue(MainThreadTaskExecutor.ExecuteTiming.POST_CLIENT_TICK);
    }

    @Test
    void screenshotEventMapsPathToRuntimeVariable() {
        OnScreenshotTakenListener listener = new OnScreenshotTakenListener();
        ListenerInstance instance = listener.createFreshInstance();
        instance.registerSelfToParent();

        listener.onScreenshotTaken(SCREENSHOT_PATH);

        assertEquals(SCREENSHOT_PATH, screenshotPathOf(instance));
    }

    @Test
    void savedScreenshotIsDeferredToMainThread() {
        AtomicInteger formatCalls = new AtomicInteger();
        OnScreenshotTakenListener listener = new OnScreenshotTakenListener(file -> { formatCalls.incrementAndGet(); return "/screenshots/" + file.getName(); });
        ListenerInstance instance = listener.createFreshInstance();
        instance.registerSelfToParent();

        listener.onScreenshotSaved(SCREENSHOT_FILE);

        assertEquals("", screenshotPathOf(instance));
        assertEquals(1, formatCalls.get());
        assertEquals(1, runQueuedMainThreadTasks());
        assertEquals(SCREENSHOT_PATH, screenshotPathOf(instance));
    }

    @Test
    void savedScreenshotIsIgnoredWithoutListeningInstances() {
        AtomicInteger formatCalls = new AtomicInteger();
        OnScreenshotTakenListener listener = new OnScreenshotTakenListener(file -> { formatCalls.incrementAndGet(); return SCREENSHOT_PATH; });

        listener.onScreenshotSaved(SCREENSHOT_FILE);

        assertEquals(0, formatCalls.get());
        assertEquals(0, runQueuedMainThreadTasks());
    }

    @Test
    void savedScreenshotIsDroppedWhenInstancesChangeBeforeDispatch() {
        OnScreenshotTakenListener listener = new OnScreenshotTakenListener(file -> SCREENSHOT_PATH);
        ListenerInstance oldInstance = listener.createFreshInstance();
        oldInstance.registerSelfToParent();

        listener.onScreenshotSaved(SCREENSHOT_FILE);
        listener.unregisterInstance(oldInstance);
        ListenerInstance newInstance = listener.createFreshInstance();
        newInstance.registerSelfToParent();

        assertEquals(1, runQueuedMainThreadTasks());
        assertEquals("", screenshotPathOf(newInstance));
    }

    @Test
    void failingPathFormatterDoesNotEscapeIntoScreenshotSaving() {
        OnScreenshotTakenListener listener = new OnScreenshotTakenListener(file -> { throw new IllegalStateException("Path formatting failed"); });
        ListenerInstance instance = listener.createFreshInstance();
        instance.registerSelfToParent();

        assertDoesNotThrow(() -> listener.onScreenshotSaved(SCREENSHOT_FILE));
        assertEquals(0, runQueuedMainThreadTasks());
        assertEquals("", screenshotPathOf(instance));
    }

    private static String screenshotPathOf(ListenerInstance instance) {
        return instance.getActionScript().getValuePlaceholders().get("screenshot_path").get();
    }

    private static int runQueuedMainThreadTasks() {
        List<Runnable> tasks = MainThreadTaskExecutor.getAndClearQueue(MainThreadTaskExecutor.ExecuteTiming.POST_CLIENT_TICK);
        tasks.forEach(Runnable::run);
        return tasks.size();
    }

}

package de.keksuccino.fancymenu.util.preview;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.platform.Window;
import de.keksuccino.fancymenu.customization.overlay.CustomizationOverlay;
import de.keksuccino.fancymenu.events.ticking.ClientTickEvent;
import de.keksuccino.fancymenu.util.ScreenUtils;
import de.keksuccino.fancymenu.util.event.acara.EventHandler;
import de.keksuccino.fancymenu.util.event.acara.EventListener;
import de.keksuccino.fancymenu.util.window.OffscreenTestClient;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;

/**
 * What all dev-only previews for off-screen test clients have in common, documented in TESTING_GUIDELINES.md in the project root: they wait for the game to load, size the
 * hidden window, open what they show, run for some time, take screenshots at given times, log {@code [CHECK]} lines and stop the game.<br>
 * Everything happens in client ticks. The seconds of all settings count from the tick in which {@link #hasStarted(Minecraft)} returned true.
 */
public abstract class AbstractPreview {

    private static final Logger LOGGER = LogManager.getLogger();

    protected static final int TICKS_PER_SECOND = 20;
    private static final int LOADING_TIMEOUT_TICKS = 180 * TICKS_PER_SECOND;
    private static final int WINDOW_TIMEOUT_TICKS = 2 * TICKS_PER_SECOND;
    private static final int WRITE_TIMEOUT_TICKS = 30 * TICKS_PER_SECOND;

    private final String name;
    private final PreviewSettings settings;
    private final int startTimeoutTicks;
    private final ExecutorService writer;
    private final AtomicInteger pendingWrites = new AtomicInteger();
    private final AtomicInteger failures = new AtomicInteger();
    @NotNull
    private Phase phase = Phase.WAIT_FOR_GAME;
    private int phaseTicks = 0;
    private int nextShot = 0;
    @Nullable
    private String menuBarControllerId;
    /** Whether the game counted its window as active before the run started, NULL before that */
    @Nullable
    private Boolean windowActiveBeforeRun = null;

    /**
     * @param name Name of the preview in the log, like {@code window preview}.
     * @param startTimeoutTicks How long the preview may need from {@link #open(Minecraft)} until {@link #hasStarted(Minecraft)}.
     */
    protected AbstractPreview(@NotNull String name, @NotNull PreviewSettings settings, int startTimeoutTicks) {
        this.name = name;
        this.settings = settings;
        this.startTimeoutTicks = startTimeoutTicks;
        this.writer = Executors.newSingleThreadExecutor(runnable -> {
            Thread thread = new Thread(runnable, "FancyMenu Preview Writer");
            thread.setDaemon(true);
            return thread;
        });
    }

    /**
     * Starts a preview if this is an off-screen test client.
     *
     * @param preview Creates the preview. Has to throw an {@link IllegalArgumentException} if something is wrong with the settings.
     */
    protected static void start(@NotNull String name, @NotNull Supplier<AbstractPreview> preview) {
        if (!OffscreenTestClient.isEnabled()) {
            LOGGER.warn("[FANCYMENU] The {} only runs in off-screen test clients (see TESTING_GUIDELINES.md), so it got skipped.", name);
            return;
        }
        Object listener;
        try {
            listener = preview.get();
        } catch (IllegalArgumentException ex) {
            listener = new InvalidPreview(name, String.valueOf(ex.getMessage()));
        }
        LOGGER.info("[FANCYMENU] The {} is active.", name);
        EventHandler.INSTANCE.registerListenersOf(listener);
    }

    /**
     * Opens what the preview shows. The window already has its size.
     *
     * @return False if that didn't work, after logging why with {@link #fail(String, String)}. The game stops then.
     */
    protected abstract boolean open(@NotNull Minecraft minecraft);

    /**
     * Gets called every tick after {@link #open(Minecraft)} until it returns true.
     */
    protected abstract boolean hasStarted(@NotNull Minecraft minecraft);

    /**
     * Tells why {@link #hasStarted(Minecraft)} never returned true.
     */
    @NotNull
    protected abstract String describeMissingStart();

    /**
     * Gets called every tick after the start.
     *
     * @return If there is nothing left to do. The preview goes on until all screenshots are taken too.
     */
    protected abstract boolean run(@NotNull Minecraft minecraft, float seconds);

    /**
     * Gets called every tick once everything is done, until it returns true.
     */
    protected boolean finishRun(@NotNull Minecraft minecraft) {
        return true;
    }

    /**
     * Cleans up right before the game stops. Also gets called if something failed.
     */
    protected void onStop() {
    }

    /**
     * How many framebuffer pixels in each direction get averaged to one pixel of a screenshot.
     */
    protected int getShotDownscale() {
        return 1;
    }

    /**
     * What is on screen, for the log line of a screenshot.
     */
    @NotNull
    protected abstract String describeShot();

    @EventListener
    public void onClientTickPre(ClientTickEvent.Pre e) {
        try {
            this.tick(Minecraft.getInstance());
        } catch (Exception ex) {
            LOGGER.error("[CHECK] {}: FAIL the preview crashed", this.name, ex);
            this.failures.incrementAndGet();
            // Stopping while screenshots still get written would lose them, so it waits for the writes first
            if ((this.phase != Phase.WRITE_SCREENSHOTS) && (this.phase != Phase.DONE)) {
                this.endRun();
            } else {
                this.stopGame();
            }
        }
    }

    private void tick(@NotNull Minecraft minecraft) {
        this.phaseTicks++;
        switch (this.phase) {
            case WAIT_FOR_GAME -> {
                boolean loading = isLoading(minecraft);
                if (loading && (this.phaseTicks < LOADING_TIMEOUT_TICKS)) return;
                if (loading) {
                    this.fail(this.name + " setup", "the game didn't finish loading");
                    this.stopGame();
                    return;
                }
                this.resizeWindow(minecraft, this.settings.guiWidth(), this.settings.guiHeight());
                this.setPhase(Phase.SIZE_WINDOW);
            }
            case SIZE_WINDOW -> {
                if (!this.hasWindowSize(minecraft, this.settings.guiWidth(), this.settings.guiHeight()) && (this.phaseTicks < WINDOW_TIMEOUT_TICKS)) return;
                // FancyMenu's menu bar would cover the top of the screen
                this.menuBarControllerId = CustomizationOverlay.registerOverlayVisibilityController(shownScreen -> false);
                if (!this.createOutputDirectory() || !this.open(minecraft)) {
                    this.stopGame();
                    return;
                }
                this.setPhase(Phase.WAIT_FOR_START);
            }
            case WAIT_FOR_START -> {
                if (this.hasStarted(minecraft)) {
                    // The hidden window never gets focus, so the game counts it as inactive and ignores pointer moves (see TESTING_GUIDELINES.md).
                    // This only sets the game's own flag and never touches the real window.
                    this.windowActiveBeforeRun = minecraft.isWindowActive();
                    minecraft.setWindowActive(true);
                    this.setPhase(Phase.RUN);
                } else if (this.phaseTicks >= this.startTimeoutTicks) {
                    this.fail(this.name + " start", this.describeMissingStart());
                    this.stopGame();
                }
            }
            case RUN -> {
                // Without the small extra, rounding could let something happen a tick later
                float seconds = (this.phaseTicks / (float)TICKS_PER_SECOND) + 0.0001F;
                boolean done = this.run(minecraft, seconds);
                List<Float> shots = this.settings.shotSeconds();
                while ((this.phase == Phase.RUN) && (this.nextShot < shots.size()) && (shots.get(this.nextShot) <= seconds)) {
                    this.takeScreenshot(minecraft, shots.get(this.nextShot++));
                }
                if (done && (this.nextShot >= shots.size()) && this.finishRun(minecraft)) this.endRun();
            }
            case WRITE_SCREENSHOTS -> {
                if ((this.pendingWrites.get() > 0) && (this.phaseTicks < WRITE_TIMEOUT_TICKS)) return;
                if (this.pendingWrites.get() > 0) this.fail("screenshots", this.pendingWrites.get() + " screenshots didn't get written in time");
                this.stopGame();
            }
            case DONE -> {
            }
        }
    }

    private static boolean isLoading(@NotNull Minecraft minecraft) {
        return isOverlayOpen(minecraft) || (ScreenUtils.getScreen() == null);
    }

    /**
     * If the loading screen of the game covers everything, like while it loads its resources.
     */
    protected static boolean isOverlayOpen(@NotNull Minecraft minecraft) {
        return minecraft.getOverlay() != null;
    }

    protected final void resizeWindow(@NotNull Minecraft minecraft, int guiWidth, int guiHeight) {
        Window window = minecraft.getWindow();
        // GLFW sizes windows in screen coordinates, and Retina displays give them a framebuffer of twice that size
        float density = (window.getScreenWidth() > 0) ? (window.getWidth() / (float)window.getScreenWidth()) : 1.0F;
        window.setWindowed(Math.round(guiWidth * this.settings.guiScale() / density), Math.round(guiHeight * this.settings.guiScale() / density));
    }

    protected final boolean hasWindowSize(@NotNull Minecraft minecraft, int guiWidth, int guiHeight) {
        Window window = minecraft.getWindow();
        return (window.getWidth() == guiWidth * this.settings.guiScale()) && (window.getHeight() == guiHeight * this.settings.guiScale());
    }

    /**
     * Makes all screens use the GUI scale of the settings. offscreen_client.sh restores options.txt when the client stops, so this leaves the game directory as it was.
     */
    protected final void applyGuiScale(@NotNull Minecraft minecraft) {
        minecraft.options.guiScale().set(this.settings.guiScale());
        minecraft.resizeDisplay();
    }

    private boolean createOutputDirectory() {
        try {
            Files.createDirectories(this.settings.outputDirectory());
            return true;
        } catch (Exception ex) {
            this.fail(this.name + " setup", "can't create the output folder " + this.settings.outputDirectory() + ": " + ex.getMessage());
            return false;
        }
    }

    private void takeScreenshot(@NotNull Minecraft minecraft, float seconds) {
        RenderTarget target = minecraft.getMainRenderTarget();
        int downscale = this.getShotDownscale();
        int factor = ((target.width % downscale) == 0) && ((target.height % downscale) == 0) ? downscale : 1;
        String checkName = String.format(Locale.ROOT, "screenshot %.2fs", seconds);
        Path file = this.settings.outputDirectory().resolve(String.format(Locale.ROOT, "%s_%06.2fs.png", this.settings.namePrefix(), seconds));
        String details = " " + (target.width / factor) + "x" + (target.height / factor) + " " + this.describeShot();
        this.pendingWrites.incrementAndGet();
        // Ticks run between frames, so the main render target holds the last complete frame. The writer thread scales and saves it, and the end waits for all writes.
        NativeImage image = Screenshot.takeScreenshot(target);
        this.writer.execute(() -> this.writeScreenshot(image, factor, file, checkName, details));
    }

    private void writeScreenshot(@NotNull NativeImage image, int downscaleFactor, @NotNull Path file, @NotNull String checkName, @NotNull String details) {
        try (image; NativeImage scaled = downscale(image, downscaleFactor)) {
            ((scaled != null) ? scaled : image).writeToFile(file);
            this.pass(checkName, file + details);
        } catch (Exception ex) {
            this.fail(checkName, "can't write " + file + ": " + ex.getMessage());
        } finally {
            this.pendingWrites.decrementAndGet();
        }
    }

    /**
     * Averages blocks of factor x factor pixels into one opaque pixel. Returns NULL for factor 1, then the image stays as it is.
     */
    @Nullable
    private static NativeImage downscale(@NotNull NativeImage image, int factor) {
        if (factor <= 1) return null;
        int width = image.getWidth() / factor;
        int height = image.getHeight() / factor;
        int samples = factor * factor;
        NativeImage scaled = new NativeImage(width, height, false);
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                int red = 0;
                int green = 0;
                int blue = 0;
                for (int sy = 0; sy < factor; sy++) {
                    for (int sx = 0; sx < factor; sx++) {
                        // ABGR: red is the lowest byte
                        int abgr = image.getPixelRGBA(x * factor + sx, y * factor + sy);
                        red += abgr & 0xFF;
                        green += (abgr >> 8) & 0xFF;
                        blue += (abgr >> 16) & 0xFF;
                    }
                }
                scaled.setPixelRGBA(x, y, 0xFF000000 | ((blue / samples) << 16) | ((green / samples) << 8) | (red / samples));
            }
        }
        return scaled;
    }

    /**
     * Stops the game as soon as all screenshots are written.
     */
    protected final void endRun() {
        this.setPhase(Phase.WRITE_SCREENSHOTS);
    }

    private void stopGame() {
        if (this.phase == Phase.DONE) return;
        this.phase = Phase.DONE;
        this.onStop();
        if (this.menuBarControllerId != null) CustomizationOverlay.unregisterOverlayVisibilityController(this.menuBarControllerId);
        if (this.windowActiveBeforeRun != null) Minecraft.getInstance().setWindowActive(this.windowActiveBeforeRun);
        this.writer.shutdown();
        EventHandler.INSTANCE.unregisterListenersOf(this);
        int failed = this.failures.get();
        if (failed == 0) {
            LOGGER.info("[CHECK] {} finished: PASS", this.name);
        } else {
            LOGGER.info("[CHECK] {} finished: FAIL {} failed checks", this.name, failed);
        }
        Minecraft.getInstance().stop();
    }

    private void setPhase(@NotNull Phase phase) {
        this.phase = phase;
        this.phaseTicks = 0;
    }

    protected final void check(@NotNull String name, boolean passed, @NotNull String details) {
        if (passed) {
            this.pass(name, details);
        } else {
            this.fail(name, details);
        }
    }

    protected final void pass(@NotNull String name, @NotNull String details) {
        LOGGER.info("[CHECK] {}: PASS {}", name, details);
    }

    protected final void fail(@NotNull String name, @NotNull String details) {
        this.failures.incrementAndGet();
        LOGGER.info("[CHECK] {}: FAIL {}", name, details);
    }

    private enum Phase {
        WAIT_FOR_GAME,
        SIZE_WINDOW,
        WAIT_FOR_START,
        RUN,
        WRITE_SCREENSHOTS,
        DONE
    }

    /**
     * Takes the place of a preview with wrong settings. The game still has to stop, or the test run would never end.
     */
    public static final class InvalidPreview {

        private final String name;
        private final String problem;

        private InvalidPreview(@NotNull String name, @NotNull String problem) {
            this.name = name;
            this.problem = problem;
        }

        @EventListener
        public void onClientTickPre(ClientTickEvent.Pre e) {
            if (isLoading(Minecraft.getInstance())) return;
            EventHandler.INSTANCE.unregisterListenersOf(this);
            LOGGER.info("[CHECK] {} setup: FAIL {}", this.name, this.problem);
            LOGGER.info("[CHECK] {} finished: FAIL 1 failed checks", this.name);
            Minecraft.getInstance().stop();
        }

    }

}

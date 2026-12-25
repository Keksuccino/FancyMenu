package de.keksuccino.fancymenu.util.lifecycle;

import de.keksuccino.fancymenu.customization.global.SeamlessWorldLoadingHandler;
import de.keksuccino.fancymenu.customization.layout.LayoutHandler;
import de.keksuccino.fancymenu.customization.layer.ScreenCustomizationLayerHandler;
import de.keksuccino.fancymenu.customization.panorama.PanoramaHandler;
import de.keksuccino.fancymenu.customization.remote.RemoteServerConnectionManager;
import de.keksuccino.fancymenu.customization.server.ServerCache;
import de.keksuccino.fancymenu.customization.variables.VariableHandler;
import de.keksuccino.fancymenu.util.WebUtils;
import de.keksuccino.fancymenu.util.rendering.glsl.GlslShaderRuntime;
import de.keksuccino.fancymenu.util.rinku.ActionBridge;
import de.keksuccino.fancymenu.util.rinku.BrowserHandler;
import de.keksuccino.fancymenu.util.rinku.RinkuUtil;
import de.keksuccino.fancymenu.util.rendering.ui.cursor.CursorHandler;
import de.keksuccino.fancymenu.util.rendering.video.rinku.RinkuVideoManager;
import de.keksuccino.fancymenu.util.resource.ResourceHandlers;
import de.keksuccino.fancymenu.util.resource.resources.texture.TextureManagerReleaseDispatcher;
import de.keksuccino.fancymenu.util.threading.FancyMenuExecutors;
import de.keksuccino.fancymenu.util.threading.MainThreadTaskExecutor;
import de.keksuccino.fancymenu.util.video.player.VideoPlayerUpdater;
import de.keksuccino.fancymenu.util.watermedia.WatermediaDeferredPlayerReleaseTracker;
import java.util.concurrent.atomic.AtomicBoolean;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * Releases FancyMenu resources before vanilla tears down the client resource and rendering infrastructure.
 * The atomic guard keeps duplicate client-close paths from running the shutdown sequence more than once.
 */
public final class ClientShutdownHandler {

    private static final Logger LOGGER = LogManager.getLogger();
    private static final AtomicBoolean SHUTDOWN_STARTED = new AtomicBoolean();

    private ClientShutdownHandler() {}

    public static boolean isShuttingDown() {
        return SHUTDOWN_STARTED.get();
    }

    public static void shutdown() {
        if (!SHUTDOWN_STARTED.compareAndSet(false, true)) return;

        try {
            // Remote callbacks can enqueue main-thread listener work, so quiesce both of their owned worker pools first.
            runCleanup("remote server connections", RemoteServerConnectionManager::shutdown);
            runCleanup("internet availability monitor", WebUtils::shutdown);
            runCleanup("server cache", ServerCache::shutdown);
            runCleanup("screen audio playback", ScreenCustomizationLayerHandler::shutdown);
            runCleanup("layouts", LayoutHandler::shutdown);
            // Finishes the GPU read back of the screenshot of a world that just got left, so it has to run while the renderer is still alive.
            runCleanup("seamless world loading screenshots", SeamlessWorldLoadingHandler::shutdown);
            // Stop recurring work before any resource it can touch is disposed. All managed workers are daemons as a final fallback.
            runCleanup("FancyMenu executors", FancyMenuExecutors::shutdownAll);
            runCleanup("deferred Watermedia players", WatermediaDeferredPlayerReleaseTracker::shutdown);
            // The players write into memory that disappears together with the window
            runCleanup("video players", VideoPlayerUpdater::shutdown);
            runCleanup("user variables", VariableHandler::shutdown);
            boolean rinkuPresent = isRinkuPresentSafely();
            if (rinkuPresent) {
                runCleanup("Rinku video players", () -> RinkuVideoManager.getInstance().disposeAll());
                runCleanup("Rinku browsers", BrowserHandler::closeAll);
            }
            runCleanup("panorama renderers", PanoramaHandler::shutdown);
            // SDL cursor destruction must finish on the render thread while the window and SDL are still alive.
            runCleanup("SDL cursors", CursorHandler::shutdown);
            runCleanup("resources", ResourceHandlers::shutdownAll);
            runCleanup("GLSL pipelines", GlslShaderRuntime::shutdownPipelines);
            runCleanup("pending texture-manager releases", TextureManagerReleaseDispatcher::flushPendingReleases);
            runCleanup("main-thread task queue", MainThreadTaskExecutor::shutdown);
            if (rinkuPresent) {
                runCleanup("Rinku action bridge", ActionBridge::dispose);
            }
        } finally {
            runCleanup("FancyMenu executors", FancyMenuExecutors::shutdownAll);
        }
    }

    private static boolean isRinkuPresentSafely() {
        try {
            return RinkuUtil.isRinkuPresent();
        } catch (Throwable throwable) {
            LOGGER.error("[FANCYMENU] Failed to check Rinku presence during client shutdown!", throwable);
            return false;
        }
    }

    private static void runCleanup(String name, Runnable cleanup) {
        try {
            cleanup.run();
        } catch (Throwable throwable) {
            LOGGER.error("[FANCYMENU] Failed to clean up {} during client shutdown!", name, throwable);
        }
    }

}

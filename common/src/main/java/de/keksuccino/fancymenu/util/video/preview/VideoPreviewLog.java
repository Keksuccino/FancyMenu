package de.keksuccino.fancymenu.util.video.preview;

import com.mojang.blaze3d.systems.RenderSystem;
import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.Logger;
import org.apache.logging.log4j.core.appender.AbstractAppender;
import org.apache.logging.log4j.core.config.Property;
import org.jetbrains.annotations.NotNull;
import org.lwjgl.opengl.GL11;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Collects everything that goes wrong while the video preview runs: errors in the log that have to do with FancyMenu, everything the graphics code of the game complains about, and
 * errors that only OpenGL itself knows about.
 */
final class VideoPreviewLog extends AbstractAppender {

    private final List<String> errors = new CopyOnWriteArrayList<>();
    private final List<String> graphicsProblems = new CopyOnWriteArrayList<>();

    VideoPreviewLog() {
        super("FancyMenu Video Preview", null, null, true, Property.EMPTY_ARRAY);
    }

    void startListening() {
        this.start();
        ((Logger) LogManager.getRootLogger()).addAppender(this);
    }

    void stopListening() {
        ((Logger) LogManager.getRootLogger()).removeAppender(this);
        this.stop();
    }

    @Override
    public void append(@NotNull LogEvent event) {
        String message = event.getMessage().getFormattedMessage();
        // The results of the preview itself
        if (message.startsWith("[CHECK]") || !event.getLevel().isMoreSpecificThan(Level.WARN)) return;
        String line = event.getLevel() + " from " + event.getLoggerName() + ": " + message + ((event.getThrown() != null) ? (" (" + event.getThrown() + ")") : "");
        boolean error = event.getLevel().isMoreSpecificThan(Level.ERROR);
        if (event.getLoggerName().startsWith("com.mojang.blaze3d.") || event.getLoggerName().startsWith("com.mojang.renderpearl.") || message.contains("OpenGL") || message.contains("Vulkan") || message.contains("GL error")) {
            // The game and other mods have warnings about their own shaders
            if (error || message.contains("fancymenu")) this.graphicsProblems.add(line);
        } else if (error && isFancyMenuInvolved(event)) {
            this.errors.add(line);
        }
    }

    /**
     * Other mods and the game itself log errors that have nothing to do with the video, for example every time the resources get reloaded.
     */
    private static boolean isFancyMenuInvolved(@NotNull LogEvent event) {
        if (event.getLoggerName().startsWith("de.keksuccino.fancymenu.")) return true;
        for (Throwable problem = event.getThrown(); problem != null; problem = problem.getCause()) {
            for (StackTraceElement element : problem.getStackTrace()) {
                // The preview is in the stack trace of everything it calls, like the resource reload
                String name = element.getClassName();
                if (name.startsWith("de.keksuccino.fancymenu.util.video.") && !name.startsWith("de.keksuccino.fancymenu.util.video.preview.")) return true;
            }
        }
        return false;
    }

    /**
     * OpenGL remembers errors until somebody asks for them. On macOS, that's the only way to notice them. Only for the render thread.
     */
    void checkOpenGl() {
        if (!isOpenGl()) return;
        int error = GL11.glGetError();
        if (error != GL11.GL_NO_ERROR) this.graphicsProblems.add("OpenGL error 0x" + Integer.toHexString(error));
    }

    private static boolean isOpenGl() {
        return RenderSystem.getDevice().getDeviceInfo().backendName().equals("OpenGL");
    }

    @NotNull
    static String describeGraphics() {
        return RenderSystem.getDevice().getDeviceInfo().backendName() + " on " + RenderSystem.getDevice().getDeviceInfo().name();
    }

    @NotNull
    List<String> getErrors() {
        return this.errors;
    }

    @NotNull
    List<String> getGraphicsProblems() {
        return this.graphicsProblems;
    }

}

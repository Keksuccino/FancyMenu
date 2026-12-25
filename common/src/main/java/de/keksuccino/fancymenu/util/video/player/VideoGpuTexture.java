package de.keksuccino.fancymenu.util.video.player;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import de.keksuccino.fancymenu.util.video.av1.header.SequenceHeader;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.server.packs.resources.ResourceManager;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.opengl.GL32;
import org.lwjgl.system.MemoryStack;
import java.nio.IntBuffer;

/**
 * The GPU side of a {@link VideoTexture}: three textures with the YUV planes of the picture, and the RGBA texture that the game sees. A draw converts
 * every new picture once, because everything in the game that draws a texture expects RGBA pixels. Must only be used on the render thread.<br><br>
 *
 * The RGBA texture gets filtered linearly. Mipmaps, which keep it from flickering when it's small in the distance, only get made when a {@code RenderType} draws the
 * texture, see {@link #setFilter(boolean, boolean)}. They cost about as much time of the render thread as everything else here together, and videos in menus don't need them.
 */
final class VideoGpuTexture extends AbstractTexture {

    private static final Logger LOGGER = LogManager.getLogger();

    /** Smaller mipmaps than this don't get made. Nothing would show them, and every level is some work for the driver. */
    private static final int MIN_MIPMAP_SIZE = 16;
    /** Lets mipmaps start later. Without it, a video that's only a bit larger than its area on the screen would get blurry. */
    private static final float MIPMAP_BIAS = -0.5F;

    @NotNull
    private final String label;
    private final int[] planes = new int[VideoGlState.TEXTURE_UNITS];
    private final int[] planeWidths = new int[VideoGlState.TEXTURE_UNITS];
    private final int[] planeHeights = new int[VideoGlState.TEXTURE_UNITS];
    private int framebuffer;
    private int width;
    private int height;
    /** If the mipmaps belong to an older picture, or if there are none yet. Nothing uses them then. */
    private boolean mipmapsOutdated;
    /** Keeps the error message about it from filling the log. */
    private boolean tooLarge;
    /** The numbers of the conversion only change together with the sequence header or the size of the picture. */
    private float @NotNull [] videoInfo = new float[0];
    @Nullable
    private SequenceHeader videoInfoSequence;
    @Nullable
    private VideoGlState glState;

    VideoGpuTexture(@NotNull String label) {
        this.label = label;
    }

    /**
     * Shows a new picture. The GPU reads the buffer later, the driver keeps its memory until then.
     *
     * @return If it worked. The old picture stays otherwise.
     */
    boolean update(@NotNull VideoStagingBuffer picture) {
        RenderSystem.assertOnRenderThread();
        VideoConversionProgram program = VideoConversionProgram.get();
        if (program == null) return false;
        // Creates the texture if there is none
        this.getId();
        this.glState.saveAndReset();
        try {
            if (!picture.unmap()) return false;
            int planeCount = picture.getSequence().monoChrome ? 1 : 3;
            if (!this.prepareTextures(picture, planeCount)) return false;
            this.updateVideoInfo(picture);
            picture.bind();
            for (int plane = 0; plane < VideoGlState.TEXTURE_UNITS; plane++) {
                GL32.glActiveTexture(GL32.GL_TEXTURE0 + plane);
                // Every sampler needs a texture. The conversion ignores the chroma planes of monochrome video.
                GL32.glBindTexture(GL32.GL_TEXTURE_2D, this.planes[(plane < planeCount) ? plane : 0]);
                if (plane >= planeCount) continue;
                GL32.glTexSubImage2D(GL32.GL_TEXTURE_2D, 0, 0, 0, this.planeWidths[plane], this.planeHeights[plane], GL32.GL_RED, GL32.GL_UNSIGNED_BYTE, picture.getPlanePointer(plane));
            }
            GL32.glBindFramebuffer(GL32.GL_DRAW_FRAMEBUFFER, this.framebuffer);
            GL32.glViewport(0, 0, this.width, this.height);
            program.draw(this.videoInfo);
            // The last active texture unit doesn't matter anymore, restoring binds the old texture again
            GL32.glBindTexture(GL32.GL_TEXTURE_2D, this.id);
            applyFilter(GL32.GL_LINEAR);
            this.mipmapsOutdated = true;
            return true;
        } finally {
            this.glState.restore();
        }
    }

    /**
     * Makes sure that all textures have the size of the picture. Needs the reset state of {@link VideoGlState}.
     */
    private boolean prepareTextures(@NotNull VideoStagingBuffer picture, int planeCount) {
        if ((this.width != picture.getWidth()) || (this.height != picture.getHeight())) {
            int maxSize = GL32.glGetInteger(GL32.GL_MAX_TEXTURE_SIZE);
            if ((picture.getWidth() > maxSize) || (picture.getHeight() > maxSize)) {
                if (!this.tooLarge) LOGGER.error("[FANCYMENU] Video '{}' is larger than the graphics card can handle: {}x{}", this.label, picture.getWidth(), picture.getHeight());
                this.tooLarge = true;
                return false;
            }
            this.allocate(picture.getWidth(), picture.getHeight(), null);
            this.videoInfoSequence = null;
        }
        if (this.framebuffer == 0) {
            this.framebuffer = GL32.glGenFramebuffers();
            GL32.glBindFramebuffer(GL32.GL_DRAW_FRAMEBUFFER, this.framebuffer);
            GL32.glFramebufferTexture2D(GL32.GL_DRAW_FRAMEBUFFER, GL32.GL_COLOR_ATTACHMENT0, GL32.GL_TEXTURE_2D, this.id, 0);
        }
        for (int plane = 0; plane < planeCount; plane++) {
            int planeWidth = picture.getPlaneWidth(plane);
            int planeHeight = picture.getPlaneHeight(plane);
            if ((this.planeWidths[plane] == planeWidth) && (this.planeHeights[plane] == planeHeight)) continue;
            if (this.planes[plane] == 0) this.planes[plane] = GlStateManager._genTexture();
            this.planeWidths[plane] = planeWidth;
            this.planeHeights[plane] = planeHeight;
            GL32.glActiveTexture(GL32.GL_TEXTURE0 + plane);
            GL32.glBindTexture(GL32.GL_TEXTURE_2D, this.planes[plane]);
            GL32.glTexParameteri(GL32.GL_TEXTURE_2D, GL32.GL_TEXTURE_MAX_LEVEL, 0);
            GL32.glTexParameteri(GL32.GL_TEXTURE_2D, GL32.GL_TEXTURE_MIN_FILTER, GL32.GL_LINEAR);
            GL32.glTexParameteri(GL32.GL_TEXTURE_2D, GL32.GL_TEXTURE_MAG_FILTER, GL32.GL_LINEAR);
            GL32.glTexParameteri(GL32.GL_TEXTURE_2D, GL32.GL_TEXTURE_WRAP_S, GL32.GL_CLAMP_TO_EDGE);
            GL32.glTexParameteri(GL32.GL_TEXTURE_2D, GL32.GL_TEXTURE_WRAP_T, GL32.GL_CLAMP_TO_EDGE);
            GL32.glTexImage2D(GL32.GL_TEXTURE_2D, 0, GL32.GL_R8, planeWidth, planeHeight, 0, GL32.GL_RED, GL32.GL_UNSIGNED_BYTE, 0L);
        }
        return true;
    }

    /**
     * Gives the RGBA texture a new size. Its content is undefined without pixels. Needs the reset state of {@link VideoGlState}, before the active texture unit gets changed.
     */
    private void allocate(int width, int height, @Nullable IntBuffer pixels) {
        int previousTexture = GL32.glGetInteger(GL32.GL_TEXTURE_BINDING_2D);
        // Iris gets the sizes of textures from GlStateManager, and only finds the right texture there if it also got bound there. GlStateManager skips binding a texture
        // it thinks is bound already, so the second bind makes sure that it really is.
        GlStateManager._bindTexture(this.id);
        GL32.glBindTexture(GL32.GL_TEXTURE_2D, this.id);
        int levels = 0;
        while ((Math.min(width, height) >> (levels + 1)) >= MIN_MIPMAP_SIZE) levels++;
        for (int level = 0; level <= levels; level++) {
            GlStateManager._texImage2D(GL32.GL_TEXTURE_2D, level, GL32.GL_RGBA8, Math.max(1, width >> level), Math.max(1, height >> level), 0, GL32.GL_RGBA, GL32.GL_UNSIGNED_BYTE, (level == 0) ? pixels : null);
        }
        GL32.glTexParameteri(GL32.GL_TEXTURE_2D, GL32.GL_TEXTURE_MAX_LEVEL, levels);
        GL32.glTexParameterf(GL32.GL_TEXTURE_2D, GL32.GL_TEXTURE_LOD_BIAS, MIPMAP_BIAS);
        GL32.glTexParameteri(GL32.GL_TEXTURE_2D, GL32.GL_TEXTURE_WRAP_S, GL32.GL_CLAMP_TO_EDGE);
        GL32.glTexParameteri(GL32.GL_TEXTURE_2D, GL32.GL_TEXTURE_WRAP_T, GL32.GL_CLAMP_TO_EDGE);
        applyFilter(GL32.GL_LINEAR);
        GlStateManager._bindTexture(previousTexture);
        this.width = width;
        this.height = height;
        this.mipmapsOutdated = false;
    }

    /** Works on the texture that is bound at the moment. */
    private static void applyFilter(int minFilter) {
        GL32.glTexParameteri(GL32.GL_TEXTURE_2D, GL32.GL_TEXTURE_MIN_FILTER, minFilter);
        GL32.glTexParameteri(GL32.GL_TEXTURE_2D, GL32.GL_TEXTURE_MAG_FILTER, GL32.GL_LINEAR);
    }

    private void updateVideoInfo(@NotNull VideoStagingBuffer picture) {
        if (picture.getSequence() == this.videoInfoSequence) return;
        this.videoInfoSequence = picture.getSequence();
        this.videoInfo = VideoColorConversion.create(picture.getSequence(), picture.getWidth(), picture.getHeight());
    }

    /**
     * The texture always has the same ID. It shows a transparent pixel until the first picture.
     */
    @Override
    public int getId() {
        if (this.id != NOT_ASSIGNED) return this.id;
        super.getId();
        if (this.glState == null) this.glState = new VideoGlState();
        this.glState.saveAndReset();
        try (MemoryStack stack = MemoryStack.stackPush()) {
            this.allocate(1, 1, stack.callocInt(1));
        } finally {
            this.glState.restore();
        }
        return this.id;
    }

    /**
     * Ignores the wanted filter, because videos always need linear filtering. Every {@code RenderType} calls this right before it draws, mostly to turn filtering off.<br><br>
     *
     * That's how things in the world get drawn, where the video can be small and far away, so this makes the mipmaps of the current picture if they are missing. Drawing in
     * the GUI doesn't call it. If a video is a lot smaller there than its pictures, calling this before drawing makes it look smoother.
     */
    @Override
    public void setFilter(boolean blur, boolean mipmap) {
        RenderSystem.assertOnRenderThreadOrInit();
        if (!this.mipmapsOutdated) return;
        this.mipmapsOutdated = false;
        this.bind();
        GL32.glGenerateMipmap(GL32.GL_TEXTURE_2D);
        applyFilter(GL32.GL_LINEAR_MIPMAP_LINEAR);
    }

    /**
     * Does nothing. Minecraft calls it when the texture gets registered and after every resource reload, but the pictures don't come from resources.
     */
    @Override
    public void load(@NotNull ResourceManager resourceManager) {
    }

    /**
     * Frees everything. Closing it again does nothing.
     */
    @Override
    public void close() {
        RenderSystem.assertOnRenderThread();
        this.releaseId();
        for (int plane = 0; plane < VideoGlState.TEXTURE_UNITS; plane++) {
            if (this.planes[plane] != 0) GlStateManager._deleteTexture(this.planes[plane]);
            this.planes[plane] = 0;
            this.planeWidths[plane] = 0;
            this.planeHeights[plane] = 0;
        }
        if (this.framebuffer != 0) GlStateManager._glDeleteFramebuffers(this.framebuffer);
        this.framebuffer = 0;
        this.width = 0;
        this.height = 0;
        this.mipmapsOutdated = false;
    }

}

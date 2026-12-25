package de.keksuccino.fancymenu.util.video.player;

import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GL32;
import org.lwjgl.opengl.GL33;

/**
 * Remembers all OpenGL state that showing a picture changes, and puts it back.<br><br>
 *
 * Minecraft caches a lot of this state in {@code GlStateManager}, {@code BufferUploader} and {@code ShaderInstance}, and mods have caches of their own (Sodium, Iris) or lock
 * parts of the state while a shader pack renders (Iris, for blending and the color mask). So everything here goes directly to OpenGL, without telling any of these caches:
 * they stay correct, because the state is the same again after {@link #restore()}. Don't mix it with calls to {@code GlStateManager}.<br>
 * The depth and stencil tests don't need to get switched off, because framebuffers without depth and stencil buffer always pass them.
 */
final class VideoGlState {

    /** The texture units 0, 1 and 2, one for every plane. */
    static final int TEXTURE_UNITS = 3;

    // Sampler objects replace the filtering of the texture, and Iris uses them. They need OpenGL 3.3, but the game only needs 3.2.
    private final boolean samplersSupported = GL.getCapabilities().glBindSampler != 0L;
    private final int[] textures = new int[TEXTURE_UNITS];
    private final int[] samplers = new int[TEXTURE_UNITS];
    private final int[] viewport = new int[4];
    private final int[] colorMask = new int[4];
    private int activeTexture;
    private int pixelBuffer;
    private int unpackAlignment;
    private int unpackRowLength;
    private int unpackSkipRows;
    private int unpackSkipPixels;
    private int program;
    private int vertexArray;
    private int drawFramebuffer;
    private boolean blend;
    private boolean scissor;
    private boolean cull;
    private boolean colorLogic;

    /**
     * Saves the state and sets everything up for uploading and drawing: no bound pixel buffer and samplers, tightly packed rows, and drawing replaces all pixels.
     */
    void saveAndReset() {
        this.activeTexture = GL32.glGetInteger(GL32.GL_ACTIVE_TEXTURE);
        for (int unit = 0; unit < TEXTURE_UNITS; unit++) {
            GL32.glActiveTexture(GL32.GL_TEXTURE0 + unit);
            this.textures[unit] = GL32.glGetInteger(GL32.GL_TEXTURE_BINDING_2D);
            if (!this.samplersSupported) continue;
            this.samplers[unit] = GL32.glGetInteger(GL33.GL_SAMPLER_BINDING);
            if (this.samplers[unit] != 0) GL33.glBindSampler(unit, 0);
        }
        GL32.glActiveTexture(this.activeTexture);
        this.pixelBuffer = GL32.glGetInteger(GL32.GL_PIXEL_UNPACK_BUFFER_BINDING);
        this.unpackAlignment = GL32.glGetInteger(GL32.GL_UNPACK_ALIGNMENT);
        this.unpackRowLength = GL32.glGetInteger(GL32.GL_UNPACK_ROW_LENGTH);
        this.unpackSkipRows = GL32.glGetInteger(GL32.GL_UNPACK_SKIP_ROWS);
        this.unpackSkipPixels = GL32.glGetInteger(GL32.GL_UNPACK_SKIP_PIXELS);
        this.program = GL32.glGetInteger(GL32.GL_CURRENT_PROGRAM);
        this.vertexArray = GL32.glGetInteger(GL32.GL_VERTEX_ARRAY_BINDING);
        this.drawFramebuffer = GL32.glGetInteger(GL32.GL_DRAW_FRAMEBUFFER_BINDING);
        GL32.glGetIntegerv(GL32.GL_VIEWPORT, this.viewport);
        GL32.glGetIntegerv(GL32.GL_COLOR_WRITEMASK, this.colorMask);
        this.blend = GL32.glIsEnabled(GL32.GL_BLEND);
        this.scissor = GL32.glIsEnabled(GL32.GL_SCISSOR_TEST);
        this.cull = GL32.glIsEnabled(GL32.GL_CULL_FACE);
        this.colorLogic = GL32.glIsEnabled(GL32.GL_COLOR_LOGIC_OP);
        GL32.glBindBuffer(GL32.GL_PIXEL_UNPACK_BUFFER, 0);
        setUnpack(VideoStagingBuffer.ROW_ALIGNMENT, 0, 0, 0);
        // Shader packs use several draw buffers with own blending and color masks. Only the first one matters here, so the others don't get touched.
        GL32.glColorMaski(0, true, true, true, true);
        if (this.blend) GL32.glDisablei(GL32.GL_BLEND, 0);
        if (this.scissor) GL32.glDisable(GL32.GL_SCISSOR_TEST);
        if (this.cull) GL32.glDisable(GL32.GL_CULL_FACE);
        if (this.colorLogic) GL32.glDisable(GL32.GL_COLOR_LOGIC_OP);
    }

    void restore() {
        if (this.colorLogic) GL32.glEnable(GL32.GL_COLOR_LOGIC_OP);
        if (this.cull) GL32.glEnable(GL32.GL_CULL_FACE);
        if (this.scissor) GL32.glEnable(GL32.GL_SCISSOR_TEST);
        if (this.blend) GL32.glEnablei(GL32.GL_BLEND, 0);
        GL32.glColorMaski(0, this.colorMask[0] != 0, this.colorMask[1] != 0, this.colorMask[2] != 0, this.colorMask[3] != 0);
        GL32.glViewport(this.viewport[0], this.viewport[1], this.viewport[2], this.viewport[3]);
        GL32.glBindFramebuffer(GL32.GL_DRAW_FRAMEBUFFER, this.drawFramebuffer);
        GL32.glBindVertexArray(this.vertexArray);
        GL32.glUseProgram(this.program);
        setUnpack(this.unpackAlignment, this.unpackRowLength, this.unpackSkipRows, this.unpackSkipPixels);
        GL32.glBindBuffer(GL32.GL_PIXEL_UNPACK_BUFFER, this.pixelBuffer);
        for (int unit = 0; unit < TEXTURE_UNITS; unit++) {
            GL32.glActiveTexture(GL32.GL_TEXTURE0 + unit);
            GL32.glBindTexture(GL32.GL_TEXTURE_2D, this.textures[unit]);
            if (this.samplersSupported && (this.samplers[unit] != 0)) GL33.glBindSampler(unit, this.samplers[unit]);
        }
        GL32.glActiveTexture(this.activeTexture);
    }

    private static void setUnpack(int alignment, int rowLength, int skipRows, int skipPixels) {
        GL32.glPixelStorei(GL32.GL_UNPACK_ALIGNMENT, alignment);
        GL32.glPixelStorei(GL32.GL_UNPACK_ROW_LENGTH, rowLength);
        GL32.glPixelStorei(GL32.GL_UNPACK_SKIP_ROWS, skipRows);
        GL32.glPixelStorei(GL32.GL_UNPACK_SKIP_PIXELS, skipPixels);
    }

}

package de.keksuccino.fancymenu.util.video.player;

import com.mojang.blaze3d.systems.RenderSystem;
import de.keksuccino.fancymenu.util.video.av1.DecodedPicture;
import de.keksuccino.fancymenu.util.video.av1.frame.Av1Frame;
import de.keksuccino.fancymenu.util.video.av1.header.SequenceHeader;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.opengl.GL32;
import org.lwjgl.system.MemoryUtil;
import java.nio.ByteBuffer;

/**
 * Memory for one picture that the CPU writes and the GPU reads. The three planes follow one after the other, and their rows are padded to {@link #ROW_ALIGNMENT}.<br><br>
 *
 * It's a mapped pixel buffer object. While the buffer is mapped, any thread can {@link #write(DecodedPicture)} a picture into it. So the thread of the video player
 * copies all the pixels, and the render thread only tells the GPU to fetch them, which is a lot faster than uploading them from normal memory: on an Apple M4 Pro,
 * a 1440p picture takes 0.05 instead of 2.4 milliseconds of the render thread. Everything but writing has to happen on the render thread.<br>
 * Persistent mapping would save the unmapping and mapping, but it needs OpenGL 4.4, which macOS doesn't have, and both together only take a few microseconds.
 */
final class VideoStagingBuffer {

    /** Goes into {@code GL_UNPACK_ALIGNMENT}. GPUs can't copy rows directly that aren't aligned to at least 4 bytes. */
    static final int ROW_ALIGNMENT = 4;
    /** Where planes start. GPUs copy fastest from aligned offsets. */
    private static final int PLANE_ALIGNMENT = 256;

    private final int size;
    /** 0 if the driver can't map pixel buffers. The memory is normal native memory then, which stays "mapped" until it gets closed. */
    private int pixelBuffer;
    /** NULL while the GPU reads the buffer. */
    @Nullable
    private ByteBuffer memory;
    /** The memory of the last mapping. Drivers mostly return the same address again, so LWJGL can reuse the object. */
    @Nullable
    private ByteBuffer lastMapping;
    private int width;
    private int height;
    @Nullable
    private SequenceHeader sequence;

    /**
     * Creates a mapped buffer with the given number of bytes, see {@link #getRequiredSize(DecodedPicture)}.
     */
    VideoStagingBuffer(int size) {
        RenderSystem.assertOnRenderThread();
        this.size = size;
        this.pixelBuffer = GL32.glGenBuffers();
        this.map();
    }

    static int getRequiredSize(@NotNull DecodedPicture picture) {
        int size = align(alignRow(picture.width) * picture.height);
        if (!picture.sequence.monoChrome) size += 2 * align(alignRow(chromaSize(picture.width)) * chromaSize(picture.height));
        return size;
    }

    private static int align(int offset) {
        return (offset + PLANE_ALIGNMENT - 1) & -PLANE_ALIGNMENT;
    }

    private static int alignRow(int width) {
        return (width + ROW_ALIGNMENT - 1) & -ROW_ALIGNMENT;
    }

    static int chromaSize(int lumaSize) {
        return (lumaSize + 1) >> 1;
    }

    /**
     * Copies the pixels of a picture into the buffer, on any thread. The buffer has to be mapped, and must have exactly the size the picture needs.
     */
    void write(@NotNull DecodedPicture picture) {
        ByteBuffer memory = this.memory;
        this.width = picture.width;
        this.height = picture.height;
        this.sequence = picture.sequence;
        int planes = picture.sequence.monoChrome ? 1 : 3;
        for (int plane = 0; plane < planes; plane++) {
            byte[] pixels = picture.frame.planes[plane];
            int stride = picture.frame.strides[plane];
            int planeWidth = this.getPlaneWidth(plane);
            int planeHeight = this.getPlaneHeight(plane);
            int targetStride = alignRow(planeWidth);
            int target = this.getPlaneOffset(plane);
            for (int y = 0; y < planeHeight; y++) {
                memory.put(target + (y * targetStride), pixels, Av1Frame.ORIGIN + (y * stride), planeWidth);
            }
        }
    }

    private int getPlaneOffset(int plane) {
        if (plane == 0) return 0;
        return align(alignRow(this.width) * this.height) + ((plane - 1) * align(alignRow(chromaSize(this.width)) * chromaSize(this.height)));
    }

    int getPlaneWidth(int plane) {
        return (plane == 0) ? this.width : chromaSize(this.width);
    }

    int getPlaneHeight(int plane) {
        return (plane == 0) ? this.height : chromaSize(this.height);
    }

    int getSize() {
        return this.size;
    }

    int getWidth() {
        return this.width;
    }

    int getHeight() {
        return this.height;
    }

    @NotNull
    SequenceHeader getSequence() {
        return this.sequence;
    }

    /**
     * Makes the memory writable. The old content is gone after that. The GPU may still read it, the driver takes care of that.
     */
    void map() {
        if (this.memory != null) return;
        int previousBuffer = GL32.glGetInteger(GL32.GL_PIXEL_UNPACK_BUFFER_BINDING);
        GL32.glBindBuffer(GL32.GL_PIXEL_UNPACK_BUFFER, this.pixelBuffer);
        if (this.lastMapping == null) GL32.glBufferData(GL32.GL_PIXEL_UNPACK_BUFFER, this.size, GL32.GL_STREAM_DRAW);
        // Invalidating means that the driver never has to wait for the GPU. If the GPU still reads the buffer, it gives us other memory.
        this.memory = GL32.glMapBufferRange(GL32.GL_PIXEL_UNPACK_BUFFER, 0L, this.size, GL32.GL_MAP_WRITE_BIT | GL32.GL_MAP_INVALIDATE_BUFFER_BIT, this.lastMapping);
        this.lastMapping = this.memory;
        GL32.glBindBuffer(GL32.GL_PIXEL_UNPACK_BUFFER, previousBuffer);
        if (this.memory != null) return;
        // Takes the error out of OpenGL, so nothing else finds it and thinks it's its own
        GL32.glGetError();
        GL32.glDeleteBuffers(this.pixelBuffer);
        this.pixelBuffer = 0;
        this.memory = MemoryUtil.memAlloc(this.size);
    }

    /**
     * Gives the content to the GPU. No pixel buffer is bound afterward.
     *
     * @return If the content is still there. Drivers can lose it in rare cases, for example when the display mode changes.
     */
    boolean unmap() {
        if (this.pixelBuffer == 0) return true;
        this.memory = null;
        this.bind();
        boolean intact = GL32.glUnmapBuffer(GL32.GL_PIXEL_UNPACK_BUFFER);
        GL32.glBindBuffer(GL32.GL_PIXEL_UNPACK_BUFFER, 0);
        return intact;
    }

    /**
     * Makes texture uploads read from the buffer. It has to be unmapped.
     */
    void bind() {
        GL32.glBindBuffer(GL32.GL_PIXEL_UNPACK_BUFFER, this.pixelBuffer);
    }

    /**
     * What {@code glTexSubImage2D} needs to find a plane while the buffer is bound: the offset in the pixel buffer, or the address in normal memory without one.
     */
    long getPlanePointer(int plane) {
        return ((this.pixelBuffer == 0) ? MemoryUtil.memAddress(this.memory) : 0L) + this.getPlaneOffset(plane);
    }

    void close() {
        if (this.pixelBuffer != 0) {
            // Also unmaps it
            GL32.glDeleteBuffers(this.pixelBuffer);
        } else {
            MemoryUtil.memFree(this.memory);
        }
        this.pixelBuffer = 0;
        this.memory = null;
    }

}

package de.keksuccino.fancymenu.util.video.player;

import com.mojang.blaze3d.opengl.GlStateManager;
import com.mojang.blaze3d.opengl.GlTexture;
import com.mojang.blaze3d.textures.GpuTexture;
import de.keksuccino.fancymenu.util.rendering.RenderingUtils;
import de.keksuccino.fancymenu.util.video.av1.DecodedPicture;
import de.keksuccino.fancymenu.util.video.av1.frame.Av1Frame;
import de.keksuccino.fancymenu.util.video.av1.header.SequenceHeader;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.opengl.GL33C;
import java.nio.ByteBuffer;
import java.util.Objects;

/**
 * Memory for one picture that the CPU writes and the GPU reads. The three planes are tightly packed, one after the other.<br><br>
 *
 * While the buffer is mapped, any thread can {@link #write(DecodedPicture)} a picture into it. So the thread of the video player copies all the pixels,
 * and the render thread only tells the GPU to fetch them. Everything else has to happen on the render thread.<br><br>
 *
 * Minecraft's own GPU buffers can't get copied into textures in this Minecraft version, so this is an OpenGL pixel buffer. Pixel buffers only stay bound for as long as
 * a method of this class needs them, because every texture upload of the game would read from a bound one.
 */
final class VideoStagingBuffer {

    /** Unsynchronized, because OpenGL would wait for the GPU otherwise, and the buffer only gets mapped again after the GPU finished reading it anyway. */
    private static final int MAP_FLAGS = GL33C.GL_MAP_WRITE_BIT | GL33C.GL_MAP_UNSYNCHRONIZED_BIT;
    /** Where planes start. GPUs copy fastest from aligned offsets. */
    private static final int PLANE_ALIGNMENT = 256;

    private final int size;
    private final int glId;
    /** NULL while the GPU reads the buffer. */
    @Nullable
    private ByteBuffer mapping;
    private int width;
    private int height;
    @Nullable
    private SequenceHeader sequence;
    private boolean closed;

    /**
     * Creates a mapped buffer with the given number of bytes, see {@link #getRequiredSize(DecodedPicture)}.
     */
    VideoStagingBuffer(int size) {
        this.size = size;
        this.glId = GlStateManager._glGenBuffers();
        GlStateManager._glBindBuffer(GL33C.GL_PIXEL_UNPACK_BUFFER, this.glId);
        GlStateManager._glBufferData(GL33C.GL_PIXEL_UNPACK_BUFFER, size, GL33C.GL_STREAM_DRAW);
        GlStateManager._glBindBuffer(GL33C.GL_PIXEL_UNPACK_BUFFER, 0);
        this.map();
    }

    static int getRequiredSize(@NotNull DecodedPicture picture) {
        int size = align(picture.width * picture.height);
        if (!picture.sequence.monoChrome) size += 2 * align(chromaSize(picture.width) * chromaSize(picture.height));
        return size;
    }

    private static int align(int offset) {
        return (offset + PLANE_ALIGNMENT - 1) & -PLANE_ALIGNMENT;
    }

    static int chromaSize(int lumaSize) {
        return (lumaSize + 1) >> 1;
    }

    /**
     * Copies the pixels of a picture into the buffer, on any thread. The buffer has to be mapped, and must have exactly the size the picture needs.
     */
    void write(@NotNull DecodedPicture picture) {
        ByteBuffer memory = this.mapping;
        this.width = picture.width;
        this.height = picture.height;
        this.sequence = picture.sequence;
        int planes = picture.sequence.monoChrome ? 1 : 3;
        for (int plane = 0; plane < planes; plane++) {
            byte[] pixels = picture.frame.planes[plane];
            int stride = picture.frame.strides[plane];
            int planeWidth = this.getPlaneWidth(plane);
            int planeHeight = this.getPlaneHeight(plane);
            int target = this.getPlaneOffset(plane);
            for (int y = 0; y < planeHeight; y++) {
                memory.put(target + (y * planeWidth), pixels, Av1Frame.ORIGIN + (y * stride), planeWidth);
            }
        }
    }

    /**
     * Tells the GPU to copy a plane into a texture of the same size. The buffer must not be mapped.
     */
    void copyPlane(int plane, @NotNull GpuTexture texture) {
        GlTexture glTexture = Objects.requireNonNull(RenderingUtils.getGlTexture(texture), "The planes of a video need OpenGL textures");
        GlStateManager._bindTexture(glTexture.glId());
        GlStateManager._glBindBuffer(GL33C.GL_PIXEL_UNPACK_BUFFER, this.glId);
        // The game sets all of these before every upload too, so they don't have to get restored
        GlStateManager._pixelStore(GL33C.GL_UNPACK_ROW_LENGTH, 0);
        GlStateManager._pixelStore(GL33C.GL_UNPACK_SKIP_PIXELS, 0);
        GlStateManager._pixelStore(GL33C.GL_UNPACK_SKIP_ROWS, 0);
        GlStateManager._pixelStore(GL33C.GL_UNPACK_ALIGNMENT, 1);
        GlStateManager._texSubImage2D(GL33C.GL_TEXTURE_2D, 0, 0, 0, this.getPlaneWidth(plane), this.getPlaneHeight(plane), GL33C.GL_RED, GL33C.GL_UNSIGNED_BYTE, (long) this.getPlaneOffset(plane));
        GlStateManager._glBindBuffer(GL33C.GL_PIXEL_UNPACK_BUFFER, 0);
    }

    private int getPlaneOffset(int plane) {
        if (plane == 0) return 0;
        return align(this.width * this.height) + ((plane - 1) * align(chromaSize(this.width) * chromaSize(this.height)));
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
     * Makes the memory writable. The GPU must have finished everything that reads the buffer.
     */
    void map() {
        GlStateManager._glBindBuffer(GL33C.GL_PIXEL_UNPACK_BUFFER, this.glId);
        this.mapping = GlStateManager._glMapBufferRange(GL33C.GL_PIXEL_UNPACK_BUFFER, 0L, this.size, MAP_FLAGS);
        GlStateManager._glBindBuffer(GL33C.GL_PIXEL_UNPACK_BUFFER, 0);
        if (this.mapping == null) throw new IllegalStateException("Failed to map the memory for the pictures of a video, OpenGL error " + GlStateManager._getError());
    }

    void unmap() {
        if (this.mapping == null) return;
        this.mapping = null;
        GlStateManager._glBindBuffer(GL33C.GL_PIXEL_UNPACK_BUFFER, this.glId);
        GlStateManager._glUnmapBuffer(GL33C.GL_PIXEL_UNPACK_BUFFER);
        GlStateManager._glBindBuffer(GL33C.GL_PIXEL_UNPACK_BUFFER, 0);
    }

    boolean isClosed() {
        return this.closed;
    }

    void close() {
        if (this.closed) return;
        this.closed = true;
        this.unmap();
        GlStateManager._glDeleteBuffers(this.glId);
    }

}

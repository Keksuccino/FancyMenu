package de.keksuccino.fancymenu.util.video.player;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.commands.CommandEncoder;
import com.mojang.renderpearl.api.textures.GpuTexture;
import de.keksuccino.fancymenu.util.video.av1.DecodedPicture;
import de.keksuccino.fancymenu.util.video.av1.frame.Av1Frame;
import de.keksuccino.fancymenu.util.video.av1.header.SequenceHeader;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.nio.ByteBuffer;

/**
 * Memory for one picture that the CPU writes and the GPU reads. The three planes are tightly packed, one after the other.<br><br>
 *
 * While the buffer is mapped, any thread can {@link #write(DecodedPicture)} a picture into it. So the thread of the video player copies all the pixels,
 * and the render thread only tells the GPU to fetch them. Everything else has to happen on the render thread.
 */
final class VideoStagingBuffer {

    private static final int USAGE = GpuBuffer.USAGE_MAP_WRITE | GpuBuffer.USAGE_HINT_CLIENT_STORAGE | GpuBuffer.USAGE_COPY_SRC;
    /** Where planes start. GPUs copy fastest from aligned offsets. */
    private static final int PLANE_ALIGNMENT = 256;

    private final int size;
    @NotNull
    private final GpuBuffer buffer;
    /** NULL while the GPU reads the buffer. */
    @Nullable
    private GpuBufferSlice.MappedView mapping;
    private int width;
    private int height;
    @Nullable
    private SequenceHeader sequence;

    /**
     * Creates a mapped buffer with the given number of bytes, see {@link #getRequiredSize(DecodedPicture)}.
     */
    VideoStagingBuffer(@NotNull String label, int size) {
        this.size = size;
        this.buffer = RenderSystem.getDevice().createBuffer(() -> label + " staging", USAGE, size);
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
        ByteBuffer memory = this.mapping.data();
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
    void copyPlane(@NotNull CommandEncoder encoder, int plane, @NotNull GpuTexture texture) {
        int planeWidth = this.getPlaneWidth(plane);
        int planeHeight = this.getPlaneHeight(plane);
        GpuBufferSlice slice = this.buffer.slice(this.getPlaneOffset(plane), (long) planeWidth * planeHeight);
        encoder.copyBufferToTexture(slice, 0, 0, planeWidth, planeHeight, texture, 0, 0, planeWidth, planeHeight, 0, 0);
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
        this.mapping = this.buffer.map(false, true);
    }

    void unmap() {
        if (this.mapping != null) this.mapping.close();
        this.mapping = null;
    }

    boolean isClosed() {
        return this.buffer.isClosed();
    }

    void close() {
        this.unmap();
        this.buffer.close();
    }

}

package de.keksuccino.fancymenu.util.video.player;

import com.mojang.blaze3d.systems.RenderSystem;
import de.keksuccino.fancymenu.util.resource.resources.texture.TextureManagerReleaser;
import de.keksuccino.fancymenu.util.video.av1.DecodedPicture;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Shows the pictures of a video as a normal texture, which everything in the game can draw through {@link #getLocation()}.<br><br>
 *
 * The thread of the video player hands over every picture with {@link #stage(DecodedPicture)}, which copies the pixels straight into memory that the GPU can read.
 * The render thread calls {@link #uploadStaged()} once per frame, which only tells the GPU to copy and convert the latest picture and never waits for anything.
 */
public final class VideoTexture implements AutoCloseable {

    /** One buffer that the GPU reads, one with the staged picture and one to write the next picture into. */
    private static final int MAX_BUFFERS = 3;
    private static final AtomicInteger NEXT_ID = new AtomicInteger();

    @NotNull
    private final ResourceLocation location;
    @NotNull
    private final VideoGpuTexture gpuTexture;
    /** All existing buffers. Only used by the render thread. */
    private final List<VideoStagingBuffer> buffers = new ArrayList<>(MAX_BUFFERS);
    /** The buffer of the last upload, which the GPU may still read. Only used by the render thread. */
    @Nullable
    private VideoStagingBuffer uploadedBuffer;
    /** Only used by the render thread. */
    private boolean freed;
    private volatile int width;
    private volatile int height;

    /** Held while a picture gets copied into a buffer. The render thread only takes it to close the texture. Always gets taken before {@link #lock}. */
    private final Object stageLock = new Object();
    /** Guards the fields below. Never held for long, because the render thread needs it. */
    private final Object lock = new Object();
    /** Mapped buffers without a picture that still matters. */
    private final List<VideoStagingBuffer> freeBuffers = new ArrayList<>(MAX_BUFFERS);
    @Nullable
    private VideoStagingBuffer stagedBuffer;
    /**
     * The latest picture, if there was no buffer to copy it into. That's the case for the first picture of every size.
     * The render thread copies it then. Its frame is retained.
     */
    @Nullable
    private DecodedPicture stagedPicture;
    private boolean closed;

    /**
     * Can get created on any thread. The GPU textures get created once the first picture gets uploaded or something draws the texture.
     *
     * @param label Name of the video for log messages.
     */
    public VideoTexture(@NotNull String label) {
        this.location = new ResourceLocation("fancymenu", "video/" + NEXT_ID.incrementAndGet());
        this.gpuTexture = new VideoGpuTexture(label);
        Minecraft.getInstance().execute(this::register);
    }

    /**
     * Makes a picture the next one to get uploaded, instead of an older one that didn't get uploaded yet. Works on any thread.
     * The picture can get released right after the call.
     */
    public void stage(@NotNull DecodedPicture picture) {
        synchronized (this.stageLock) {
            VideoStagingBuffer buffer;
            synchronized (this.lock) {
                if (this.closed) return;
                int size = VideoStagingBuffer.getRequiredSize(picture);
                buffer = this.takeFreeBuffer(size);
                if ((buffer == null) && (this.stagedBuffer != null) && (this.stagedBuffer.getSize() == size)) {
                    // Overwrites the staged picture
                    buffer = this.stagedBuffer;
                    this.stagedBuffer = null;
                }
                if (buffer == null) {
                    picture.frame.retain();
                    this.replaceStaged(null, picture);
                    return;
                }
            }
            buffer.write(picture);
            synchronized (this.lock) {
                if (!this.closed) this.replaceStaged(buffer, null);
            }
        }
    }

    /**
     * Uploads the latest staged picture. Must get called on the render thread, once per frame, before the game renders anything. It leaves the OpenGL state like it was.
     *
     * @return If there was a new picture.
     */
    public boolean uploadStaged() {
        RenderSystem.assertOnRenderThread();
        VideoStagingBuffer buffer;
        DecodedPicture picture;
        synchronized (this.lock) {
            buffer = this.stagedBuffer;
            picture = this.stagedPicture;
            if ((buffer == null) && (picture == null)) return false;
            this.stagedBuffer = null;
            this.stagedPicture = null;
        }
        int size = (buffer != null) ? buffer.getSize() : VideoStagingBuffer.getRequiredSize(picture);
        this.recycleBuffers(size);
        if (picture != null) {
            try {
                buffer = this.takeOrCreateBuffer(size);
                buffer.write(picture);
            } finally {
                picture.frame.release();
            }
        }
        this.register();
        if (this.gpuTexture.update(buffer)) {
            this.width = buffer.getWidth();
            this.height = buffer.getHeight();
        }
        this.uploadedBuffer = buffer;
        this.createSpareBuffer(size);
        return true;
    }

    /**
     * Where the texture is registered in Minecraft's texture manager until it gets closed. It shows a transparent pixel until the first picture got uploaded.
     */
    @NotNull
    public ResourceLocation getLocation() {
        // The render thread can get here before it ran the task of the constructor. Drawing the location would log a missing texture then.
        if (RenderSystem.isOnRenderThread()) this.register();
        return this.location;
    }

    /**
     * Width of the current picture, 0 before the first one. It can change in the middle of a video.
     */
    public int getWidth() {
        return this.width;
    }

    /**
     * Height of the current picture, 0 before the first one. It can change in the middle of a video.
     */
    public int getHeight() {
        return this.height;
    }

    /**
     * Frees everything. Works on any thread. Closing it again does nothing.<br>
     * Before the game closes its window, {@link #closeNow()} has to get called instead.
     */
    @Override
    public void close() {
        synchronized (this.lock) {
            if (this.closed) return;
            this.closed = true;
            this.replaceStaged(null, null);
        }
        // Never runs right away, because the current frame may have batched something with the texture already and draws it later
        RenderSystem.recordRenderCall(this::free);
    }

    /**
     * Like {@link #close()}, but everything is freed when this returns, also if the texture got closed before. Only for the render thread. That has to happen before the game
     * closes its window, because the memory that {@link #stage(DecodedPicture)} writes into disappears together with the window.
     */
    void closeNow() {
        RenderSystem.assertOnRenderThread();
        this.close();
        this.free();
    }

    private void free() {
        if (this.freed) return;
        this.freed = true;
        TextureManagerReleaser.release(this.location);
        this.gpuTexture.close();
        synchronized (this.stageLock) {
            this.buffers.forEach(VideoStagingBuffer::close);
            this.buffers.clear();
            this.uploadedBuffer = null;
            synchronized (this.lock) {
                this.freeBuffers.clear();
            }
        }
    }

    private void register() {
        synchronized (this.lock) {
            if (this.closed) return;
        }
        TextureManager textureManager = Minecraft.getInstance().getTextureManager();
        if (textureManager.getTexture(this.location, null) != this.gpuTexture) textureManager.register(this.location, this.gpuTexture);
    }

    /** Needs {@link #lock}. */
    private void replaceStaged(@Nullable VideoStagingBuffer buffer, @Nullable DecodedPicture picture) {
        if (this.stagedBuffer != null) this.freeBuffers.add(this.stagedBuffer);
        if (this.stagedPicture != null) this.stagedPicture.frame.release();
        this.stagedBuffer = buffer;
        this.stagedPicture = picture;
    }

    /** Needs {@link #lock}. */
    @Nullable
    private VideoStagingBuffer takeFreeBuffer(int size) {
        for (int i = this.freeBuffers.size() - 1; i >= 0; i--) {
            if (this.freeBuffers.get(i).getSize() == size) return this.freeBuffers.remove(i);
        }
        return null;
    }

    /**
     * Makes the buffer of the last upload writable again and closes the free buffers that don't have the size of the current picture.<br>
     * The buffer waits for the next upload before it gets mapped, because the GPU is done with it by then. Mapping it earlier works too, but the driver has to allocate
     * new memory for it then.
     */
    private void recycleBuffers(int size) {
        VideoStagingBuffer uploaded = this.uploadedBuffer;
        this.uploadedBuffer = null;
        if ((uploaded != null) && (uploaded.getSize() == size)) uploaded.map();
        synchronized (this.lock) {
            if (uploaded != null) this.freeBuffers.add(uploaded);
            for (int i = this.freeBuffers.size() - 1; i >= 0; i--) {
                if (this.freeBuffers.get(i).getSize() == size) continue;
                VideoStagingBuffer buffer = this.freeBuffers.remove(i);
                this.buffers.remove(buffer);
                buffer.close();
            }
        }
    }

    @NotNull
    private VideoStagingBuffer takeOrCreateBuffer(int size) {
        synchronized (this.lock) {
            VideoStagingBuffer buffer = this.takeFreeBuffer(size);
            if (buffer != null) return buffer;
        }
        return this.createBuffer(size);
    }

    @NotNull
    private VideoStagingBuffer createBuffer(int size) {
        VideoStagingBuffer buffer = new VideoStagingBuffer(size);
        this.buffers.add(buffer);
        return buffer;
    }

    /**
     * Makes sure that the next pictures have buffers to get copied into, so the render thread doesn't have to do that. Every upload creates one until there are enough.
     */
    private void createSpareBuffer(int size) {
        if (this.buffers.size() >= MAX_BUFFERS) return;
        VideoStagingBuffer buffer = this.createBuffer(size);
        synchronized (this.lock) {
            this.freeBuffers.add(buffer);
        }
    }

}

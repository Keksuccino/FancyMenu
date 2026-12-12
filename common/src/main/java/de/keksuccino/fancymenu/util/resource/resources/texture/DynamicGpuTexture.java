package de.keksuccino.fancymenu.util.resource.resources.texture;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.textures.GpuTexture;
import net.minecraft.client.renderer.texture.ExternalTextureProvider;
import net.minecraft.client.renderer.texture.TextureResources;
import net.minecraft.resources.Identifier;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.NotNull;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.function.Supplier;

/**
 * A GPU texture that keeps a copy of its pixels in memory, which can get changed and uploaded again.
 * It samples repeating and nearest-filtered, like the PNG textures of Minecraft's texture manager.<br><br>
 *
 * Gets registered in Minecraft's texture manager through {@link #createProvider()}, which never closes it.
 * Whoever creates it releases its location first and then closes it, which frees the GPU texture and the pixels.
 * Must only be used on the render thread.
 */
public class DynamicGpuTexture implements AutoCloseable {

    private static final Logger LOGGER = LogManager.getLogger();

    @NotNull
    private final NativeImage pixels;
    @NotNull
    private final TextureResources resources;

    /**
     * Creates the GPU texture and uploads the image to it. The texture takes ownership of the image and closes it when it gets closed.
     */
    public DynamicGpuTexture(@NotNull Supplier<String> label, @NotNull NativeImage pixels) {
        this.resources = TextureResources.from2dImage(label, pixels);
        this.pixels = pixels;
    }

    /**
     * The provider that registers this texture in Minecraft's texture manager. Texture dumps ({@code F3 + S}) write the pixels.
     */
    @NotNull
    public ExternalTextureProvider createProvider() {
        return new ExternalTextureProvider(this.resources, this::dumpContents);
    }

    /**
     * Uploads all pixels to the GPU texture.
     */
    public void upload() {
        GpuTexture texture = this.resources.texture();
        if (texture.isClosed()) {
            LOGGER.warn("[FANCYMENU] Trying to upload disposed texture {}", texture.getLabel());
            return;
        }
        this.pixels.writeToGpuTexture(RenderSystem.getDevice().createCommandEncoder(), texture);
    }

    @NotNull
    public NativeImage getPixels() {
        return this.pixels;
    }

    @NotNull
    public GpuTexture getTexture() {
        return this.resources.texture();
    }

    private void dumpContents(@NotNull Identifier selfId, @NotNull Path dir) {
        if (this.pixels.isClosed()) return;
        try {
            this.pixels.writeToFile(dir.resolve(selfId.toDebugFileName() + ".png"));
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
    }

    /**
     * Frees the GPU texture and the pixels. Closing it again does nothing.
     */
    @Override
    public void close() {
        this.resources.close();
        this.pixels.close();
    }

}

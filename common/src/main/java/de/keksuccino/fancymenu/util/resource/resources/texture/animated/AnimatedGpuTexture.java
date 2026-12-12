package de.keksuccino.fancymenu.util.resource.resources.texture.animated;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.device.GpuDevice;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuTexture;
import net.minecraft.client.renderer.texture.ExternalTextureProvider;
import net.minecraft.client.renderer.texture.TextureResources;
import org.jetbrains.annotations.NotNull;
import java.nio.ByteBuffer;

/**
 * The GPU texture an animated image plays on. Unlike {@link de.keksuccino.fancymenu.util.resource.resources.texture.DynamicGpuTexture}, it keeps no copy of its pixels in memory,
 * because playback only uploads the regions that change between frames.<br>
 * It samples like DynamicGpuTexture, so animated images look exactly like PNG images. Must only be used on the render thread.<br><br>
 *
 * Gets registered in Minecraft's texture manager through {@link #createProvider()}, which never closes it,
 * so its owner releases its location first and then closes it.
 */
public class AnimatedGpuTexture implements AutoCloseable {

    private final int width;
    private final int height;
    @NotNull
    private final TextureResources resources;

    public AnimatedGpuTexture(@NotNull String label, int width, int height) {
        this.width = width;
        this.height = height;
        GpuDevice device = RenderSystem.getDevice();
        GpuTexture texture = device.createTexture(label, GpuTexture.USAGE_COPY_DST | GpuTexture.USAGE_TEXTURE_BINDING, GpuFormat.RGBA8_UNORM, width, height, 1, 1);
        this.resources = new TextureResources(texture, device.createTextureView(texture), RenderSystem.getSamplerCache().getRepeat(FilterMode.NEAREST));
    }

    /**
     * The provider that registers this texture in Minecraft's texture manager. Texture dumps skip it, because it can't get copied from the GPU.
     */
    @NotNull
    public ExternalTextureProvider createProvider() {
        return new ExternalTextureProvider(this.resources);
    }

    public int getWidth() {
        return this.width;
    }

    public int getHeight() {
        return this.height;
    }

    /**
     * Uploads tightly packed RGBA pixels to a region of the texture. The pixels get copied right away, so the buffer can get reused after this returns.
     */
    public void writePixels(@NotNull ByteBuffer pixels, int x, int y, int width, int height) {
        RenderSystem.getDevice().createCommandEncoder().writeToTexture(this.resources.texture(), pixels, 0, 0, x, y, width, height);
    }

    /**
     * Frees the GPU texture. Closing it again does nothing.
     */
    @Override
    public void close() {
        this.resources.close();
    }

}

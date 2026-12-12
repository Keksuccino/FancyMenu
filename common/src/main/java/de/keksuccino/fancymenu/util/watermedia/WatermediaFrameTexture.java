package de.keksuccino.fancymenu.util.watermedia;

import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.backend.opengl.FrameBufferCache;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import com.mojang.renderpearl.backend.vulkan.VulkanDevice;
import com.mojang.renderpearl.backend.vulkan.VulkanGpuTexture;
import com.mojang.renderpearl.frontend.FrontendGpuDevice;
import de.keksuccino.fancymenu.util.rendering.RenderingUtils;
import de.keksuccino.fancymenu.util.watermedia.vulkan.WatermediaVulkanInterop;
import de.keksuccino.fancymenu.util.watermedia.vulkan.WatermediaVulkanTextureView;
import net.minecraft.client.renderer.texture.ExternalTextureProvider;
import net.minecraft.client.renderer.texture.TextureHandle;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;

/**
 * Shows the frames of a WaterMedia player. It gets registered once in Minecraft's texture manager through {@link #createProvider()}, which never closes it,
 * and only swaps what is inside when WaterMedia hands out another frame texture or the video changes its size. Its owner releases its location first and
 * then closes it. Must only be used on the render thread.<br><br>
 *
 * WaterMedia owns the frames: on OpenGL, {@link #glTextureView} is the view of a wrapper around the OpenGL texture of WaterMedia. The wrapper must never
 * get closed, because that would delete the texture of WaterMedia, so only its views get closed. On Vulkan, {@link #watermediaVulkanTextureView} borrows
 * the image view of WaterMedia, and only the 1x1 placeholder image and view of FancyMenu get destroyed.
 */
public class WatermediaFrameTexture implements TextureHandle {

    private static final String LABEL_FANCYMENU = "FancyMenu WaterMedia frame";
    private static final int TEXTURE_USAGE_FANCYMENU = GpuTexture.USAGE_COPY_DST | GpuTexture.USAGE_COPY_SRC | GpuTexture.USAGE_TEXTURE_BINDING;
    private static final String GL_TEXTURE_CLASS_FANCYMENU = "com.mojang.renderpearl.backend.opengl.GlTexture";
    private static final String GL_DEVICE_CLASS_FANCYMENU = "com.mojang.renderpearl.backend.opengl.GlDevice";

    @Nullable private static GlTextureFactory glTextureFactory_FancyMenu;

    protected final GpuSampler sampler = RenderSystem.getSamplerCache().getRepeat(FilterMode.NEAREST, false);
    @Nullable protected GpuTextureView glTextureView;
    @Nullable protected WatermediaVulkanTexture watermediaVulkanTexture;
    @Nullable protected WatermediaVulkanTextureView watermediaVulkanTextureView;
    protected final boolean vulkan;
    protected int glTextureId;
    protected int width = 100;
    protected int height = 100;

    public WatermediaFrameTexture(long handle) {
        this.vulkan = RenderingUtils.isVulkanActive();
        if (this.vulkan) {
            VulkanDevice device = WatermediaVulkanInterop.device();
            if (device == null) throw new IllegalStateException("Minecraft's Vulkan device is unavailable for the Watermedia frame texture");
            this.watermediaVulkanTexture = new WatermediaVulkanTexture(device, TEXTURE_USAGE_FANCYMENU, LABEL_FANCYMENU, GpuFormat.RGBA8_UNORM, this.width, this.height, 1, 1);
            this.watermediaVulkanTextureView = new WatermediaVulkanTextureView(device, this.watermediaVulkanTexture);
        } else {
            this.glTextureId = WatermediaReflectionBridge.openGlTextureId(handle);
            this.rebuildGlTexture();
        }
        this.setHandle(handle);
    }

    /**
     * The provider that registers this texture in Minecraft's texture manager. Texture dumps skip it, because WaterMedia owns the frames.
     */
    @NotNull
    public ExternalTextureProvider createProvider() {
        return new ExternalTextureProvider(this, (identifier, outputDirectory) -> {});
    }

    public void setHandle(long handle) {
        if (this.vulkan) {
            if (this.watermediaVulkanTextureView != null) this.watermediaVulkanTextureView.setExternalImageView(handle);
            return;
        }
        int id = WatermediaReflectionBridge.openGlTextureId(handle);
        if (this.glTextureId == id) return;
        this.glTextureId = id;
        this.rebuildGlTexture();
    }

    /**
     * On OpenGL, the new width only gets used by the next wrapper. Sampling never reads the size of a texture, and replacing the wrapper right away
     * would close the view that the GUI of the current frame can still draw.
     */
    public void setWidth(int width) {
        this.width = width;
        if (this.watermediaVulkanTexture != null) this.watermediaVulkanTexture.setWidth(width);
    }

    /**
     * On OpenGL, the new height only gets used by the next wrapper, see {@link #setWidth(int)}.
     */
    public void setHeight(int height) {
        this.height = height;
        if (this.watermediaVulkanTexture != null) this.watermediaVulkanTexture.setHeight(height);
    }

    /**
     * Wraps the current OpenGL texture of WaterMedia with the current size and replaces the view of the old wrapper, which never gets closed itself.
     */
    protected void rebuildGlTexture() {
        GpuTexture texture = getGlTextureFactory().create(this.glTextureId, Math.max(1, this.width), Math.max(1, this.height));
        GpuTextureView view = RenderSystem.getDevice().createTextureView(texture);
        if (this.glTextureView != null) this.glTextureView.close();
        this.glTextureView = view;
    }

    @Override
    @NotNull
    public GpuTextureView textureView() {
        GpuTextureView view = this.vulkan ? this.watermediaVulkanTextureView : this.glTextureView;
        if (view == null) throw new IllegalStateException("The Watermedia frame texture got closed");
        return view;
    }

    @Override
    @NotNull
    public GpuSampler sampler() {
        return this.sampler;
    }

    /**
     * Destroys the placeholder of FancyMenu on Vulkan and the view of the wrapper on OpenGL. Closing it again does nothing.
     */
    public void close() {
        if (this.watermediaVulkanTexture != null) {
            this.watermediaVulkanTexture.close();
            this.watermediaVulkanTexture = null;
        }
        if (this.watermediaVulkanTextureView != null) {
            this.watermediaVulkanTextureView.close();
            this.watermediaVulkanTextureView = null;
        }
        if (this.glTextureView != null) {
            this.glTextureView.close();
            this.glTextureView = null;
        }
    }

    @NotNull
    private static GlTextureFactory getGlTextureFactory() {
        GlTextureFactory factory = glTextureFactory_FancyMenu;
        if (factory == null) {
            try {
                factory = new GlTextureFactory();
            } catch (ReflectiveOperationException | RuntimeException ex) {
                throw new IllegalStateException("Failed to access Minecraft's OpenGL texture class for the Watermedia frame texture", ex);
            }
            glTextureFactory_FancyMenu = factory;
        }
        return factory;
    }

    /**
     * Creates instances of Minecraft's OpenGL texture class for OpenGL textures of WaterMedia, because Minecraft's OpenGL backend only samples its own textures.
     * That class and its device are not public, so this uses reflection. It works on both loaders: Fabric loads Minecraft without modules,
     * and NeoForge loads it as automatic module, which opens all of its packages.
     */
    private static final class GlTextureFactory {

        private final Constructor<?> constructor;
        private final Field backendField;
        private final Method frameBufferCacheMethod;

        private GlTextureFactory() throws ReflectiveOperationException {
            Class<?> deviceClass = Class.forName(GL_DEVICE_CLASS_FANCYMENU, false, FrontendGpuDevice.class.getClassLoader());
            Class<?> textureClass = Class.forName(GL_TEXTURE_CLASS_FANCYMENU, false, FrontendGpuDevice.class.getClassLoader());
            this.constructor = textureClass.getDeclaredConstructor(deviceClass, int.class, String.class, GpuFormat.class, int.class, int.class, int.class, int.class, int.class, FrameBufferCache.class);
            this.constructor.setAccessible(true);
            this.backendField = FrontendGpuDevice.class.getDeclaredField("backend");
            this.backendField.setAccessible(true);
            this.frameBufferCacheMethod = deviceClass.getDeclaredMethod("frameBufferCache");
            this.frameBufferCacheMethod.setAccessible(true);
        }

        @NotNull
        private GpuTexture create(int glId, int width, int height) {
            try {
                Object device = this.backendField.get(RenderSystem.getDevice());
                return (GpuTexture) this.constructor.newInstance(device, TEXTURE_USAGE_FANCYMENU, LABEL_FANCYMENU, GpuFormat.RGBA8_UNORM, width, height, 1, 1, glId, this.frameBufferCacheMethod.invoke(device));
            } catch (ReflectiveOperationException | RuntimeException ex) {
                throw new IllegalStateException("Failed to wrap the OpenGL texture of WaterMedia", ex);
            }
        }

    }

    protected static class WatermediaVulkanTexture extends VulkanGpuTexture {

        protected int width;
        protected int height;

        protected WatermediaVulkanTexture(VulkanDevice device, int usage, String label, GpuFormat format, int width, int height, int depthOrLayers, int mipLevels) {
            // Only a 1x1 owned placeholder is allocated. Minecraft reads the overridden logical size while rendering WaterMedia's external image view.
            super(device, usage, label, format, 1, 1, depthOrLayers, mipLevels);
            this.width = width;
            this.height = height;
        }

        @Override
        public int getWidth(int mipLevel) {
            return this.width >> mipLevel;
        }

        protected void setWidth(int width) {
            this.width = width;
        }

        @Override
        public int getHeight(int mipLevel) {
            return this.height >> mipLevel;
        }

        protected void setHeight(int height) {
            this.height = height;
        }

    }

}

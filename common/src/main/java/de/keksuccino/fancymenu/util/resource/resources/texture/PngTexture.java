package de.keksuccino.fancymenu.util.resource.resources.texture;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import java.io.*;
import java.util.Objects;
import java.util.Optional;
import de.keksuccino.fancymenu.util.CloseableUtils;
import de.keksuccino.fancymenu.util.WebUtils;
import de.keksuccino.fancymenu.util.file.ReleasableFileInputStream;
import de.keksuccino.fancymenu.mixin.mixins.common.client.AccessorMixinAbstractTexture;
import de.keksuccino.fancymenu.util.input.TextValidators;
import de.keksuccino.fancymenu.util.lifecycle.ClientShutdownHandler;
import de.keksuccino.fancymenu.util.rendering.AspectRatio;
import de.keksuccino.fancymenu.util.rendering.NativeImageUtil;
import de.keksuccino.fancymenu.util.resource.ResourceSource;
import de.keksuccino.fancymenu.util.resource.ResourceSourceType;
import de.keksuccino.fancymenu.util.resource.ResourceSupplier;
import de.keksuccino.fancymenu.util.threading.FancyMenuThreads;
import de.keksuccino.fancymenu.util.threading.MainThreadTaskExecutor;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.texture.ReloadableTexture;
import net.minecraft.client.renderer.texture.TextureContents;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.Resource;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

@SuppressWarnings("unused")
public class PngTexture implements ITexture {

    private static final Logger LOGGER = LogManager.getLogger();

    public static final ResourceSupplier<ITexture> FULLY_TRANSPARENT_PNG_TEXTURE_SUPPLIER = ResourceSupplier.image(ResourceSource.of(FULLY_TRANSPARENT_TEXTURE.toString(), ResourceSourceType.LOCATION).getSourceWithPrefix());

    /** Borrowed resource-pack location; dynamic registrations are owned exclusively by {@link #textureEntry}. */
    @Nullable
    protected Identifier resourceLocation;
    protected final TextureManagerEntry<NativeImage, DynamicTexture> textureEntry = TextureManagerEntry.dynamicTexture();
    protected volatile int width = 10;
    protected volatile int height = 10;
    protected volatile AspectRatio aspectRatio = new AspectRatio(10, 10);
    protected volatile boolean decoded = false;
    protected Identifier sourceLocation;
    protected File sourceFile;
    protected String sourceURL;
    protected volatile boolean loadingCompleted = false;
    protected volatile boolean loadingFailed = false;
    protected volatile boolean closed = false;
    /** The stream of the local file while it loads, so closing the texture can release the file right away. **/
    @Nullable
    protected volatile ReleasableFileInputStream loadingFileStream;

    /**
     * Supports JPEG and PNG textures.
     */
    @NotNull
    public static PngTexture location(@NotNull Identifier location) {
        return location(location, null);
    }

    /**
     * Supports JPEG and PNG textures.
     */
    @NotNull
    public static PngTexture location(@NotNull Identifier location, @Nullable PngTexture writeTo) {

        Objects.requireNonNull(location);
        PngTexture texture = (writeTo != null) ? writeTo : new PngTexture();

        texture.sourceLocation = location;

        try {
            Optional<Resource> resource = Minecraft.getInstance().getResourceManager().getResource(location);
            if (resource.isPresent()) {
                PngTextureMetadataReader.Dimensions dimensions = PngTextureMetadataReader.read(resource.get());
                int width = dimensions.width();
                int height = dimensions.height();
                AspectRatio aspectRatio = new AspectRatio(width, height);
                texture.width = width;
                texture.height = height;
                texture.aspectRatio = aspectRatio;
            } else {
                texture.loadingFailed = true;
                LOGGER.error("[FANCYMENU] Failed to read texture from Identifier! Resource not present: " + location, new IOException());
            }
        } catch (Exception ex) {
            texture.loadingFailed = true;
            LOGGER.error("[FANCYMENU] Failed to read texture from Identifier: " + location, ex);
        }
        texture.loadingCompleted = true;
        texture.decoded = true;
        texture.resourceLocation = location;

        return texture;

    }

    /**
     * Supports JPEG and PNG textures.
     */
    @NotNull
    public static PngTexture local(@NotNull File textureFile) {
        return local(textureFile, null);
    }

    /**
     * Supports JPEG and PNG textures.
     */
    @NotNull
    public static PngTexture local(@NotNull File textureFile, @Nullable PngTexture writeTo) {

        Objects.requireNonNull(textureFile);
        PngTexture texture = (writeTo != null) ? writeTo : new PngTexture();

        texture.sourceFile = textureFile;

        if (!textureFile.isFile()) {
            texture.loadingFailed = true;
            LOGGER.error("[FANCYMENU] Failed to read texture from file! File not found: " + textureFile.getPath());
            return texture;
        }

        try {
            ReleasableFileInputStream in = new ReleasableFileInputStream(textureFile);
            texture.loadingFileStream = in;
            of(in, textureFile.getPath(), texture);
        } catch (Exception ex) {
            texture.loadingFailed = true;
            LOGGER.error("[FANCYMENU] Failed to read texture from file: " + textureFile.getPath(), ex);
        }

        return texture;

    }

    /**
     * Supports JPEG and PNG textures.
     */
    @NotNull
    public static PngTexture web(@NotNull String textureURL) {
        return web(textureURL, null);
    }

    /**
     * Supports JPEG and PNG textures.
     */
    @NotNull
    public static PngTexture web(@NotNull String textureURL, @Nullable PngTexture writeTo) {

        Objects.requireNonNull(textureURL);
        PngTexture texture = (writeTo != null) ? writeTo : new PngTexture();

        texture.sourceURL = textureURL;

        if (!TextValidators.BASIC_URL_TEXT_VALIDATOR.get(textureURL)) {
            texture.loadingFailed = true;
            LOGGER.error("[FANCYMENU] Failed to read texture from URL! Invalid URL: " + textureURL);
            return texture;
        }

        FancyMenuThreads.startDaemonThread(() -> {
            try {
                of(WebUtils.openResourceStreamOrThrow(textureURL, WebUtils.WebResourceType.IMAGE), textureURL, texture);
            } catch (Exception ex) {
                texture.loadingFailed = true;
                // Shutting down the client cancels web loads, which is no error
                if (!ClientShutdownHandler.isShuttingDown()) LOGGER.error("[FANCYMENU] Failed to read texture from URL: " + textureURL, ex);
            }
        }, "PngTexture-WebLoader");

        return texture;

    }

    /**
     * Supports JPEG and PNG textures.<br>
     * Closes the passed {@link InputStream}!
     */
    @NotNull
    public static PngTexture of(@NotNull InputStream in, @Nullable String textureName, @Nullable PngTexture writeTo) {

        Objects.requireNonNull(in);
        PngTexture texture = (writeTo != null) ? writeTo : new PngTexture();

        FancyMenuThreads.startDaemonThread(() -> {
            populateTexture(texture, in, (textureName != null) ? textureName : "[Generic InputStream Source]");
            if (texture.closed) MainThreadTaskExecutor.executeInMainThread(texture::close, MainThreadTaskExecutor.ExecuteTiming.PRE_CLIENT_TICK);
        }, "PngTexture-Decoder");

        return texture;

    }

    /**
     * Supports JPEG and PNG textures.<br>
     * Closes the passed {@link InputStream}!
     */
    @NotNull
    public static PngTexture of(@NotNull InputStream in) {
        return of(in, null, null);
    }

    @NotNull
    public static PngTexture of(@NotNull NativeImage nativeImage) {

        Objects.requireNonNull(nativeImage);

        PngTexture texture = new PngTexture();

        texture.textureEntry.adopt(nativeImage);
        texture.width = nativeImage.getWidth();
        texture.height = nativeImage.getHeight();
        texture.aspectRatio = new AspectRatio(nativeImage.getWidth(), nativeImage.getHeight());
        texture.decoded = true;
        texture.loadingCompleted = true;

        return texture;

    }

    protected PngTexture() {
    }

    protected static void populateTexture(@NotNull PngTexture texture, @NotNull InputStream in, @NotNull String textureName) {
        if (!texture.closed) {
            try {
                NativeImage image = NativeImage.read(in);
                if (image != null) {
                    texture.width = image.getWidth();
                    texture.height = image.getHeight();
                    texture.aspectRatio = new AspectRatio(texture.width, texture.height);
                    if (texture.textureEntry.adopt(image)) texture.loadingCompleted = true;
                } else {
                    texture.loadingFailed = true;
                    LOGGER.error("[FANCYMENU] Failed to read texture, NativeImage was NULL: " + textureName);
                }
            } catch (Exception ex) {
                texture.loadingFailed = true;
                // Closing the texture closes the stream of its file right away and shutting down the client cancels web loads, so reading fails then, which is no error
                if (!texture.closed && !ClientShutdownHandler.isShuttingDown()) LOGGER.error("[FANCYMENU] Failed to load texture: " + textureName, ex);
            }
        }
        texture.decoded = true;
        CloseableUtils.closeQuietly(in);
        texture.loadingFileStream = null;
    }

    @Nullable
    public Identifier getResourceLocation() {
        if (this.closed) return FULLY_TRANSPARENT_TEXTURE;
        if (this.resourceLocation != null) {
            loadDeferredTexture(this.resourceLocation);
            return this.resourceLocation;
        }
        if (this.textureEntry.canRegister()) {
            try {
                this.textureEntry.register(Identifier.fromNamespaceAndPath("fancymenu", "dynamic/simple_texture_" + System.nanoTime()));
            } catch (Exception ex) {
                LOGGER.error("[FANCYMENU] Failed to register PNG texture to Minecraft's TextureManager!", ex);
            }
        }
        return this.textureEntry.getIdentifier();
    }

    /**
     * Minecraft registers some resource-pack textures, like the Minecraft logo of the title screen, through
     * {@link net.minecraft.client.renderer.texture.TextureManager#registerForNextReload(Identifier)}, which gives them no GPU texture
     * until the next resource reload loads them. Rendering one of them before that, like in the loading overlay of the first resource reload,
     * makes Minecraft throw, so this loads such a texture right away. The pending reload loads it again later and replaces the GPU texture made here.
     */
    private static void loadDeferredTexture(@NotNull Identifier location) {
        // GPU textures can only get made on the render thread
        if (!RenderSystem.isOnRenderThread()) return;
        Minecraft minecraft = Minecraft.getInstance();
        AbstractTexture texture = minecraft.getTextureManager().getTexture(location);
        if (!(texture instanceof ReloadableTexture reloadable) || (((AccessorMixinAbstractTexture) texture).get_textureView_FancyMenu() != null)) return;
        TextureContents contents;
        try {
            contents = reloadable.loadContents(minecraft.getResourceManager());
        } catch (Exception ex) {
            LOGGER.error("[FANCYMENU] Failed to load texture that waits for the next resource reload: " + location, ex);
            contents = TextureContents.createMissing();
        }
        reloadable.apply(contents);
    }

    public int getWidth() {
        return this.width;
    }

    public int getHeight() {
        return this.height;
    }

    @Nullable
    public NativeImage getNativeImage() {
        return this.textureEntry.getImage();
    }

    @NotNull
    public AspectRatio getAspectRatio() {
        return this.aspectRatio;
    }

    @Override
    public @Nullable InputStream open() throws IOException {
        NativeImage image = this.textureEntry.getImage();
        if (image != null) return new ByteArrayInputStream(NativeImageUtil.asByteArray(image));
        return null;
    }

    @Override
    public boolean isReady() {
        //Everything important (like size) is set at this point, so it is considered ready
        return this.decoded;
    }

    @Override
    public boolean isLoadingCompleted() {
        return !this.closed && !this.loadingFailed && this.loadingCompleted;
    }

    @Override
    public boolean isLoadingFailed() {
        return this.loadingFailed;
    }

    @Override
    public void reset() {
    }

    @Override
    public boolean isClosed() {
        return this.closed;
    }

    /**
     * Releases owned dynamic entries through Minecraft's texture manager, which disposes both the DynamicTexture and its
     * NativeImage. Resource-pack locations are borrowed, so closing one never releases that shared manager entry.
     */
    @Override
    public void close() {
        this.closed = true;
        // Releases the file of a texture that still loads right away, a read of the loading thread that runs right now finishes first
        CloseableUtils.closeQuietly(this.loadingFileStream);
        this.textureEntry.close();
        this.resourceLocation = null;
        this.decoded = false;
    }

}

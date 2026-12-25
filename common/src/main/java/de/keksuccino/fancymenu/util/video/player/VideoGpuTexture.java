package de.keksuccino.fancymenu.util.video.player;

import com.mojang.blaze3d.buffers.Std140Builder;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.commands.CommandEncoder;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.pipeline.BindGroupLayout;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.renderpearl.api.pipeline.UniformType;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import de.keksuccino.fancymenu.util.video.av1.header.SequenceHeader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderPassLayouts;
import net.minecraft.client.renderer.texture.ExternalTextureProvider;
import net.minecraft.client.renderer.texture.TextureHandle;
import net.minecraft.resources.Identifier;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector4f;
import org.lwjgl.system.MemoryStack;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;

/**
 * The GPU side of a {@link VideoTexture}: three textures with the YUV planes of the picture, and the RGBA texture that the game sees. A render pass converts
 * every new picture once, because everything in the game that draws a texture expects RGBA pixels. Must only be used on the render thread.<br><br>
 *
 * The RGBA texture has no mipmaps on purpose. They would take another render pass per level for every picture, and a render pass can't read from the texture it writes
 * to, not even from another mip level, so every level would have to get calculated from the full YUV planes again. Five levels take 3.5 times the GPU time and twice the
 * time on the render thread. They also make videos blurry that are only a bit larger than the screen, like many menu backgrounds. Without mipmaps, only very fine lines
 * get lost when a video is tiny in the world.
 */
final class VideoGpuTexture implements TextureHandle {

    private static final int PLANE_USAGE = GpuTexture.USAGE_COPY_DST | GpuTexture.USAGE_TEXTURE_BINDING;
    private static final int TEXTURE_USAGE = GpuTexture.USAGE_RENDER_ATTACHMENT | GpuTexture.USAGE_TEXTURE_BINDING;
    private static final int PLACEHOLDER_USAGE = TEXTURE_USAGE | GpuTexture.USAGE_COPY_DST;
    private static final String[] PLANE_SAMPLERS = {"YSampler", "USampler", "VSampler"};
    private static final String VIDEO_INFO_UNIFORM = "VideoInfo";
    private static final BindGroupLayout BIND_GROUP_LAYOUT = BindGroupLayout.builder()
            .withUniform(PLANE_SAMPLERS[0], UniformType.COMBINED_IMAGE_SAMPLER)
            .withUniform(PLANE_SAMPLERS[1], UniformType.COMBINED_IMAGE_SAMPLER)
            .withUniform(PLANE_SAMPLERS[2], UniformType.COMBINED_IMAGE_SAMPLER)
            .withUniform(VIDEO_INFO_UNIFORM, UniformType.UNIFORM_BUFFER)
            .build();
    // Draws one triangle that covers the whole texture and replaces its pixels
    private static final RenderPipeline PIPELINE = RenderPipeline.builder()
            .withLocation(Identifier.withDefaultNamespace("pipeline/fancymenu_video"))
            .withPrimitiveTopology(PrimitiveTopology.TRIANGLES)
            .withVertexShader("core/screentriangle")
            .withFragmentShader("post/fancymenu_video")
            .withColorTargetState(new ColorTargetState(Optional.empty(), ColorTargetState.WRITE_ALL))
            .withBindGroupLayout(BIND_GROUP_LAYOUT)
            .build();

    @NotNull
    private final String label;
    @NotNull
    private final Supplier<String> passLabel;
    private final GpuTexture[] planes = new GpuTexture[3];
    private final GpuTextureView[] planeViews = new GpuTextureView[3];
    /** Closes the RGBA textures of older sizes that the current frame may still draw. */
    private final List<Runnable> retiredTextures = new ArrayList<>();
    /** The RGBA texture, NULL as long as there is no picture and nothing drew the texture yet. */
    @Nullable
    private GpuTexture texture;
    @Nullable
    private GpuTextureView textureView;
    @Nullable
    private GpuBuffer videoInfo;
    /** The sequence header that {@link #videoInfo} got calculated from. */
    @Nullable
    private SequenceHeader videoInfoSequence;

    VideoGpuTexture(@NotNull String label) {
        this.label = label;
        this.passLabel = () -> label + " conversion";
    }

    /**
     * The provider that registers this texture in Minecraft's texture manager. Texture dumps skip it, because it can't get copied from the GPU.
     */
    @NotNull
    ExternalTextureProvider createProvider() {
        return new ExternalTextureProvider(this, (identifier, outputDirectory) -> {});
    }

    /**
     * Shows a new picture. The GPU reads the buffer later, so it has to stay untouched until everything that got recorded so far is finished.
     */
    void update(@NotNull VideoStagingBuffer picture) {
        int planeCount = picture.getSequence().monoChrome ? 1 : 3;
        this.prepareTextures(picture, planeCount);
        this.updateVideoInfo(picture);
        CommandEncoder encoder = RenderSystem.getDevice().createCommandEncoder();
        picture.unmap();
        for (int plane = 0; plane < planeCount; plane++) {
            picture.copyPlane(encoder, plane, this.planes[plane]);
        }
        GpuSampler sampler = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR);
        try (RenderPass renderPass = encoder.createRenderPass(this.passLabel, RenderPassLayouts.COLOR_ONLY, this.textureView, Optional.empty())) {
            renderPass.setPipeline(RenderSystem.getCompiledPipeline(PIPELINE, renderPass.activeSubpass()));
            renderPass.setUniform(VIDEO_INFO_UNIFORM, this.videoInfo);
            for (int plane = 0; plane < 3; plane++) {
                // Every sampler needs a texture. The conversion ignores the chroma planes of monochrome video.
                renderPass.setUniform(PLANE_SAMPLERS[plane], this.planeViews[(plane < planeCount) ? plane : 0], sampler);
            }
            renderPass.draw(3, 1, 0, 0);
        }
    }

    private void prepareTextures(@NotNull VideoStagingBuffer picture, int planeCount) {
        for (int plane = 0; plane < 3; plane++) {
            int width = picture.getPlaneWidth(plane);
            int height = picture.getPlaneHeight(plane);
            boolean needed = plane < planeCount;
            if (needed && hasSize(this.planes[plane], width, height)) continue;
            this.closePlane(plane);
            if (!needed) continue;
            this.planes[plane] = RenderSystem.getDevice().createTexture(this.label + " " + PLANE_SAMPLERS[plane], PLANE_USAGE, GpuFormat.R8_UNORM, width, height, 1, 1);
            this.planeViews[plane] = RenderSystem.getDevice().createTextureView(this.planes[plane]);
        }
        if (!hasSize(this.texture, picture.getWidth(), picture.getHeight()) || (this.texture.usage() != TEXTURE_USAGE)) {
            GpuTexture oldTexture = this.texture;
            GpuTextureView oldView = this.textureView;
            // The GUI of the current frame may have picked up the old texture already and draws it later, so it stays until the next frame
            if (oldTexture != null) {
                this.retiredTextures.add(() -> closeTexture(oldTexture, oldView));
                Minecraft.getInstance().schedule(this::closeRetiredTextures);
            }
            this.createTexture(TEXTURE_USAGE, picture.getWidth(), picture.getHeight());
            this.videoInfoSequence = null;
        }
    }

    private static boolean hasSize(@Nullable GpuTexture texture, int width, int height) {
        return (texture != null) && (texture.getWidth(0) == width) && (texture.getHeight(0) == height);
    }

    private void createTexture(int usage, int width, int height) {
        this.texture = RenderSystem.getDevice().createTexture(this.label, usage, GpuFormat.RGBA8_UNORM, width, height, 1, 1);
        this.textureView = RenderSystem.getDevice().createTextureView(this.texture);
    }

    /**
     * The numbers of the conversion only change together with the sequence header or the size of the picture.
     */
    private void updateVideoInfo(@NotNull VideoStagingBuffer picture) {
        if (picture.getSequence() == this.videoInfoSequence) return;
        this.videoInfoSequence = picture.getSequence();
        float[] info = VideoColorConversion.create(picture.getSequence(), picture.getWidth(), picture.getHeight());
        try (MemoryStack stack = MemoryStack.stackPush()) {
            Std140Builder builder = Std140Builder.onStack(stack, VideoColorConversion.FLOATS * Float.BYTES);
            for (int i = 0; i < info.length; i += 4) {
                builder.putVec4(info[i], info[i + 1], info[i + 2], info[i + 3]);
            }
            ByteBuffer data = builder.get();
            if (this.videoInfo == null) {
                this.videoInfo = RenderSystem.getDevice().createBuffer(() -> this.label + " info", GpuBuffer.USAGE_UNIFORM | GpuBuffer.USAGE_COPY_DST, data);
            } else {
                RenderSystem.getDevice().createCommandEncoder().writeToBuffer(this.videoInfo.slice(), data);
            }
        }
    }

    /**
     * The current picture, or a transparent pixel as long as there is none.
     */
    @Override
    @NotNull
    public GpuTextureView textureView() {
        if (this.textureView == null) {
            this.createTexture(PLACEHOLDER_USAGE, 1, 1);
            RenderSystem.getDevice().createCommandEncoder().clearColorTexture(this.texture, new Vector4f(0.0F, 0.0F, 0.0F, 0.0F));
        }
        return this.textureView;
    }

    @Override
    @NotNull
    public GpuSampler sampler() {
        return RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR);
    }

    /**
     * Frees everything. Nothing of the current frame may still draw the texture. Closing it again does nothing.
     */
    void close() {
        for (int plane = 0; plane < 3; plane++) {
            this.closePlane(plane);
        }
        this.closeRetiredTextures();
        closeTexture(this.texture, this.textureView);
        this.texture = null;
        this.textureView = null;
        if (this.videoInfo != null) this.videoInfo.close();
        this.videoInfo = null;
        this.videoInfoSequence = null;
    }

    private void closeRetiredTextures() {
        this.retiredTextures.forEach(Runnable::run);
        this.retiredTextures.clear();
    }

    private void closePlane(int plane) {
        closeTexture(this.planes[plane], this.planeViews[plane]);
        this.planes[plane] = null;
        this.planeViews[plane] = null;
    }

    private static void closeTexture(@Nullable GpuTexture texture, @Nullable GpuTextureView view) {
        if (view != null) view.close();
        if (texture != null) texture.close();
    }

}

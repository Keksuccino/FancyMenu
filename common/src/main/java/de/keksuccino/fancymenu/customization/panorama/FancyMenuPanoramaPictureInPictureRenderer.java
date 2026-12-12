package de.keksuccino.fancymenu.customization.panorama;

import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.device.GpuDevice;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.renderer.state.gui.BlitRenderState;
import net.minecraft.client.renderer.state.gui.GuiRenderState;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector4f;
import net.minecraft.client.gui.GuiPipeline;

public class FancyMenuPanoramaPictureInPictureRenderer implements AutoCloseable {

	@Nullable
	private GpuTexture texture;
	@Nullable
	private GpuTextureView textureView;

	public FancyMenuPanoramaPictureInPictureRenderer() {
	}

	public void prepare(FancyMenuPanoramaRenderState renderState, GuiRenderState guiRenderState, int guiScale) {
		int width = Math.max(1, (renderState.x1() - renderState.x0()) * guiScale);
		int height = Math.max(1, (renderState.y1() - renderState.y0()) * guiScale);
		boolean needsResize = this.texture == null || this.texture.getWidth(0) != width || this.texture.getHeight(0) != height;
		this.prepareTextures(needsResize, width, height);
		if (this.textureView == null) {
			return;
		}

        renderState.panoramaRenderer().renderToOutput_FancyMenu(renderState.pitch(), renderState.yaw(), width, height, this.textureView);

		this.blitTexture(renderState, guiRenderState);
	}

	private void blitTexture(FancyMenuPanoramaRenderState renderState, GuiRenderState guiRenderState) {
		if (this.textureView == null) {
			return;
		}

		guiRenderState.addBlitToCurrentLayer(
			new BlitRenderState(
				GuiPipeline.TEXTURED_PREMULTIPLIED_ALPHA,
				TextureSetup.singleTexture(this.textureView, RenderSystem.getSamplerCache().getRepeat(FilterMode.NEAREST)),
				renderState.pose(),
				renderState.x0(),
				renderState.y0(),
				renderState.x1(),
				renderState.y1(),
				0.0F,
				1.0F,
				1.0F,
				0.0F,
				renderState.color(),
				renderState.scissorArea(),
				null
			)
		);
	}

	private void prepareTextures(boolean needsResize, int width, int height) {
		if (this.texture != null && needsResize) {
			this.texture.close();
			this.texture = null;
			if (this.textureView != null) {
				this.textureView.close();
				this.textureView = null;
			}
		}

		GpuDevice device = RenderSystem.getDevice();
		if (this.texture == null) {
			this.texture = device.createTexture(() -> "UI fancymenu_panorama texture", 13, GpuFormat.RGBA8_UNORM, width, height, 1, 1);
			this.textureView = device.createTextureView(this.texture);
		}

		// The panorama only draws to a color target, so it needs no depth texture
		device.createCommandEncoder().clearColorTexture(this.texture, new Vector4f(0.0F, 0.0F, 0.0F, 0.0F));
	}

	@Override
	public void close() {
		if (this.texture != null) {
			this.texture.close();
			this.texture = null;
		}
		if (this.textureView != null) {
			this.textureView.close();
			this.textureView = null;
		}
	}

}

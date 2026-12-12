package de.keksuccino.fancymenu.customization.panorama;

import com.mojang.blaze3d.ProjectionType;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.Projection;
import net.minecraft.client.renderer.ProjectionMatrixBuffer;
import net.minecraft.client.renderer.RenderPassLayouts;
import net.minecraft.client.renderer.pipeline.RenderPipelines;
import net.minecraft.client.renderer.texture.TextureHandle;
import net.minecraft.resources.Identifier;
import org.jetbrains.annotations.NotNull;
import org.joml.Matrix4f;
import org.joml.Matrix4fStack;
import org.joml.Vector3f;
import org.joml.Vector4f;

public class FlexibleCubeMap implements AutoCloseable {

	private final GpuBuffer vertexBuffer;
	private final Projection projection = new Projection();
	private final ProjectionMatrixBuffer projectionMatrixBuffer;
	private final Identifier location;

	public FlexibleCubeMap(@NotNull Identifier location, @NotNull String label) {
		this.location = location;
		this.projectionMatrixBuffer = new ProjectionMatrixBuffer(label);
		try {
			this.vertexBuffer = initializeVertices();
		} catch (RuntimeException | Error throwable) {
			// A failed renderer build never receives this instance, so release the buffer allocated earlier in the constructor here.
			this.projectionMatrixBuffer.close();
			throw throwable;
		}
	}

	public void render(float rotXInDegrees, float rotYInDegrees, float fov, int width, int height, GpuTextureView colorTexture) {
		RenderSystem.backupProjectionMatrix();
		try {
			this.projection.setupPerspective(0.05F, 10.0F, fov, width, height);
			RenderSystem.setProjectionMatrix(this.projectionMatrixBuffer.getBuffer(this.projection), ProjectionType.PERSPECTIVE);
			RenderPipeline renderPipeline = RenderPipelines.PANORAMA;
			RenderSystem.AutoStorageIndexBuffer indices = RenderSystem.getSequentialBuffer(PrimitiveTopology.QUADS);
			GpuBuffer indexBuffer = indices.getBuffer(36);
			Matrix4fStack modelViewStack = RenderSystem.getModelViewStack();
			modelViewStack.pushMatrix();
			GpuBufferSlice dynamicTransforms;
			try {
				modelViewStack.rotationX((float)Math.PI);
				modelViewStack.rotateX(rotXInDegrees * (float)(Math.PI / 180.0));
				modelViewStack.rotateY(rotYInDegrees * (float)(Math.PI / 180.0));
				dynamicTransforms = RenderSystem.getDynamicUniforms()
					.writeTransform(new Matrix4f(modelViewStack), new Vector4f(1.0F, 1.0F, 1.0F, 1.0F), new Vector3f(), new Matrix4f());
			} finally {
				modelViewStack.popMatrix();
			}

			// Minecraft's panorama pipeline only draws to a color target, like its own cube map does
			try (RenderPass renderPass = RenderSystem.getDevice()
				.createCommandEncoder()
				.createRenderPass(() -> "FancyMenu Cubemap", RenderPassLayouts.COLOR_ONLY, colorTexture)) {
				renderPass.setPipeline(RenderSystem.getCompiledPipeline(renderPipeline, renderPass.activeSubpass()));
				RenderSystem.bindDefaultUniforms(renderPass);
				renderPass.setVertexBuffer(0, this.vertexBuffer.slice());
				renderPass.setIndexBuffer(indexBuffer, indices.type());
				renderPass.setUniform("DynamicTransforms", dynamicTransforms);
				TextureHandle texture = Minecraft.getInstance().getTextureManager().getTexture(this.location);
				renderPass.setUniform("Sampler0", texture.textureView(), texture.sampler());
				renderPass.drawIndexed(36, 1, 0, 0, 0);
			}
		} finally {
			RenderSystem.restoreProjectionMatrix();
		}
	}

	@NotNull
	private static GpuBuffer initializeVertices() {
		try (ByteBufferBuilder byteBufferBuilder = ByteBufferBuilder.exactlySized(DefaultVertexFormat.POSITION.getVertexSize() * 4 * 6)) {
			BufferBuilder bufferBuilder = new BufferBuilder(byteBufferBuilder, PrimitiveTopology.QUADS, DefaultVertexFormat.POSITION);
			bufferBuilder.addVertex(-1.0F, -1.0F, 1.0F);
			bufferBuilder.addVertex(-1.0F, 1.0F, 1.0F);
			bufferBuilder.addVertex(1.0F, 1.0F, 1.0F);
			bufferBuilder.addVertex(1.0F, -1.0F, 1.0F);
			bufferBuilder.addVertex(1.0F, -1.0F, 1.0F);
			bufferBuilder.addVertex(1.0F, 1.0F, 1.0F);
			bufferBuilder.addVertex(1.0F, 1.0F, -1.0F);
			bufferBuilder.addVertex(1.0F, -1.0F, -1.0F);
			bufferBuilder.addVertex(1.0F, -1.0F, -1.0F);
			bufferBuilder.addVertex(1.0F, 1.0F, -1.0F);
			bufferBuilder.addVertex(-1.0F, 1.0F, -1.0F);
			bufferBuilder.addVertex(-1.0F, -1.0F, -1.0F);
			bufferBuilder.addVertex(-1.0F, -1.0F, -1.0F);
			bufferBuilder.addVertex(-1.0F, 1.0F, -1.0F);
			bufferBuilder.addVertex(-1.0F, 1.0F, 1.0F);
			bufferBuilder.addVertex(-1.0F, -1.0F, 1.0F);
			bufferBuilder.addVertex(-1.0F, -1.0F, -1.0F);
			bufferBuilder.addVertex(-1.0F, -1.0F, 1.0F);
			bufferBuilder.addVertex(1.0F, -1.0F, 1.0F);
			bufferBuilder.addVertex(1.0F, -1.0F, -1.0F);
			bufferBuilder.addVertex(-1.0F, 1.0F, 1.0F);
			bufferBuilder.addVertex(-1.0F, 1.0F, -1.0F);
			bufferBuilder.addVertex(1.0F, 1.0F, -1.0F);
			bufferBuilder.addVertex(1.0F, 1.0F, 1.0F);

			try (MeshData meshData = bufferBuilder.buildOrThrow()) {
				return RenderSystem.getDevice().createBuffer(() -> "FancyMenu cube map vertex buffer", 32, meshData.vertexBuffer());
			}
		}
	}

	@Override
	public void close() {
		this.vertexBuffer.close();
		this.projectionMatrixBuffer.close();
	}

}

package de.keksuccino.fancymenu.mixin.mixins.common.client;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.blaze3d.platform.Window;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.blaze3d.systems.RenderSystem;
import de.keksuccino.fancymenu.customization.element.elements.jsonmodel.JsonModelGuiDraw;
import de.keksuccino.fancymenu.customization.panorama.FancyMenuPanoramaPictureInPictureRenderer;
import de.keksuccino.fancymenu.customization.panorama.FancyMenuPanoramaRenderState;
import de.keksuccino.fancymenu.util.rendering.GuiRenderPhaseAction;
import de.keksuccino.fancymenu.util.rendering.scissor.ScissorShape;
import de.keksuccino.fancymenu.util.rendering.scissor.ScissorShapes;
import de.keksuccino.fancymenu.util.window.FancyWindow;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.GuiRenderer;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.Projection;
import net.minecraft.client.renderer.ProjectionMatrixBuffer;
import net.minecraft.client.renderer.RenderPassLayouts;
import net.minecraft.client.renderer.StagedVertexBuffer;
import net.minecraft.client.renderer.state.gui.GuiElementRenderState;
import net.minecraft.client.renderer.state.gui.GuiRenderState;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

@Mixin(GuiRenderer.class)
public abstract class MixinGuiRenderer {

    @Unique private final Projection preciseGuiProjection_FancyMenu = new Projection();
    @Unique private final List<RenderPhaseAction_FancyMenu> renderPhaseActions_FancyMenu = new ArrayList<>();
    @Unique private FancyMenuPanoramaPictureInPictureRenderer panoramaPictureInPictureRenderer_FancyMenu;
    @Unique private GuiRenderState.TraverseRange activeTraverseRange_FancyMenu = GuiRenderState.TraverseRange.ALL;
    // Other mods create their own GuiRenderers (e.g. for offscreen item atlases) with their own target sizes and scissor mapping, so FancyMenu's precise GUI scale must only touch the main one
    @Unique private boolean mainGuiRenderer_FancyMenu;
    // Framebuffer box (x, y from the bottom, width, height) of the last scissor converted with FancyMenu's precise GUI scale
    @Unique private final int[] preciseScissor_FancyMenu = new int[4];
    // Set when the precise box of the scissor tryEnableScissor is converting is empty, so its draw gets skipped
    @Unique private boolean preciseScissorEmpty_FancyMenu;

    @Shadow @Final private GuiRenderState renderState;
    @Shadow @Final private List<?> draws;
    @Shadow @Final private StagedVertexBuffer vertexBuffer;
    @Shadow @Nullable private ScreenRectangle previousScissorArea;
    @Shadow @Nullable private RenderPipeline previousPipeline;
    @Shadow @Nullable private TextureSetup previousTextureSetup;
    @Shadow @Nullable private StagedVertexBuffer.Draw previousDraw;
    @Shadow private int firstDrawIndexAfterBlur;

    @Shadow
    private boolean tryEnableScissor(ScreenRectangle rectangle, RenderPass renderPass) {
        throw new AssertionError();
    }

    @Inject(method = "<init>", at = @At("TAIL"))
    private void after_init_FancyMenu(CallbackInfo info) {
        this.panoramaPictureInPictureRenderer_FancyMenu = new FancyMenuPanoramaPictureInPictureRenderer();
    }

    @Inject(method = "render", at = @At("HEAD"))
    private void before_render_FancyMenu(CallbackInfo info) {
        this.mainGuiRenderer_FancyMenu = this.isMainGuiRenderer_FancyMenu();
        this.clearRenderPhaseActions_FancyMenu();
    }

    @Inject(method = "render", at = @At("TAIL"))
    private void after_render_FancyMenu(CallbackInfo info) {
        this.clearRenderPhaseActions_FancyMenu();
    }

	/** @reason Prepare FancyMenu panoramas after vanilla picture-in-picture extraction on both loaders. */
	@Inject(method = "preparePictureInPicture", at = @At("RETURN"))
	private void after_preparePictureInPicture_FancyMenu(CallbackInfo info) {
		if (this.panoramaPictureInPictureRenderer_FancyMenu == null) {
			return;
		}

		int guiScale = Minecraft.getInstance().gameRenderer.gameRenderState().windowRenderState.guiScale;
		this.renderState.forEachPictureInPicture(picturesInPictureState -> {
			if (picturesInPictureState instanceof FancyMenuPanoramaRenderState panoramaRenderState) {
				this.panoramaPictureInPictureRenderer_FancyMenu.prepare(panoramaRenderState, this.renderState, guiScale);
			}
		});
	}

    @Inject(method = "addElementsToMeshes", at = @At("HEAD"))
    private void before_addElementsToMeshes_FancyMenu(GuiRenderState.TraverseRange range, CallbackInfo info) {
        this.activeTraverseRange_FancyMenu = range;
    }

    @Inject(method = "addElementsToMeshes", at = @At("RETURN"))
    private void after_addElementsToMeshes_FancyMenu(GuiRenderState.TraverseRange range, CallbackInfo info) {
        this.activeTraverseRange_FancyMenu = GuiRenderState.TraverseRange.ALL;
    }

    /** @reason Cuts the vertices of render states in a shaped scissor (like the scissor of a rotated element) to the shape, see {@link ScissorShapes}. */
    @WrapOperation(method = "addElementToMesh", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/state/gui/GuiElementRenderState;buildVertices(Lcom/mojang/blaze3d/vertex/VertexConsumer;)V"))
    private void wrap_buildVertices_in_addElementToMesh_FancyMenu(GuiElementRenderState elementState, VertexConsumer consumer, Operation<Void> original) {
        ScissorShape shape = ScissorShapes.getShape(elementState.scissorArea());
        if ((shape == null) || !(consumer instanceof BufferBuilder builder)) {
            original.call(elementState, consumer);
            return;
        }
        int firstVertex = ((IMixinBufferBuilder)builder).get_vertices_FancyMenu();
        original.call(elementState, consumer);
        ScissorShapes.clipAddedVertices(builder, firstVertex, shape);
    }

    @Inject(method = "addElementToMesh", at = @At("HEAD"), cancellable = true)
    private void before_addElementToMesh_FancyMenu(GuiElementRenderState elementState, CallbackInfo info) {
        if (!(elementState instanceof GuiRenderPhaseAction renderPhaseAction)) {
            return;
        }

        this.previousDraw = null;
        this.previousPipeline = null;
        this.previousTextureSetup = null;
        this.previousScissorArea = null;
        this.renderPhaseActions_FancyMenu.add(new RenderPhaseAction_FancyMenu(
                this.draws.size(),
                this.activeTraverseRange_FancyMenu,
                renderPhaseAction
        ));
        info.cancel();
    }

    @Inject(method = "draw", at = @At("HEAD"))
    private void before_draw_FancyMenu(CallbackInfo info) {
        if (!this.draws.isEmpty() || this.renderPhaseActions_FancyMenu.isEmpty()) {
            return;
        }

        // Actions are recorded in render order, so no sorting is needed.
        for (int i = 0; i < this.renderPhaseActions_FancyMenu.size(); i++) {
            this.renderPhaseActions_FancyMenu.get(i).renderPhaseAction_FancyMenu().executeRender_FancyMenu();
        }
    }

    @Inject(method = "executeDrawRange", at = @At("HEAD"), cancellable = true)
    private void before_executeDrawRange_FancyMenu(Supplier<String> label, RenderTarget mainRenderTarget, GpuBufferSlice dynamicTransforms, int startIndex, int endIndex, CallbackInfo info) {
        GuiRenderState.TraverseRange executeRange = this.resolveExecuteRange_FancyMenu(startIndex);
        int currentIndex = startIndex;
        boolean executedAction = false;
        // Actions are recorded in render order and draws only get appended, so their draw indices never decrease and need no sorting.
        for (int i = 0; i < this.renderPhaseActions_FancyMenu.size(); i++) {
            RenderPhaseAction_FancyMenu action = this.renderPhaseActions_FancyMenu.get(i);
            int actionIndex = action.drawIndex_FancyMenu();
            if (action.range_FancyMenu() != executeRange || actionIndex < startIndex || actionIndex > endIndex) {
                continue;
            }
            if (!executedAction) {
                info.cancel();
                executedAction = true;
            }
            this.executePlainDrawRange_FancyMenu(label, mainRenderTarget, dynamicTransforms, currentIndex, actionIndex);
            action.renderPhaseAction_FancyMenu().executeRender_FancyMenu();
            currentIndex = actionIndex;
        }

        if (executedAction) {
            this.executePlainDrawRange_FancyMenu(label, mainRenderTarget, dynamicTransforms, currentIndex, endIndex);
        }
    }

    /** @reason Render the main GUI with FancyMenu's precise (possibly fractional) GUI scale instead of vanilla's integer scale. */
    @WrapOperation(method = "draw", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/ProjectionMatrixBuffer;getBuffer(Lnet/minecraft/client/renderer/Projection;)Lcom/mojang/renderpearl/api/buffers/GpuBufferSlice;"))
    private GpuBufferSlice wrap_getBuffer_FancyMenu(ProjectionMatrixBuffer instance, Projection projection, Operation<GpuBufferSlice> original) {
        if (!this.mainGuiRenderer_FancyMenu) {
            return original.call(instance, projection);
        }
        Window w = Minecraft.getInstance().getWindow();
        FancyWindow fancyWindow = ((FancyWindow)(Object)w);
        double precise = fancyWindow.getPreciseGuiScale_FancyMenu();
        if (precise > 0) {
            this.preciseGuiProjection_FancyMenu.setupOrtho(projection.zNear(), projection.zFar(), (float)w.getWidth() / (float)precise, (float)w.getHeight() / (float)precise, projection.invertY());
            return original.call(instance, this.preciseGuiProjection_FancyMenu);
        }
        return original.call(instance, projection);
    }

    /**
     * @reason Convert main GUI scissors with FancyMenu's precise GUI scale. The box is clamped to the window, because RenderPass#enableScissor throws for empty boxes and boxes outside its render area.
     * Wrapping the RenderPass call instead of cancelling tryEnableScissor keeps other mods' hooks in this method working, and every other GuiRenderer gets vanilla's values unchanged.
     * An empty precise box skips the call, and {@link #modify_tryEnableScissor_FancyMenu} then skips the draw, like vanilla does for empty boxes.
     */
    @WrapOperation(method = "tryEnableScissor", at = @At(value = "INVOKE", target = "Lcom/mojang/renderpearl/api/commands/RenderPass;enableScissor(IIII)V"))
    private void wrap_enableScissor_FancyMenu(RenderPass renderPass, int x, int y, int width, int height, Operation<Void> original, @Local(argsOnly = true) ScreenRectangle screenRectangle) {
        double precise = this.getMainPreciseGuiScale_FancyMenu();
        if (precise <= 0) {
            original.call(renderPass, x, y, width, height);
            return;
        }
        int[] box = this.preciseScissor_FancyMenu;
        if (this.resolvePreciseScissor_FancyMenu(screenRectangle, precise)) {
            original.call(renderPass, box[0], box[1], box[2], box[3]);
        } else {
            this.preciseScissorEmpty_FancyMenu = true;
        }
    }

    /**
     * @reason Vanilla decides with its integer GUI scale if a scissor box is empty and skips the draw of empty boxes. FancyMenu's precise GUI scale can be smaller than that
     * (a layout can scale the GUI below 1), which leaves boxes in the right and bottom part of the GUI empty for vanilla, so these get converted with the precise scale here.
     * Boxes that are only empty with the precise scale skip their draw too.
     */
    @ModifyReturnValue(method = "tryEnableScissor", at = @At("RETURN"))
    private boolean modify_tryEnableScissor_FancyMenu(boolean enabled, @Local(argsOnly = true) ScreenRectangle screenRectangle, @Local(argsOnly = true) RenderPass renderPass) {
        if (this.preciseScissorEmpty_FancyMenu) {
            this.preciseScissorEmpty_FancyMenu = false;
            return false;
        }
        if (enabled) {
            return true;
        }
        double precise = this.getMainPreciseGuiScale_FancyMenu();
        if ((precise <= 0) || !this.resolvePreciseScissor_FancyMenu(screenRectangle, precise)) {
            return false;
        }
        int[] box = this.preciseScissor_FancyMenu;
        renderPass.enableScissor(box[0], box[1], box[2], box[3]);
        return true;
    }

    @Inject(method = "close", at = @At("TAIL"))
    private void after_close_FancyMenu(CallbackInfo info) {
        if (this.panoramaPictureInPictureRenderer_FancyMenu != null) {
            this.panoramaPictureInPictureRenderer_FancyMenu.close();
            this.panoramaPictureInPictureRenderer_FancyMenu = null;
        }
        JsonModelGuiDraw.close();
    }

    /**
     * Returns FancyMenu's precise GUI scale while this is the main GUI renderer, or 0 if scissors keep vanilla's integer GUI scale.
     */
    @Unique
    private double getMainPreciseGuiScale_FancyMenu() {
        if (!this.mainGuiRenderer_FancyMenu) {
            return 0.0;
        }
        return ((FancyWindow)(Object)Minecraft.getInstance().getWindow()).getPreciseGuiScale_FancyMenu();
    }

    /**
     * Converts the GUI rectangle with the precise GUI scale into {@link #preciseScissor_FancyMenu}, clamped to the window.
     *
     * @return False if the box is empty, which RenderPass#enableScissor would reject.
     */
    @Unique
    private boolean resolvePreciseScissor_FancyMenu(ScreenRectangle screenRectangle, double precise) {
        Window w = Minecraft.getInstance().getWindow();
        int windowWidth = w.getWidth();
        int windowHeight = w.getHeight();
        int scissorLeft = (int)Math.max(0.0, (double)screenRectangle.left() * precise);
        int scissorTop = (int)Math.max(0.0, (double)screenRectangle.top() * precise);
        int scissorRight = (int)Math.min((double)windowWidth, (double)screenRectangle.right() * precise);
        int scissorBottom = (int)Math.min((double)windowHeight, (double)screenRectangle.bottom() * precise);
        int scissorWidth = scissorRight - scissorLeft;
        int scissorHeight = scissorBottom - scissorTop;
        if (scissorWidth <= 0 || scissorHeight <= 0) {
            return false;
        }
        int[] box = this.preciseScissor_FancyMenu;
        box[0] = scissorLeft;
        box[1] = windowHeight - scissorBottom;
        box[2] = scissorWidth;
        box[3] = scissorHeight;
        return true;
    }

    @Unique
    private boolean isMainGuiRenderer_FancyMenu() {
        // The GameRenderer is still null while it constructs its own GuiRenderer
        GameRenderer gameRenderer = Minecraft.getInstance().gameRenderer;
        return (gameRenderer != null) && (((AccessorMixinGameRenderer)gameRenderer).get_guiRenderer_FancyMenu() == (Object)this);
    }

    @Unique
    private void clearRenderPhaseActions_FancyMenu() {
        this.renderPhaseActions_FancyMenu.clear();
        this.activeTraverseRange_FancyMenu = GuiRenderState.TraverseRange.ALL;
    }

    @Unique
    private GuiRenderState.TraverseRange resolveExecuteRange_FancyMenu(int startIndex) {
        return startIndex >= this.firstDrawIndexAfterBlur ? GuiRenderState.TraverseRange.AFTER_BLUR : GuiRenderState.TraverseRange.BEFORE_BLUR;
    }

    @Unique
    private void executePlainDrawRange_FancyMenu(Supplier<String> label, RenderTarget mainRenderTarget, GpuBufferSlice dynamicTransforms, int startIndex, int endIndex) {
        if (startIndex >= endIndex) {
            return;
        }

        try (RenderPass renderPass = RenderSystem.getDevice()
                .createCommandEncoder()
                .createRenderPass(label, RenderPassLayouts.COLOR_ONLY, mainRenderTarget.getColorTextureView())) {
            RenderSystem.bindDefaultUniforms(renderPass);
            renderPass.setUniform("DynamicTransforms", dynamicTransforms);

            for (int i = startIndex; i < endIndex; i++) {
                this.executeDraw_FancyMenu(this.draws.get(i), renderPass);
            }
        }
    }

    @Unique
    private void executeDraw_FancyMenu(Object drawObject, RenderPass renderPass) {
        IMixinGuiRendererDraw draw = (IMixinGuiRendererDraw) drawObject;
        StagedVertexBuffer.ExecuteInfo executeInfo = this.vertexBuffer.getExecuteInfo(draw.get_draw_FancyMenu());
        if (executeInfo == null) {
            return;
        }

        ScreenRectangle scissorArea = draw.get_scissorArea_FancyMenu();
        if (scissorArea != null) {
            if (!this.tryEnableScissor(scissorArea, renderPass)) {
                return;
            }
        } else {
            renderPass.disableScissor();
        }

        TextureSetup textureSetup = draw.get_textureSetup_FancyMenu();
        renderPass.setPipeline(RenderSystem.getCompiledPipeline(draw.get_pipeline_FancyMenu(), renderPass.activeSubpass()));
        renderPass.setVertexBuffer(0, executeInfo.vertexBuffer().slice());

        if (textureSetup.texure0() != null) {
            renderPass.setUniform("Sampler0", textureSetup.texure0(), textureSetup.sampler0());
        }

        if (textureSetup.texure1() != null) {
            renderPass.setUniform("Sampler1", textureSetup.texure1(), textureSetup.sampler1());
        }

        if (textureSetup.texure2() != null) {
            renderPass.setUniform("Sampler2", textureSetup.texure2(), textureSetup.sampler2());
        }

        renderPass.setIndexBuffer(executeInfo.indexBuffer(), executeInfo.indexType());
        renderPass.drawIndexed(executeInfo.indexCount(), 1, executeInfo.firstIndex(), executeInfo.baseVertex(), 0);
    }

    @Unique
    private record RenderPhaseAction_FancyMenu(int drawIndex_FancyMenu, GuiRenderState.TraverseRange range_FancyMenu, GuiRenderPhaseAction renderPhaseAction_FancyMenu) {
    }

}

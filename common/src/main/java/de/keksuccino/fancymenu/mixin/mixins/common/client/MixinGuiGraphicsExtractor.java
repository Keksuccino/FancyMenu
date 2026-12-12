package de.keksuccino.fancymenu.mixin.mixins.common.client;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import de.keksuccino.fancymenu.util.rendering.GuiMouse;
import de.keksuccino.fancymenu.util.rendering.GuiMouseOverrideHolder;
import de.keksuccino.fancymenu.util.rendering.TrackingGuiPoseStack;
import de.keksuccino.fancymenu.util.rendering.RenderRotationUtil;
import de.keksuccino.fancymenu.util.rendering.RenderScaleUtil;
import de.keksuccino.fancymenu.util.rendering.RenderTranslationUtil;
import de.keksuccino.fancymenu.util.rendering.RenderingUtils;
import de.keksuccino.fancymenu.util.rendering.scissor.ScissorShape;
import de.keksuccino.fancymenu.util.rendering.scissor.ScissorShapes;
import de.keksuccino.fancymenu.customization.layout.editor.widget.LayoutEditorWidgetRenderContext;
import de.keksuccino.fancymenu.util.rendering.ui.pipwindow.PiPWindowHandler;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.renderer.state.gui.GuiRenderState;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipPositioner;
import net.minecraft.resources.Identifier;
import org.joml.Matrix3x2fStack;
import org.jspecify.annotations.Nullable;
import org.joml.Matrix3x2fc;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.ModifyArgs;
import org.spongepowered.asm.mixin.injection.invoke.arg.Args;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import java.util.List;

@Mixin(GuiGraphicsExtractor.class)
public class MixinGuiGraphicsExtractor implements GuiMouseOverrideHolder {

    @Unique
    private boolean mouseOverridden_FancyMenu;
    @Unique
    private int overriddenMouseX_FancyMenu;
    @Unique
    private int overriddenMouseY_FancyMenu;

    /** @reason Track GUI transforms without relying on transformation of JOML library classes. */
    @WrapOperation(method = "<init>(Lnet/minecraft/client/Minecraft;Lnet/minecraft/client/renderer/state/gui/GuiRenderState;II)V", at = @At(value = "NEW", target = "(I)Lorg/joml/Matrix3x2fStack;", remap = false))
    private static Matrix3x2fStack wrap_createPose_FancyMenu(int stackSize, Operation<Matrix3x2fStack> original) {
        return new TrackingGuiPoseStack(stackSize);
    }

    @Inject(method = "<init>(Lnet/minecraft/client/Minecraft;Lnet/minecraft/client/renderer/state/gui/GuiRenderState;II)V", at = @At("TAIL"))
    private void after_init_FancyMenu(Minecraft minecraft, GuiRenderState guiRenderState, int mouseX, int mouseY, CallbackInfo info) {
        RenderScaleUtil.resetActiveRenderScale_FancyMenu();
        RenderTranslationUtil.resetActiveRenderTranslation_FancyMenu();
        RenderRotationUtil.resetActiveRenderRotation_FancyMenu();
    }

    /** @reason Lets FancyMenu render components with a mouse position of its own, see {@link GuiMouse}. A suppressed mouse position stays -1. */
    @ModifyExpressionValue(method = "mouseX", at = @At(value = "FIELD", target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;mouseX:I"))
    private int modify_mouseX_FancyMenu(int mouseX) {
        return this.mouseOverridden_FancyMenu ? this.overriddenMouseX_FancyMenu : mouseX;
    }

    /** @reason Lets FancyMenu render components with a mouse position of its own, see {@link GuiMouse}. A suppressed mouse position stays -1. */
    @ModifyExpressionValue(method = "mouseY", at = @At(value = "FIELD", target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;mouseY:I"))
    private int modify_mouseY_FancyMenu(int mouseY) {
        return this.mouseOverridden_FancyMenu ? this.overriddenMouseY_FancyMenu : mouseY;
    }

    /** @reason Every way to set a tooltip ends in this overload, the one with {@code linesBeforeExtraSpace}, so blocked tooltips never get set. */
    @Inject(method = "setTooltipForNextFrameInternal(Lnet/minecraft/client/gui/Font;Ljava/util/List;IILnet/minecraft/client/gui/screens/inventory/tooltip/ClientTooltipPositioner;Lnet/minecraft/resources/Identifier;ZI)V", at = @At("HEAD"), cancellable = true)
    private void head_setTooltipForNextFrameInternal_FancyMenu(Font font, List<ClientTooltipComponent> lines, int xo, int yo, ClientTooltipPositioner positioner, @Nullable Identifier style, boolean replaceExisting, int linesBeforeExtraSpace, CallbackInfo info) {
        if (RenderingUtils.isTooltipRenderingBlocked()) info.cancel();
    }

    @Inject(method = "tooltip(Lnet/minecraft/client/gui/Font;Ljava/util/List;IILnet/minecraft/client/gui/screens/inventory/tooltip/ClientTooltipPositioner;Lnet/minecraft/resources/Identifier;I)V", at = @At("HEAD"), cancellable = true)
    private void head_tooltip_FancyMenu(Font font, List<ClientTooltipComponent> lines, int xo, int yo, ClientTooltipPositioner positioner, @Nullable Identifier style, int linesBeforeExtraSpace, CallbackInfo info) {
        if (RenderingUtils.isTooltipRenderingBlocked()) info.cancel();
    }

    @ModifyArg(
        method = "innerBlit(Lnet/minecraft/client/gui/GuiPipeline;Lcom/mojang/renderpearl/api/textures/GpuTextureView;Lcom/mojang/renderpearl/api/textures/GpuSampler;IIIIFFFFI)V",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/state/gui/BlitRenderState;<init>(Lnet/minecraft/client/gui/GuiPipeline;Lnet/minecraft/client/gui/render/TextureSetup;Lorg/joml/Matrix3x2f;IIIIFFFFILnet/minecraft/client/gui/navigation/ScreenRectangle;)V"),
        index = 11
    )
    private int modify_innerBlitColor_FancyMenu(int color) {
        return RenderingUtils.applyShaderColor(color);
    }

    @ModifyArg(
        method = "innerTiledBlit(Lnet/minecraft/client/gui/GuiPipeline;Lcom/mojang/renderpearl/api/textures/GpuTextureView;Lcom/mojang/renderpearl/api/textures/GpuSampler;IIIIIIFFFFI)V",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/state/gui/TiledBlitRenderState;<init>(Lnet/minecraft/client/gui/GuiPipeline;Lnet/minecraft/client/gui/render/TextureSetup;Lorg/joml/Matrix3x2f;IIIIIIFFFFILnet/minecraft/client/gui/navigation/ScreenRectangle;)V"),
        index = 13
    )
    private int modify_innerTiledBlitColor_FancyMenu(int color) {
        return RenderingUtils.applyShaderColor(color);
    }

    /**
     * @reason Vanilla transforms only two corners of the scissor, which gives a wrong rectangle under a rotated pose,
     * and a rectangle with a negative size, which hides everything, under a flipping pose like a rotation by 180 degrees.<br>
     * Under a rotated pose, the GPU scissor gets the bounds of the rotated rectangle, and the rotated rectangle itself becomes the shape of the scissor,
     * which cuts everything rendered in it to the rotated rectangle (see {@link ScissorShapes}).
     */
    @WrapOperation(method = "enableScissor", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/navigation/ScreenRectangle;transformAxisAligned(Lorg/joml/Matrix3x2fc;)Lnet/minecraft/client/gui/navigation/ScreenRectangle;"))
    private ScreenRectangle wrap_transformAxisAligned_in_enableScissor_FancyMenu(ScreenRectangle rectangle, Matrix3x2fc pose, Operation<ScreenRectangle> original) {
        ScissorShape shape = ScissorShapes.getTransformedShape(rectangle, pose);
        if (shape == null) {
            // The bounds of all four corners are right for every axis-aligned pose, flipping ones included
            return ((pose.m00() < 0.0F) || (pose.m11() < 0.0F)) ? rectangle.transformMaxBounds(pose) : original.call(rectangle, pose);
        }
        ScreenRectangle bounds = rectangle.transformMaxBounds(pose);
        ScissorShapes.setShape(bounds, shape);
        return bounds;
    }

    @ModifyArgs(method = "containsPointInScissor", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor$ScissorStack;containsPoint(II)Z"))
    private void modify_containsPointInScissor_FancyMenu(Args args) {
        boolean pipActive = PiPWindowHandler.INSTANCE.isScreenRenderActive();
        boolean widgetActive = LayoutEditorWidgetRenderContext.isBodyRenderActive();
        if (!pipActive && !widgetActive) {
            return;
        }
        double scale = 1.0;
        double offsetX = 0.0;
        double offsetY = 0.0;
        if (pipActive) {
            scale = PiPWindowHandler.INSTANCE.getActiveScreenRenderScaleFactor();
            offsetX = PiPWindowHandler.INSTANCE.getActiveScreenRenderOffsetX();
            offsetY = PiPWindowHandler.INSTANCE.getActiveScreenRenderOffsetY();
        }
        if (widgetActive) {
            double widgetScale = LayoutEditorWidgetRenderContext.getActiveBodyRenderScaleFactor();
            double widgetOffsetX = LayoutEditorWidgetRenderContext.getActiveBodyRenderOffsetX();
            double widgetOffsetY = LayoutEditorWidgetRenderContext.getActiveBodyRenderOffsetY();
            if (pipActive) {
                offsetX = offsetX + (widgetOffsetX * scale);
                offsetY = offsetY + (widgetOffsetY * scale);
                scale = scale * widgetScale;
            } else {
                offsetX = widgetOffsetX;
                offsetY = widgetOffsetY;
                scale = widgetScale;
            }
        }
        args.set(0, (int) Math.round(((int) args.get(0)) * scale + offsetX));
        args.set(1, (int) Math.round(((int) args.get(1)) * scale + offsetY));
    }

    @Unique
    @Override
    public boolean isMouseOverridden_FancyMenu() {
        return this.mouseOverridden_FancyMenu;
    }

    @Unique
    @Override
    public int getOverriddenMouseX_FancyMenu() {
        return this.overriddenMouseX_FancyMenu;
    }

    @Unique
    @Override
    public int getOverriddenMouseY_FancyMenu() {
        return this.overriddenMouseY_FancyMenu;
    }

    @Unique
    @Override
    public void setMouseOverride_FancyMenu(boolean overridden, int mouseX, int mouseY) {
        this.mouseOverridden_FancyMenu = overridden;
        this.overriddenMouseX_FancyMenu = mouseX;
        this.overriddenMouseY_FancyMenu = mouseY;
    }

}

package de.keksuccino.fancymenu.mixin.mixins.common.client;

import com.llamalad7.mixinextras.injector.WrapWithCondition;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import de.keksuccino.fancymenu.util.rendering.ui.widget.CustomizableWidget;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.LockIconButton;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LockIconButton.class)
public abstract class MixinLockIconButton extends Button {

    @Unique private static final Identifier LOCKED_ICON_TEXTURE_FANCYMENU = Identifier.fromNamespaceAndPath("fancymenu", "textures/widgets/lock_button/locked.png");
    @Unique private static final Identifier UNLOCKED_ICON_TEXTURE_FANCYMENU = Identifier.fromNamespaceAndPath("fancymenu", "textures/widgets/lock_button/unlocked.png");

    // Dummy constructor
    private MixinLockIconButton() {
        super(0, 0, 0, 0, Component.empty(), button -> {}, DEFAULT_NARRATION);
    }

    @Shadow public abstract boolean isLocked();

    /**
     * @reason Lock buttons never render their message, so with a FancyMenu label they render like a normal button and the label replaces the padlock.
     */
    @Inject(method = "renderContents", at = @At("HEAD"), cancellable = true)
    private void before_renderContents_FancyMenu(GuiGraphics graphics, int mouseX, int mouseY, float partial, CallbackInfo info) {
        if (this.getCustomLabelToRender_FancyMenu() == null) return;
        this.renderDefaultSprite(graphics);
        this.renderDefaultLabel(graphics.textRendererForWidget(this, GuiGraphics.HoveredTextEffects.NONE));
        info.cancel();
    }

    /**
     * @reason The padlock is part of the lock button's Vanilla sprite, so the button never renders the background FancyMenu customizes.
     * A custom background replaces that sprite, so FancyMenu renders its own padlock on top of it to keep showing if the difficulty is locked.
     */
    @WrapWithCondition(method = "renderContents", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/GuiGraphics;blitSprite(Lcom/mojang/blaze3d/pipeline/RenderPipeline;Lnet/minecraft/resources/Identifier;IIII)V"))
    private boolean wrap_blitSprite_in_renderContents_FancyMenu(GuiGraphics graphics, RenderPipeline pipeline, Identifier sprite, int x, int y, int width, int height) {
        if (((CustomizableWidget)this).renderCustomBackgroundFancyMenu(this, graphics, this.getX(), this.getY(), this.getWidth(), this.getHeight())) return true;
        this.renderPadlockIcon_FancyMenu(graphics);
        return false;
    }

    @Unique
    @Nullable
    private Component getCustomLabelToRender_FancyMenu() {
        CustomizableWidget widget = (CustomizableWidget)this;
        Component hoverLabel = widget.getHoverLabelFancyMenu();
        if (hoverLabel != null && this.isHoveredOrFocused() && this.visible && this.active) return hoverLabel;
        return widget.getCustomLabelFancyMenu();
    }

    /**
     * Renders the padlock as a centered square, so it doesn't get stretched when the button isn't square.
     */
    @Unique
    private void renderPadlockIcon_FancyMenu(@NotNull GuiGraphics graphics) {
        int size = Math.min(this.getWidth(), this.getHeight());
        int iconX = this.getX() + (this.getWidth() - size) / 2;
        int iconY = this.getY() + (this.getHeight() - size) / 2;
        Identifier icon = this.isLocked() ? LOCKED_ICON_TEXTURE_FANCYMENU : UNLOCKED_ICON_TEXTURE_FANCYMENU;
        graphics.blit(RenderPipelines.GUI_TEXTURED, icon, iconX, iconY, 0.0F, 0.0F, size, size, size, size, ARGB.white(this.alpha));
    }

}

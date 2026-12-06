package de.keksuccino.fancymenu.mixin.mixins.common.client;

import com.llamalad7.mixinextras.injector.WrapWithCondition;
import de.keksuccino.fancymenu.util.rendering.RenderingUtils;
import de.keksuccino.fancymenu.util.rendering.ui.widget.CustomizableWidget;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.LockIconButton;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FastColor;
import net.minecraft.util.Mth;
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

    @Unique private static final ResourceLocation LOCKED_ICON_TEXTURE_FANCYMENU = new ResourceLocation("fancymenu", "textures/widgets/lock_button/locked.png");
    @Unique private static final ResourceLocation UNLOCKED_ICON_TEXTURE_FANCYMENU = new ResourceLocation("fancymenu", "textures/widgets/lock_button/unlocked.png");

    // Dummy constructor
    private MixinLockIconButton() {
        super(0, 0, 0, 0, Component.empty(), button -> {}, DEFAULT_NARRATION);
    }

    @Shadow public abstract boolean isLocked();

    /**
     * @reason Lock buttons never render their message, so with a FancyMenu label they render like a normal button and the label replaces the padlock.
     */
    @Inject(method = "renderWidget", at = @At("HEAD"), cancellable = true)
    private void before_renderWidget_FancyMenu(GuiGraphics graphics, int mouseX, int mouseY, float partial, CallbackInfo info) {
        if (this.getCustomLabelToRender_FancyMenu() == null) return;
        super.renderWidget(graphics, mouseX, mouseY, partial);
        info.cancel();
    }

    /**
     * @reason The padlock is part of the lock button's Vanilla texture, so the button never renders the background FancyMenu customizes.
     * A custom background replaces that texture, so FancyMenu renders its own padlock on top of it to keep showing if the difficulty is locked.
     */
    @WrapWithCondition(method = "renderWidget", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/GuiGraphics;blit(Lnet/minecraft/resources/ResourceLocation;IIIIII)V"))
    private boolean wrap_blit_in_renderWidget_FancyMenu(GuiGraphics graphics, ResourceLocation texture, int x, int y, int uOffset, int vOffset, int width, int height) {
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
        ResourceLocation icon = this.isLocked() ? LOCKED_ICON_TEXTURE_FANCYMENU : UNLOCKED_ICON_TEXTURE_FANCYMENU;
        RenderingUtils.setupAlphaBlend();
        RenderingUtils.blitAlphaTexture(graphics, icon, iconX, iconY, size, size, FastColor.ARGB32.color(Mth.ceil(this.alpha * 255.0F), 255, 255, 255));
    }

}

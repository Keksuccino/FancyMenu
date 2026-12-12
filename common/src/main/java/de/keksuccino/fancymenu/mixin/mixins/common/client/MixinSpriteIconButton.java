package de.keksuccino.fancymenu.mixin.mixins.common.client;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import de.keksuccino.fancymenu.util.rendering.RenderingUtils;
import de.keksuccino.fancymenu.util.rendering.ui.widget.CustomizableWidget;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.ScaledWidgetSprites;
import net.minecraft.client.gui.components.SpriteIconButton;
import net.minecraft.network.chat.Component;
import net.minecraft.util.ARGB;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(SpriteIconButton.class)
public abstract class MixinSpriteIconButton extends Button {

    // Dummy constructor
    private MixinSpriteIconButton() {
        super(0, 0, 0, 0, Component.empty(), button -> {}, DEFAULT_NARRATION);
    }

    /**
     * @reason Icon-only buttons never render their message, so explicit FancyMenu labels must replace the icon to behave like labels on other vanilla buttons.
     */
    @WrapOperation(method = "extractContents", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/components/ScaledWidgetSprites;extractCenteredSprite(Lnet/minecraft/client/gui/components/AbstractWidget;Lnet/minecraft/client/gui/GuiGraphicsExtractor;)V"))
    private void wrap_extractCenteredSprite_in_extractContents_FancyMenu(ScaledWidgetSprites instance, AbstractWidget widget, GuiGraphicsExtractor graphics, Operation<Void> original) {
        Component customLabel = this.getCustomLabelToRender_FancyMenu();
        if (customLabel != null) {
            Component renderedLabel = this.active ? this.getMessage() : AbstractWidget.WithInactiveMessage.defaultInactiveMessage(customLabel);
            this.extractScrollingStringOverContents(graphics.textRendererForWidget(this, GuiGraphicsExtractor.HoveredTextEffects.NONE), renderedLabel, 2);
            return;
        }

        // Fix for making the icon of icon buttons react to alpha changes
        int previousColor = RenderingUtils.getShaderColor();
        RenderingUtils.setShaderColor(graphics, ARGB.white(this.alpha));
        original.call(instance, widget, graphics);
        RenderingUtils.setShaderColor(graphics, previousColor);
    }

    @Unique
    @Nullable
    private Component getCustomLabelToRender_FancyMenu() {
        CustomizableWidget widget = (CustomizableWidget)this;
        Component hoverLabel = widget.getHoverLabelFancyMenu();
        if (hoverLabel != null && this.isHighlighted() && this.visible && this.active) return hoverLabel;
        return widget.getCustomLabelFancyMenu();
    }

}

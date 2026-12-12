package de.keksuccino.fancymenu.mixin.mixins.common.client;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import de.keksuccino.fancymenu.util.rendering.RenderingUtils;
import de.keksuccino.fancymenu.util.rendering.ui.widget.CustomizableWidget;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.ImageButton;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@SuppressWarnings("unused")
@Mixin(ImageButton.class)
public abstract class MixinImageButton extends Button {

	@Unique private int cachedShaderColor_FancyMenu = -1;

	// Dummy constructor
	private MixinImageButton() {
		super(0, 0, 0, 0, Component.empty(), button -> {}, DEFAULT_NARRATION);
	}

	@WrapWithCondition(method = "extractContents", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;blitSprite(Lnet/minecraft/client/gui/GuiPipeline;Lnet/minecraft/resources/Identifier;IIII)V"))
	private boolean wrapRenderTextureFancyMenu(GuiGraphicsExtractor graphics, GuiPipeline pipeline, Identifier sprite, int x, int y, int width, int height) {

		ImageButton button = (ImageButton)((Object)this);
		CustomizableWidget customizable = ((CustomizableWidget)(Object)this);

		//Render custom background if present
		boolean renderVanilla = customizable.renderCustomBackgroundFancyMenu(button, graphics, button.getX(), button.getY(), button.getWidth(), button.getHeight());

		//Render custom labels if present, the same way other Vanilla buttons render theirs, so all label customizations apply to them too
		Component label = button.isHighlighted() ? customizable.getHoverLabelFancyMenu() : customizable.getCustomLabelFancyMenu();
		if (!renderVanilla && label != null) {
			Component renderedLabel = this.active ? this.getMessage() : AbstractWidget.WithInactiveMessage.defaultInactiveMessage(label);
			this.extractScrollingStringOverContents(graphics.textRendererForWidget(this, GuiGraphicsExtractor.HoveredTextEffects.NONE), renderedLabel, 2);
		}

		cachedShaderColor_FancyMenu = RenderingUtils.getShaderColor();

		//Fix missing alpha handling for ImageButtons (Vanilla bug)
		int baseColor = cachedShaderColor_FancyMenu == -1 ? 0xFFFFFFFF : cachedShaderColor_FancyMenu;
		RenderingUtils.setShaderColor(graphics, ARGB.color(((IMixinAbstractWidget)button).getAlphaFancyMenu(), baseColor));

		//If it should render the Vanilla background
		return renderVanilla;

	}

	@Inject(method = "extractContents", at = @At("RETURN"))
	private void afterRenderWidgetFancyMenu(GuiGraphicsExtractor graphics, CallbackInfo ci) {
		//Reset shader color after alpha handling
		RenderingUtils.setShaderColor(graphics, cachedShaderColor_FancyMenu);
		cachedShaderColor_FancyMenu = -1;
	}
	
}

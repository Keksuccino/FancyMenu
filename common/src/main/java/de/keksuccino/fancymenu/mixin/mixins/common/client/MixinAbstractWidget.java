package de.keksuccino.fancymenu.mixin.mixins.common.client;

import de.keksuccino.fancymenu.customization.global.GlobalCustomizationHandler;
import de.keksuccino.fancymenu.util.event.acara.EventHandler;
import de.keksuccino.fancymenu.util.rendering.DrawableColor;
import de.keksuccino.fancymenu.util.rendering.RotatedRectangleHitbox;
import de.keksuccino.fancymenu.util.rendering.ui.widget.CustomizableSlider;
import de.keksuccino.fancymenu.util.rendering.ui.widget.CustomizableWidget;
import de.keksuccino.fancymenu.util.rendering.ui.widget.UniqueWidget;
import de.keksuccino.fancymenu.util.rendering.ui.widget.WidgetLabelAlignment;
import de.keksuccino.fancymenu.util.rendering.ui.widget.button.ExtendedButton;
import de.keksuccino.fancymenu.util.rendering.ui.widget.slider.v2.AbstractExtendedSlider;
import de.keksuccino.fancymenu.util.resource.PlayableResource;
import de.keksuccino.fancymenu.util.resource.RenderableResource;
import de.keksuccino.fancymenu.util.resource.resources.audio.IAudio;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.ActiveTextCollector;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.util.Util;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.ComponentPath;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.ImageButton;
import net.minecraft.client.gui.navigation.FocusNavigationEvent;
import net.minecraft.client.input.MouseButtonInfo;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.ARGB;
import net.minecraft.util.Mth;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import de.keksuccino.fancymenu.events.widget.RenderWidgetEvent;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;

@Mixin(AbstractWidget.class)
public abstract class MixinAbstractWidget implements CustomizableWidget, UniqueWidget {

	@Shadow protected float alpha;
	@Shadow protected boolean visible;
	@Shadow public boolean active;
	@Shadow protected boolean isHovered;
	@Shadow protected int height;
	@Shadow protected int width;

	@Unique @Nullable
	private String widgetIdentifierFancyMenu;
	@Unique @Nullable
	private Component customLabelFancyMenu;
	@Unique @Nullable
	private Component hoverLabelFancyMenu;
	@Unique @Nullable
	private IAudio customClickSoundFancyMenu;
	@Unique
	private float customClickSoundVolumeFancyMenu = 1.0F;
	@Unique @NotNull
	private SoundSource customClickSoundChannelFancyMenu = SoundSource.MASTER;
	@Unique @Nullable
	private IAudio hoverSoundFancyMenu;
	@Unique
	private float hoverSoundVolumeFancyMenu = 1.0F;
	@Unique @NotNull
	private SoundSource hoverSoundChannelFancyMenu = SoundSource.MASTER;
	@Unique @Nullable
	private IAudio unhoverSoundFancyMenu;
	@Unique
	private float unhoverSoundVolumeFancyMenu = 1.0F;
	@Unique @NotNull
	private SoundSource unhoverSoundChannelFancyMenu = SoundSource.MASTER;
	@Unique
	private boolean hiddenFancyMenu = false;
	@Unique
	private boolean underlineLabelOnHoverFancyMenu = false;
	@Unique @Nullable
	private DrawableColor labelHoverColorFancyMenu;
	@Unique @Nullable
	private DrawableColor labelBaseColorFancyMenu;
	@Unique
	private float labelScaleFancyMenu = 1.0F;
	@Unique
	private boolean labelShadowFancyMenu = true;
	@Unique @NotNull
	private WidgetLabelAlignment labelAlignment_FancyMenu = WidgetLabelAlignment.CENTERED;
	@Unique @Nullable
	private RenderableResource customBackgroundNormalFancyMenu;
	@Unique @Nullable
	private RenderableResource customBackgroundHoverFancyMenu;
	@Unique @Nullable
	private RenderableResource customBackgroundInactiveFancyMenu;
	@Unique @NotNull
	private CustomBackgroundResetBehavior customBackgroundResetBehaviorFancyMenu = CustomBackgroundResetBehavior.RESET_NEVER;
	@Unique
	private boolean nineSliceCustomBackgroundTexture_FancyMenu = false;
	@Unique
	private int nineSliceCustomBackgroundBorderX_FancyMenu = 5;
	@Unique
	private int nineSliceCustomBackgroundBorderY_FancyMenu = 5;
	@Unique
	private int nineSliceCustomBackgroundBorderTop_FancyMenu = 5;
	@Unique
	private int nineSliceCustomBackgroundBorderRight_FancyMenu = 5;
	@Unique
	private int nineSliceCustomBackgroundBorderBottom_FancyMenu = 5;
	@Unique
	private int nineSliceCustomBackgroundBorderLeft_FancyMenu = 5;
	@Unique @Nullable
	private Integer customWidthFancyMenu;
	@Unique @Nullable
	private Integer customHeightFancyMenu;
	@Unique @Nullable
	private Integer customXFancyMenu;
	@Unique @Nullable
	private Integer customYFancyMenu;
    @Unique private final RotatedRectangleHitbox hitbox_FancyMenu = new RotatedRectangleHitbox();
	@Unique @Nullable
	private Integer cachedOriginalWidthFancyMenu;
	@Unique @Nullable
	private Integer cachedOriginalHeightFancyMenu;
	@Unique
	private final List<Consumer<Boolean>> hoverStateListenersFancyMenu = new ArrayList<>();
	@Unique
	private final List<Consumer<Boolean>> focusStateListenersFancyMenu = new ArrayList<>();
	@Unique
	private final List<Consumer<Boolean>> hoverOrFocusStateListenersFancyMenu = new ArrayList<>();
	@Unique
	private boolean lastHoverStateFancyMenu = false;
	@Unique
	private boolean lastFocusStateFancyMenu = false;
	@Unique
	private boolean lastHoverOrFocusStateFancyMenu = false;
	@Unique
	private boolean widgetInitializedFancyMenu = false;
	@Unique
	private final List<Runnable> resetCustomizationsListenersFancyMenu = new ArrayList<>();
    @Unique
    private GuiGraphicsExtractor cached_graphics_FancyMenu;
	
	@Inject(method = "extractRenderState", at = @At(value = "HEAD"), cancellable = true)
	private void before_extractRenderState_FancyMenu(GuiGraphicsExtractor graphics, CallbackInfo info) {

		int mouseX = graphics.mouseX();
		int mouseY = graphics.mouseY();

        this.cached_graphics_FancyMenu = graphics;

		if (!this.widgetInitializedFancyMenu) this.initWidgetFancyMenu();
		this.widgetInitializedFancyMenu = true;

		boolean hoveredLastFrame = this.isHovered;
		//Manually update isHovered before AbstractWidget, to correctly notify hover listeners
		this.isHovered = graphics.containsPointInScissor(mouseX, mouseY) && Minecraft.getInstance().getLastInputType().isMouse() && this.isMouseOverFancyMenu_FancyMenu(mouseX, mouseY);

		if ((this.customWidthFancyMenu != null) && (this.customWidthFancyMenu > 0)) {
			if (this.cachedOriginalWidthFancyMenu == null) this.cachedOriginalWidthFancyMenu = this.width;
			this.width = this.customWidthFancyMenu;
		}
		if ((this.customHeightFancyMenu != null) && (this.customHeightFancyMenu > 0)) {
			if (this.cachedOriginalHeightFancyMenu == null) this.cachedOriginalHeightFancyMenu = this.height;
			this.height = this.customHeightFancyMenu;
		}

		//Handle Hidden State
		if (this.hiddenFancyMenu) {
			this.isHovered = false;
			this.setFocused(false);
			info.cancel();
		}

		this.tickHoverStateListenersFancyMenu(this.isHovered);
		this.tickFocusStateListenersFancyMenu(this.isFocused());
		this.tickHoverOrFocusStateListenersFancyMenu(this.isHighlighted());

		if (this.hiddenFancyMenu) return;

		//Fire RenderWidgetEvent.Pre
		try {
			RenderWidgetEvent.Pre e = new RenderWidgetEvent.Pre(graphics, this.getWidgetFancyMenu(), this.alpha);
			EventHandler.INSTANCE.postEvent(e);
			this.alpha = e.getAlpha();
			if (e.isCanceled()) {
				info.cancel();
			}
		} catch (Exception e) {
			e.printStackTrace();
		}

		// Vanilla calls onStopHovering() when its new hover state ends the one of the last frame, so it has to see the state of the last frame here
		if (!info.isCancelled()) this.isHovered = hoveredLastFrame;

	}
	
	@Inject(method = "extractRenderState", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/components/AbstractWidget;extractWidgetRenderState(Lnet/minecraft/client/gui/GuiGraphicsExtractor;)V", shift = At.Shift.BEFORE))
	private void before_extractWidgetRenderState_in_extractRenderState_FancyMenu(GuiGraphicsExtractor graphics, CallbackInfo info) {
		int mouseX = graphics.mouseX();
		int mouseY = graphics.mouseY();
		this.isHovered = graphics.containsPointInScissor(mouseX, mouseY) && Minecraft.getInstance().getLastInputType().isMouse() && this.isMouseOverFancyMenu_FancyMenu(mouseX, mouseY);
	}

	@Inject(method = "extractRenderState", at = @At(value = "RETURN"))
	private void after_extractRenderState_FancyMenu(GuiGraphicsExtractor graphics, CallbackInfo info) {

		if (this.hiddenFancyMenu) return;

		try {
			RenderWidgetEvent.Post e = new RenderWidgetEvent.Post(graphics, this.getWidgetFancyMenu(), this.alpha);
			EventHandler.INSTANCE.postEvent(e);
		} catch (Exception e) {
			e.printStackTrace();
		}

	}
	
	@Inject(method = "playDownSound", at = @At(value = "HEAD"), cancellable = true)
	private void before_playDownSound_FancyMenu(SoundManager manager, CallbackInfo info) {
		if (this.playCustomClickSoundFancyMenu()) {
			info.cancel();
		}
	}

	@Inject(method = "getMessage", at = @At("RETURN"), cancellable = true)
	private void onGetMessageFancyMenu(CallbackInfoReturnable<Component> info) {
		AbstractWidget w = this.getWidgetFancyMenu();
		Component result = info.getReturnValue();
		boolean hovered = w.isHighlighted() && w.isVisible() && w.active;
		boolean applyGlobalLabel = this.isGlobalLabelCustomizationTarget_FancyMenu();
		if (hovered && (this.hoverLabelFancyMenu != null)) {
			result = this.hoverLabelFancyMenu;
		} else if (this.customLabelFancyMenu != null) {
			result = this.customLabelFancyMenu;
		}
		if ((result != null) && hovered) {
			boolean underline = this.underlineLabelOnHoverFancyMenu;
			DrawableColor hoverColor = this.labelHoverColorFancyMenu;
			DrawableColor baseColor = this.labelBaseColorFancyMenu;
			if (applyGlobalLabel) {
				if (!underline) underline = this.isGlobalUnderlineLabelOnHoverEnabled_FancyMenu();
				if (baseColor == null) baseColor = this.getGlobalLabelBaseColor_FancyMenu();
				if ((hoverColor == null) && (this.labelBaseColorFancyMenu == null)) {
					hoverColor = this.getGlobalLabelHoverColor_FancyMenu();
				}
			}
			DrawableColor appliedColor = (hoverColor != null) ? hoverColor : baseColor;
			if (underline || (appliedColor != null)) {
				final boolean underlineFinal = underline;
				final DrawableColor appliedColorFinal = appliedColor;
				final int appliedColorRgb = (appliedColorFinal != null) ? (appliedColorFinal.getColorInt() & 0xFFFFFF) : 0;
				result = result.copy().withStyle(style -> {
					var updated = style;
					if (underlineFinal) updated = updated.withUnderlined(true);
					if (appliedColorFinal != null) updated = updated.withColor(appliedColorRgb);
					return updated;
				});
			}
		} else if (result != null) {
			DrawableColor baseColor = this.labelBaseColorFancyMenu;
			if (applyGlobalLabel && (baseColor == null)) {
				baseColor = this.getGlobalLabelBaseColor_FancyMenu();
			}
			if (baseColor != null) {
				int baseColorRgb = baseColor.getColorInt() & 0xFFFFFF;
				result = result.copy().withStyle(style -> style.withColor(baseColorRgb));
			}
		}
		info.setReturnValue(result);
	}

	/**
	 * @reason Vanilla's 26.1.1 text collector always renders widget labels centered and with a shadow, so FancyMenu draws the label directly when alignment, shadow or scale customizations are active.
	 */
	@Inject(method = "extractScrollingStringOverContents", at = @At("HEAD"), cancellable = true)
	private void before_extractScrollingStringOverContents_FancyMenu(ActiveTextCollector activeTextCollector, Component component, int margin, CallbackInfo info) {
        GuiGraphicsExtractor graphics = this.cached_graphics_FancyMenu;
        Font font = Minecraft.getInstance().font;
		float scale = this.resolveLabelScaleFancyMenu();
		boolean labelShadow = this.resolveLabelShadowFancyMenu();
		WidgetLabelAlignment alignment = this.resolveLabelAlignmentFancyMenu();
		if (scale == 1.0F && labelShadow && (alignment == WidgetLabelAlignment.CENTERED)) return;
		if (scale == 0.0F) {
			info.cancel();
			return;
		}
		AbstractWidget w = this.getWidgetFancyMenu();
		Component text = component;
		int xMin = w.getX() + margin;
		int xMax = w.getX() + w.getWidth() - margin;
		int yMin = w.getY();
		int yMax = w.getY() + w.getHeight();
		int textColor = ARGB.white(this.alpha);
		if (scale == 1.0F) {
			int textWidth = font.width(text);
			int textPosY = (yMin + yMax - 9) / 2 + 1;
			int maxTextWidth = xMax - xMin;
			if (textWidth > maxTextWidth) {
				int diffTextWidth = textWidth - maxTextWidth;
				double scrollTime = (double) Util.getMillis() / 1000.0D;
				double scrollDuration = Math.max((double) diffTextWidth * 0.5D, 3.0D);
				double scrollAlpha = Math.sin((Math.PI / 2D) * Math.cos((Math.PI * 2D) * scrollTime / scrollDuration)) / 2.0D + 0.5D;
				double textOffset = Mth.lerp(scrollAlpha, 0.0D, (double) diffTextWidth);
				graphics.enableScissor(xMin, yMin, xMax, yMax);
				graphics.text(font, text, xMin - (int) textOffset, textPosY, textColor, labelShadow);
				graphics.disableScissor();
			} else {
				graphics.text(font, text, alignment.getLabelX(xMin, xMax, textWidth), textPosY, textColor, labelShadow);
			}
			info.cancel();
			return;
		}
		float invScale = 1.0F / scale;
		float scaledMinX = xMin * invScale;
		float scaledMaxX = xMax * invScale;
		float scaledMinY = yMin * invScale;
		float scaledMaxY = yMax * invScale;
		int textWidth = font.width(text);
		float textPosY = (scaledMinY + scaledMaxY - font.lineHeight) / 2F + 1F;
		float maxTextWidth = scaledMaxX - scaledMinX;

		graphics.pose().pushMatrix();
		graphics.pose().scale(scale, scale);
		if (textWidth > maxTextWidth) {
			float diffTextWidth = textWidth - maxTextWidth;
			double scrollTime = (double) Util.getMillis() / 1000.0D;
			double scrollDuration = Math.max(diffTextWidth * 0.5D, 3.0D);
			double scrollAlpha = Math.sin((Math.PI / 2D) * Math.cos((Math.PI * 2D) * scrollTime / scrollDuration)) / 2.0D + 0.5D;
			double textOffset = Mth.lerp(scrollAlpha, 0.0D, diffTextWidth);
			graphics.enableScissor(xMin, yMin, xMax, yMax);
			graphics.text(font, text, (int)(scaledMinX - (float)textOffset), (int)textPosY, textColor, labelShadow);
			graphics.disableScissor();
		} else {
			float textPosX = alignment.getLabelX(scaledMinX, scaledMaxX, textWidth, scale);
			graphics.text(font, text, (int)textPosX, (int)textPosY, textColor, labelShadow);
		}
		graphics.pose().popMatrix();
		info.cancel();
	}

	@Inject(method = "isMouseOver", at = @At("HEAD"), cancellable = true)
	private void before_isMouseOver_FancyMenu(double $$0, double $$1, CallbackInfoReturnable<Boolean> info) {
		if (this.hiddenFancyMenu) {
			info.setReturnValue(false);
			return;
		}
		if (this.hitbox_FancyMenu.isTransformed()) {
			info.setReturnValue(this.isMouseOverFancyMenu_FancyMenu($$0, $$1) && Minecraft.getInstance().getLastInputType().isMouse());
		}
	}

    /** @reason Hidden widgets reject clicks. Rotation is handled by isMouseOver so vanilla still validates the button and calls onClick. */
    @Inject(method = "mouseClicked", at = @At("HEAD"), cancellable = true)
    private void before_clicked_FancyMenu(MouseButtonEvent event, boolean isDoubleClick, CallbackInfoReturnable<Boolean> info) {
        if (this.hiddenFancyMenu) info.setReturnValue(false);
    }

	@Inject(method = "isValidClickButton", at = @At("HEAD"), cancellable = true)
	private void before_isValidClickButton_FancyMenu(MouseButtonInfo buttonInfo, CallbackInfoReturnable<Boolean> info) {
		if (this.hiddenFancyMenu) info.setReturnValue(false);
	}

	@Inject(method = "nextFocusPath", at = @At("HEAD"), cancellable = true)
	private void beforeNextFocusPathFancyMenu(FocusNavigationEvent $$0, CallbackInfoReturnable<ComponentPath> info) {
		if (this.hiddenFancyMenu) info.setReturnValue(null);
	}

	@Inject(method = "getX", at = @At("RETURN"), cancellable = true)
	private void atReturnGetXFancyMenu(CallbackInfoReturnable<Integer> info) {
		if (this.customXFancyMenu != null) {
			info.setReturnValue(this.customXFancyMenu);
		}
	}

	@Inject(method = "getY", at = @At("RETURN"), cancellable = true)
	private void atReturnGetYFancyMenu(CallbackInfoReturnable<Integer> info) {
		if (this.customYFancyMenu != null) {
			info.setReturnValue(this.customYFancyMenu);
		}
	}

	@Inject(method = "getWidth", at = @At("RETURN"), cancellable = true)
	private void atReturnGetWidthFancyMenu(CallbackInfoReturnable<Integer> info) {
		if (this.customWidthFancyMenu != null) {
			if (this.customWidthFancyMenu > 0) info.setReturnValue(this.customWidthFancyMenu);
		}
	}

	@Inject(method = "getHeight", at = @At("RETURN"), cancellable = true)
	private void atReturnGetHeightFancyMenu(CallbackInfoReturnable<Integer> info) {
		if (this.customHeightFancyMenu != null) {
			if (this.customHeightFancyMenu > 0) info.setReturnValue(this.customHeightFancyMenu);
		}
	}

	@Shadow public abstract void setFocused(boolean bl);

	@Shadow public abstract boolean isFocused();

	@Shadow public abstract boolean isHighlighted();

	@Shadow public abstract int getX();

	@Shadow public abstract int getY();

	@Shadow public abstract int getWidth();

	@Shadow public abstract int getHeight();

	@Unique
	private void initWidgetFancyMenu() {

		this.addHoverOrFocusStateListenerFancyMenu(hoveredOrFocused -> {
			if (hoveredOrFocused && !this.hiddenFancyMenu && this.visible && this.active) {
				this.handleHoverSoundFancyMenu();
			}
		});

		this.addHoverOrFocusStateListenerFancyMenu(hoveredOrFocused -> {
			if (!hoveredOrFocused && !this.hiddenFancyMenu && this.visible && this.active) {
				this.handleUnhoverSoundFancyMenu();
			}
		});

		this.addHoverOrFocusStateListenerFancyMenu(hoveredOrFocused -> {
			CustomBackgroundResetBehavior behavior = this.getCustomBackgroundResetBehaviorFancyMenu();
			if (hoveredOrFocused && ((behavior == CustomBackgroundResetBehavior.RESET_ON_HOVER) || (behavior == CustomBackgroundResetBehavior.RESET_ON_HOVER_AND_UNHOVER))) {
				if (this.getCustomBackgroundNormalFancyMenu() instanceof PlayableResource p) p.stop();
				if (this.getCustomBackgroundHoverFancyMenu() instanceof PlayableResource p) p.stop();
				if (this.getCustomBackgroundInactiveFancyMenu() instanceof PlayableResource p) p.stop();
			}
			if (!hoveredOrFocused && ((behavior == CustomBackgroundResetBehavior.RESET_ON_UNHOVER) || (behavior == CustomBackgroundResetBehavior.RESET_ON_HOVER_AND_UNHOVER))) {
				if (this.getCustomBackgroundNormalFancyMenu() instanceof PlayableResource p) p.stop();
				if (this.getCustomBackgroundHoverFancyMenu() instanceof PlayableResource p) p.stop();
				if (this.getCustomBackgroundInactiveFancyMenu() instanceof PlayableResource p) p.stop();
			}
		});

	}

	@Unique
	private void handleHoverSoundFancyMenu() {
		if (this.hoverSoundFancyMenu != null) {
			this.hoverSoundFancyMenu.playFromStart(this.hoverSoundChannelFancyMenu, this.hoverSoundVolumeFancyMenu);
		}
	}

	@Unique
	private void handleUnhoverSoundFancyMenu() {
		if (this.unhoverSoundFancyMenu != null) {
			this.unhoverSoundFancyMenu.playFromStart(this.unhoverSoundChannelFancyMenu, this.unhoverSoundVolumeFancyMenu);
		}
	}

    @Unique
    private boolean isMouseOverFancyMenu_FancyMenu(double mouseX, double mouseY) {
        return this.hitbox_FancyMenu.contains(mouseX, mouseY, this.getX(), this.getY(), this.getWidth(), this.getHeight());
    }

	@SuppressWarnings("all")
	@Unique
	private AbstractWidget getWidgetFancyMenu() {
		return (AbstractWidget)((Object)this);
	}

	@Override
	public void addResetCustomizationsListenerFancyMenu(@NotNull Runnable listener) {
		this.resetCustomizationsListenersFancyMenu.add(listener);
	}

	@Override
	public @NotNull List<Runnable> getResetCustomizationsListenersFancyMenu() {
		return this.resetCustomizationsListenersFancyMenu;
	}

	@Unique
	@Override
	public void addHoverStateListenerFancyMenu(@NotNull Consumer<Boolean> listener) {
		this.hoverStateListenersFancyMenu.add(listener);
	}

	@Unique
	@Override
	public void addFocusStateListenerFancyMenu(@NotNull Consumer<Boolean> listener) {
		this.focusStateListenersFancyMenu.add(listener);
	}

	@Unique
	@Override
	public void addHoverOrFocusStateListenerFancyMenu(@NotNull Consumer<Boolean> listener) {
		this.hoverOrFocusStateListenersFancyMenu.add(listener);
	}

	@Unique
	@NotNull
	@Override
	public List<Consumer<Boolean>> getHoverStateListenersFancyMenu() {
		return this.hoverStateListenersFancyMenu;
	}

	@Unique
	@NotNull
	@Override
	public List<Consumer<Boolean>> getFocusStateListenersFancyMenu() {
		return this.focusStateListenersFancyMenu;
	}

	@NotNull
	@Override
	public List<Consumer<Boolean>> getHoverOrFocusStateListenersFancyMenu() {
		return this.hoverOrFocusStateListenersFancyMenu;
	}

	@Unique
	@Override
	public boolean getLastHoverStateFancyMenu() {
		return this.lastHoverStateFancyMenu;
	}

	@Unique
	@Override
	public void setLastHoverStateFancyMenu(boolean hovered) {
		this.lastHoverStateFancyMenu = hovered;
	}

	@Unique
	@Override
	public boolean getLastFocusStateFancyMenu() {
		return this.lastFocusStateFancyMenu;
	}

	@Unique
	@Override
	public void setLastFocusStateFancyMenu(boolean focused) {
		this.lastFocusStateFancyMenu = focused;
	}

	@Override
	public boolean getLastHoverOrFocusStateFancyMenu() {
		return this.lastHoverOrFocusStateFancyMenu;
	}

	@Override
	public void setLastHoverOrFocusStateFancyMenu(boolean hoveredOrFocused) {
		this.lastHoverOrFocusStateFancyMenu = hoveredOrFocused;
	}

	@Unique
	@Override
	public void resetWidgetCustomizationsFancyMenu() {
		if (this.getCustomBackgroundNormalFancyMenu() instanceof PlayableResource p) p.stop();
		if (this.getCustomBackgroundHoverFancyMenu() instanceof PlayableResource p) p.stop();
		if (this.getCustomBackgroundInactiveFancyMenu() instanceof PlayableResource p) p.stop();
		this.setCustomBackgroundNormalFancyMenu(null);
		this.setCustomBackgroundHoverFancyMenu(null);
		this.setCustomBackgroundInactiveFancyMenu(null);
		this.setCustomBackgroundResetBehaviorFancyMenu(CustomBackgroundResetBehavior.RESET_NEVER);
		this.setHoverSoundFancyMenu(null);
		this.setHoverSoundVolumeFancyMenu(1.0F);
		this.setHoverSoundChannelFancyMenu(SoundSource.MASTER);
		this.setUnhoverSoundFancyMenu(null);
		this.setUnhoverSoundVolumeFancyMenu(1.0F);
		this.setUnhoverSoundChannelFancyMenu(SoundSource.MASTER);
		this.setCustomClickSoundFancyMenu(null);
		this.setCustomClickSoundVolumeFancyMenu(1.0F);
		this.setCustomClickSoundChannelFancyMenu(SoundSource.MASTER);
		this.setHiddenFancyMenu(false);
		this.setCustomLabelFancyMenu(null);
		this.setHoverLabelFancyMenu(null);
		this.setUnderlineLabelOnHoverFancyMenu(false);
		this.setLabelShadowFancyMenu(true);
		this.setLabelHoverColorFancyMenu(null);
		this.setLabelBaseColorFancyMenu(null);
		this.setLabelScaleFancyMenu(1.0F);
		this.setLabelAlignmentFancyMenu(WidgetLabelAlignment.CENTERED);
		this.setCustomWidthFancyMenu(null);
		this.setCustomHeightFancyMenu(null);
		this.setCustomXFancyMenu(null);
		this.setCustomYFancyMenu(null);
		this.setHitboxRotationFancyMenu(0.0F, 0.0F, 0.0F);
		this.tickHoverStateListenersFancyMenu(false);
		this.tickFocusStateListenersFancyMenu(false);
		this.tickHoverOrFocusStateListenersFancyMenu(false);
		for (Runnable listener : this.getResetCustomizationsListenersFancyMenu()) {
			listener.run();
		}
		if (this.cachedOriginalWidthFancyMenu != null) this.width = this.cachedOriginalWidthFancyMenu;
		if (this.cachedOriginalHeightFancyMenu != null) this.height = this.cachedOriginalHeightFancyMenu;
		this.cachedOriginalWidthFancyMenu = null;
		this.cachedOriginalHeightFancyMenu = null;
	}

	@Unique
	@Override
	public void resetWidgetSizeAndPositionFancyMenu() {
		this.setCustomXFancyMenu(null);
		this.setCustomYFancyMenu(null);
		this.setCustomWidthFancyMenu(null);
		this.setCustomHeightFancyMenu(null);
		if (this.cachedOriginalWidthFancyMenu != null) this.width = this.cachedOriginalWidthFancyMenu;
		if (this.cachedOriginalHeightFancyMenu != null) this.height = this.cachedOriginalHeightFancyMenu;
		this.cachedOriginalWidthFancyMenu = null;
		this.cachedOriginalHeightFancyMenu = null;
		this.customWidthFancyMenu = null;
		this.customHeightFancyMenu = null;
		this.customXFancyMenu = null;
		this.customYFancyMenu = null;
	}

	@Unique
	@Override
	public void setCustomLabelFancyMenu(@Nullable Component customLabelFancyMenu) {
		this.customLabelFancyMenu = customLabelFancyMenu;
	}

	@Unique
	@Nullable
	@Override
	public Component getCustomLabelFancyMenu() {
		return this.customLabelFancyMenu;
	}

	@Unique
	@Override
	public void setHoverLabelFancyMenu(@Nullable Component hoverLabelFancyMenu) {
		this.hoverLabelFancyMenu = hoverLabelFancyMenu;
	}

	@Unique
	@Nullable
	@Override
	public Component getHoverLabelFancyMenu() {
		return this.hoverLabelFancyMenu;
	}

	@Unique
	@Override
	public void setUnderlineLabelOnHoverFancyMenu(boolean underline) {
		this.underlineLabelOnHoverFancyMenu = underline;
	}

	@Unique
	@Override
	public boolean isUnderlineLabelOnHoverFancyMenu() {
		return this.underlineLabelOnHoverFancyMenu;
	}

	@Unique
	@Override
	public void setLabelShadowFancyMenu(boolean shadow) {
		this.labelShadowFancyMenu = shadow;
	}

	@Unique
	@Override
	public boolean isLabelShadowFancyMenu() {
		return this.labelShadowFancyMenu;
	}

	@Unique
	@Override
	public void setLabelHoverColorFancyMenu(@Nullable DrawableColor color) {
		this.labelHoverColorFancyMenu = color;
	}

	@Unique
	@Override
	public @Nullable DrawableColor getLabelHoverColorFancyMenu() {
		return this.labelHoverColorFancyMenu;
	}

	@Unique
	@Override
	public void setLabelBaseColorFancyMenu(@Nullable DrawableColor color) {
		this.labelBaseColorFancyMenu = color;
	}

	@Unique
	@Override
	public @Nullable DrawableColor getLabelBaseColorFancyMenu() {
		return this.labelBaseColorFancyMenu;
	}

	@Unique
	@Override
	public void setLabelScaleFancyMenu(float scale) {
		this.labelScaleFancyMenu = scale;
	}

	@Unique
	@Override
	public float getLabelScaleFancyMenu() {
		return this.labelScaleFancyMenu;
	}

	@Unique
	@Override
	public float resolveLabelScaleFancyMenu() {
		float localScale = this.labelScaleFancyMenu;
		if (this.isGlobalLabelCustomizationTarget_FancyMenu()) {
			float globalScale = this.getGlobalLabelScale_FancyMenu();
			if (Float.compare(localScale, 1.0F) == 0 && Float.compare(globalScale, 1.0F) != 0) {
				return globalScale;
			}
		}
		return localScale;
	}

	@Unique
	@Override
	public void setLabelAlignmentFancyMenu(@NotNull WidgetLabelAlignment alignment) {
		this.labelAlignment_FancyMenu = Objects.requireNonNull(alignment);
	}

	@Unique
	@Override
	public @NotNull WidgetLabelAlignment getLabelAlignmentFancyMenu() {
		return this.labelAlignment_FancyMenu;
	}

	@Unique
	@Override
	public @NotNull WidgetLabelAlignment resolveLabelAlignmentFancyMenu() {
		if (!this.isGlobalLabelCustomizationTarget_FancyMenu()) return this.labelAlignment_FancyMenu;
		if (this.isSliderWidget_FancyMenu()) {
			return WidgetLabelAlignment.resolve(this.labelAlignment_FancyMenu, GlobalCustomizationHandler.getGlobalSliderLabelAlignment());
		}
		if (this.isButtonWidget_FancyMenu()) {
			return WidgetLabelAlignment.resolve(this.labelAlignment_FancyMenu, GlobalCustomizationHandler.getGlobalButtonLabelAlignment());
		}
		return this.labelAlignment_FancyMenu;
	}

	@Unique
	@Nullable
	@Override
	public IAudio getCustomClickSoundFancyMenu() {
		return this.customClickSoundFancyMenu;
	}

	@Unique
	@Override
	public void setCustomClickSoundFancyMenu(@Nullable IAudio sound) {
		this.customClickSoundFancyMenu = sound;
	}

	@Unique
	@Override
	public float getCustomClickSoundVolumeFancyMenu() {
		return this.customClickSoundVolumeFancyMenu;
	}

	@Unique
	@Override
	public void setCustomClickSoundVolumeFancyMenu(float volume) {
		this.customClickSoundVolumeFancyMenu = IAudio.clampVolume(volume);
	}

	@Unique
	@NotNull
	@Override
	public SoundSource getCustomClickSoundChannelFancyMenu() {
		return this.customClickSoundChannelFancyMenu;
	}

	@Unique
	@Override
	public void setCustomClickSoundChannelFancyMenu(@NotNull SoundSource channel) {
		this.customClickSoundChannelFancyMenu = Objects.requireNonNull(channel);
	}

	@Unique
	@Nullable
	@Override
	public IAudio getHoverSoundFancyMenu() {
		return this.hoverSoundFancyMenu;
	}

	@Unique
	@Override
	public void setHoverSoundFancyMenu(@Nullable IAudio sound) {
		this.hoverSoundFancyMenu = sound;
	}

	@Unique
	@Override
	public float getHoverSoundVolumeFancyMenu() {
		return this.hoverSoundVolumeFancyMenu;
	}

	@Unique
	@Override
	public void setHoverSoundVolumeFancyMenu(float volume) {
		this.hoverSoundVolumeFancyMenu = IAudio.clampVolume(volume);
	}

	@Unique
	@NotNull
	@Override
	public SoundSource getHoverSoundChannelFancyMenu() {
		return this.hoverSoundChannelFancyMenu;
	}

	@Unique
	@Override
	public void setHoverSoundChannelFancyMenu(@NotNull SoundSource channel) {
		this.hoverSoundChannelFancyMenu = Objects.requireNonNull(channel);
	}

	@Unique
	@Nullable
	@Override
	public IAudio getUnhoverSoundFancyMenu() {
		return this.unhoverSoundFancyMenu;
	}

	@Unique
	@Override
	public void setUnhoverSoundFancyMenu(@Nullable IAudio sound) {
		this.unhoverSoundFancyMenu = sound;
	}

	@Unique
	@Override
	public float getUnhoverSoundVolumeFancyMenu() {
		return this.unhoverSoundVolumeFancyMenu;
	}

	@Unique
	@Override
	public void setUnhoverSoundVolumeFancyMenu(float volume) {
		this.unhoverSoundVolumeFancyMenu = IAudio.clampVolume(volume);
	}

	@Unique
	@NotNull
	@Override
	public SoundSource getUnhoverSoundChannelFancyMenu() {
		return this.unhoverSoundChannelFancyMenu;
	}

	@Unique
	@Override
	public void setUnhoverSoundChannelFancyMenu(@NotNull SoundSource channel) {
		this.unhoverSoundChannelFancyMenu = Objects.requireNonNull(channel);
	}

	@Unique
	@Override
	public boolean isHiddenFancyMenu() {
		return this.hiddenFancyMenu;
	}

	@Unique
	@Override
	public void setCustomBackgroundNormalFancyMenu(@Nullable RenderableResource background) {
		this.customBackgroundNormalFancyMenu = background;
	}

	@Unique
	@Override
	public @Nullable RenderableResource getCustomBackgroundNormalFancyMenu() {
		if (this.customBackgroundNormalFancyMenu != null) return this.customBackgroundNormalFancyMenu;
		return this.getGlobalBackgroundNormal_FancyMenu();
	}

	@Unique
	@Override
	public void setCustomBackgroundHoverFancyMenu(@Nullable RenderableResource background) {
		this.customBackgroundHoverFancyMenu = background;
	}

	@Unique
	@Override
	public @Nullable RenderableResource getCustomBackgroundHoverFancyMenu() {
		if (this.customBackgroundHoverFancyMenu != null) return this.customBackgroundHoverFancyMenu;
		return this.getGlobalBackgroundHover_FancyMenu();
	}

	@Unique
	@Override
	public void setNineSliceCustomBackground_FancyMenu(boolean repeat) {
		this.nineSliceCustomBackgroundTexture_FancyMenu = repeat;
	}

	@Unique
	@Override
	public boolean isNineSliceCustomBackgroundTexture_FancyMenu() {
		return nineSliceCustomBackgroundTexture_FancyMenu;
	}

	@Unique
	@Override
	public void setNineSliceBorderX_FancyMenu(int borderX) {
		this.nineSliceCustomBackgroundBorderX_FancyMenu = borderX;
		this.nineSliceCustomBackgroundBorderLeft_FancyMenu = borderX;
		this.nineSliceCustomBackgroundBorderRight_FancyMenu = borderX;
	}

	@Unique
	@Override
	public int getNineSliceCustomBackgroundBorderX_FancyMenu() {
		return nineSliceCustomBackgroundBorderX_FancyMenu;
	}

	@Unique
	@Override
	public void setNineSliceBorderY_FancyMenu(int borderY) {
		this.nineSliceCustomBackgroundBorderY_FancyMenu = borderY;
		this.nineSliceCustomBackgroundBorderTop_FancyMenu = borderY;
		this.nineSliceCustomBackgroundBorderBottom_FancyMenu = borderY;
	}

	@Unique
	@Override
	public int getNineSliceCustomBackgroundBorderY_FancyMenu() {
		return nineSliceCustomBackgroundBorderY_FancyMenu;
	}

	@Unique
	@Override
	public void setNineSliceBorderTop_FancyMenu(int borderTop) {
		this.nineSliceCustomBackgroundBorderTop_FancyMenu = borderTop;
	}

	@Unique
	@Override
	public int getNineSliceCustomBackgroundBorderTop_FancyMenu() {
		return this.nineSliceCustomBackgroundBorderTop_FancyMenu;
	}

	@Unique
	@Override
	public void setNineSliceBorderRight_FancyMenu(int borderRight) {
		this.nineSliceCustomBackgroundBorderRight_FancyMenu = borderRight;
	}

	@Unique
	@Override
	public int getNineSliceCustomBackgroundBorderRight_FancyMenu() {
		return this.nineSliceCustomBackgroundBorderRight_FancyMenu;
	}

	@Unique
	@Override
	public void setNineSliceBorderBottom_FancyMenu(int borderBottom) {
		this.nineSliceCustomBackgroundBorderBottom_FancyMenu = borderBottom;
	}

	@Unique
	@Override
	public int getNineSliceCustomBackgroundBorderBottom_FancyMenu() {
		return this.nineSliceCustomBackgroundBorderBottom_FancyMenu;
	}

	@Unique
	@Override
	public void setNineSliceBorderLeft_FancyMenu(int borderLeft) {
		this.nineSliceCustomBackgroundBorderLeft_FancyMenu = borderLeft;
	}

	@Unique
	@Override
	public int getNineSliceCustomBackgroundBorderLeft_FancyMenu() {
		return this.nineSliceCustomBackgroundBorderLeft_FancyMenu;
	}

	@Unique
	@Override
	public void setCustomBackgroundResetBehaviorFancyMenu(@NotNull CustomBackgroundResetBehavior resetBehavior) {
		this.customBackgroundResetBehaviorFancyMenu = Objects.requireNonNull(resetBehavior);
	}

	@Unique
	@Override
	public @NotNull CustomBackgroundResetBehavior getCustomBackgroundResetBehaviorFancyMenu() {
		return this.customBackgroundResetBehaviorFancyMenu;
	}

	@Unique
	@Override
	public void setCustomBackgroundInactiveFancyMenu(@Nullable RenderableResource background) {
		this.customBackgroundInactiveFancyMenu = background;
	}

	@Unique
	@Override
	public @Nullable RenderableResource getCustomBackgroundInactiveFancyMenu() {
		if (this.customBackgroundInactiveFancyMenu != null) return this.customBackgroundInactiveFancyMenu;
		return this.getGlobalBackgroundInactive_FancyMenu();
	}

	@Unique
	@Nullable
	private RenderableResource getGlobalBackgroundNormal_FancyMenu() {
		if (this.hasFancyMenuColorBackgroundNormal_FancyMenu()) return null;
		if ((Object)this instanceof ImageButton) return null;
		if ((Object)this instanceof AbstractSliderButton) {
			RenderableResource resource = GlobalCustomizationHandler.getCustomSliderHandleNormal();
			if (resource != null) {
				this.applyGlobalSliderHandleNineSlice_FancyMenu();
			}
			return resource;
		}
		RenderableResource resource = GlobalCustomizationHandler.getCustomButtonBackgroundNormal();
		if (resource != null) {
			this.applyGlobalButtonBackgroundNineSlice_FancyMenu();
		}
		return resource;
	}

	@Unique
	@Nullable
	private RenderableResource getGlobalBackgroundHover_FancyMenu() {
		if (this.hasFancyMenuColorBackgroundHover_FancyMenu()) return null;
		if ((Object)this instanceof ImageButton) return null;
		if ((Object)this instanceof AbstractSliderButton) {
			RenderableResource resource = GlobalCustomizationHandler.getCustomSliderHandleHover();
			if (resource != null) {
				this.applyGlobalSliderHandleNineSlice_FancyMenu();
			}
			return resource;
		}
		RenderableResource resource = GlobalCustomizationHandler.getCustomButtonBackgroundHover();
		if (resource != null) {
			this.applyGlobalButtonBackgroundNineSlice_FancyMenu();
		}
		return resource;
	}

	@Unique
	@Nullable
	private RenderableResource getGlobalBackgroundInactive_FancyMenu() {
		if (this.hasFancyMenuColorBackgroundInactive_FancyMenu()) return null;
		if ((Object)this instanceof ImageButton) return null;
		if ((Object)this instanceof AbstractSliderButton) {
			RenderableResource resource = GlobalCustomizationHandler.getCustomSliderHandleInactive();
			if (resource != null) {
				this.applyGlobalSliderHandleNineSlice_FancyMenu();
			}
			return resource;
		}
		RenderableResource resource = GlobalCustomizationHandler.getCustomButtonBackgroundInactive();
		if (resource != null) {
			this.applyGlobalButtonBackgroundNineSlice_FancyMenu();
		}
		return resource;
	}

	@Unique
	private boolean hasFancyMenuColorBackgroundNormal_FancyMenu() {
		if ((Object)this instanceof ExtendedButton button) {
			return button.getBackgroundColorNormal() != null;
		}
		if ((Object)this instanceof AbstractExtendedSlider slider) {
			return slider.getSliderHandleColorNormal() != null;
		}
		return false;
	}

	@Unique
	private boolean hasFancyMenuColorBackgroundHover_FancyMenu() {
		if ((Object)this instanceof ExtendedButton button) {
			return button.getBackgroundColorHover() != null;
		}
		if ((Object)this instanceof AbstractExtendedSlider slider) {
			return slider.getSliderHandleColorHover() != null;
		}
		return false;
	}

	@Unique
	private boolean hasFancyMenuColorBackgroundInactive_FancyMenu() {
		if ((Object)this instanceof ExtendedButton button) {
			return button.getBackgroundColorInactive() != null;
		}
		if ((Object)this instanceof AbstractExtendedSlider slider) {
			return slider.getSliderHandleColorInactive() != null;
		}
		return false;
	}

	@Unique
	private void applyGlobalButtonBackgroundNineSlice_FancyMenu() {
		this.setNineSliceCustomBackground_FancyMenu(GlobalCustomizationHandler.isGlobalButtonBackgroundNineSliceEnabled());
		this.setNineSliceBorderTop_FancyMenu(GlobalCustomizationHandler.getGlobalButtonBackgroundNineSliceBorderTop());
		this.setNineSliceBorderRight_FancyMenu(GlobalCustomizationHandler.getGlobalButtonBackgroundNineSliceBorderRight());
		this.setNineSliceBorderBottom_FancyMenu(GlobalCustomizationHandler.getGlobalButtonBackgroundNineSliceBorderBottom());
		this.setNineSliceBorderLeft_FancyMenu(GlobalCustomizationHandler.getGlobalButtonBackgroundNineSliceBorderLeft());
	}

	@Unique
	private void applyGlobalSliderHandleNineSlice_FancyMenu() {
		if (!((Object)this instanceof CustomizableSlider slider)) return;
		slider.setNineSliceCustomSliderHandle_FancyMenu(GlobalCustomizationHandler.isGlobalSliderHandleNineSliceEnabled());
		slider.setNineSliceSliderHandleBorderTop_FancyMenu(GlobalCustomizationHandler.getGlobalSliderHandleNineSliceBorderTop());
		slider.setNineSliceSliderHandleBorderRight_FancyMenu(GlobalCustomizationHandler.getGlobalSliderHandleNineSliceBorderRight());
		slider.setNineSliceSliderHandleBorderBottom_FancyMenu(GlobalCustomizationHandler.getGlobalSliderHandleNineSliceBorderBottom());
		slider.setNineSliceSliderHandleBorderLeft_FancyMenu(GlobalCustomizationHandler.getGlobalSliderHandleNineSliceBorderLeft());
	}

	@Unique
	private boolean isButtonWidget_FancyMenu() {
		return (Object)this instanceof AbstractButton;
	}

	@Unique
	private boolean isSliderWidget_FancyMenu() {
		return (Object)this instanceof AbstractSliderButton;
	}

	@Unique
	private boolean isGlobalLabelCustomizationTarget_FancyMenu() {
		return GlobalCustomizationHandler.isGlobalLabelCustomizationTarget(this);
	}

	@Unique
	private boolean isGlobalUnderlineLabelOnHoverEnabled_FancyMenu() {
		if (this.isSliderWidget_FancyMenu()) {
			return GlobalCustomizationHandler.isGlobalSliderLabelUnderlineOnHoverEnabled();
		}
		if (this.isButtonWidget_FancyMenu()) {
			return GlobalCustomizationHandler.isGlobalButtonLabelUnderlineOnHoverEnabled();
		}
		return false;
	}

	@Unique
	@Nullable
	private DrawableColor getGlobalLabelBaseColor_FancyMenu() {
		if (this.isSliderWidget_FancyMenu()) {
			return GlobalCustomizationHandler.getGlobalSliderLabelBaseColor();
		}
		if (this.isButtonWidget_FancyMenu()) {
			return GlobalCustomizationHandler.getGlobalButtonLabelBaseColor();
		}
		return null;
	}

	@Unique
	@Nullable
	private DrawableColor getGlobalLabelHoverColor_FancyMenu() {
		if (this.isSliderWidget_FancyMenu()) {
			return GlobalCustomizationHandler.getGlobalSliderLabelHoverColor();
		}
		if (this.isButtonWidget_FancyMenu()) {
			return GlobalCustomizationHandler.getGlobalButtonLabelHoverColor();
		}
		return null;
	}

	@Unique
	private float getGlobalLabelScale_FancyMenu() {
		if (this.isSliderWidget_FancyMenu()) {
			return GlobalCustomizationHandler.getGlobalSliderLabelScale();
		}
		if (this.isButtonWidget_FancyMenu()) {
			return GlobalCustomizationHandler.getGlobalButtonLabelScale();
		}
		return 1.0F;
	}

	@Unique
	@Override
	public boolean resolveLabelShadowFancyMenu() {
		boolean localShadow = this.labelShadowFancyMenu;
		if (!this.isGlobalLabelCustomizationTarget_FancyMenu()) return localShadow;
		if (this.isSliderWidget_FancyMenu()) {
			return GlobalCustomizationHandler.isGlobalSliderLabelShadowEnabled() && localShadow;
		}
		if (this.isButtonWidget_FancyMenu()) {
			return GlobalCustomizationHandler.isGlobalButtonLabelShadowEnabled() && localShadow;
		}
		return localShadow;
	}

	@Unique
	@Override
	public void setHiddenFancyMenu(boolean hiddenFancyMenu) {
		this.hiddenFancyMenu = hiddenFancyMenu;
	}

	@Unique
	@Nullable
	@Override
	public Integer getCustomWidthFancyMenu() {
		return this.customWidthFancyMenu;
	}

	@Unique
	@Override
	public void setCustomWidthFancyMenu(@Nullable Integer customWidthFancyMenu) {
		this.customWidthFancyMenu = customWidthFancyMenu;
	}

	@Unique
	@Nullable
	@Override
	public Integer getCustomHeightFancyMenu() {
		return this.customHeightFancyMenu;
	}

	@Unique
	@Override
	public void setCustomHeightFancyMenu(@Nullable Integer customHeightFancyMenu) {
		this.customHeightFancyMenu = customHeightFancyMenu;
	}

	@Unique
	@Nullable
	@Override
	public Integer getCustomXFancyMenu() {
		return this.customXFancyMenu;
	}

	@Unique
	@Override
	public void setCustomXFancyMenu(@Nullable Integer customXFancyMenu) {
		this.customXFancyMenu = customXFancyMenu;
	}

	@Unique
	@Nullable
	@Override
	public Integer getCustomYFancyMenu() {
		return this.customYFancyMenu;
	}

	@Unique
	@Override
	public void setCustomYFancyMenu(@Nullable Integer customYFancyMenu) {
		this.customYFancyMenu = customYFancyMenu;
	}

    @Unique
    @Override
    public void setHitboxRotationFancyMenu(float rotationDegrees, float verticalTiltDegrees, float horizontalTiltDegrees) {
        this.hitbox_FancyMenu.setRotation(rotationDegrees, verticalTiltDegrees, horizontalTiltDegrees);
    }

    @Unique
    @Override
    public double getUntransformedMouseX_FancyMenu(double mouseX, double mouseY) {
        return this.hitbox_FancyMenu.untransformX(mouseX, mouseY, this.getX(), this.getY(), this.getWidth(), this.getHeight());
    }

    @Unique
    @Override
    public float getHitboxRotationDegreesFancyMenu() {
        return this.hitbox_FancyMenu.getRotationDegrees();
    }

    @Unique
    @Override
    public float getHitboxVerticalTiltDegreesFancyMenu() {
        return this.hitbox_FancyMenu.getVerticalTiltDegrees();
    }

    @Unique
    @Override
    public float getHitboxHorizontalTiltDegreesFancyMenu() {
        return this.hitbox_FancyMenu.getHorizontalTiltDegrees();
    }

	@SuppressWarnings("all")
	@Unique
	@Override
	public AbstractWidget setWidgetIdentifierFancyMenu(@Nullable String identifier) {
		this.widgetIdentifierFancyMenu = identifier;
		return (AbstractWidget)((Object)this);
	}

	@Unique
	@Override
	public @Nullable String getWidgetIdentifierFancyMenu() {
		return this.widgetIdentifierFancyMenu;
	}

}

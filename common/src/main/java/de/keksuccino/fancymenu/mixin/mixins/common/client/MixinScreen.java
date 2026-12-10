package de.keksuccino.fancymenu.mixin.mixins.common.client;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.opengl.GlStateManager;
import de.keksuccino.fancymenu.customization.ScreenCustomization;
import de.keksuccino.fancymenu.customization.global.SeamlessWorldLoadingHandler;
import de.keksuccino.fancymenu.customization.global.GlobalCustomizationHandler;
import de.keksuccino.fancymenu.customization.global.InWorldMenuBackgroundTracker;
import de.keksuccino.fancymenu.customization.layer.ScreenCustomizationLayer;
import de.keksuccino.fancymenu.customization.layer.ScreenCustomizationLayerHandler;
import de.keksuccino.fancymenu.customization.panorama.LocalTexturePanoramaRenderer;
import de.keksuccino.fancymenu.events.screen.RenderScreenEvent;
import de.keksuccino.fancymenu.util.event.acara.EventHandler;
import de.keksuccino.fancymenu.events.screen.RenderedScreenBackgroundEvent;
import de.keksuccino.fancymenu.util.rendering.GuiTextureCoverRenderer;
import de.keksuccino.fancymenu.util.rendering.MenuBackgroundLifecycleController;
import de.keksuccino.fancymenu.util.rendering.RenderingUtils;
import de.keksuccino.fancymenu.util.rendering.ui.pipwindow.PiPWindowHandler;
import de.keksuccino.fancymenu.util.rendering.ui.screen.CustomizableScreen;
import de.keksuccino.fancymenu.util.rendering.ui.widget.NavigatableWidget;
import de.keksuccino.fancymenu.util.resource.RenderableResource;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.renderer.PanoramaRenderer;
import net.minecraft.resources.Identifier;
import org.jetbrains.annotations.NotNull;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import java.util.ArrayList;
import java.util.List;

@Mixin(Screen.class)
public abstract class MixinScreen implements CustomizableScreen {

	@Shadow @Final private List<GuiEventListener> children;

    @Shadow
    public int width;

    @Shadow
    public int height;

    @Unique private static final Identifier DIRT_TEXTURE_FANCYMENU = Identifier.withDefaultNamespace("textures/block/dirt.png");
    @Unique private final List<GuiEventListener> removeOnInitChildrenFancyMenu = new ArrayList<>();
    @Unique private final MenuBackgroundLifecycleController menuBackgroundLifecycleController_FancyMenu = new MenuBackgroundLifecycleController();
    @Unique private boolean nextFocusPath_called_FancyMenu = false;
    @Unique private boolean panoramaRenderedInRenderPass_FancyMenu = false;

    @Inject(method = "renderWithTooltipAndSubtitles", at = @At("HEAD"))
    private void before_renderWithTooltipAndSubtitles_FancyMenu(GuiGraphics graphics, int mouseX, int mouseY, float partial, CallbackInfo info) {
        this.panoramaRenderedInRenderPass_FancyMenu = false;
    }

    @WrapOperation(method = "renderWithTooltipAndSubtitles", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/screens/Screen;render(Lnet/minecraft/client/gui/GuiGraphics;IIF)V"))
    private void wrap_render_in_renderWithTooltipAndSubtitles_FancyMenu(Screen instance, GuiGraphics graphics, int mouseX, int mouseY, float partial, Operation<Void> original) {
        EventHandler.INSTANCE.postEvent(new RenderScreenEvent.Pre(instance, graphics, mouseX, mouseY, partial));
        original.call(instance, graphics, mouseX, mouseY, partial);
        EventHandler.INSTANCE.postEvent(new RenderScreenEvent.Post(instance, graphics, mouseX, mouseY, partial));
    }

    @Inject(method = "renderWithTooltipAndSubtitles", at = @At("RETURN"))
    private void return_renderWithTooltipAndSubtitles_FancyMenu(GuiGraphics graphics, int mouseX, int mouseY, float partial, CallbackInfo info) {
        RenderingUtils.executeAndClearDeferredScreenRenderingTasks(graphics, mouseX, mouseY, partial);
    }

    @Inject(method = "renderBlurredBackground", at = @At("HEAD"), cancellable = true)
    private void head_renderBlurredBackground_FancyMenu(GuiGraphics graphics, CallbackInfo info) {
        if (RenderingUtils.isVanillaMenuBlurringBlocked()) {
            info.cancel();
            return;
        }
        Screen instance = Screen.class.cast(this);
        ScreenCustomizationLayer layer = ScreenCustomizationLayerHandler.getLayerOfScreen(instance);
        if ((layer != null) && ScreenCustomization.isCustomizationEnabledForScreen(instance)) {
            if (!layer.layoutBase.menuBackgrounds.isEmpty() && layer.layoutBase.applyVanillaBackgroundBlur) {
                info.cancel(); // This is to not apply Vanilla blur multiple times in the same render tick
            }
        }
    }

    @Inject(method = "renderPanorama", at = @At("HEAD"), cancellable = true)
    private void before_renderPanorama_FancyMenu(GuiGraphics graphics, float partial, CallbackInfo info) {
        this.panoramaRenderedInRenderPass_FancyMenu = true;
        LocalTexturePanoramaRenderer panorama = GlobalCustomizationHandler.getCustomBackgroundPanorama();
        if (panorama != null) {
            float previousOpacity = panorama.opacity;
            panorama.opacity = 1.0F;
            panorama.render(graphics, 0, 0, partial);
            panorama.opacity = previousOpacity;
            info.cancel();
        }
    }

    @WrapOperation(method = "renderBackground", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/screens/Screen;renderMenuBackground(Lnet/minecraft/client/gui/GuiGraphics;)V"))
    private void wrap_renderMenuBackground_in_renderBackground_FancyMenu(Screen instance, GuiGraphics graphics, Operation<Void> original) {
        this.menuBackgroundLifecycleController_FancyMenu.renderLifecycle(this.width, this.height, (x, y, width, height) -> SeamlessWorldLoadingHandler.renderLoadingBackgroundIfActive(graphics, x, y, width, height, Minecraft.getInstance().screen), (x, y, width, height) -> renderGlobalMenuBackground_FancyMenu(graphics, x, y, width, height), () -> original.call(instance, graphics));
    }

    @Inject(method = "renderMenuBackground(Lnet/minecraft/client/gui/GuiGraphics;)V", at = @At("HEAD"), cancellable = true)
    private void before_renderMenuBackground_FancyMenu(GuiGraphics graphics, CallbackInfo info) {
        if (this.menuBackgroundLifecycleController_FancyMenu.renderDirectOneArgumentCall(this.width, this.height, (x, y, width, height) -> SeamlessWorldLoadingHandler.renderLoadingBackgroundIfActive(graphics, x, y, width, height, Minecraft.getInstance().screen), (x, y, width, height) -> renderGlobalMenuBackground_FancyMenu(graphics, x, y, width, height))) {
            info.cancel();
        }
    }

    @WrapOperation(method = "renderMenuBackground(Lnet/minecraft/client/gui/GuiGraphics;)V", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/screens/Screen;renderMenuBackground(Lnet/minecraft/client/gui/GuiGraphics;IIII)V"))
    private void wrap_renderMenuBackgroundRegion_in_renderMenuBackground_FancyMenu(Screen instance, GuiGraphics graphics, int x, int y, int width, int height, Operation<Void> original) {
        this.menuBackgroundLifecycleController_FancyMenu.renderNestedBoundedCall(() -> original.call(instance, graphics, x, y, width, height));
    }

    @WrapOperation(method = "renderPanorama", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/PanoramaRenderer;render(Lnet/minecraft/client/gui/GuiGraphics;IIZ)V"))
    private void wrap_panorama_rendering_in_renderPanorama_FancyMenu(PanoramaRenderer instance, GuiGraphics graphics, int width, int height, boolean spin, Operation<Void> original) {
        if (PiPWindowHandler.INSTANCE.isScreenRenderActive()) {
            // This forces a normal background texture for PiP window screens
            RenderingUtils.setShaderColor(graphics, 0.5F, 0.5F, 0.5F, 1.0F);
            GlStateManager._enableBlend();
            Screen.renderMenuBackgroundTexture(graphics, DIRT_TEXTURE_FANCYMENU, 0, 0, 0.0F, 0.0F, this.width, this.height);
            GlStateManager._disableBlend();
            RenderingUtils.resetShaderColor(graphics);
        } else {
            original.call(instance, graphics, width, height, spin);
        }
    }

    @Inject(method = "renderMenuBackgroundTexture", at = @At("HEAD"), cancellable = true)
    private static void before_renderMenuBackgroundTexture_FancyMenu(GuiGraphics graphics, Identifier location, int x, int y, float uOffset, float vOffset, int width, int height, CallbackInfo info) {
        Screen currentScreen = Minecraft.getInstance().screen;
        if (MenuBackgroundLifecycleController.isStaticHelperReplacementAllowed() && SeamlessWorldLoadingHandler.renderLoadingBackgroundIfActive(graphics, x, y, width, height, currentScreen)) {
            info.cancel();
        }
    }

		@WrapOperation(method = "renderWithTooltipAndSubtitles", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/screens/Screen;renderBackground(Lnet/minecraft/client/gui/GuiGraphics;IIF)V"))
		private void wrap_renderBackground_in_render_FancyMenu(Screen instance, GuiGraphics graphics, int mouseX, int mouseY, float partial, Operation<Void> original) {
		//Don't fire the event in the TitleScreen and container screens, because it gets handled differently there
		if ((instance instanceof TitleScreen) || (instance instanceof AbstractContainerScreen<?>)) {
			original.call(instance, graphics, mouseX, mouseY, partial);
			return;
		}
		ScreenCustomizationLayer l = ScreenCustomizationLayerHandler.getLayerOfScreen(instance);
		if ((l != null) && ScreenCustomization.isCustomizationEnabledForScreen(instance)) {
			if (!l.layoutBase.menuBackgrounds.isEmpty()) {
					GlStateManager._enableBlend();
				//Render a black background before the custom background gets rendered
				graphics.fill(0, 0, instance.width, instance.height, 0);
				RenderingUtils.resetShaderColor(graphics);
			} else {
				original.call(instance, graphics, mouseX, mouseY, partial);
			}
		} else {
			original.call(instance, graphics, mouseX, mouseY, partial);
		}
		EventHandler.INSTANCE.postEvent(new RenderedScreenBackgroundEvent(instance, graphics, mouseX, mouseY, partial));
	}

		@Inject(method = "keyPressed", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/components/events/AbstractContainerEventHandler;nextFocusPath(Lnet/minecraft/client/gui/navigation/FocusNavigationEvent;)Lnet/minecraft/client/gui/ComponentPath;"))
		private void beforeNextFocusPathInKeyPressedFancyMenu(KeyEvent event, CallbackInfoReturnable<Boolean> info) {
			this.nextFocusPath_called_FancyMenu = true;
		}

		@Inject(method = "keyPressed", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/components/events/AbstractContainerEventHandler;nextFocusPath(Lnet/minecraft/client/gui/navigation/FocusNavigationEvent;)Lnet/minecraft/client/gui/ComponentPath;", shift = At.Shift.AFTER))
		private void afterNextFocusPathInKeyPressedFancyMenu(KeyEvent event, CallbackInfoReturnable<Boolean> info) {
			this.nextFocusPath_called_FancyMenu = false;
		}

	@Inject(method = "setInitialFocus(Lnet/minecraft/client/gui/components/events/GuiEventListener;)V", at = @At("HEAD"))
	private void beforeSetInitialFocusFancyMenu(GuiEventListener $$0, CallbackInfo info) {
		this.nextFocusPath_called_FancyMenu = true;
	}

	@Inject(method = "setInitialFocus(Lnet/minecraft/client/gui/components/events/GuiEventListener;)V", at = @At("RETURN"))
	private void afterSetInitialFocusFancyMenu(GuiEventListener $$0, CallbackInfo info) {
		this.nextFocusPath_called_FancyMenu = false;
	}

	@Inject(method = "setInitialFocus()V", at = @At("HEAD"))
	private void beforeSetInitialFocus_2_FancyMenu(CallbackInfo info) {
		this.nextFocusPath_called_FancyMenu = true;
	}

	@Inject(method = "setInitialFocus()V", at = @At("RETURN"))
	private void afterSetInitialFocus_2_FancyMenu(CallbackInfo info) {
		this.nextFocusPath_called_FancyMenu = false;
	}

	@Inject(method = "children", at = @At("RETURN"), cancellable = true)
	private void atReturnChildrenFancyMenu(CallbackInfoReturnable<List<? extends GuiEventListener>> info) {
		if (this.nextFocusPath_called_FancyMenu) {
			List<GuiEventListener> filtered = new ArrayList<>(this.children);
			filtered.removeIf(guiEventListener -> (guiEventListener instanceof NavigatableWidget n) && (!n.isFocusable() || !n.isNavigatable()));
			info.setReturnValue(filtered);
		}
	}

	@Unique
	@Override
	public @NotNull List<GuiEventListener> removeOnInitChildrenFancyMenu() {
		return this.removeOnInitChildrenFancyMenu;
	}

    @Unique
    private boolean renderGlobalMenuBackground_FancyMenu(@NotNull GuiGraphics graphics, int x, int y, int width, int height) {
        // Vanilla's in-world background is a transparent layer over the world, so the global background must not cover it
        if (InWorldMenuBackgroundTracker.isWorldVisibleBehindMenu(this.panoramaRenderedInRenderPass_FancyMenu, PiPWindowHandler.INSTANCE.isScreenRenderActive())) return false;
        RenderableResource customBackground = GlobalCustomizationHandler.getCustomMenuBackgroundTexture();
        if (customBackground == null) return false;
        if (!GuiTextureCoverRenderer.render(graphics, customBackground, x, y, width, height, GlobalCustomizationHandler.isCustomMenuBackgroundAspectRatioPreserved())) return false;
        RenderingUtils.resetShaderColor(graphics);
        return true;
    }

}

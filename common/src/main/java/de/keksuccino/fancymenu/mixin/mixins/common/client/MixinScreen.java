package de.keksuccino.fancymenu.mixin.mixins.common.client;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.systems.RenderSystem;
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
import de.keksuccino.fancymenu.util.rendering.RenderingUtils;
import de.keksuccino.fancymenu.util.rendering.ui.pipwindow.PiPWindowHandler;
import de.keksuccino.fancymenu.util.rendering.ui.screen.CustomizableScreen;
import de.keksuccino.fancymenu.util.rendering.ui.widget.NavigatableWidget;
import de.keksuccino.fancymenu.util.resource.RenderableResource;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipPositioner;
import net.minecraft.client.renderer.PanoramaRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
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

    @Unique private static final ResourceLocation DIRT_TEXTURE_FANCYMENU = ResourceLocation.withDefaultNamespace("textures/block/dirt.png");
    @Unique private static final ThreadLocal<Integer> MENU_BACKGROUND_REPLACEMENT_DEPTH_FANCYMENU = ThreadLocal.withInitial(() -> 0);
    @Unique private final List<GuiEventListener> removeOnInitChildrenFancyMenu = new ArrayList<>();
    @Unique private boolean nextFocusPath_called_FancyMenu = false;
    @Unique private int menuBackgroundCallWrappedDepth_FancyMenu = 0;
    @Unique private boolean panoramaRenderedInRenderPass_FancyMenu = false;

    @Inject(method = "renderWithTooltip", at = @At("HEAD"))
    private void before_renderWithTooltip_FancyMenu(GuiGraphics graphics, int mouseX, int mouseY, float partial, CallbackInfo info) {
        this.panoramaRenderedInRenderPass_FancyMenu = false;
    }

    @WrapOperation(method = "renderWithTooltip", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/screens/Screen;render(Lnet/minecraft/client/gui/GuiGraphics;IIF)V"))
    private void wrap_render_in_renderWithTooltip_FancyMenu(Screen instance, GuiGraphics graphics, int mouseX, int mouseY, float partial, Operation<Void> original) {
        EventHandler.INSTANCE.postEvent(new RenderScreenEvent.Pre(instance, graphics, mouseX, mouseY, partial));
        original.call(instance, graphics, mouseX, mouseY, partial);
        EventHandler.INSTANCE.postEvent(new RenderScreenEvent.Post(instance, graphics, mouseX, mouseY, partial));
    }

    @WrapOperation(method = "renderWithTooltip", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/GuiGraphics;renderTooltip(Lnet/minecraft/client/gui/Font;Ljava/util/List;Lnet/minecraft/client/gui/screens/inventory/tooltip/ClientTooltipPositioner;II)V"))
    private void wrap_renderTooltip_in_renderWithTooltip_FancyMenu(GuiGraphics instance, Font font, List<FormattedCharSequence> tooltipLines, ClientTooltipPositioner tooltipPositioner, int mouseX, int mouseY, Operation<Void> original) {
        if (PiPWindowHandler.INSTANCE.isAnyWindowOpen()) {
            // Makes tooltips render later when PipWindows are open
            RenderingUtils.postPostRenderTask((graphics, mouseX1, mouseY1, partial) -> {
                instance.renderTooltip(font, tooltipLines, tooltipPositioner, mouseX, mouseY);
            });
            return;
        }
        original.call(instance, font, tooltipLines, tooltipPositioner, mouseX, mouseY);
    }

    @Inject(method = "renderWithTooltip", at = @At("RETURN"))
    private void return_renderWithTooltip_FancyMenu(GuiGraphics graphics, int mouseX, int mouseY, float partial, CallbackInfo info) {
        RenderingUtils.executeAndClearDeferredScreenRenderingTasks(graphics, mouseX, mouseY, partial);
    }

    @Inject(method = "renderBlurredBackground", at = @At("HEAD"), cancellable = true)
    private void head_renderBlurredBackground_FancyMenu(float f, CallbackInfo info) {
        if (RenderingUtils.isVanillaMenuBlurringBlocked()) info.cancel();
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

    @WrapOperation(method = "renderPanorama", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/PanoramaRenderer;render(Lnet/minecraft/client/gui/GuiGraphics;IIFF)V"))
    private void wrap_panorama_rendering_in_renderPanorama_FancyMenu(PanoramaRenderer instance, GuiGraphics graphics, int width, int height, float fade, float partialTick, Operation<Void> original) {
        if (PiPWindowHandler.INSTANCE.isScreenRenderActive()) {
            // This forces a normal background texture for PiP window screens
            graphics.setColor(0.5F, 0.5F, 0.5F, 1.0F);
            RenderSystem.enableBlend();
            Screen.renderMenuBackgroundTexture(graphics, DIRT_TEXTURE_FANCYMENU, 0, 0, 0.0F, 0.0F, this.width, this.height);
            RenderSystem.disableBlend();
            RenderingUtils.resetShaderColor(graphics);
        } else {
            original.call(instance, graphics, width, height, fade, partialTick);
        }
    }

    @WrapOperation(method = "renderBackground", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/screens/Screen;renderMenuBackground(Lnet/minecraft/client/gui/GuiGraphics;)V"))
    private void wrap_renderMenuBackground_in_renderBackground_FancyMenu(Screen instance, GuiGraphics graphics, Operation<Void> original) {
        if (this.renderMenuBackgroundReplacement_FancyMenu(graphics)) return;
        this.menuBackgroundCallWrappedDepth_FancyMenu++;
        int previousReplacementDepth = beginMenuBackgroundReplacement_FancyMenu();
        try {
            original.call(instance, graphics);
        } finally {
            // The virtual call can dispatch to a subclass override or re-enter through a PiP screen render.
            // Always restore both depths so nested renders cannot suppress later background replacements.
            endMenuBackgroundReplacement_FancyMenu(previousReplacementDepth);
            this.menuBackgroundCallWrappedDepth_FancyMenu--;
        }
    }

    @Inject(method = "renderMenuBackground(Lnet/minecraft/client/gui/GuiGraphics;)V", at = @At("HEAD"), cancellable = true)
    private void before_renderMenuBackground_FancyMenu(GuiGraphics graphics, CallbackInfo info) {
        if (this.menuBackgroundCallWrappedDepth_FancyMenu == 0 && this.renderMenuBackgroundReplacement_FancyMenu(graphics)) {
            info.cancel();
        }
    }

    @WrapOperation(method = "renderMenuBackground(Lnet/minecraft/client/gui/GuiGraphics;)V", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/screens/Screen;renderMenuBackground(Lnet/minecraft/client/gui/GuiGraphics;IIII)V"))
    private void wrap_renderMenuBackgroundRegion_in_renderMenuBackground_FancyMenu(Screen instance, GuiGraphics graphics, int x, int y, int width, int height, Operation<Void> original) {
        int previousReplacementDepth = beginMenuBackgroundReplacement_FancyMenu();
        try {
            original.call(instance, graphics, x, y, width, height);
        } finally {
            endMenuBackgroundReplacement_FancyMenu(previousReplacementDepth);
        }
    }

    @Inject(method = "renderMenuBackgroundTexture", at = @At("HEAD"), cancellable = true)
    private static void before_renderMenuBackgroundTexture_FancyMenu(GuiGraphics graphics, ResourceLocation location, int x, int y, float uOffset, float vOffset, int width, int height, CallbackInfo info) {
        Screen currentScreen = Minecraft.getInstance().screen;
        if (MENU_BACKGROUND_REPLACEMENT_DEPTH_FANCYMENU.get() == 0 && SeamlessWorldLoadingHandler.renderLoadingBackgroundIfActive(graphics, x, y, width, height, currentScreen)) {
            info.cancel();
        }
    }

	@WrapOperation(method = "render", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/screens/Screen;renderBackground(Lnet/minecraft/client/gui/GuiGraphics;IIF)V"))
	private void wrap_renderBackground_in_render_FancyMenu(Screen instance, GuiGraphics graphics, int mouseX, int mouseY, float partial, Operation<Void> original) {
		//Don't fire the event in the TitleScreen and container screens, because it gets handled differently there
		if ((instance instanceof TitleScreen) || (instance instanceof AbstractContainerScreen<?>)) {
			original.call(instance, graphics, mouseX, mouseY, partial);
			return;
		}
		ScreenCustomizationLayer l = ScreenCustomizationLayerHandler.getLayerOfScreen(instance);
		if ((l != null) && ScreenCustomization.isCustomizationEnabledForScreen(instance)) {
			if (!l.layoutBase.menuBackgrounds.isEmpty()) {
				RenderSystem.enableBlend();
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
	private void beforeNextFocusPathInKeyPressedFancyMenu(int $$0, int $$1, int $$2, CallbackInfoReturnable<Boolean> info) {
		this.nextFocusPath_called_FancyMenu = true;
	}

	@Inject(method = "keyPressed", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/components/events/AbstractContainerEventHandler;nextFocusPath(Lnet/minecraft/client/gui/navigation/FocusNavigationEvent;)Lnet/minecraft/client/gui/ComponentPath;", shift = At.Shift.AFTER))
	private void afterNextFocusPathInKeyPressedFancyMenu(int $$0, int $$1, int $$2, CallbackInfoReturnable<Boolean> info) {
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
    private boolean renderMenuBackgroundReplacement_FancyMenu(@NotNull GuiGraphics graphics) {
        if (SeamlessWorldLoadingHandler.renderLoadingBackgroundIfActive(graphics, 0, 0, this.width, this.height, Minecraft.getInstance().screen)) return true;
        // Vanilla's in-world background is a transparent layer over the world, so the global background must not cover it
        if (InWorldMenuBackgroundTracker.isWorldVisibleBehindMenu(this.panoramaRenderedInRenderPass_FancyMenu, PiPWindowHandler.INSTANCE.isScreenRenderActive())) return false;
        RenderableResource customBackground = GlobalCustomizationHandler.getCustomMenuBackgroundTexture();
        if (customBackground == null) return false;
        RenderSystem.enableBlend();
        try {
            if (!GuiTextureCoverRenderer.render(graphics, customBackground, 0, 0, this.width, this.height, GlobalCustomizationHandler.isCustomMenuBackgroundAspectRatioPreserved())) return false;
            RenderingUtils.resetShaderColor(graphics);
            return true;
        } finally {
            RenderSystem.disableBlend();
        }
    }

    @Unique
    private static int beginMenuBackgroundReplacement_FancyMenu() {
        int previousDepth = MENU_BACKGROUND_REPLACEMENT_DEPTH_FANCYMENU.get();
        MENU_BACKGROUND_REPLACEMENT_DEPTH_FANCYMENU.set(previousDepth + 1);
        return previousDepth;
    }

    @Unique
    private static void endMenuBackgroundReplacement_FancyMenu(int previousDepth) {
        if (previousDepth == 0) {
            MENU_BACKGROUND_REPLACEMENT_DEPTH_FANCYMENU.remove();
        } else {
            MENU_BACKGROUND_REPLACEMENT_DEPTH_FANCYMENU.set(previousDepth);
        }
    }

}

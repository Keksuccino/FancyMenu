package de.keksuccino.fancymenu.mixin.mixins.common.client;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import de.keksuccino.fancymenu.customization.ScreenCustomization;
import de.keksuccino.fancymenu.customization.gameintro.GameIntroHandler;
import de.keksuccino.fancymenu.customization.layer.ScreenCustomizationLayer;
import de.keksuccino.fancymenu.customization.layer.ScreenCustomizationLayerHandler;
import de.keksuccino.fancymenu.events.screen.InitOrResizeScreenCompletedEvent;
import de.keksuccino.fancymenu.events.screen.InitOrResizeScreenEvent;
import de.keksuccino.fancymenu.events.screen.InitOrResizeScreenStartingEvent;
import de.keksuccino.fancymenu.util.event.acara.EventHandler;
import de.keksuccino.fancymenu.events.screen.RenderScreenEvent;
import de.keksuccino.fancymenu.util.ScreenUtils;
import de.keksuccino.fancymenu.util.rendering.RenderingUtils;
import de.keksuccino.fancymenu.util.rendering.ui.screen.scrollnormalizer.ScrollScreenNormalizer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.LoadingOverlay;
import net.minecraft.client.gui.screens.Screen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import java.util.Objects;

@Mixin(LoadingOverlay.class)
public abstract class MixinLoadingOverlay {

    @Inject(method = "extractRenderState", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/screens/Screen;extractRenderStateWithTooltipAndSubtitles(Lnet/minecraft/client/gui/GuiGraphicsExtractor;)V"))
    private void before_extractRenderState_FancyMenu(GuiGraphicsExtractor graphics, CallbackInfo info) {
        this.fireRenderScreenPre_FancyMenu(graphics);
    }

    @Inject(method = "extractRenderState", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/screens/Screen;extractRenderStateWithTooltipAndSubtitles(Lnet/minecraft/client/gui/GuiGraphicsExtractor;)V", shift = At.Shift.AFTER))
    private void after_extractRenderState_FancyMenu(GuiGraphicsExtractor graphics, CallbackInfo info) {
        this.fireRenderScreenPost_FancyMenu(graphics);
    }

    // While the overlay fades out, Vanilla extracts the screen in a lambda given to this call, so the render events get fired in there
    @WrapOperation(method = "extractRenderState", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;extractWithoutMouse(Ljava/lang/Runnable;)V"))
    private void wrap_extractWithoutMouse_in_extractRenderState_FancyMenu(GuiGraphicsExtractor graphics, Runnable extraction, Operation<Void> original) {
        original.call(graphics, (Runnable) () -> {
            this.fireRenderScreenPre_FancyMenu(graphics);
            extraction.run();
            this.fireRenderScreenPost_FancyMenu(graphics);
        });
    }

    @WrapOperation(method = "tick", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/screens/Screen;init(II)V"))
    private void wrap_init_FancyMenu(Screen instance, int width, int height, Operation<Void> original) {
        Minecraft mc = Minecraft.getInstance();

        if (GameIntroHandler.tryStartIntro(instance)) return;

        ScreenCustomization.setIsNewMenu(true);

        ScreenCustomizationLayer layer = ScreenCustomizationLayerHandler.getLayerOfScreen(instance);
        if (layer != null) layer.resetLayer();

        // Fire Pre Screen Init events, because they normally don't get fired in the loading overlay
        RenderingUtils.resetGuiScale();
        EventHandler.INSTANCE.postEvent(new InitOrResizeScreenStartingEvent(Objects.requireNonNull(instance), InitOrResizeScreenEvent.InitializationPhase.INIT));
        EventHandler.INSTANCE.postEvent(new InitOrResizeScreenEvent.Pre(Objects.requireNonNull(instance), InitOrResizeScreenEvent.InitializationPhase.INIT));

        // Use window.getGuiScaledWidth/Height here to respect GUI scale modifications made in Init.Pre events
        original.call(instance, mc.getWindow().getGuiScaledWidth(), mc.getWindow().getGuiScaledHeight());

        ScrollScreenNormalizer.normalizeScrollableScreen(instance);

        // Fire Post Screen Init events, because they normally don't get fired in the loading overlay
        EventHandler.INSTANCE.postEvent(new InitOrResizeScreenEvent.Post(Objects.requireNonNull(instance), InitOrResizeScreenEvent.InitializationPhase.INIT));
        EventHandler.INSTANCE.postEvent(new InitOrResizeScreenCompletedEvent(Objects.requireNonNull(instance), InitOrResizeScreenEvent.InitializationPhase.INIT));
    }

    @Unique
    private void fireRenderScreenPre_FancyMenu(GuiGraphicsExtractor graphics) {
        // Fire RenderPre event for current screen in loading overlay
        if (ScreenUtils.getScreen() != null) {
            int mouseX = graphics.mouseX();
            int mouseY = graphics.mouseY();
            float partial = graphics.partialTicks();
            RenderingUtils.executeAllPreRenderTasks(graphics, mouseX, mouseY, partial);
            EventHandler.INSTANCE.postEvent(new RenderScreenEvent.Pre(ScreenUtils.getScreen(), graphics, mouseX, mouseY, partial));
        }
    }

    @Unique
    private void fireRenderScreenPost_FancyMenu(GuiGraphicsExtractor graphics) {
        // Fire RenderPost event for current screen in loading overlay
        if (ScreenUtils.getScreen() != null) {
            int mouseX = graphics.mouseX();
            int mouseY = graphics.mouseY();
            float partial = graphics.partialTicks();
            EventHandler.INSTANCE.postEvent(new RenderScreenEvent.Post(ScreenUtils.getScreen(), graphics, mouseX, mouseY, partial));
            RenderingUtils.executeAllPostRenderTasks(graphics, mouseX, mouseY, partial);
        }
    }

}

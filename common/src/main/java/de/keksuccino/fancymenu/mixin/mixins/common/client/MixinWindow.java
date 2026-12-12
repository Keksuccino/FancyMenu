package de.keksuccino.fancymenu.mixin.mixins.common.client;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.platform.Window;
import de.keksuccino.fancymenu.util.ScreenUtils;
import de.keksuccino.fancymenu.util.input.InputUtils;
import de.keksuccino.fancymenu.util.rendering.ui.screen.ScreenOverlayHandler;
import de.keksuccino.fancymenu.util.window.FancyWindow;
import de.keksuccino.fancymenu.util.window.LoadingOverlayResizeTaskGate;
import de.keksuccino.fancymenu.util.window.OffscreenTestClient;
import net.minecraft.client.gui.screens.LoadingOverlay;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Window.class)
public abstract class MixinWindow implements FancyWindow {

    @Unique private double preciseScale_FancyMenu = -1;

    @Shadow
    public abstract int getGuiScale();

    @Inject(method = "setGuiScale", at = @At("HEAD"))
    private void void_before_setGuiScale_FancyMenu(int scale, CallbackInfo info) {
        // Reset precise scale when setting scale via Vanilla method
        this.preciseScale_FancyMenu = -1;
    }

    /** @reason Clear cached modifier and captured overlay input when focus is lost because SDL may not deliver matching release events while unfocused. */
    @Inject(method = "onFocus", at = @At("HEAD"))
    private void before_onFocus_FancyMenu(boolean focused, CallbackInfo info) {
        if (!focused) {
            InputUtils.resetActiveModifiers();
            ScreenOverlayHandler.INSTANCE.cancelMouseCaptures();
        }
    }

    // The new framebuffer size of the switch can arrive frames after the switch, see LoadingOverlayResizeTaskGate
    @Inject(method = "updateFullscreenIfChanged", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/platform/Window;setMode()V"))
    private void before_setMode_in_updateFullscreenIfChanged_FancyMenu(CallbackInfo info) {
        Window self = (Window)(Object)this;
        LoadingOverlayResizeTaskGate.INSTANCE.onFullscreenSwitch(ScreenUtils.getOverlay() instanceof LoadingOverlay, self.getWidth(), self.getHeight());
    }

    // Dev-only off-screen test client mode (see OffscreenTestClient and TESTING_GUIDELINES.md)

    /**
     * @reason Keeps the game window hidden in the off-screen test client mode.
     * Minecraft creates the window hidden and shows it here once the game is set up. The rest of the method still runs,
     * because it syncs the window state and reads the framebuffer size, which also work for hidden windows.
     */
    @WrapOperation(method = "show", at = @At(value = "INVOKE", target = "Lorg/lwjgl/sdl/SDLVideo;SDL_ShowWindow(J)Z", remap = false))
    private boolean wrap_SDL_ShowWindow_FancyMenu(long window, Operation<Boolean> original) {
        if (OffscreenTestClient.isEnabled()) return true;
        return original.call(window);
    }

    /** @reason Keeps off-screen test clients windowed, because SDL shows fullscreen windows. */
    // Targets every constructor that reads the fullscreen option
    @ModifyExpressionValue(method = "<init>*", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/platform/DisplayData;isFullscreen()Z"))
    private boolean modify_isFullscreen_FancyMenu(boolean fullscreen) {
        return fullscreen && !OffscreenTestClient.isEnabled();
    }

    /** @reason Keeps off-screen test clients windowed, because SDL shows fullscreen windows. */
    @Inject(method = "setFullscreen", at = @At("HEAD"), cancellable = true)
    private void cancel_setFullscreen_FancyMenu(boolean fullscreen, CallbackInfo info) {
        if (fullscreen && OffscreenTestClient.isEnabled()) info.cancel();
    }

    @Unique
    @Override
    public double getPreciseGuiScale_FancyMenu() {
        if (this.preciseScale_FancyMenu <= 0) return this.getGuiScale();
        return this.preciseScale_FancyMenu;
    }

    @Unique
    @Override
    public void setPreciseGuiScale_FancyMenu(double scale) {
        this.preciseScale_FancyMenu = scale;
    }

}

package de.keksuccino.fancymenu.mixin.mixins.neoforge.client;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import de.keksuccino.fancymenu.util.window.OffscreenTestClient;
import net.neoforged.neoforge.client.loading.earlydisplay.EarlyWindowHandoff;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(EarlyWindowHandoff.class)
public class MixinEarlyWindowHandoff {

    /**
     * @reason Keeps the game window hidden in the dev-only off-screen test client mode (see OffscreenTestClient).
     * NeoForge creates the game window hidden and shows it once the early loading screen handed over to Minecraft, with or without an early loading screen.
     */
    @WrapOperation(method = "completeWindowHandoff", at = @At(value = "INVOKE", target = "Lorg/lwjgl/sdl/SDLVideo;SDL_ShowWindow(J)Z", remap = false))
    private static boolean wrap_SDL_ShowWindow_FancyMenu(long window, Operation<Boolean> original) {
        if (OffscreenTestClient.isEnabled()) return true;
        return original.call(window);
    }

}

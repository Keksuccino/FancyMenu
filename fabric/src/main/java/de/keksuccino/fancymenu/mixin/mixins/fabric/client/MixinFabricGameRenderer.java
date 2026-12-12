package de.keksuccino.fancymenu.mixin.mixins.fabric.client;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import de.keksuccino.fancymenu.events.screen.AfterScreenRenderingEvent;
import de.keksuccino.fancymenu.util.event.acara.EventHandler;
import de.keksuccino.fancymenu.util.rendering.RenderingUtils;
import de.keksuccino.fancymenu.util.rendering.ui.screen.ScreenOverlayHandler;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(Gui.class)
public class MixinFabricGameRenderer {

    @WrapOperation(method = "extractRenderState", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/screens/Screen;extractRenderStateWithTooltipAndSubtitles(Lnet/minecraft/client/gui/GuiGraphicsExtractor;)V"))
    private void wrapRenderScreenFancyMenu(Screen instance, GuiGraphicsExtractor graphics, Operation<Void> original) {
        int mouseX = graphics.mouseX();
        int mouseY = graphics.mouseY();
        float partial = graphics.partialTicks();
        RenderingUtils.executeAllPreRenderTasks(graphics, mouseX, mouseY, partial);
        original.call(instance, graphics);
        EventHandler.INSTANCE.postEvent(new AfterScreenRenderingEvent(instance, graphics, mouseX, mouseY, partial));
        ScreenOverlayHandler.INSTANCE.renderAll(graphics, mouseX, mouseY, partial);
        RenderingUtils.executeAllPostRenderTasks(graphics, mouseX, mouseY, partial);
    }

}

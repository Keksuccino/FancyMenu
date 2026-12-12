package de.keksuccino.fancymenu.mixin.mixins.common.client;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import de.keksuccino.fancymenu.util.rendering.ui.widget.UniqueWidget;
import net.minecraft.client.gui.components.ImageButton;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.inventory.AbstractRecipeBookScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(AbstractRecipeBookScreen.class)
public class MixinInventoryScreen {

    // The recipe book button is the only widget initButton adds, and its class is private, so it gets identified when it gets added
    @WrapOperation(method = "initButton", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/screens/inventory/AbstractRecipeBookScreen;addRenderableWidget(Lnet/minecraft/client/gui/components/events/GuiEventListener;)Lnet/minecraft/client/gui/components/events/GuiEventListener;"))
    private GuiEventListener wrap_addRenderableWidget_in_initButton_FancyMenu(AbstractRecipeBookScreen<?> instance, GuiEventListener widget, Operation<GuiEventListener> original) {
        GuiEventListener added = original.call(instance, widget);
        if ((((Object)this) instanceof InventoryScreen) && (added instanceof ImageButton) && (added instanceof UniqueWidget w)) {
            w.setWidgetIdentifierFancyMenu("inventory_screen_book_button");
        }
        return added;
    }

}

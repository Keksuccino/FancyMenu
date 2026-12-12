package de.keksuccino.fancymenu.mixin.mixins.common.client;

import net.minecraft.client.gui.components.inventory.SlotWidget;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;
import javax.annotation.Nullable;

@Mixin(AbstractContainerScreen.class)
public interface IMixinAbstractContainerScreen {

    @Invoker("getHoveredSlot")
    @Nullable SlotWidget invoke_getHoveredSlot_FancyMenu();

}

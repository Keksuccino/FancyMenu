package de.keksuccino.fancymenu.mixin.mixins.common.client;

import net.minecraft.client.MouseHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(MouseHandler.class)
public interface IMixinMouseHandler {

    @Accessor("xpos") double get_xpos_FancyMenu();

    @Accessor("ypos") double get_ypos_FancyMenu();

}

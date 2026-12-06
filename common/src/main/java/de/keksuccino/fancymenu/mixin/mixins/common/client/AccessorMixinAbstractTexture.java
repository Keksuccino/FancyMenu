package de.keksuccino.fancymenu.mixin.mixins.common.client;

import com.mojang.renderpearl.api.textures.GpuTextureView;
import net.minecraft.client.renderer.texture.AbstractTexture;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(AbstractTexture.class)
public interface AccessorMixinAbstractTexture {

    /**
     * Reads the view without the null check of {@link AbstractTexture#getTextureView()}, so it is NULL while the texture got no GPU texture yet.
     */
    @Accessor("textureView") GpuTextureView get_textureView_FancyMenu();

}

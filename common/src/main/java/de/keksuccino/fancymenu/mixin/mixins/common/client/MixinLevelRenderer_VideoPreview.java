package de.keksuccino.fancymenu.mixin.mixins.common.client;

import com.mojang.blaze3d.vertex.PoseStack;
import de.keksuccino.fancymenu.util.video.preview.VideoPreviewWorld;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Only gets applied while the dev-only video preview runs, see {@link de.keksuccino.fancymenu.mixin.FMMixinPlugin} and TESTING_GUIDELINES.md.
 */
@Mixin(LevelRenderer.class)
public class MixinLevelRenderer_VideoPreview {

    /** @reason Shows the video of the preview in its test world. */
    @Inject(method = "submitBlockEntities", at = @At("RETURN"))
    private void after_submitBlockEntities_FancyMenu(PoseStack poseStack, LevelRenderState levelRenderState, SubmitNodeCollector submitNodeCollector, CallbackInfo info) {
        VideoPreviewWorld.submitVideo(poseStack, levelRenderState.cameraRenderState.pos, submitNodeCollector);
    }

}

package de.keksuccino.fancymenu.mixin;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;
import java.util.List;
import java.util.Set;

public class FMMixinPlugin implements IMixinConfigPlugin {

    private static final Logger LOGGER = LogManager.getLogger();

    @Override
    public void onLoad(String mixinPackage) {
    }

    @Override
    public String getRefMapperConfig() {
        return null;
    }

    @Override
    public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
        if (isWatermediaVulkanMixin(mixinClassName)) {
            return isKonkreteLoaded() && isWatermediaLoaded();
        }
        if (mixinClassName.endsWith("MixinLevelRenderer_VideoPreview")) {
            // Only for the dev-only video preview (see TESTING_GUIDELINES.md)
            return isKonkreteLoaded() && (System.getenv("FANCYMENU_VIDEO_PREVIEW") != null);
        }
        return isKonkreteLoaded();
    }

    @Override
    public void acceptTargets(Set<String> myTargets, Set<String> otherTargets) {
    }

    @Override
    public List<String> getMixins() {
        return null;
    }

    @Override
    public void preApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {

    }

    @Override
    public void postApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {

    }

    private static boolean isKonkreteLoaded() {
        try {
            Class.forName("de.keksuccino.konkrete.Konkrete", false, FMMixinPlugin.class.getClassLoader());
            return true;
        } catch (Exception ignore) {}
        return false;
    }

    private static boolean isWatermediaLoaded() {
        return FMMixinPlugin.class.getClassLoader().getResource("org/watermedia/api/player/PlayerAPI.class") != null;
    }

    private static boolean isWatermediaVulkanMixin(String mixinClassName) {
        return mixinClassName.endsWith("MixinVulkanCommandEncoder")
                || mixinClassName.endsWith("MixinVulkanDevice")
                || mixinClassName.endsWith("MixinVulkanGpuSurface")
                || mixinClassName.endsWith("MixinVulkanQueue")
                || mixinClassName.endsWith("MixinVulkanQueueSubmission")
                || mixinClassName.endsWith("MixinVulkanRenderPass");
    }

}

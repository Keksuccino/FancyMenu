package de.keksuccino.fancymenu.util.video.preview;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import de.keksuccino.fancymenu.util.ScreenUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.DataPackConfig;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.Vec3;
import org.apache.commons.io.FileUtils;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.io.File;
import java.util.Locale;

/**
 * A flat test world in which the video of the preview stands on the ground like a canvas, in front of a stone wall. A pillar and a pane of red glass cover small parts of it, so
 * screenshots show if the depth is right. The world gets deleted when the game stops.
 */
public final class VideoPreviewWorld {

    private static final String WORLD_NAME = "fancymenu_video_preview";
    /** Time for building the scene, moving the camera and compiling the chunks. */
    private static final int BUILD_TICKS = 60;

    // The video is centered at the height of the player's eyes and faces north. The ground of flat worlds is at -60
    private static final double CENTER_X = 0.5D;
    private static final double CENTER_Y = -58.38D;
    private static final double CENTER_Z = 0.5D;
    private static final double HEIGHT = 3.0D;

    /** The world that shows a video right now. Only used by the render thread. */
    @Nullable
    private static VideoPreviewWorld active;

    private final VideoPreview preview;
    private int ticksInWorld = 0;

    VideoPreviewWorld(@NotNull VideoPreview preview) {
        this.preview = preview;
    }

    void create(@NotNull Minecraft minecraft) {
        File folder = minecraft.getLevelSource().getBaseDir().resolve(WORLD_NAME).toFile();
        // A run that got killed leaves its world behind
        FileUtils.deleteQuietly(folder);
        Runtime.getRuntime().addShutdownHook(new Thread(() -> FileUtils.deleteQuietly(folder), "FancyMenu Preview World Remover"));
        // The hidden window can lose the focus at any time, which would pause the world
        minecraft.options.pauseOnLostFocus = false;
        LevelSettings settings = new LevelSettings(WORLD_NAME, GameType.CREATIVE, false, Difficulty.PEACEFUL, true, new GameRules(), DataPackConfig.DEFAULT);
        RegistryAccess registries = RegistryAccess.builtinCopy().freeze();
        minecraft.createWorldOpenFlows().createFreshLevel(WORLD_NAME, settings, registries, registries.registryOrThrow(Registry.WORLD_PRESET_REGISTRY).getHolderOrThrow(WorldPresets.FLAT).value().createWorldGenSettings(1L, false, false));
    }

    /**
     * Has to get called every tick until it returns true.
     */
    boolean prepare(@NotNull Minecraft minecraft) {
        if ((minecraft.level == null) || (minecraft.player == null) || (ScreenUtils.getScreen() != null)) return false;
        if (this.ticksInWorld++ == 0) {
            minecraft.options.hideGui = true;
            runCommand(minecraft, "fill -5 -60 3 5 -56 3 minecraft:stone");
            runCommand(minecraft, "fill 2 -60 -1 2 -59 -1 minecraft:quartz_block");
            runCommand(minecraft, "setblock -2 -60 -1 minecraft:red_stained_glass");
            this.setTime(minecraft, "day");
            this.moveCamera(minecraft, "near");
        }
        if (this.ticksInWorld < BUILD_TICKS) return false;
        active = this;
        return true;
    }

    void moveCamera(@NotNull Minecraft minecraft, @NotNull String position) {
        switch (position) {
            case "near" -> moveCamera(minecraft, 0.0D, 2.8D);
            case "far" -> moveCamera(minecraft, 0.0D, 30.0D);
            case "angle" -> moveCamera(minecraft, -60.0D, 4.5D);
            default -> throw new IllegalArgumentException(position);
        }
    }

    /**
     * Puts the player on a circle around the middle of the video and lets them look at it. At 0 degrees, they stand right in front of it.
     */
    private static void moveCamera(@NotNull Minecraft minecraft, double degrees, double distance) {
        double angle = Math.toRadians(degrees);
        runCommand(minecraft, String.format(Locale.ROOT, "tp @a %.3f -60 %.3f %.1f 0", CENTER_X + (Math.sin(angle) * distance), CENTER_Z - (Math.cos(angle) * distance), degrees));
    }

    void setTime(@NotNull Minecraft minecraft, @NotNull String time) {
        runCommand(minecraft, "time set " + (time.equals("night") ? "midnight" : "noon"));
    }

    private static void runCommand(@NotNull Minecraft minecraft, @NotNull String command) {
        IntegratedServer server = minecraft.getSingleplayerServer();
        server.execute(() -> server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), command));
    }

    /**
     * Draws the video if there is a world that shows one. Has to get called where the game draws the entities of the world.
     */
    public static void renderVideo(@NotNull PoseStack poseStack, @NotNull Vec3 camera) {
        VideoPreviewWorld world = active;
        if (world == null) return;
        float halfHeight = (float)(HEIGHT / 2.0D);
        float halfWidth = halfHeight * world.preview.getAspectRatio().getInputWidth() / world.preview.getAspectRatio().getInputHeight();
        MultiBufferSource.BufferSource buffers = Minecraft.getInstance().renderBuffers().bufferSource();
        RenderType renderType = RenderType.entityCutoutNoCull(world.preview.getTextureForFrame());
        VertexConsumer consumer = buffers.getBuffer(renderType);
        poseStack.pushPose();
        poseStack.translate(CENTER_X - camera.x, CENTER_Y - camera.y, CENTER_Z - camera.z);
        PoseStack.Pose pose = poseStack.last();
        // Seen from the north, the left side of the video is in the east
        addVertex(consumer, pose, halfWidth, halfHeight, 0.0F, 0.0F);
        addVertex(consumer, pose, halfWidth, -halfHeight, 0.0F, 1.0F);
        addVertex(consumer, pose, -halfWidth, -halfHeight, 1.0F, 1.0F);
        addVertex(consumer, pose, -halfWidth, halfHeight, 1.0F, 0.0F);
        poseStack.popPose();
        buffers.endBatch(renderType);
    }

    private static void addVertex(@NotNull VertexConsumer consumer, @NotNull PoseStack.Pose pose, float x, float y, float u, float v) {
        consumer.vertex(pose.pose(), x, y, 0.0F).color(-1).uv(u, v).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(LightTexture.FULL_BRIGHT).normal(pose.normal(), 0.0F, 0.0F, -1.0F).endVertex();
    }

}

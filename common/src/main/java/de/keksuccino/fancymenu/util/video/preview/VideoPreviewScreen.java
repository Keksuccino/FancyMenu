package de.keksuccino.fancymenu.util.video.preview;

import com.mojang.blaze3d.vertex.PoseStack;
import de.keksuccino.fancymenu.util.rendering.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.NotNull;

/**
 * Shows the video of the preview as large as possible, with a line of text below it. If the video can't get played, it shows the reason instead.
 */
final class VideoPreviewScreen extends Screen {

    private static final int TEXT_HEIGHT = 20;

    private final VideoPreview preview;
    private final int backgroundColor;

    VideoPreviewScreen(@NotNull VideoPreview preview, @NotNull String backgroundColor) {
        super(Component.literal("Video Preview"));
        this.preview = preview;
        this.backgroundColor = 0xFF000000 | Integer.parseInt(backgroundColor.substring(1), 16);
    }

    @Override
    public void render(@NotNull PoseStack pose, int mouseX, int mouseY, float partial) {
        GuiGraphics graphics = GuiGraphics.currentGraphics();
        graphics.fill(0, 0, this.width, this.height, this.backgroundColor);
        int areaHeight = this.height - TEXT_HEIGHT;
        int[] size = this.preview.getAspectRatio().getAspectRatioSizeByMaximumSize(this.width, areaHeight);
        int x = (this.width - size[0]) / 2;
        int y = (areaHeight - size[1]) / 2;
        graphics.blit(this.preview.getTextureForFrame(), x, y, 0.0F, 0.0F, size[0], size[1], size[0], size[1]);
        graphics.drawString(this.font, this.preview.describePosition(), 6, areaHeight + 6, 0xFFFFFFFF);
        Component problem = this.preview.getProblem();
        if (problem != null) graphics.drawWordWrap(this.font, problem, this.width / 4, areaHeight / 2, this.width / 2, 0xFFFFFFFF);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public boolean shouldCloseOnEsc() {
        return false;
    }

}

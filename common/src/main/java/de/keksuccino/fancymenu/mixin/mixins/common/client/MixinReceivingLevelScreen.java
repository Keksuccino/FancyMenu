package de.keksuccino.fancymenu.mixin.mixins.common.client;

import com.llamalad7.mixinextras.injector.WrapWithCondition;
import com.mojang.blaze3d.vertex.PoseStack;
import de.keksuccino.fancymenu.customization.ScreenCustomization;
import de.keksuccino.fancymenu.util.rendering.ui.screen.WidgetifiedScreen;
import de.keksuccino.fancymenu.util.rendering.ui.widget.TextWidget;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.screens.ReceivingLevelScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

@WidgetifiedScreen
@Mixin(ReceivingLevelScreen.class)
public class MixinReceivingLevelScreen extends Screen {

    @Unique private static final Component DOWNLOADING_TERRAIN_TEXT_FANCYMENU = Component.translatable("multiplayer.downloadingTerrain");
    /** The text widget of the latest init, or NULL while Vanilla draws the text. */
    @Unique @Nullable private TextWidget downloadingTerrainText_FancyMenu;

    protected MixinReceivingLevelScreen(Component $$0) {
        super($$0);
    }

    @Override
    protected void init() {
        this.downloadingTerrainText_FancyMenu = ScreenCustomization.isCustomizationEnabledForScreen(this) ? this.createDownloadingTerrainTextWidget_FancyMenu() : null;
    }

    @WrapWithCondition(method = "render", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/screens/ReceivingLevelScreen;drawCenteredString(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/gui/Font;Lnet/minecraft/network/chat/Component;III)V"))
    private boolean wrapDrawCenteredStringInRenderFancyMenu(PoseStack poseStack, Font $$0, Component $$1, int $$2, int $$3, int $$4) {
        // Decides by the widget of the latest init, not by the customization state, which can change before the next init and would draw the text twice or not at all
        return this.downloadingTerrainText_FancyMenu == null;
    }

    @Unique
    private TextWidget createDownloadingTerrainTextWidget_FancyMenu() {
        TextWidget widget = TextWidget.of(DOWNLOADING_TERRAIN_TEXT_FANCYMENU, 0, (this.height / 2) - 50, 200);
        widget.centerWidget(this);
        widget.setTextAlignment(TextWidget.TextAlignment.CENTER);
        widget.setWidgetIdentifierFancyMenu("downloading_terrain");
        return this.addRenderableWidget(widget);
    }

}

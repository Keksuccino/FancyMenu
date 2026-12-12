package de.keksuccino.fancymenu.util.rendering;

/**
 * Holds the mouse position override of a {@link net.minecraft.client.gui.GuiGraphicsExtractor}.<br>
 * {@code MixinGuiGraphicsExtractor} implements it. Use {@link GuiMouse} instead of calling it directly.
 */
public interface GuiMouseOverrideHolder {

    boolean isMouseOverridden_FancyMenu();

    int getOverriddenMouseX_FancyMenu();

    int getOverriddenMouseY_FancyMenu();

    void setMouseOverride_FancyMenu(boolean overridden, int mouseX, int mouseY);

}

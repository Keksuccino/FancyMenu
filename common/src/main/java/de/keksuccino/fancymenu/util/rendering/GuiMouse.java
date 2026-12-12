package de.keksuccino.fancymenu.util.rendering;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Renderable;
import org.jetbrains.annotations.NotNull;

/**
 * Lets FancyMenu render vanilla components with a mouse position of its own.<br>
 * Widgets and screens read the mouse position from {@link GuiGraphicsExtractor#mouseX()} and {@link GuiGraphicsExtractor#mouseY()}
 * instead of getting it as arguments. FancyMenu renders some of them in a coordinate space of its own, like the body screens of PiP windows,
 * which get the mouse position relative to the window body, so it overrides what these methods return while such components render.<br><br>
 *
 * A mouse position that {@link GuiGraphicsExtractor#extractWithoutMouse(Runnable)} suppressed stays suppressed ({@code -1}).
 */
public final class GuiMouse {

    private GuiMouse() {
    }

    /**
     * Runs the extraction while {@link GuiGraphicsExtractor#mouseX()} and {@link GuiGraphicsExtractor#mouseY()} of the graphics
     * return the given position. The previous position gets restored afterwards, so calls can be nested.
     */
    public static void extractWithMouse(@NotNull GuiGraphicsExtractor graphics, int mouseX, int mouseY, @NotNull Runnable extraction) {
        GuiMouseOverrideHolder holder = (GuiMouseOverrideHolder) graphics;
        boolean wasOverridden = holder.isMouseOverridden_FancyMenu();
        int previousX = holder.getOverriddenMouseX_FancyMenu();
        int previousY = holder.getOverriddenMouseY_FancyMenu();
        holder.setMouseOverride_FancyMenu(true, mouseX, mouseY);
        try {
            extraction.run();
        } finally {
            holder.setMouseOverride_FancyMenu(wasOverridden, previousX, previousY);
        }
    }

    /**
     * Renders the renderable while {@link GuiGraphicsExtractor#mouseX()} and {@link GuiGraphicsExtractor#mouseY()} of the graphics
     * return the given position, like {@link #extractWithMouse(GuiGraphicsExtractor, int, int, Runnable)}, without allocating a lambda.
     */
    public static void extractRenderState(@NotNull GuiGraphicsExtractor graphics, @NotNull Renderable renderable, int mouseX, int mouseY) {
        GuiMouseOverrideHolder holder = (GuiMouseOverrideHolder) graphics;
        boolean wasOverridden = holder.isMouseOverridden_FancyMenu();
        int previousX = holder.getOverriddenMouseX_FancyMenu();
        int previousY = holder.getOverriddenMouseY_FancyMenu();
        holder.setMouseOverride_FancyMenu(true, mouseX, mouseY);
        try {
            renderable.extractRenderState(graphics);
        } finally {
            holder.setMouseOverride_FancyMenu(wasOverridden, previousX, previousY);
        }
    }

}

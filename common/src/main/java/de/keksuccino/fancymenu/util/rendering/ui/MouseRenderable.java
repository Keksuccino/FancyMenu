package de.keksuccino.fancymenu.util.rendering.ui;

import de.keksuccino.fancymenu.util.rendering.GuiMouse;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Renderable;
import org.jetbrains.annotations.NotNull;

/**
 * A {@link Renderable} that gets the mouse position and partial tick as arguments, so it can get rendered with a mouse position of its own,
 * like elements, menu backgrounds, decoration overlays and the entries of context menus and menu bars, which often work in a coordinate space of their own.<br>
 * Minecraft calls {@link #extractRenderState(GuiGraphicsExtractor)}, which passes the mouse position and partial tick of the graphics.<br><br>
 *
 * Vanilla components read the mouse position from the graphics instead, so render them through
 * {@link GuiMouse#extractRenderState(GuiGraphicsExtractor, Renderable, int, int)} (or {@link GuiMouse#extractWithMouse(GuiGraphicsExtractor, int, int, Runnable)})
 * when they should see a mouse position that got passed here.
 */
@FunctionalInterface
public interface MouseRenderable extends Renderable {

    void extractRenderState(@NotNull GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partial);

    @Override
    default void extractRenderState(@NotNull GuiGraphicsExtractor graphics) {
        this.extractRenderState(graphics, graphics.mouseX(), graphics.mouseY(), graphics.partialTicks());
    }

}

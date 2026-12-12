package de.keksuccino.fancymenu.util.rendering.ui.scroll.v2.scrollbar;

import com.mojang.blaze3d.platform.InputConstants;
import de.keksuccino.fancymenu.util.rendering.DrawableColor;
import de.keksuccino.fancymenu.util.rendering.ui.MouseRenderable;
import de.keksuccino.fancymenu.util.rendering.ui.UIBase;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.narration.NarratableEntry;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.narration.NarrationTrigger;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.resources.Identifier;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.NotNull;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Supplier;

@SuppressWarnings("unused")
public class ScrollBar extends UIBase implements GuiEventListener, MouseRenderable, NarratableEntry {

    private static final Logger LOGGER = LogManager.getLogger();

    protected final ScrollBarDirection direction;
    public float grabberWidth;
    public float grabberHeight;
    public float scrollAreaStartX;
    public float scrollAreaStartY;
    public float scrollAreaEndX;
    public float scrollAreaEndY;
    public Supplier<DrawableColor> idleBarColor;
    public Supplier<DrawableColor> hoverBarColor;
    public Identifier idleBarTexture;
    public Identifier hoverBarTexture;
    public boolean active = true;
    /** How opaque the grabber gets drawn, between 0 and 1. Textures and colors with an alpha of their own keep it at 1 and get more transparent below that. */
    public float grabberOpacity = 1.0F;
    protected boolean allowScrollWheel = false;
    protected float grabberScrollSpeed = 1.0F;
    protected float wheelScrollSpeed = 1.0F;
    protected float scroll = 0.0F;
    protected boolean leftMouseDownOnGrabber = false;
    protected double leftMouseDownOnGrabberAtMouseX = 0;
    protected double leftMouseDownOnGrabberAtMouseY = 0;
    protected float lastGrabberX = 0;
    protected float lastGrabberY = 0;
    protected float leftMouseDownOnGrabberAtScroll = 0.0F;
    protected float grabberEdgeInset = 1.0F;
    protected List<Consumer<ScrollBar>> scrollListeners = new ArrayList<>();
    protected boolean grabberHovered = false;
    protected boolean roundedGrabber = false;

    public ScrollBar(@NotNull ScrollBarDirection direction, float grabberWidth, float grabberHeight, float scrollAreaStartX, float scrollAreaStartY, float scrollAreaEndX, float scrollAreaEndY, @NotNull Supplier<DrawableColor> idleBarColor, @NotNull Supplier<DrawableColor> hoverBarColor) {
        this(direction, grabberWidth, grabberHeight, scrollAreaStartX, scrollAreaStartY, scrollAreaEndX, scrollAreaEndY);
        this.idleBarColor = idleBarColor;
        this.hoverBarColor = hoverBarColor;
    }

    public ScrollBar(@NotNull ScrollBarDirection direction, float grabberWidth, float grabberHeight, float scrollAreaStartX, float scrollAreaStartY, float scrollAreaEndX, float scrollAreaEndY, @NotNull Identifier idleBarTexture, @NotNull Identifier hoverBarTexture) {
        this(direction, grabberWidth, grabberHeight, scrollAreaStartX, scrollAreaStartY, scrollAreaEndX, scrollAreaEndY);
        this.idleBarTexture = idleBarTexture;
        this.hoverBarTexture = hoverBarTexture;
    }

    protected ScrollBar(ScrollBarDirection direction, float grabberWidth, float grabberHeight, float scrollAreaStartX, float scrollAreaStartY, float scrollAreaEndX, float scrollAreaEndY) {
        this.direction = direction;
        this.grabberWidth = grabberWidth;
        this.grabberHeight = grabberHeight;
        this.scrollAreaStartX = scrollAreaStartX;
        this.scrollAreaStartY = scrollAreaStartY;
        this.scrollAreaEndX = scrollAreaEndX;
        this.scrollAreaEndY = scrollAreaEndY;
    }

    @Override
    public void extractRenderState(@NotNull GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partial) {

        this.grabberHovered = this.isMouseOverGrabber(mouseX, mouseY);

        float effectiveStartX = this.scrollAreaStartX + this.grabberEdgeInset;
        float effectiveStartY = this.scrollAreaStartY + this.grabberEdgeInset;
        float effectiveEndX = Math.max(effectiveStartX, this.scrollAreaEndX - this.grabberEdgeInset);
        float effectiveEndY = Math.max(effectiveStartY, this.scrollAreaEndY - this.grabberEdgeInset);
        float x = effectiveEndX - this.grabberWidth;
        float y = effectiveEndY - this.grabberHeight;
        if (this.direction == ScrollBarDirection.VERTICAL) {
            float usableAreaHeight = Math.max(0.0F, effectiveEndY - effectiveStartY - this.grabberHeight);
            y = effectiveStartY + (usableAreaHeight * this.scroll);
        } else {
            float usableAreaWidth = Math.max(0.0F, effectiveEndX - effectiveStartX - this.grabberWidth);
            x = effectiveStartX + (usableAreaWidth * this.scroll);
        }
        this.lastGrabberX = x;
        this.lastGrabberY = y;

        resetShaderColor(graphics);
        boolean hovered = this.isGrabberHovered() || this.isGrabberGrabbed();
        Identifier texture = hovered ? this.hoverBarTexture : this.idleBarTexture;
        if (texture != null) {
            blitF(graphics, texture, x, y, 0.0F, 0.0F, this.grabberWidth, this.grabberHeight, this.grabberWidth, this.grabberHeight, multiplyAlphaInColor(-1, this.grabberOpacity));
            return;
        }
        DrawableColor barColor = hovered ? this.hoverBarColor.get() : this.idleBarColor.get();
        if (barColor != null) {
            int color = multiplyAlphaInColor(barColor.getColorInt(), this.grabberOpacity);
            if (this.roundedGrabber) {
                float radius = UIBase.getWidgetCornerRoundingRadius();
                renderRoundedRect(graphics, x, y, this.grabberWidth, this.grabberHeight, radius, radius, radius, radius, color);
            } else {
                fillF(graphics, x, y, x + this.grabberWidth, y + this.grabberHeight, color);
            }
        }

    }

    public boolean isGrabberHovered() {
        if (!this.active) return false;
        return this.grabberHovered;
    }

    /**
     * Returns the X position of the track: the strip at the end of the scroll area that the grabber moves in.
     */
    public float getTrackX() {
        if (this.direction == ScrollBarDirection.HORIZONTAL) return this.scrollAreaStartX;
        return this.scrollAreaEndX - this.grabberWidth - (this.grabberEdgeInset * 2.0F);
    }

    public float getTrackY() {
        if (this.direction == ScrollBarDirection.VERTICAL) return this.scrollAreaStartY;
        return this.scrollAreaEndY - this.grabberHeight - (this.grabberEdgeInset * 2.0F);
    }

    public float getTrackWidth() {
        return this.scrollAreaEndX - this.getTrackX();
    }

    public float getTrackHeight() {
        return this.scrollAreaEndY - this.getTrackY();
    }

    public boolean isRoundedGrabberEnabled() {
        return this.roundedGrabber;
    }

    public ScrollBar setRoundedGrabberEnabled(boolean roundedGrabber) {
        this.roundedGrabber = roundedGrabber;
        return this;
    }

    public boolean isMouseOverGrabber(double mouseX, double mouseY) {
        if (!this.active) return false;
        float x = this.lastGrabberX;
        float y = this.lastGrabberY;
        return ((mouseX >= x) && (mouseX <= (x + this.grabberWidth)) && (mouseY >= y) && (mouseY <= (y + this.grabberHeight)));
    }

    public boolean isGrabberGrabbed() {
        return this.active && this.leftMouseDownOnGrabber;
    }

    public boolean isMouseInsideScrollArea(double mouseX, double mouseY, boolean ignoreGrabber) {
        if (!this.active) {
            return false;
        }
        if (!ignoreGrabber && (this.isGrabberGrabbed() || this.isGrabberHovered())) {
            return false;
        }
        float x = this.scrollAreaStartX;
        float y = this.scrollAreaStartY;
        float width = this.scrollAreaEndX - this.scrollAreaStartX;
        float height = this.scrollAreaEndY - this.scrollAreaStartY;
        return ((mouseX >= x) && (mouseX <= (x + width)) && (mouseY >= y) && (mouseY <= (y + height)));
    }

    public float getScroll() {
        return this.scroll;
    }

    public void setScroll(float scroll) {
        this.setScroll(scroll, true);
    }

    public void setScroll(float scroll, boolean informScrollListeners) {
        this.scroll = Math.min(1.0F, Math.max(0.0F, scroll));
        if (informScrollListeners) {
            for (Consumer<ScrollBar> listener : this.scrollListeners) {
                listener.accept(this);
            }
        }
    }

    public float getGrabberScrollSpeed() {
        return this.grabberScrollSpeed;
    }

    public void setGrabberScrollSpeed(float speed) {
        this.grabberScrollSpeed = Math.max(0.0F, speed);
    }

    public float getGrabberEdgeInset() {
        return this.grabberEdgeInset;
    }

    public void setGrabberEdgeInset(float grabberEdgeInset) {
        this.grabberEdgeInset = Math.max(0.0F, grabberEdgeInset);
    }

    public float getWheelScrollSpeed() {
        return this.wheelScrollSpeed;
    }

    public void setWheelScrollSpeed(float speed) {
        this.wheelScrollSpeed = Math.max(0.0F, speed);
    }

    public boolean isScrollWheelAllowed() {
        return this.allowScrollWheel;
    }

    public void setScrollWheelAllowed(boolean allowed) {
        this.allowScrollWheel = allowed;
    }

    public ScrollBarDirection getDirection() {
        return this.direction;
    }

    public void registerScrollListener(Consumer<ScrollBar> listener) {
        this.scrollListeners.add(listener);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean isDoubleClick) {
        return this.mouseClicked(event.x(), event.y(), event.button());
    }

    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button == InputConstants.MOUSE_BUTTON_LEFT) {
            if (!this.active) {
                return false;
            }
            if (this.isGrabberHovered()) {
                this.leftMouseDownOnGrabber = true;
                this.leftMouseDownOnGrabberAtMouseX = mouseX;
                this.leftMouseDownOnGrabberAtMouseY = mouseY;
                this.leftMouseDownOnGrabberAtScroll = this.scroll;
                return true;
            }
        }
        return false;
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        return this.mouseReleased(event.x(), event.y(), event.button());
    }

    public boolean mouseReleased(double mouseX, double mouseY, int button) {

        this.leftMouseDownOnGrabber = false;

        return false;

    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double $$3, double $$4) {
        return this.mouseDragged(event.x(), event.y(), event.button(), $$3, $$4);
    }

    public boolean mouseDragged(double mouseX, double mouseY, int button, double $$3, double $$4) {

        if (this.leftMouseDownOnGrabber) {

            float effectiveStartX = this.scrollAreaStartX + this.grabberEdgeInset;
            float effectiveStartY = this.scrollAreaStartY + this.grabberEdgeInset;
            float effectiveEndX = Math.max(effectiveStartX, this.scrollAreaEndX - this.grabberEdgeInset);
            float effectiveEndY = Math.max(effectiveStartY, this.scrollAreaEndY - this.grabberEdgeInset);
            float usableAreaWidth = Math.max(0.0F, effectiveEndX - effectiveStartX - this.grabberWidth);
            float usableAreaHeight = Math.max(0.0F, effectiveEndY - effectiveStartY - this.grabberHeight);

            float offsetX = (float) (mouseX - this.leftMouseDownOnGrabberAtMouseX);
            float offsetY = (float) (mouseY - this.leftMouseDownOnGrabberAtMouseY);

            // A track that is not longer than its grabber leaves the grabber nowhere to go
            float usableArea = (this.direction == ScrollBarDirection.VERTICAL) ? usableAreaHeight : usableAreaWidth;
            float offset = (this.direction == ScrollBarDirection.VERTICAL) ? offsetY : offsetX;
            float scrollOffset = (usableArea > 0.0F) ? (offset / usableArea) : 0.0F;
            this.setScroll(this.leftMouseDownOnGrabberAtScroll + scrollOffset);

            return true;

        }

        return false;

    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollDeltaX, double scrollDeltaY) {

        // A wheel that did not turn up or down has nothing for a scroll bar, like one that only turned sideways
        if (scrollDeltaY == 0.0D) return false;

        if (this.active && this.allowScrollWheel && this.isMouseInsideScrollArea(mouseX, mouseY, true) && !this.leftMouseDownOnGrabber) {
            float scrollOffset = 0.1F * this.wheelScrollSpeed;
            if (scrollDeltaY > 0) {
                scrollOffset = -(scrollOffset);
            }
            this.setScroll(this.getScroll() + scrollOffset);
            return true;
        }

        return false;

    }

    @Override
    public boolean isMouseOver(double mouseX, double mouseY) {
        if (this.leftMouseDownOnGrabber) return true;
        return this.isMouseInsideScrollArea(mouseX, mouseY, true);
    }

    @Override
    public void setFocused(boolean var1) {
    }

    @Override
    public boolean isFocused() {
        return false;
    }

    @Override
    public @NotNull NarrationPriority narrationPriority(@NotNull NarrationTrigger narrationTrigger) {
        return NarrationPriority.NONE;
    }

    @Override
    public void updateNarration(@NotNull NarrationElementOutput var1) {
    }

    public enum ScrollBarDirection {
        HORIZONTAL,
        VERTICAL
    }

}

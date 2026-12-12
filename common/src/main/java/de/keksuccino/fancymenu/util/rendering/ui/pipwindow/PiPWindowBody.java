package de.keksuccino.fancymenu.util.rendering.ui.pipwindow;

import de.keksuccino.fancymenu.util.input.InputConstants;
import de.keksuccino.fancymenu.util.rendering.ui.UIBase;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

public abstract class PiPWindowBody extends Screen implements PipableScreen {

    /**
     * Space between the edges of a window body and its content.<br>
     * Window bodies render no title, because their {@link PiPWindow} shows it in its title bar, so their content starts at this margin.
     */
    public static final int CONTENT_MARGIN = 20;

    @Nullable
    private PiPWindow window;
    protected boolean allowCloseOnEsc = true;
    private int renderMouseX = 0;
    private int renderMouseY = 0;

    public PiPWindowBody(Component title) {
        super(title);
    }

    public PiPWindowBody() {
        super(Component.empty());
    }

    /**
     * The top of the content of window bodies that render area labels above their content, like "Available Actions:".<br>
     * Area labels sit {@link UIBase#getAreaLabelVerticalPadding()} above their area, so this puts them at the {@link #CONTENT_MARGIN}.
     */
    public static int getLabeledContentTop() {
        return CONTENT_MARGIN + (int) Math.ceil(UIBase.getUITextHeightNormal() + UIBase.getAreaLabelVerticalPadding());
    }

    public void closeWindow() {
        PiPWindow resolvedWindow = resolveWindow();
        if (resolvedWindow == null) {
            onScreenClosed();
            return;
        }
        resolvedWindow.markClosingFromScreen();
        resolvedWindow.close();
    }

    public void setWindowVisible(boolean visible) {
        PiPWindow resolvedWindow = resolveWindow();
        if (resolvedWindow != null) resolvedWindow.setVisible(visible);
    }

    public @Nullable PiPWindow getWindow() {
        return window;
    }

    @ApiStatus.Internal
    public void setWindow(@Nullable PiPWindow window) {
        this.window = window;
    }

    @Nullable
    private PiPWindow resolveWindow() {
        if (this.window != null) {
            return this.window;
        }
        for (PiPWindow openWindow : PiPWindowHandler.INSTANCE.getOpenWindows()) {
            if (openWindow.getScreen() == this) {
                return openWindow;
            }
        }
        return null;
    }

    public boolean isAllowCloseOnEsc() {
        return allowCloseOnEsc;
    }

    public PiPWindowBody setAllowCloseOnEsc(boolean allowCloseOnEsc) {
        this.allowCloseOnEsc = allowCloseOnEsc;
        return this;
    }

    public int getRenderMouseX() {
        return renderMouseX;
    }

    public int getRenderMouseY() {
        return renderMouseY;
    }

    @Override
    public final void extractRenderState(@NotNull GuiGraphicsExtractor graphics) {
        int mouseX = graphics.mouseX();
        int mouseY = graphics.mouseY();
        float partial = graphics.partialTicks();
        this.renderMouseX = mouseX;
        this.renderMouseY = mouseY;
        this.renderBody(graphics, mouseX, mouseY, partial);
        super.extractRenderState(graphics);
        this.renderLateBody(graphics, mouseX, mouseY, partial);
    }

    @Override
    public void extractBackground(@NotNull GuiGraphicsExtractor graphics) {
        // PiP screens should render no background
    }

    @Override
    public boolean keyPressed(net.minecraft.client.input.KeyEvent event) {
        return this.keyPressed(event.key(), event.keycode(), event.modifiers());
    }
    
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (this.allowCloseOnEsc && (keyCode == InputConstants.KEY_ESCAPE)) {
            this.closeWindow();
            this.onWindowClosedExternally();
            return true;
        }
        return super.keyPressed(new net.minecraft.client.input.KeyEvent(keyCode, scanCode, modifiers, false));
    }

    @Override
    public boolean mouseClicked(@NotNull MouseButtonEvent event, boolean isDoubleClick) {
        for (GuiEventListener listener : this.children()) {
            if (listener.mouseClicked(event, isDoubleClick)) {
                if (listener.shouldTakeFocusAfterInteraction()) {
                    this.setFocused(listener);
                    if (event.button() == InputConstants.MOUSE_BUTTON_LEFT) {
                        this.setDragging(true);
                    }
                }
                return true;
            }
        }
        return false;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollDeltaX, double scrollDeltaY) {
        for (GuiEventListener listener : this.children()) {
            if (listener.mouseScrolled(mouseX, mouseY, scrollDeltaX, scrollDeltaY)) {
                return true;
            }
        }
        return false;
    }

    @Override
    public void onScreenClosed() {
    }

    @Override
    public void onWindowClosedExternally() {
    }

    @Override
    public final boolean shouldCloseOnEsc() {
        return false;
    }

    @Override
    public final void onClose() {
    }

    @Override
    public final void removed() {
    }

}

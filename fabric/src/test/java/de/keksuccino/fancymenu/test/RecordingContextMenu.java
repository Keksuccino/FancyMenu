package de.keksuccino.fancymenu.test;

import de.keksuccino.fancymenu.util.rendering.ui.contextmenu.v2.ContextMenu;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import sun.misc.Unsafe;

import java.lang.reflect.Field;
import java.util.List;

/**
 * A {@link ContextMenu} that opens without doing anything and counts how often its menu chain gets closed.
 */
public class RecordingContextMenu extends ContextMenu {

    private int closeChainCalls;

    /**
     * Skips the {@link ContextMenu} constructor, because its field initializers read the UI scale from FancyMenu's options
     * and the game window, which don't exist in unit tests.
     */
    @NotNull
    public static RecordingContextMenu create() {
        try {
            Field unsafeField = Unsafe.class.getDeclaredField("theUnsafe");
            unsafeField.setAccessible(true);
            return (RecordingContextMenu) ((Unsafe) unsafeField.get(null)).allocateInstance(RecordingContextMenu.class);
        } catch (ReflectiveOperationException ex) {
            throw new IllegalStateException("Unable to allocate a test context menu", ex);
        }
    }

    @Override
    public ContextMenu openMenuAt(float x, float y, @Nullable List<String> entryPath) {
        return this;
    }

    @Override
    public ContextMenu closeMenuChain() {
        this.closeChainCalls++;
        return this;
    }

    public int getCloseChainCalls() {
        return this.closeChainCalls;
    }

}

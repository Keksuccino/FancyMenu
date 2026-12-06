package de.keksuccino.fancymenu.util.input;

import de.keksuccino.fancymenu.util.VanillaEvents;
import net.minecraft.client.input.InputQuirks;
import net.minecraft.client.input.InputWithModifiers;
import net.minecraft.client.input.KeyEvent;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

public class InputUtils {

    /** The characters GLFW has a key for. GLFW gives the printable keys of a US keyboard the ASCII code of their character, the uppercase one for letters. */
    private static final String GLFW_KEY_CHARACTERS = " ',-./0123456789;=ABCDEFGHIJKLMNOPQRSTUVWXYZ[\\]`";

    private static volatile int activeModifiers;

    @NotNull
    public static String getKeyName(int keycode, int scancode) {
        String key = GLFW.glfwGetKeyName(keycode, scancode);
        if (key == null) key = "";
        return key;
    }

    /**
     * Returns the key that keyboard shortcuts like Ctrl + Z have to compare with the GLFW key constants, instead of the pressed key.<br>
     * GLFW reports keys by their position on a US keyboard, so on layouts like AZERTY or Dvorak, the key with a "Z" on it is not GLFW's Z key.
     * Shortcuts follow the characters the keyboard layout puts on the keys instead, like the shortcuts of the operating system do.
     *
     * @return The GLFW key of the character the keyboard layout puts on the pressed key. A key keeps its own key when GLFW has no key for its character, so
     *         letter shortcuts on layouts without Latin letters, like Cyrillic or Greek ones, use the key positions of a US keyboard, the same way the
     *         shortcuts of the operating system do.
     */
    public static int getShortcutKey(int keycode, int scancode) {
        // Only printable keys have a character, so every other key skips the native call
        if (!isPrintableKey(keycode)) return keycode;
        return getShortcutKey(keycode, GLFW.glfwGetKeyName(keycode, scancode));
    }

    /**
     * @param keyName What the keyboard layout puts on the key, as {@link GLFW#glfwGetKeyName(int, int)} reports it.
     */
    static int getShortcutKey(int keycode, @Nullable String keyName) {
        if (!isPrintableKey(keycode) || (keyName == null) || (keyName.length() != 1)) return keycode;
        char character = keyName.charAt(0);
        if ((character >= 'a') && (character <= 'z')) character = (char) (character - ('a' - 'A'));
        return (GLFW_KEY_CHARACTERS.indexOf(character) >= 0) ? character : keycode;
    }

    /** Returns whether the key is one of the printable keys of GLFW. Keys after them, like the ones of the numpad, are no printable keys. */
    private static boolean isPrintableKey(int keycode) {
        return (keycode >= GLFW.GLFW_KEY_SPACE) && (keycode <= GLFW.GLFW_KEY_WORLD_2);
    }

    /**
     * Updates the semantic modifier state reported with the latest GLFW input event.
     *
     * GLFW key identities cannot be polled for this state on macOS because System Settings can remap physical modifier keys. The event mask already reflects that remapping and is also available while FancyMenu handles drag and repeat paths without a new event object.
     */
    public static void updateActiveModifiers(@InputWithModifiers.Modifiers int modifiers) {
        activeModifiers = modifiers;
    }

    public static void resetActiveModifiers() {
        activeModifiers = 0;
    }

    @InputWithModifiers.Modifiers
    public static int getActiveModifiers() {
        return activeModifiers;
    }

    /**
     * Returns whether Minecraft's platform-specific GUI/edit shortcut modifier is active.
     * This is Command on macOS and Control on other platforms; it is intentionally distinct from raw Control checks such as macOS Control-click right-click emulation.
     */
    public static boolean isGuiShortcutModifierDown() {
        return isGuiShortcutModifierDown(getActiveModifiers());
    }

    public static boolean isGuiShortcutModifierDown(@InputWithModifiers.Modifiers int modifiers) {
        return (modifiers & InputQuirks.EDIT_SHORTCUT_KEY_MODIFIER) != 0;
    }

    /**
     * Returns whether the GUI shortcut modifier is active without Shift and Alt, which is how edit shortcuts like copy and paste get pressed.<br>
     * Windows reports AltGr as Control and Alt together, so a shortcut that ignores Alt would also fire while typing a character like "€" (AltGr + E).
     */
    public static boolean isOnlyGuiShortcutModifierDown(@InputWithModifiers.Modifiers int modifiers) {
        KeyEvent event = VanillaEvents.keyEvent(0, 0, modifiers);
        return isGuiShortcutModifierDown(modifiers) && !event.hasShiftDown() && !event.hasAltDown();
    }

    /**
     * Returns whether the key press is the select-all shortcut, which is Cmd+A on macOS and Ctrl+A on other platforms.<br>
     * All edit shortcut checks use Minecraft's own checks, so they always understand the key codes Minecraft reports.
     * Comparing key codes with fixed numbers instead silently stops working when Minecraft reports keys differently.
     */
    public static boolean isSelectAll(int keyCode, int scanCode, int modifiers) {
        return toShortcutKeyEvent(keyCode, scanCode, modifiers).isSelectAll();
    }

    /** Returns whether the key press is the copy shortcut, which is Cmd+C on macOS and Ctrl+C on other platforms. */
    public static boolean isCopy(int keyCode, int scanCode, int modifiers) {
        return toShortcutKeyEvent(keyCode, scanCode, modifiers).isCopy();
    }

    /** Returns whether the key press is the paste shortcut, which is Cmd+V on macOS and Ctrl+V on other platforms. */
    public static boolean isPaste(int keyCode, int scanCode, int modifiers) {
        return toShortcutKeyEvent(keyCode, scanCode, modifiers).isPaste();
    }

    /** Returns whether the key press is the cut shortcut, which is Cmd+X on macOS and Ctrl+X on other platforms. */
    public static boolean isCut(int keyCode, int scanCode, int modifiers) {
        return toShortcutKeyEvent(keyCode, scanCode, modifiers).isCut();
    }

    /**
     * Returns a key event of the {@link #getShortcutKey(int, int) shortcut key} of the pressed key.<br>
     * Minecraft's own edit shortcut checks of this version compare the key of the event, which is the key position on a US keyboard, so they only follow
     * the keyboard layout when they get the shortcut key instead.
     */
    @NotNull
    public static KeyEvent toShortcutKeyEvent(int keyCode, int scanCode, int modifiers) {
        return VanillaEvents.keyEvent(getShortcutKey(keyCode, scanCode), scanCode, modifiers);
    }

}

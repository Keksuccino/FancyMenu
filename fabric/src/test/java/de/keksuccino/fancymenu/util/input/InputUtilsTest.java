package de.keksuccino.fancymenu.util.input;

import net.minecraft.client.input.InputQuirks;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.lwjgl.glfw.GLFW;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class InputUtilsTest {

    private static final int SHORTCUT = InputQuirks.EDIT_SHORTCUT_KEY_MODIFIER;

    @BeforeEach
    void resetModifiersBeforeTest() {
        InputUtils.resetActiveModifiers();
    }

    @AfterEach
    void resetModifiersAfterTest() {
        InputUtils.resetActiveModifiers();
    }

    @Test
    void platformSemanticModifierMatchesMinecraftInputQuirk() {
        int expectedModifier = InputQuirks.REPLACE_CTRL_KEY_WITH_CMD_KEY ? GLFW.GLFW_MOD_SUPER : GLFW.GLFW_MOD_CONTROL;
        assertEquals(expectedModifier, InputQuirks.EDIT_SHORTCUT_KEY_MODIFIER);
        assertTrue(InputUtils.isGuiShortcutModifierDown(expectedModifier));
    }

    @Test
    void platformSemanticModifierAllowsUnrelatedModifierBits() {
        int modifiers = InputQuirks.EDIT_SHORTCUT_KEY_MODIFIER | GLFW.GLFW_MOD_SHIFT | GLFW.GLFW_MOD_ALT | GLFW.GLFW_MOD_CAPS_LOCK;
        assertTrue(InputUtils.isGuiShortcutModifierDown(modifiers));
    }

    @Test
    void nonPlatformShortcutModifierDoesNotMatchSemanticModifier() {
        int nonPlatformModifier = InputQuirks.EDIT_SHORTCUT_KEY_MODIFIER == GLFW.GLFW_MOD_SUPER ? GLFW.GLFW_MOD_CONTROL : GLFW.GLFW_MOD_SUPER;
        assertFalse(InputUtils.isGuiShortcutModifierDown(nonPlatformModifier | GLFW.GLFW_MOD_SHIFT));
    }

    @Test
    void activeModifierCachePreservesTheCompleteEventMask() {
        int modifiers = GLFW.GLFW_MOD_SHIFT | GLFW.GLFW_MOD_CONTROL | GLFW.GLFW_MOD_ALT | GLFW.GLFW_MOD_SUPER | GLFW.GLFW_MOD_CAPS_LOCK | GLFW.GLFW_MOD_NUM_LOCK;
        InputUtils.updateActiveModifiers(modifiers);
        assertEquals(modifiers, InputUtils.getActiveModifiers());
        assertTrue(InputUtils.isGuiShortcutModifierDown());
    }

    @Test
    void activeModifierUpdatesReplaceRatherThanAccumulateMasks() {
        InputUtils.updateActiveModifiers(InputQuirks.EDIT_SHORTCUT_KEY_MODIFIER | GLFW.GLFW_MOD_SHIFT);
        InputUtils.updateActiveModifiers(GLFW.GLFW_MOD_ALT);
        assertEquals(GLFW.GLFW_MOD_ALT, InputUtils.getActiveModifiers());
        assertFalse(InputUtils.isGuiShortcutModifierDown());
    }

    @Test
    void zeroEventMaskClearsCachedShortcutState() {
        InputUtils.updateActiveModifiers(InputQuirks.EDIT_SHORTCUT_KEY_MODIFIER);
        InputUtils.updateActiveModifiers(0);
        assertEquals(0, InputUtils.getActiveModifiers());
        assertFalse(InputUtils.isGuiShortcutModifierDown());
    }

    @Test
    void resettingActiveModifiersClearsTheCompleteMask() {
        InputUtils.updateActiveModifiers(InputQuirks.EDIT_SHORTCUT_KEY_MODIFIER | GLFW.GLFW_MOD_ALT);
        InputUtils.resetActiveModifiers();
        assertEquals(0, InputUtils.getActiveModifiers());
        assertFalse(InputUtils.isGuiShortcutModifierDown());
    }

    @Test
    void detectsEachEditShortcut() {
        assertTrue(InputUtils.isSelectAll(GLFW.GLFW_KEY_A, 0, SHORTCUT));
        assertTrue(InputUtils.isCopy(GLFW.GLFW_KEY_C, 0, SHORTCUT));
        assertTrue(InputUtils.isPaste(GLFW.GLFW_KEY_V, 0, SHORTCUT));
        assertTrue(InputUtils.isCut(GLFW.GLFW_KEY_X, 0, SHORTCUT));
    }

    @Test
    void editShortcutsNeedTheirOwnKey() {
        assertFalse(InputUtils.isSelectAll(GLFW.GLFW_KEY_V, 0, SHORTCUT));
        assertFalse(InputUtils.isCopy(GLFW.GLFW_KEY_X, 0, SHORTCUT));
        assertFalse(InputUtils.isPaste(GLFW.GLFW_KEY_A, 0, SHORTCUT));
        assertFalse(InputUtils.isCut(GLFW.GLFW_KEY_C, 0, SHORTCUT));
    }

    @Test
    void editShortcutsNeedThePlatformShortcutModifier() {
        int otherModifier = (SHORTCUT == GLFW.GLFW_MOD_SUPER) ? GLFW.GLFW_MOD_CONTROL : GLFW.GLFW_MOD_SUPER;
        assertFalse(InputUtils.isPaste(GLFW.GLFW_KEY_V, 0, 0));
        assertFalse(InputUtils.isPaste(GLFW.GLFW_KEY_V, 0, otherModifier));
        assertFalse(InputUtils.isSelectAll(GLFW.GLFW_KEY_A, 0, otherModifier));
    }

    @Test
    void editShortcutsDoNotMatchWithShiftOrAlt() {
        assertFalse(InputUtils.isSelectAll(GLFW.GLFW_KEY_A, 0, SHORTCUT | GLFW.GLFW_MOD_SHIFT));
        assertFalse(InputUtils.isCopy(GLFW.GLFW_KEY_C, 0, SHORTCUT | GLFW.GLFW_MOD_ALT));
        assertFalse(InputUtils.isPaste(GLFW.GLFW_KEY_V, 0, SHORTCUT | GLFW.GLFW_MOD_SHIFT));
        assertFalse(InputUtils.isCut(GLFW.GLFW_KEY_X, 0, SHORTCUT | GLFW.GLFW_MOD_ALT));
    }

    @Test
    void onlyTheShortcutModifierWithoutShiftAndAltCountsAsIt() {
        int otherModifier = (SHORTCUT == GLFW.GLFW_MOD_SUPER) ? GLFW.GLFW_MOD_CONTROL : GLFW.GLFW_MOD_SUPER;
        assertTrue(InputUtils.isOnlyGuiShortcutModifierDown(SHORTCUT));
        assertFalse(InputUtils.isOnlyGuiShortcutModifierDown(0));
        assertFalse(InputUtils.isOnlyGuiShortcutModifierDown(otherModifier));
        assertFalse(InputUtils.isOnlyGuiShortcutModifierDown(SHORTCUT | GLFW.GLFW_MOD_SHIFT));
        // Windows reports AltGr as Control and Alt together, which types characters like "€" on many keyboard layouts
        assertFalse(InputUtils.isOnlyGuiShortcutModifierDown(SHORTCUT | GLFW.GLFW_MOD_ALT));
    }

    @Test
    void qwertyShortcutKeysStayTheSame() {
        assertEquals(GLFW.GLFW_KEY_Z, InputUtils.getShortcutKey(GLFW.GLFW_KEY_Z, "z"));
        assertEquals(GLFW.GLFW_KEY_Y, InputUtils.getShortcutKey(GLFW.GLFW_KEY_Y, "y"));
    }

    @Test
    void qwertzSwapsTheShortcutKeysOfZAndY() {
        assertEquals(GLFW.GLFW_KEY_Z, InputUtils.getShortcutKey(GLFW.GLFW_KEY_Y, "z"));
        assertEquals(GLFW.GLFW_KEY_Y, InputUtils.getShortcutKey(GLFW.GLFW_KEY_Z, "y"));
    }

    @Test
    void azertyShortcutKeysFollowTheLayout() {
        assertEquals(GLFW.GLFW_KEY_Z, InputUtils.getShortcutKey(GLFW.GLFW_KEY_W, "z"));
        assertEquals(GLFW.GLFW_KEY_A, InputUtils.getShortcutKey(GLFW.GLFW_KEY_Q, "a"));
        assertEquals(GLFW.GLFW_KEY_Q, InputUtils.getShortcutKey(GLFW.GLFW_KEY_A, "q"));
        assertEquals(GLFW.GLFW_KEY_COMMA, InputUtils.getShortcutKey(GLFW.GLFW_KEY_M, ","), "the key with a comma on it is no M key anymore");
        assertEquals(GLFW.GLFW_KEY_M, InputUtils.getShortcutKey(GLFW.GLFW_KEY_SEMICOLON, "m"));
    }

    @Test
    void dvorakLettersOnPunctuationKeysAreShortcutKeys() {
        assertEquals(GLFW.GLFW_KEY_Z, InputUtils.getShortcutKey(GLFW.GLFW_KEY_SLASH, "z"));
        assertEquals(GLFW.GLFW_KEY_S, InputUtils.getShortcutKey(GLFW.GLFW_KEY_SEMICOLON, "s"));
        assertEquals(GLFW.GLFW_KEY_SEMICOLON, InputUtils.getShortcutKey(GLFW.GLFW_KEY_Z, ";"), "the key at the Z position of a US keyboard has no Z on Dvorak");
        assertEquals(GLFW.GLFW_KEY_O, InputUtils.getShortcutKey(GLFW.GLFW_KEY_S, "o"), "the key at the S position of a US keyboard has an O on Dvorak");
    }

    @Test
    void layoutsWithoutLatinLettersUseTheKeyPositionsOfAUsKeyboard() {
        assertEquals(GLFW.GLFW_KEY_C, InputUtils.getShortcutKey(GLFW.GLFW_KEY_C, "с"));
        assertEquals(GLFW.GLFW_KEY_Z, InputUtils.getShortcutKey(GLFW.GLFW_KEY_Z, "я"));
        assertEquals(GLFW.GLFW_KEY_Y, InputUtils.getShortcutKey(GLFW.GLFW_KEY_Y, "н"));
        assertEquals(GLFW.GLFW_KEY_Z, InputUtils.getShortcutKey(GLFW.GLFW_KEY_Z, "ζ"));
    }

    @Test
    void charactersWithoutGlfwKeyKeepTheirKey() {
        assertEquals(GLFW.GLFW_KEY_1, InputUtils.getShortcutKey(GLFW.GLFW_KEY_1, "&"), "the number row of AZERTY keyboards still works like numbers");
        assertEquals(GLFW.GLFW_KEY_SEMICOLON, InputUtils.getShortcutKey(GLFW.GLFW_KEY_SEMICOLON, "ö"));
        assertEquals(GLFW.GLFW_KEY_I, InputUtils.getShortcutKey(GLFW.GLFW_KEY_I, "ı"), "the uppercase of the Turkish dotless i is an ASCII I, which must not count");
    }

    @Test
    void uppercaseKeyNamesWork() {
        assertEquals(GLFW.GLFW_KEY_Z, InputUtils.getShortcutKey(GLFW.GLFW_KEY_Y, "Z"));
    }

    @Test
    void keysWithoutUsableNameKeepTheirKey() {
        assertEquals(GLFW.GLFW_KEY_Z, InputUtils.getShortcutKey(GLFW.GLFW_KEY_Z, null));
        assertEquals(GLFW.GLFW_KEY_Z, InputUtils.getShortcutKey(GLFW.GLFW_KEY_Z, ""));
        assertEquals(GLFW.GLFW_KEY_Z, InputUtils.getShortcutKey(GLFW.GLFW_KEY_Z, "ab"));
        assertEquals(GLFW.GLFW_KEY_UNKNOWN, InputUtils.getShortcutKey(GLFW.GLFW_KEY_UNKNOWN, "z"));
    }

    @Test
    void keysThatAreNotPrintableKeepTheirKey() {
        assertEquals(GLFW.GLFW_KEY_KP_1, InputUtils.getShortcutKey(GLFW.GLFW_KEY_KP_1, "1"));
        assertEquals(GLFW.GLFW_KEY_RIGHT, InputUtils.getShortcutKey(GLFW.GLFW_KEY_RIGHT, 0));
        assertEquals(GLFW.GLFW_KEY_ENTER, InputUtils.getShortcutKey(GLFW.GLFW_KEY_ENTER, 0));
    }

}

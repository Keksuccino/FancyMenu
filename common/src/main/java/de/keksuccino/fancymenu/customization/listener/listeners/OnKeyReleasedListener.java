package de.keksuccino.fancymenu.customization.listener.listeners;

import com.mojang.blaze3d.platform.InputConstants;
import de.keksuccino.fancymenu.customization.listener.AbstractListener;
import de.keksuccino.fancymenu.util.LocalizationUtils;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.List;

public class OnKeyReleasedListener extends AbstractListener {

    @Nullable
    private String lastKeyName;
    @Nullable
    private Integer lastKeycode;
    @Nullable
    private Integer lastScancode;
    @Nullable
    private Integer lastModifiers;

    public OnKeyReleasedListener() {
        super("keyboard_key_released");
    }

    public void handleKeyReleased(int keycode, int scancode, int modifiers) {
        if (!this.hasInstancesListening()) {
            return;
        }
        this.lastKeyName = InputConstants.getKey(new KeyEvent(keycode, scancode, modifiers, false)).getDisplayName().getString();
        this.lastKeycode = keycode;
        this.lastScancode = scancode;
        this.lastModifiers = modifiers;
        this.notifyAllInstances();
    }

    @Override
    protected void buildCustomVariablesAndAddToList(List<CustomVariable> list) {
        list.add(new CustomVariable("key_name", () -> this.formatString(this.lastKeyName)));
        list.add(new CustomVariable("key_keycode", () -> this.formatInteger(this.lastKeycode)));
        list.add(new CustomVariable("key_scancode", () -> this.formatInteger(this.lastScancode)));
        list.add(new CustomVariable("key_modifiers", () -> this.formatInteger(this.lastModifiers)));
    }

    private String formatString(@Nullable String value) {
        if (value == null || value.isBlank()) return "ERROR";
        return value;
    }

    private String formatInteger(@Nullable Integer value) {
        if (value == null) return "ERROR";
        return Integer.toString(value);
    }

    @Override
    public @NotNull Component getDisplayName() {
        return Component.translatable("fancymenu.listeners.on_key_released");
    }

    @Override
    public @NotNull List<Component> getDescription() {
        return List.of(LocalizationUtils.splitLocalizedLines("fancymenu.listeners.on_key_released.desc"));
    }
}

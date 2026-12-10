package de.keksuccino.fancymenu.util;

import net.minecraft.client.player.LocalPlayer;
import org.jetbrains.annotations.NotNull;

public class LocalPlayerUtils {

    public static void sendPlayerCommand(LocalPlayer player, String command) {
        player.connection.sendCommand(command);
    }

    public static void sendPlayerChatMessage(LocalPlayer player, String message) {
        player.connection.sendChat(message);
    }

    /**
     * Minecraft 1.20.1 and older have no max absorption, so FancyMenu gets it through this method in all Minecraft versions.
     */
    public static float getMaxAbsorption(@NotNull LocalPlayer player) {
        return player.getMaxAbsorption();
    }

}

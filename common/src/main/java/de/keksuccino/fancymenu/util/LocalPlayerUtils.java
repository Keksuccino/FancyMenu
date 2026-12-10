package de.keksuccino.fancymenu.util;

import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import org.jetbrains.annotations.NotNull;

public class LocalPlayerUtils {

    public static void sendPlayerCommand(LocalPlayer player, String command) {
        player.connection.sendCommand(command);
    }

    public static void sendPlayerChatMessage(LocalPlayer player, String message) {
        player.connection.sendChat(message);
    }

    /**
     * Minecraft 1.20.1 and older have no max absorption, so this calculates it from the player's Absorption effect,
     * the same way the max absorption attribute of newer Minecraft versions gets it.
     */
    public static float getMaxAbsorption(@NotNull LocalPlayer player) {
        MobEffectInstance absorptionEffect = player.getEffect(MobEffects.ABSORPTION);
        return getMaxAbsorption(player.getAbsorptionAmount(), (absorptionEffect != null) ? absorptionEffect.getAmplifier() : -1);
    }

    /**
     * The Absorption effect gives 4 absorption per effect level. Mods can give absorption without the effect,
     * so the max absorption is never lower than the current absorption.
     *
     * @param absorptionEffectAmplifier The amplifier of the player's Absorption effect, or -1 when the player has no Absorption effect.
     */
    static float getMaxAbsorption(float absorptionAmount, int absorptionEffectAmplifier) {
        return Math.max(4.0F * (absorptionEffectAmplifier + 1), absorptionAmount);
    }

}

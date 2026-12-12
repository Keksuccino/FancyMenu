package de.keksuccino.fancymenu.commands;

import com.mojang.brigadier.CommandDispatcher;
import de.keksuccino.fancymenu.networking.PacketHandler;
import de.keksuccino.fancymenu.networking.packets.commands.layout.command.LayoutCommandPacket;
import de.keksuccino.fancymenu.util.CommandUtils;
import net.minecraft.commands.CommandPermissionLevels;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.BooleanArgument;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.commands.arguments.StringArgument;
import net.minecraft.commands.suggestions.SuggestionProviders;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import org.jetbrains.annotations.Nullable;
import java.util.*;

public class LayoutCommand {

    public static final Map<String, List<String>> CACHED_LAYOUT_SUGGESTIONS = Collections.synchronizedMap(new HashMap<>());

    public static void register(CommandDispatcher<CommandSourceStack> d) {
        d.register(Commands.literal("fmlayout").then(Commands.argument("layout_name", StringArgument.string())
                .suggests(SuggestionProviders.serverOnly((server, context, builder) -> CommandUtils.getStringSuggestions(builder, getLayoutNameSuggestions(context.getSource().entity()))))
                .then(Commands.argument("is_layout_enabled", BooleanArgument.bool())
                        .executes(context -> {
                            return setLayoutState(context.getSource(), StringArgument.getString(context, "layout_name"), BooleanArgument.getBool(context, "is_layout_enabled"), null);
                        })
                        .then(Commands.argument("target_players", EntityArgument.players())
                                .requires(Commands.hasPermission(CommandPermissionLevels.LEVEL_ADMINS))
                                .executes(context -> {
                                    return setLayoutState(context.getSource(), StringArgument.getString(context, "layout_name"), BooleanArgument.getBool(context, "is_layout_enabled"), EntityArgument.getPlayers(context, "target_players"));
                                })))
        ));
    }

    /**
     * The suggestions for the player that asked the server for them through a suggestion request, see {@link SuggestionProviders#serverOnly}.
     */
    private static String[] getLayoutNameSuggestions(@Nullable Entity sender) {
        List<String> l = (sender instanceof ServerPlayer player) ? new ArrayList<>(Objects.requireNonNullElse(CACHED_LAYOUT_SUGGESTIONS.get(player.getUUID().toString()), new ArrayList<>())) : new ArrayList<>();
        if (l.isEmpty()) {
            l.add("<no_layouts_found>");
        }
        return l.toArray(new String[0]);
    }

    private static int setLayoutState(CommandSourceStack stack, String layoutName, boolean enabled, @Nullable Collection<ServerPlayer> targets) {
        try {
            if (targets == null) {
                ServerPlayer sender = stack.getPlayerOrException();
                LayoutCommandPacket packet = new LayoutCommandPacket();
                packet.layout_name = layoutName;
                packet.enabled = enabled;
                PacketHandler.sendToClient(sender, packet);
            } else {
                for (ServerPlayer target : targets) {
                    LayoutCommandPacket packet = new LayoutCommandPacket();
                    packet.layout_name = layoutName;
                    packet.enabled = enabled;
                    PacketHandler.sendToClient(target, packet);
                }
            }
        } catch (Exception ex) {
            stack.sendFailure(Component.literal("Error while executing /fmlayout command!"));
            ex.printStackTrace();
        }
        return 1;
    }

}
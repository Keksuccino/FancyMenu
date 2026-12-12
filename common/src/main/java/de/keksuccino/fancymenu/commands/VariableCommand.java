package de.keksuccino.fancymenu.commands;

import com.mojang.brigadier.CommandDispatcher;
import de.keksuccino.fancymenu.networking.PacketHandler;
import de.keksuccino.fancymenu.networking.packets.commands.variable.command.VariableCommandPacket;
import de.keksuccino.fancymenu.util.CommandUtils;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.BooleanArgument;
import net.minecraft.commands.arguments.StringArgument;
import net.minecraft.commands.suggestions.SuggestLiteralString;
import net.minecraft.commands.suggestions.SuggestionProviders;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

import java.util.*;
import net.minecraft.world.entity.Entity;
import org.jetbrains.annotations.Nullable;

public class VariableCommand {

    public static final Map<String, List<String>> CACHED_VARIABLE_SUGGESTIONS = Collections.synchronizedMap(new HashMap<>());

    public static void register(CommandDispatcher<CommandSourceStack> d) {
        d.register(Commands.literal("fmvariable")
                .then(Commands.literal("get")
                        .then(Commands.argument("variable_name", StringArgument.string())
                                .suggests(SuggestionProviders.serverOnly((server, context, builder) -> CommandUtils.getStringSuggestions(builder, getVariableNameSuggestions(context.getSource().entity()))))
                                .executes((stack) -> {
                                    return getVariable(stack.getSource(), StringArgument.getString(stack, "variable_name"));
                                })
                        )
                )
                .then(Commands.literal("set")
                        .then(Commands.argument("variable_name", StringArgument.string())
                                .suggests(SuggestionProviders.serverOnly((server, context, builder) -> CommandUtils.getStringSuggestions(builder, getVariableNameSuggestions(context.getSource().entity()))))
                                .then(Commands.argument("send_chat_feedback", BooleanArgument.bool())
                                        .then(Commands.argument("set_to_value", StringArgument.greedyString())
                                                .suggests(SuggestLiteralString.suggestLiteral("<set_to_value>"))
                                                .executes((stack) -> {
                                                    return setVariable(stack.getSource(), StringArgument.getString(stack, "variable_name"), StringArgument.getString(stack, "set_to_value"), BooleanArgument.getBool(stack, "send_chat_feedback"));
                                                })
                                        )
                                )
                        )
                )
        );
    }

    /**
     * The suggestions for the player that asked the server for them through a suggestion request, see {@link SuggestionProviders#serverOnly}.
     */
    private static String[] getVariableNameSuggestions(@Nullable Entity sender) {
        List<String> l = (sender instanceof ServerPlayer player) ? new ArrayList<>(Objects.requireNonNullElse(CACHED_VARIABLE_SUGGESTIONS.get(player.getUUID().toString()), new ArrayList<>())) : new ArrayList<>();
        if (l.isEmpty()) {
            l.add("<no_variables_found>");
        }
        return l.toArray(new String[0]);
    }

    private static int getVariable(CommandSourceStack stack, String variableName) {
        try {
            if (variableName != null) {
                ServerPlayer sender = stack.getPlayerOrException();
                VariableCommandPacket packet = new VariableCommandPacket();
                packet.set = false;
                packet.variable_name = variableName;
                PacketHandler.sendToClient(sender, packet);
            }
        } catch (Exception ex) {
            stack.sendFailure(Component.literal("Error while executing command!"));
            ex.printStackTrace();
        }
        return 1;
    }

    private static int setVariable(CommandSourceStack stack, String variableName, String setToValue, boolean sendFeedback) {
        try {
            if ((variableName != null) && (setToValue != null)) {
                ServerPlayer sender = stack.getPlayerOrException();
                VariableCommandPacket packet = new VariableCommandPacket();
                packet.set = true;
                packet.variable_name = variableName;
                packet.set_to_value = setToValue;
                packet.feedback = sendFeedback;
                PacketHandler.sendToClient(sender, packet);
            }
        } catch (Exception ex) {
            stack.sendFailure(Component.literal("Error while executing command!"));
            ex.printStackTrace();
        }
        return 1;
    }

}

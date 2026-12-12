package de.keksuccino.fancymenu.commands;

import com.mojang.brigadier.CommandDispatcher;
import net.minecraft.SharedConstants;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.SuggestionBox;
import net.minecraft.server.Bootstrap;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertNotNull;

class CommandsTest {

    @BeforeAll
    static void setUp() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    /**
     * Servers turn their command tree into the suggestion tree of clients when the command list gets built, which only accepts vanilla permission checks
     * as requirements of command nodes. Any other requirement throws there, which stopped worlds from loading.
     */
    @Test
    void commandTreeConvertsToClientSuggestions() {
        CommandDispatcher<CommandSourceStack> dispatcher = new CommandDispatcher<>();
        Commands.registerAll(dispatcher);

        assertNotNull(dispatcher.getRoot().getChild("fmdata"));
        assertDoesNotThrow(() -> SuggestionBox.fromFullTree(dispatcher));
    }

}

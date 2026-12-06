package de.keksuccino.fancymenu.customization.placeholder.placeholders.client;

import de.keksuccino.fancymenu.customization.placeholder.DeserializedPlaceholderString;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;

class LastWorldOrServerPlaceholderTest {

    private static final String SERVER = "play.example.net:25565";
    private static final String WORLD_PATH = "/games/.minecraft/saves/Season 1.5";
    private static final String WORLD_NAME = "Season 1.5";

    @Test
    void bothKeepsServerAddressWhenFullWorldPathIsFalse() {
        LastWorldOrServerPlaceholder placeholder = server(SERVER);

        assertEquals(SERVER, replacement(placeholder, "both", "false"));
        assertEquals(SERVER, replacement(placeholder, "both", "true"));
        assertEquals("localhost", replacement(server("localhost"), "both", "false"));
    }

    @Test
    void worldNameKeepsDotsWhenFullWorldPathIsFalse() {
        LastWorldOrServerPlaceholder placeholder = world(WORLD_PATH);

        assertEquals(WORLD_NAME, replacement(placeholder, "both", "false"));
        assertEquals(WORLD_NAME, replacement(placeholder, "world", "false"));
        assertEquals("My.World.v2", replacement(world("saves/My.World.v2"), "world", "false"));
        assertEquals("New World", replacement(world("saves/New World"), "world", "false"));
    }

    @Test
    void fullWorldPathReturnsTheStoredPath() {
        LastWorldOrServerPlaceholder placeholder = world(WORLD_PATH);

        assertEquals(WORLD_PATH, replacement(placeholder, "both", "true"));
        assertEquals(WORLD_PATH, replacement(placeholder, "world", "true"));
        assertEquals(WORLD_PATH, replacement(placeholder, "both", null));
        assertEquals(WORLD_PATH, replacement(placeholder, "world", null));
    }

    @Test
    void serverTypeOnlyReturnsServers() {
        assertEquals(SERVER, replacement(server(SERVER), "server", "false"));
        assertEquals(SERVER, replacement(server(SERVER), "server", "true"));
        assertEquals("", replacement(world(WORLD_PATH), "server", "false"));
        assertEquals("", replacement(world(WORLD_PATH), "server", "true"));
    }

    @Test
    void worldTypeOnlyReturnsWorlds() {
        assertEquals("", replacement(server(SERVER), "world", "false"));
        assertEquals("", replacement(server(SERVER), "world", "true"));
    }

    @Test
    void unknownOrMissingTypeReturnsEmptyText() {
        assertEquals("", replacement(server(SERVER), "servers", "false"));
        assertEquals("", replacement(world(WORLD_PATH), null, "false"));
    }

    @Test
    void noLastWorldReturnsEmptyText() {
        LastWorldOrServerPlaceholder placeholder = world("");

        assertEquals("", replacement(placeholder, "both", "false"));
        assertEquals("", replacement(placeholder, "world", "false"));
        assertEquals("", replacement(placeholder, "both", "true"));
    }

    @Test
    void readsTheLastWorldOnEveryReplacement() {
        AtomicReference<String> lastWorld = new AtomicReference<>(WORLD_PATH);
        AtomicBoolean isServer = new AtomicBoolean(false);
        LastWorldOrServerPlaceholder placeholder = new LastWorldOrServerPlaceholder(lastWorld::get, isServer::get);

        assertEquals(WORLD_NAME, replacement(placeholder, "both", "false"));
        lastWorld.set(SERVER);
        isServer.set(true);
        assertEquals(SERVER, replacement(placeholder, "both", "false"));
    }

    @Test
    void defaultPlaceholderStringProvidesAllValues() {
        LastWorldOrServerPlaceholder placeholder = world(WORLD_PATH);
        DeserializedPlaceholderString dps = placeholder.getDefaultPlaceholderString();

        assertEquals(placeholder.getIdentifier(), dps.placeholderIdentifier);
        assertEquals(placeholder.getValueNames(), new ArrayList<>(dps.values.keySet()));
    }

    private static LastWorldOrServerPlaceholder server(String address) {
        return new LastWorldOrServerPlaceholder(() -> address, () -> true);
    }

    private static LastWorldOrServerPlaceholder world(String path) {
        return new LastWorldOrServerPlaceholder(() -> path, () -> false);
    }

    private static String replacement(LastWorldOrServerPlaceholder placeholder, @Nullable String type, @Nullable String fullWorldPath) {
        HashMap<String, String> values = new LinkedHashMap<>();
        if (type != null) values.put("type", type);
        if (fullWorldPath != null) values.put("full_world_path", fullWorldPath);
        return placeholder.getReplacementFor(new DeserializedPlaceholderString(placeholder.getIdentifier(), values, ""));
    }

}

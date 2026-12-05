package de.keksuccino.fancymenu.customization.listener.listeners;

import de.keksuccino.fancymenu.customization.action.ValuePlaceholderHolder;
import de.keksuccino.fancymenu.customization.listener.ListenerInstance;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

class OnFileDownloadStartedListenerTest {

    private static final List<String> EXPECTED_VARIABLE_NAMES = List.of("$$download_url", "$$target_file_path");

    @Test
    void downloadStartedEventMapsUrlAndTargetPathToRuntimeVariables() {
        OnFileDownloadStartedListener listener = new OnFileDownloadStartedListener();
        ListenerInstance instance = listener.createFreshInstance();
        instance.registerSelfToParent();

        listener.onFileDownloadStarted("https://example.com/am_update.arsa", "/game/config/downloads/am_update.arsa");

        Map<String, Supplier<String>> variables = instance.getActionScript().getValuePlaceholders();
        assertEquals("https://example.com/am_update.arsa", variables.get("download_url").get());
        assertEquals("/game/config/downloads/am_update.arsa", variables.get("target_file_path").get());
        assertEquals("https://example.com/am_update.arsa|/game/config/downloads/am_update.arsa", ValuePlaceholderHolder.applyValuePlaceholders(String.join("|", EXPECTED_VARIABLE_NAMES), variables));
    }

    @Test
    void eventWithoutListeningInstancesIsNotCached() {
        OnFileDownloadStartedListener listener = new OnFileDownloadStartedListener();

        listener.onFileDownloadStarted("https://example.com/ignored.txt", "/game/ignored.txt");
        ListenerInstance instance = listener.createFreshInstance();
        instance.registerSelfToParent();

        Map<String, Supplier<String>> variables = instance.getActionScript().getValuePlaceholders();
        assertNotEquals("https://example.com/ignored.txt", variables.get("download_url").get());
        assertNotEquals("/game/ignored.txt", variables.get("target_file_path").get());
    }

}

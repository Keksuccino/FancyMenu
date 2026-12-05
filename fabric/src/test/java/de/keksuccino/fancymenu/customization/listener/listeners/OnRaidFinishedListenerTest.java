package de.keksuccino.fancymenu.customization.listener.listeners;

import de.keksuccino.fancymenu.customization.listener.ListenerInstance;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class OnRaidFinishedListenerTest {


    @Test
    void raidResultReflectsHowTheRaidEnded() {
        OnRaidFinishedListener listener = new OnRaidFinishedListener();
        ListenerInstance instance = listener.createFreshInstance();
        instance.registerSelfToParent();

        listener.onRaidFinished(true);
        assertEquals(OnRaidFinishedListener.RESULT_VICTORY, raidResultOf(instance));

        listener.onRaidFinished(false);
        assertEquals(OnRaidFinishedListener.RESULT_DEFEAT, raidResultOf(instance));
    }

    @Test
    void raidResultIsOnlyCachedWhileSomeoneListens() {
        OnRaidFinishedListener listener = new OnRaidFinishedListener();
        listener.onRaidFinished(true);

        ListenerInstance instance = listener.createFreshInstance();
        instance.registerSelfToParent();

        assertEquals("ERROR", raidResultOf(instance));
    }

    private static String raidResultOf(ListenerInstance instance) {
        return instance.getActionScript().getValuePlaceholders().get("raid_result").get();
    }

}

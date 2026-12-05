package de.keksuccino.fancymenu.customization.action.actions.other;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ReloadResourcePacksActionTest {

    @Test
    void reloadCooldownRejectsTriggersUntilTheInclusiveFiveSecondBoundary() {
        ReloadResourcePacksAction.ReloadCooldown cooldown = new ReloadResourcePacksAction.ReloadCooldown(ReloadResourcePacksAction.RELOAD_COOLDOWN_MILLIS);
        long firstTrigger = 10_000L;

        assertTrue(cooldown.tryTrigger(firstTrigger));
        assertFalse(cooldown.tryTrigger(firstTrigger));
        assertFalse(cooldown.tryTrigger(firstTrigger + ReloadResourcePacksAction.RELOAD_COOLDOWN_MILLIS - 1L));
        assertTrue(cooldown.tryTrigger(firstTrigger + ReloadResourcePacksAction.RELOAD_COOLDOWN_MILLIS));
    }

    @Test
    void rejectedReloadTriggersDoNotExtendTheCooldown() {
        ReloadResourcePacksAction.ReloadCooldown cooldown = new ReloadResourcePacksAction.ReloadCooldown(ReloadResourcePacksAction.RELOAD_COOLDOWN_MILLIS);
        long firstTrigger = 10_000L;

        assertTrue(cooldown.tryTrigger(firstTrigger));
        assertFalse(cooldown.tryTrigger(firstTrigger + 4000L));
        assertTrue(cooldown.tryTrigger(firstTrigger + ReloadResourcePacksAction.RELOAD_COOLDOWN_MILLIS));
    }

}

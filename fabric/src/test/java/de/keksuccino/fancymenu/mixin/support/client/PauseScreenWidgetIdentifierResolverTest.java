package de.keksuccino.fancymenu.mixin.support.client;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

class PauseScreenWidgetIdentifierResolverTest {

    @Test
    void directLayoutUsesStandaloneIdentifiers() {
        assertEquals("pause_send_feedback_button", PauseScreenWidgetIdentifierResolver.resolve("menu.sendFeedback", true, true));
        assertEquals("pause_report_bugs_button", PauseScreenWidgetIdentifierResolver.resolve("menu.reportBugs", true, true));
    }

    @Test
    void replacementLayoutInheritsStandaloneIdentifiers() {
        assertEquals("pause_send_feedback_button", PauseScreenWidgetIdentifierResolver.resolve("menu.feedback", false, false));
        assertEquals("pause_report_bugs_button", PauseScreenWidgetIdentifierResolver.resolve("menu.server_links", false, false));
    }

    @Test
    void coexistingVariantsKeepDistinctIdentifiers() {
        assertEquals("pause_feedback_button", PauseScreenWidgetIdentifierResolver.resolve("menu.feedback", true, true));
        assertEquals("pause_server_links_button", PauseScreenWidgetIdentifierResolver.resolve("menu.server_links", true, true));
    }

    @Test
    void partiallyCoexistingVariantsResolveIndependently() {
        assertEquals("pause_feedback_button", PauseScreenWidgetIdentifierResolver.resolve("menu.feedback", true, false));
        assertEquals("pause_report_bugs_button", PauseScreenWidgetIdentifierResolver.resolve("menu.server_links", true, false));
        assertEquals("pause_send_feedback_button", PauseScreenWidgetIdentifierResolver.resolve("menu.feedback", false, true));
        assertEquals("pause_server_links_button", PauseScreenWidgetIdentifierResolver.resolve("menu.server_links", false, true));
    }

    @Test
    void playerReportingAndLanButtonHaveSeparateIdentifiers() {
        assertEquals("pause_player_reporting_button", PauseScreenWidgetIdentifierResolver.resolve("menu.playerReporting", true, true));
        assertEquals("pause_share_to_lan_button", PauseScreenWidgetIdentifierResolver.resolve("menu.shareToLan", true, true));
    }

    @Test
    void multiplayerOptionsButtonDoesNotShareCoexistingPlayerReportingIdentifier() {
        String multiplayerOptionsIdentifier = PauseScreenWidgetIdentifierResolver.resolve("menu.multiplayerOptions.button", true, true);
        String playerReportingIdentifier = PauseScreenWidgetIdentifierResolver.resolve("menu.playerReporting", true, true);

        assertNotEquals(playerReportingIdentifier, multiplayerOptionsIdentifier);
    }

}

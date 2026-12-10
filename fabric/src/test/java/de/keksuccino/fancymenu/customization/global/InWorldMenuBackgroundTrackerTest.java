package de.keksuccino.fancymenu.customization.global;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class InWorldMenuBackgroundTrackerTest {

    @BeforeEach
    @AfterEach
    void resetFrameState() {
        InWorldMenuBackgroundTracker.setLevelRenderedThisFrame(false);
    }

    @Test
    void worldIsVisibleBehindMenuWhenLevelRendersWithoutPanorama() {
        InWorldMenuBackgroundTracker.setLevelRenderedThisFrame(true);

        assertTrue(InWorldMenuBackgroundTracker.isWorldVisibleBehindMenu(false, false));
    }

    @Test
    void worldIsNotVisibleWhenNoLevelRenders() {
        assertFalse(InWorldMenuBackgroundTracker.isWorldVisibleBehindMenu(false, false));
    }

    @Test
    void panoramaOfLoadingScreensCoversRenderedLevel() {
        InWorldMenuBackgroundTracker.setLevelRenderedThisFrame(true);

        assertFalse(InWorldMenuBackgroundTracker.isWorldVisibleBehindMenu(true, false));
    }

    @Test
    void pipWindowBodyCoversRenderedLevel() {
        InWorldMenuBackgroundTracker.setLevelRenderedThisFrame(true);

        assertFalse(InWorldMenuBackgroundTracker.isWorldVisibleBehindMenu(false, true));
    }

    @Test
    void frameWithoutLevelRenderingResetsPreviousFrame() {
        InWorldMenuBackgroundTracker.setLevelRenderedThisFrame(true);
        InWorldMenuBackgroundTracker.setLevelRenderedThisFrame(false);

        assertFalse(InWorldMenuBackgroundTracker.isWorldVisibleBehindMenu(false, false));
    }

}

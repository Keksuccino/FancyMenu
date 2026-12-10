package de.keksuccino.fancymenu.customization.global;

/**
 * Tracks if the world is visible behind the menu background of a screen, so the global menu background never covers it.<br>
 * In a world, Vanilla renders a transparent in-world menu background over the world, which is visually no background at all.<br>
 * Vanilla also uses that in-world background when something else is behind the menu, like the panorama of world loading screens
 * or the empty frame of the "Saving world" screen. The global menu background still replaces it there.
 */
public final class InWorldMenuBackgroundTracker {

    private static boolean levelRenderedThisFrame = false;

    private InWorldMenuBackgroundTracker() {
    }

    /**
     * Sets if the game renders the level in the current frame. Has to get set every frame, before screens render their background.
     */
    public static void setLevelRenderedThisFrame(boolean rendered) {
        levelRenderedThisFrame = rendered;
    }

    /**
     * @param panoramaRenderedBehindMenu if the screen rendered a panorama in its current render pass, which covers the world behind its menu background
     * @param renderedInPiPWindow if the screen renders inside a PiP window, which draws its own body background behind the screen
     * @return {@code true} if the world is visible behind the menu background, so Vanilla's transparent in-world background has to stay.
     */
    public static boolean isWorldVisibleBehindMenu(boolean panoramaRenderedBehindMenu, boolean renderedInPiPWindow) {
        return levelRenderedThisFrame && !panoramaRenderedBehindMenu && !renderedInPiPWindow;
    }

}

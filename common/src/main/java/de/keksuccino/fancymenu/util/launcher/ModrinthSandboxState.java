package de.keksuccino.fancymenu.util.launcher;

import org.jetbrains.annotations.NotNull;

/**
 * If the Modrinth App runs the game in its sandbox (a Beta feature), which only lets the game access the instance folder and the
 * folders the user allowed in the sandbox settings of the app.
 */
public enum ModrinthSandboxState {

    /** The launch arguments contain the settings of the sandbox agent, which the Modrinth App only adds to sandboxed launches. */
    SANDBOXED("on"),
    /** The launch arguments don't show the sandbox, but FancyMenu can't access the Modrinth App folder like the sandbox would block it. */
    PROBABLY_SANDBOXED("probably on (FancyMenu can't access the Modrinth App folder)"),
    NOT_SANDBOXED("off"),
    /** The game folder is not in the folder the Modrinth App keeps its instances in, so FancyMenu can't find the app folder. */
    UNKNOWN("unknown");

    private final String description;

    ModrinthSandboxState(@NotNull String description) {
        this.description = description;
    }

    @NotNull
    public String getDescription() {
        return this.description;
    }

    public boolean isProbablySandboxed() {
        return (this == SANDBOXED) || (this == PROBABLY_SANDBOXED);
    }

}

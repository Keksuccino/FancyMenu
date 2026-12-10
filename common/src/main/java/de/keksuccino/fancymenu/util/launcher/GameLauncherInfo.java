package de.keksuccino.fancymenu.util.launcher;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * The launcher that started the game.
 *
 * @param launcher        The launcher, or NULL if FancyMenu doesn't know it.
 * @param brand           The brand the launcher passed to the game, or NULL if it passed none.
 * @param brandVersion    The version the launcher passed along with its brand, or NULL if it passed none.
 * @param modrinthSandbox If the game runs in the sandbox of the Modrinth App, or NULL if another launcher started the game.
 */
public record GameLauncherInfo(@Nullable GameLauncher launcher, @Nullable String brand, @Nullable String brandVersion, @Nullable ModrinthSandboxState modrinthSandbox) {

    /**
     * @return The launcher and its version, like "Modrinth App 0.24.1", or "CurseForge App (started through Official Minecraft Launcher 2.9.1)"
     * when one launcher starts the game through another one.
     */
    @NotNull
    public String describe() {
        if (this.launcher == null) {
            return (this.brand == null) ? "unknown" : (this.describeBrand() + " (a launcher FancyMenu doesn't know)");
        }
        if ((this.brand == null) || this.launcher.matchesBrand(this.brand)) {
            return this.launcher.getDisplayName() + ((this.brand != null) && (this.brandVersion != null) ? " " + this.brandVersion : "");
        }
        GameLauncher brandLauncher = GameLauncher.fromBrand(this.brand);
        if (brandLauncher != null) {
            return this.launcher.getDisplayName() + " (started through " + brandLauncher.getDisplayName() + ((this.brandVersion != null) ? " " + this.brandVersion : "") + ")";
        }
        return this.launcher.getDisplayName() + " (launcher brand: " + this.describeBrand() + ")";
    }

    /**
     * @return The launcher like {@link #describe()}, followed by the sandbox state if the Modrinth App started the game.
     */
    @NotNull
    public String describeWithSandbox() {
        if (this.modrinthSandbox == null) return this.describe();
        return this.describe() + ", Modrinth App sandbox: " + this.modrinthSandbox.getDescription();
    }

    @NotNull
    private String describeBrand() {
        return (this.brandVersion != null) ? (this.brand + " " + this.brandVersion) : String.valueOf(this.brand);
    }

}

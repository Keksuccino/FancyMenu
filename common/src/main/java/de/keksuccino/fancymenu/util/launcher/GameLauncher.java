package de.keksuccino.fancymenu.util.launcher;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Launchers FancyMenu knows, with the brand they pass to the game in the {@code minecraft.launcher.brand} system property.
 */
public enum GameLauncher {

    MODRINTH_APP("Modrinth App", "theseus"),
    CURSEFORGE_APP("CurseForge App", "CurseForge"),
    PRISM_LAUNCHER("Prism Launcher", "PrismLauncher"),
    MULTIMC("MultiMC", null),
    ATLAUNCHER("ATLauncher", "ATLauncher"),
    GDLAUNCHER("GDLauncher", "GDLauncher"),
    FTB_APP("FTB App", "FTBApp"),
    TECHNIC_LAUNCHER("Technic Launcher", "technic"),
    HMCL("HMCL (Hello Minecraft! Launcher)", "HMCL"),
    PCL("PCL (Plain Craft Launcher)", "PCL"),
    /** Its brand contains its version, like {@code XMCL (0.50.1)}. */
    X_MINECRAFT_LAUNCHER("X Minecraft Launcher", "XMCL"),
    OFFICIAL_LAUNCHER("Official Minecraft Launcher", "minecraft-launcher"),
    DEVELOPMENT_ENVIRONMENT("Development environment (IDE or Gradle)", null);

    private final String displayName;
    @Nullable
    private final String brand;

    GameLauncher(@NotNull String displayName, @Nullable String brand) {
        this.displayName = displayName;
        this.brand = brand;
    }

    @NotNull
    public String getDisplayName() {
        return this.displayName;
    }

    /**
     * @return If the brand is the brand of this launcher, or starts with it followed by a space.
     */
    public boolean matchesBrand(@Nullable String brand) {
        if ((brand == null) || (this.brand == null)) return false;
        int length = this.brand.length();
        if (brand.length() == length) return brand.equalsIgnoreCase(this.brand);
        return (brand.length() > length) && (brand.charAt(length) == ' ') && brand.regionMatches(true, 0, this.brand, 0, length);
    }

    /**
     * @return The launcher the brand belongs to, or NULL if FancyMenu doesn't know the brand.
     */
    @Nullable
    public static GameLauncher fromBrand(@Nullable String brand) {
        if (brand == null) return null;
        for (GameLauncher launcher : values()) {
            if (launcher.matchesBrand(brand)) return launcher;
        }
        return null;
    }

}

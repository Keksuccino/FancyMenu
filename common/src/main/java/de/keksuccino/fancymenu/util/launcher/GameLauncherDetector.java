package de.keksuccino.fancymenu.util.launcher;

import de.keksuccino.fancymenu.platform.Services;
import de.keksuccino.fancymenu.util.file.GameDirectoryUtils;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.io.IOException;
import java.nio.file.DirectoryIteratorException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import java.util.function.UnaryOperator;

/**
 * Finds out which launcher started the game, from the system properties and main class the launcher starts the game with,
 * and from files it keeps in the game folder.
 */
public final class GameLauncherDetector {

    private static final Logger LOGGER = LogManager.getLogger();

    private static final String BRAND_PROPERTY = "minecraft.launcher.brand";
    private static final String BRAND_VERSION_PROPERTY = "minecraft.launcher.version";
    /** Set by Java: the main class, followed by the program arguments. These contain the access token of the player, so never log them. */
    private static final String JAVA_COMMAND_PROPERTY = "sun.java.command";
    /** The Modrinth App passes it to every launch, sandboxed or not. */
    private static final String MODRINTH_IPC_PORT_PROPERTY = "modrinth.internal.ipc.port";
    private static final String MODRINTH_MAIN_CLASS = "com.modrinth.theseus.MinecraftLaunch";
    /** The Modrinth App only adds its sandbox agent and the settings of the agent to sandboxed launches. */
    private static final String MODRINTH_SANDBOX_AGENT_PORT_PROPERTY = "modrinth.sandboxagent.port";
    /** The folder in the Modrinth App folder that holds the game folders of all instances. */
    private static final String MODRINTH_INSTANCES_FOLDER = "profiles";
    /** The only folders of the Modrinth App folder that the sandbox lets the game see. */
    private static final Set<String> MODRINTH_SANDBOX_SHARED_FOLDERS = Set.of("meta", MODRINTH_INSTANCES_FOLDER, "instance-data");
    private static final String PRISM_INSTANCE_NAME_PROPERTY = "org.prismlauncher.instance.name";
    private static final String PRISM_PACKAGE = "org.prismlauncher.";
    private static final String MULTIMC_INSTANCE_TITLE_PROPERTY = "multimc.instance.title";
    private static final String MULTIMC_PACKAGE = "org.multimc.";
    private static final String CURSEFORGE_INSTANCE_FILE = "minecraftinstance.json";

    @Nullable
    private static GameLauncherInfo launcherInfo;

    private GameLauncherDetector() {
    }

    /**
     * Detects the launcher the first time it gets called. The launcher can't change while the game runs.
     */
    @NotNull
    public static synchronized GameLauncherInfo getLauncherInfo() {
        if (launcherInfo == null) {
            launcherInfo = detect(System::getProperty, getGameDirectory(), Services.PLATFORM.isDevelopmentEnvironment());
        }
        return launcherInfo;
    }

    @Nullable
    private static Path getGameDirectory() {
        try {
            return GameDirectoryUtils.getGameDirectory().toPath().toAbsolutePath().normalize();
        } catch (Exception ex) {
            LOGGER.error("[FANCYMENU] Failed to get the game directory to detect the game launcher!", ex);
            return null;
        }
    }

    @NotNull
    static GameLauncherInfo detect(@NotNull UnaryOperator<String> systemProperties, @Nullable Path gameDirectory, boolean developmentEnvironment) {
        String brand = trimToNull(systemProperties.apply(BRAND_PROPERTY));
        String brandVersion = getBrandVersion(brand, trimToNull(systemProperties.apply(BRAND_VERSION_PROPERTY)));
        GameLauncher launcher = findLauncher(systemProperties, brand, gameDirectory, developmentEnvironment);
        ModrinthSandboxState sandbox = (launcher == GameLauncher.MODRINTH_APP) ? detectModrinthSandbox(systemProperties, gameDirectory) : null;
        return new GameLauncherInfo(launcher, brand, brandVersion, sandbox);
    }

    @Nullable
    private static GameLauncher findLauncher(@NotNull UnaryOperator<String> systemProperties, @Nullable String brand, @Nullable Path gameDirectory, boolean developmentEnvironment) {
        if (developmentEnvironment) return GameLauncher.DEVELOPMENT_ENVIRONMENT;
        // Main classes and properties come first, because forks of these launchers keep them, but pass their own brand
        String mainClass = getMainClass(systemProperties.apply(JAVA_COMMAND_PROPERTY));
        if ((systemProperties.apply(MODRINTH_IPC_PORT_PROPERTY) != null) || mainClass.equals(MODRINTH_MAIN_CLASS)) return GameLauncher.MODRINTH_APP;
        if ((systemProperties.apply(PRISM_INSTANCE_NAME_PROPERTY) != null) || mainClass.startsWith(PRISM_PACKAGE)) return GameLauncher.PRISM_LAUNCHER;
        // Prism Launcher sets this property too, so MultiMC has to come after it
        if ((systemProperties.apply(MULTIMC_INSTANCE_TITLE_PROPERTY) != null) || mainClass.startsWith(MULTIMC_PACKAGE)) return GameLauncher.MULTIMC;
        GameLauncher brandLauncher = GameLauncher.fromBrand(brand);
        if ((brandLauncher != null) && (brandLauncher != GameLauncher.OFFICIAL_LAUNCHER)) return brandLauncher;
        // The CurseForge App can start the game through the official launcher, which passes its own brand
        if ((gameDirectory != null) && Files.isRegularFile(gameDirectory.resolve(CURSEFORGE_INSTANCE_FILE))) return GameLauncher.CURSEFORGE_APP;
        return brandLauncher;
    }

    @NotNull
    private static ModrinthSandboxState detectModrinthSandbox(@NotNull UnaryOperator<String> systemProperties, @Nullable Path gameDirectory) {
        if (systemProperties.apply(MODRINTH_SANDBOX_AGENT_PORT_PROPERTY) != null) return ModrinthSandboxState.SANDBOXED;
        // Without the agent settings, the sandbox is still there if it blocks the Modrinth App folder, in case newer versions of the app stop passing them
        Path instancesFolder = (gameDirectory != null) ? gameDirectory.getParent() : null;
        Path appFolder = (instancesFolder != null) ? instancesFolder.getParent() : null;
        Path instancesFolderName = (instancesFolder != null) ? instancesFolder.getFileName() : null;
        if ((appFolder == null) || (instancesFolderName == null) || !instancesFolderName.toString().equals(MODRINTH_INSTANCES_FOLDER)) return ModrinthSandboxState.UNKNOWN;
        return canSeeModrinthAppFiles(appFolder) ? ModrinthSandboxState.NOT_SANDBOXED : ModrinthSandboxState.PROBABLY_SANDBOXED;
    }

    /**
     * The sandbox of macOS and Windows refuses to list the Modrinth App folder. The sandbox of Linux lists it, but only shows the folders it
     * shares with the game, while the real folder always has more, like the caches and the database of the app.
     *
     * @return If the game can list the Modrinth App folder and sees more than the folders the sandbox shares.
     */
    private static boolean canSeeModrinthAppFiles(@NotNull Path appFolder) {
        try (DirectoryStream<Path> entries = Files.newDirectoryStream(appFolder)) {
            for (Path entry : entries) {
                if (!MODRINTH_SANDBOX_SHARED_FOLDERS.contains(entry.getFileName().toString())) return true;
            }
            return false;
        } catch (IOException | DirectoryIteratorException | SecurityException ex) {
            return false;
        }
    }

    /**
     * @return The main class the game got started with, or an empty string if Java doesn't tell it.
     */
    @NotNull
    private static String getMainClass(@Nullable String javaCommand) {
        if (javaCommand == null) return "";
        javaCommand = javaCommand.strip();
        int space = javaCommand.indexOf(' ');
        return (space >= 0) ? javaCommand.substring(0, space) : javaCommand;
    }

    /**
     * X Minecraft Launcher passes its brand with the version in parentheses, like {@code XMCL (0.50.1)}, as both brand and version.
     *
     * @return The version, or NULL if the launcher passed no real version.
     */
    @Nullable
    private static String getBrandVersion(@Nullable String brand, @Nullable String brandVersion) {
        if ((brandVersion == null) || !brandVersion.equalsIgnoreCase(brand)) return brandVersion;
        int open = brandVersion.lastIndexOf('(');
        if ((open < 0) || !brandVersion.endsWith(")")) return null;
        return trimToNull(brandVersion.substring(open + 1, brandVersion.length() - 1));
    }

    @Nullable
    private static String trimToNull(@Nullable String s) {
        if (s == null) return null;
        s = s.strip();
        return s.isEmpty() ? null : s;
    }

}

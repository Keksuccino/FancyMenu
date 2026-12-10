package de.keksuccino.fancymenu.util.launcher;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFileAttributeView;
import java.nio.file.attribute.PosixFilePermission;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeFalse;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class GameLauncherDetectorTest {

    private static final String MODRINTH_COMMAND = "com.modrinth.theseus.MinecraftLaunch net.fabricmc.loader.impl.launch.knot.KnotClient --username Player --accessToken secret";

    @TempDir
    Path tempDir;

    @Test
    void modrinthLaunchWithSandboxAgentIsSandboxed() throws IOException {
        Path gameDirectory = this.createModrinthInstance("app.db", "caches", "meta");
        Map<String, String> properties = modrinthProperties();
        properties.put("modrinth.sandboxagent.port", "28881");

        GameLauncherInfo info = detect(properties, gameDirectory);

        assertEquals(GameLauncher.MODRINTH_APP, info.launcher());
        assertEquals("0.24.1", info.brandVersion());
        assertEquals(ModrinthSandboxState.SANDBOXED, info.modrinthSandbox());
    }

    @Test
    void modrinthLaunchThatCanSeeTheAppFilesIsNotSandboxed() throws IOException {
        Path gameDirectory = this.createModrinthInstance("app.db", "caches", "meta", "instance-data");

        assertEquals(ModrinthSandboxState.NOT_SANDBOXED, detect(modrinthProperties(), gameDirectory).modrinthSandbox());
    }

    @Test
    void modrinthLaunchThatOnlySeesTheSharedFoldersIsProbablySandboxed() throws IOException {
        Path gameDirectory = this.createModrinthInstance("meta", "instance-data");

        assertEquals(ModrinthSandboxState.PROBABLY_SANDBOXED, detect(modrinthProperties(), gameDirectory).modrinthSandbox());
    }

    @Test
    void modrinthLaunchThatCantListTheAppFolderIsProbablySandboxed() throws IOException {
        Path gameDirectory = this.createModrinthInstance("app.db", "caches");
        Path appFolder = gameDirectory.getParent().getParent();
        PosixFileAttributeView view = Files.getFileAttributeView(appFolder, PosixFileAttributeView.class);
        assumeTrue(view != null, "Needs POSIX file permissions");
        Set<PosixFilePermission> permissions = view.readAttributes().permissions();
        try {
            view.setPermissions(Set.of());
            assumeFalse(Files.isReadable(appFolder), "The test user can read folders without permissions");

            assertEquals(ModrinthSandboxState.PROBABLY_SANDBOXED, detect(modrinthProperties(), gameDirectory).modrinthSandbox());
        } finally {
            view.setPermissions(permissions);
        }
    }

    @Test
    void modrinthLaunchOutsideOfTheProfilesFolderHasUnknownSandbox() throws IOException {
        Path gameDirectory = Files.createDirectories(this.tempDir.resolve("instances").resolve("Test"));

        assertEquals(ModrinthSandboxState.UNKNOWN, detect(modrinthProperties(), gameDirectory).modrinthSandbox());
    }

    @Test
    void modrinthAppIsRecognizedByItsMainClassAlone() throws IOException {
        Path gameDirectory = this.createModrinthInstance("app.db");
        Map<String, String> properties = new HashMap<>();
        properties.put("sun.java.command", MODRINTH_COMMAND);

        GameLauncherInfo info = detect(properties, gameDirectory);

        assertEquals(GameLauncher.MODRINTH_APP, info.launcher());
        assertNull(info.brand());
        assertEquals(ModrinthSandboxState.NOT_SANDBOXED, info.modrinthSandbox());
    }

    @Test
    void prismLauncherForkWithItsOwnBrandIsPrismLauncher() {
        Map<String, String> properties = new HashMap<>();
        properties.put("sun.java.command", "org.prismlauncher.EntryPoint");
        properties.put("org.prismlauncher.instance.name", "Test");
        properties.put("multimc.instance.title", "Test");
        properties.put("minecraft.launcher.brand", "SomePrismFork");
        properties.put("minecraft.launcher.version", "1.0");

        GameLauncherInfo info = detect(properties, this.tempDir);

        assertEquals(GameLauncher.PRISM_LAUNCHER, info.launcher());
        assertNull(info.modrinthSandbox());
        assertTrue(info.describe().contains("SomePrismFork 1.0"));
    }

    @Test
    void multimcIsRecognizedByItsMainClass() {
        Map<String, String> properties = new HashMap<>();
        properties.put("sun.java.command", "org.multimc.EntryPoint");

        assertEquals(GameLauncher.MULTIMC, detect(properties, this.tempDir).launcher());
    }

    @Test
    void curseForgeThroughTheOfficialLauncherIsRecognizedByItsInstanceFile() throws IOException {
        Files.writeString(this.tempDir.resolve("minecraftinstance.json"), "{}");
        Map<String, String> properties = new HashMap<>();
        properties.put("minecraft.launcher.brand", "minecraft-launcher");
        properties.put("minecraft.launcher.version", "2.9.1");

        GameLauncherInfo info = detect(properties, this.tempDir);

        assertEquals(GameLauncher.CURSEFORGE_APP, info.launcher());
        assertEquals("minecraft-launcher", info.brand());
    }

    @Test
    void officialLauncherWithoutCurseForgeFilesIsTheOfficialLauncher() {
        Map<String, String> properties = new HashMap<>();
        properties.put("minecraft.launcher.brand", "minecraft-launcher");

        assertEquals(GameLauncher.OFFICIAL_LAUNCHER, detect(properties, this.tempDir).launcher());
    }

    @ParameterizedTest
    @CsvSource({
            "theseus, MODRINTH_APP",
            "CurseForge, CURSEFORGE_APP",
            "PrismLauncher, PRISM_LAUNCHER",
            "ATLauncher, ATLAUNCHER",
            "GDLauncher, GDLAUNCHER",
            "FTBApp, FTB_APP",
            "technic, TECHNIC_LAUNCHER",
            "HMCL, HMCL",
            "PCL, PCL",
            "XMCL (0.50.1), X_MINECRAFT_LAUNCHER",
            "minecraft-launcher, OFFICIAL_LAUNCHER"
    })
    void knownBrandsBelongToTheirLaunchers(String brand, GameLauncher launcher) {
        Map<String, String> properties = new HashMap<>();
        properties.put("minecraft.launcher.brand", brand);

        assertEquals(launcher, detect(properties, this.tempDir).launcher());
    }

    @Test
    void brandsOnlyMatchWholeWords() {
        assertNull(GameLauncher.fromBrand("PCLauncher"));
        assertNull(GameLauncher.fromBrand("XMCLX"));
        assertEquals(GameLauncher.HMCL, GameLauncher.fromBrand("hmcl"));
    }

    @Test
    void versionOfXMinecraftLauncherGetsTakenFromItsBrand() {
        Map<String, String> properties = new HashMap<>();
        properties.put("minecraft.launcher.brand", "XMCL (0.50.1)");
        properties.put("minecraft.launcher.version", "XMCL (0.50.1)");

        assertEquals("0.50.1", detect(properties, this.tempDir).brandVersion());
    }

    @Test
    void unknownBrandKeepsTheBrandWithoutLauncher() {
        Map<String, String> properties = new HashMap<>();
        properties.put("minecraft.launcher.brand", "SomeLauncher");
        properties.put("minecraft.launcher.version", "3.2");

        GameLauncherInfo info = detect(properties, this.tempDir);

        assertNull(info.launcher());
        assertEquals("SomeLauncher", info.brand());
        assertTrue(info.describe().contains("SomeLauncher 3.2"));
    }

    @Test
    void gameWithoutLauncherSignsHasNoLauncher() {
        Map<String, String> properties = new HashMap<>();
        properties.put("sun.java.command", "net.minecraft.client.main.Main --accessToken secret");
        properties.put("minecraft.launcher.brand", "  ");

        GameLauncherInfo info = detect(properties, this.tempDir);

        assertNull(info.launcher());
        assertNull(info.brand());
        assertNull(info.modrinthSandbox());
    }

    @Test
    void developmentEnvironmentWinsOverEverythingElse() {
        GameLauncherInfo info = GameLauncherDetector.detect(modrinthProperties()::get, this.tempDir, true);

        assertEquals(GameLauncher.DEVELOPMENT_ENVIRONMENT, info.launcher());
        assertNull(info.modrinthSandbox());
    }

    private static GameLauncherInfo detect(Map<String, String> properties, Path gameDirectory) {
        return GameLauncherDetector.detect(properties::get, gameDirectory, false);
    }

    private static Map<String, String> modrinthProperties() {
        Map<String, String> properties = new HashMap<>();
        properties.put("sun.java.command", MODRINTH_COMMAND);
        properties.put("minecraft.launcher.brand", "theseus");
        properties.put("minecraft.launcher.version", "0.24.1");
        properties.put("modrinth.internal.ipc.host", "127.0.0.1");
        properties.put("modrinth.internal.ipc.port", "52345");
        return properties;
    }

    /**
     * Creates a Modrinth App folder with the given entries, and the game folder of an instance in its profiles folder.
     */
    private Path createModrinthInstance(String... appFolderEntries) throws IOException {
        Path appFolder = this.tempDir.resolve("ModrinthApp");
        for (String entry : appFolderEntries) {
            if (entry.contains(".")) {
                Files.createDirectories(appFolder);
                Files.writeString(appFolder.resolve(entry), "");
            } else {
                Files.createDirectories(appFolder.resolve(entry));
            }
        }
        return Files.createDirectories(appFolder.resolve("profiles").resolve("Test"));
    }

}

package de.keksuccino.fancymenu.util.file;

import de.keksuccino.fancymenu.util.safety.SafetyBlockedException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Checks that FancyMenu only opens folders and harmless file types, and that nothing can read the restricted folders of the game,
 * the launcher or the mod loaders. Nothing gets opened for real, only the checks run.
 */
class SafeFileAccessTest {

    @TempDir
    Path temporaryDirectory;

    private Path gameRoot;
    private Path minecraftRoot;

    @BeforeEach
    void setUp() throws Exception {
        this.gameRoot = Files.createDirectory(this.temporaryDirectory.resolve("game"));
        this.minecraftRoot = Files.createDirectory(this.temporaryDirectory.resolve("minecraft"));
    }

    @Test
    void opensOnlyFoldersAndHarmlessFileTypes() throws Exception {
        Path text = Files.writeString(this.gameRoot.resolve("notes.txt"), "notes");
        Path image = Files.writeString(this.gameRoot.resolve("logo.PNG"), "png");
        Path folder = Files.createDirectory(this.gameRoot.resolve("screenshots"));
        Path script = Files.writeString(this.gameRoot.resolve("run.cmd"), "@echo off");
        Path appBundle = Files.createDirectory(this.gameRoot.resolve("Game.app"));
        Path shortcut = Files.writeString(this.gameRoot.resolve("link.url"), "[InternetShortcut]");

        assertAll(
                () -> assertEquals(text.toRealPath(), FileUtils.requireOpenable(text, "/notes.txt")),
                () -> assertDoesNotThrow(() -> FileUtils.requireOpenable(image, "/logo.PNG")),
                () -> assertDoesNotThrow(() -> FileUtils.requireOpenable(folder, "/screenshots")),
                () -> assertUnsafeToOpen(() -> FileUtils.requireOpenable(script, "/run.cmd")),
                () -> assertUnsafeToOpen(() -> FileUtils.requireOpenable(appBundle, "/Game.app")),
                () -> assertUnsafeToOpen(() -> FileUtils.requireOpenable(shortcut, "/link.url")));
    }

    @Test
    void openingFollowsLinksToSeeWhatReallyGetsOpened() throws Exception {
        Path script = Files.writeString(this.gameRoot.resolve("payload.cmd"), "@echo off");
        Path harmlessLookingLink = this.gameRoot.resolve("readme.txt");
        createSymbolicLinkOrSkip(harmlessLookingLink, script);

        SafetyBlockedException blocked = assertThrows(SafetyBlockedException.class, () -> FileUtils.requireOpenable(harmlessLookingLink, "/readme.txt"));
        assertEquals("/readme.txt", blocked.getTarget());
    }

    @Test
    void localSourcesCanNotReadRestrictedFoldersButOtherGameAndLauncherFiles() throws Exception {
        Files.createDirectories(this.gameRoot.resolve("bin"));
        Files.writeString(this.gameRoot.resolve("bin/natives.dll"), "native");
        Files.createDirectories(this.minecraftRoot.resolve(".fabric/processedMods"));
        Files.createDirectories(this.gameRoot.resolve("versions"));
        Files.writeString(this.gameRoot.resolve("versions/version.json"), "version");
        Files.writeString(this.minecraftRoot.resolve("launcher_profiles.json"), "profiles");
        LocalSourcePathResolver resolver = LocalSourcePathResolver.createForGameAndMinecraftDirectories(this.gameRoot, this.minecraftRoot);

        assertAll(
                () -> assertRestricted(() -> resolver.resolve("bin/natives.dll")),
                () -> assertRestricted(() -> resolver.resolve("/Bin/natives.dll")),
                () -> assertRestricted(() -> resolver.resolve(".minecraft/.fabric/processedMods/mod.jar")),
                () -> assertRestricted(() -> resolver.resolve("/.cache/jij/mod.jar")),
                () -> assertDoesNotThrow(() -> resolver.resolve("versions/version.json")),
                () -> assertDoesNotThrow(() -> resolver.resolve(".minecraft/launcher_profiles.json")));
    }

    @Test
    void pathsThatJustGotOpenedCanNotChangeForAFewSeconds() throws Exception {
        Path openedFolder = Files.createDirectories(this.gameRoot.resolve("config/opened.rdp"));
        GameDirectoryActionPathResolver resolver = GameDirectoryActionPathResolverFixture.create(this.gameRoot, this.minecraftRoot);
        RecentlyOpenedPaths.add(openedFolder.toRealPath());

        assertAll(
                () -> assertRecentlyOpened(() -> resolver.resolve("/config/opened.rdp").requireChangeAccess()),
                () -> assertRecentlyOpened(() -> resolver.resolve("/config/opened.rdp").requireCreateAccess()),
                () -> assertRecentlyOpened(() -> resolver.resolve("/config").requireChangeAccess()),
                () -> assertDoesNotThrow(() -> resolver.resolve("/config/opened.rdp/inside.txt").requireCreateAccess()),
                () -> assertDoesNotThrow(() -> resolver.resolve("/config/other.txt").requireCreateAccess()));
    }

    private static void assertUnsafeToOpen(Executable executable) {
        assertEquals(SafetyBlockedException.Reason.UNSAFE_FILE_TYPE, assertThrows(SafetyBlockedException.class, executable).getReason());
    }

    private static void assertRecentlyOpened(Executable executable) {
        assertEquals(SafetyBlockedException.Reason.RECENTLY_OPENED, assertThrows(SafetyBlockedException.class, executable).getReason());
    }

    private static void assertRestricted(Executable executable) {
        assertEquals(SafetyBlockedException.Reason.RESTRICTED_FOLDER, assertThrows(SafetyBlockedException.class, executable).getReason());
    }

    private static void createSymbolicLinkOrSkip(Path link, Path target) {
        try {
            Files.createSymbolicLink(link, target);
        } catch (IOException | UnsupportedOperationException | SecurityException ex) {
            assumeTrue(false, "Symbolic links are unavailable in this test environment: " + ex.getMessage());
        }
    }

}

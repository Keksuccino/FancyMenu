package de.keksuccino.fancymenu.util.file;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FileTypeRulesTest {

    @TempDir
    Path temporaryDirectory;

    @Test
    void opensOnlyImagesAudioVideoAndTextFiles() {
        for (String name : List.of("image.png", "photo.JPG", "track.ogg", "clip.mp4", "notes.txt", "config.json", "settings.TOML", "latest.log", "pack.mcmeta", "notes.txt.")) {
            assertTrue(FileTypeRules.isOpenableFileName(name), name);
        }
        for (String name : List.of("program.exe", "script.cmd", "script.bat", "shortcut.lnk", "link.url", "page.html", "image.svg", "document.pdf", "sheet.csv",
                "macros.docm", "archive.zip", "mod.jar", "notes.txt.exe", "no_extension", ".hidden", "script.ps1", "app.hta", "launcher.desktop")) {
            assertFalse(FileTypeRules.isOpenableFileName(name), name);
        }
    }

    @Test
    void recognizesProgramsScriptsAndAppBundlesInAnySpelling() {
        for (String name : List.of("program.exe", "SCRIPT.CMD", "script.bat", "script.cmd.", "script.cmd. .", "mod.jar", "Main.class", "native.dll", "libexample.so",
                "libexample.so.1", "libexample.so.1.2", "native.dylib", "script.vb\u017F", "image.p\u0131f", "Game.app", "run.command", "run.sh", "launcher.desktop", "tool.py", "shortcut.lnk", "link.url", "macros.xlsm", "installer.msi")) {
            assertTrue(FileTypeRules.isProgramName(name), name);
        }
        for (String name : List.of("mod.jar.disabled", "notes.txt", "image.png", "config.json", "archive.zip", "README", "solution.something", "jar", "my.so.config.json", "also.so.txt")) {
            assertFalse(FileTypeRules.isProgramName(name), name);
        }
    }

    @Test
    void normalizesNamesLikeFileSystemsCompareThem() {
        assertAll(
                () -> assertEquals("mods", FileTypeRules.normalizeName("MODS")),
                () -> assertEquals("mods", FileTypeRules.normalizeName("mods. .")),
                () -> assertEquals("mods", FileTypeRules.normalizeName("mod\u017F")),
                () -> assertEquals("mods", FileTypeRules.normalizeName("mo\u200Bds\uFEFF")),
                () -> assertEquals("bin", FileTypeRules.normalizeName("b\u0131n")),
                () -> assertEquals("launcher_profiles.json", FileTypeRules.normalizeName("Launcher_Profiles.JSON ")));
    }

    @Test
    void opensNormalFoldersButNoAppBundlesOrShellObjects() throws Exception {
        Path normalFolder = Files.createDirectory(this.temporaryDirectory.resolve("screenshots"));
        Path dottedFolder = Files.createDirectory(this.temporaryDirectory.resolve("1.21.11"));
        Path namedBundle = Files.createDirectory(this.temporaryDirectory.resolve("Game.app"));
        Path unnamedBundle = Files.createDirectories(this.temporaryDirectory.resolve("innocent/Contents"));
        Files.writeString(unnamedBundle.resolve("Info.plist"), "<plist/>");
        Path shellObject = Files.createDirectory(this.temporaryDirectory.resolve("folder.{645FF040-5081-101B-9F08-00AA002F954E}"));

        assertAll(
                () -> assertTrue(FileTypeRules.isOpenableDirectory(normalFolder)),
                () -> assertTrue(FileTypeRules.isOpenableDirectory(dottedFolder)),
                () -> assertFalse(FileTypeRules.isOpenableDirectory(namedBundle)),
                () -> assertFalse(FileTypeRules.isOpenableDirectory(unnamedBundle.getParent())),
                () -> assertFalse(FileTypeRules.isOpenableDirectory(shellObject)));
    }

}

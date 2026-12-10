package de.keksuccino.fancymenu.customization.action.actions.file;

import com.sun.net.httpserver.HttpServer;
import de.keksuccino.fancymenu.util.file.GameDirectoryActionPathResolver;
import de.keksuccino.fancymenu.util.file.GameDirectoryActionPathResolverFixture;
import de.keksuccino.fancymenu.util.safety.SafetyBlockedException;
import de.keksuccino.fancymenu.util.threading.MainThreadTaskExecutor;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFileAttributeView;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Checks that FancyMenu's file actions can't add or remove anything in the mods folder, change files of the game or the launcher,
 * use restricted folders, or create programs and scripts, while renaming inside the mods folder keeps working.
 */
class FileActionSafetyTest {

    @TempDir
    Path temporaryDirectory;

    private Path gameRoot;
    private Path minecraftRoot;
    private GameDirectoryActionPathResolver resolver;
    private HttpServer server;

    @BeforeEach
    void setUp() throws Exception {
        this.gameRoot = Files.createDirectory(this.temporaryDirectory.resolve("game"));
        this.minecraftRoot = Files.createDirectory(this.temporaryDirectory.resolve("minecraft"));
        Files.createDirectories(this.gameRoot.resolve("mods"));
        Files.createDirectories(this.gameRoot.resolve("config"));
        Files.createDirectories(this.minecraftRoot.resolve("mods"));
        Files.writeString(this.gameRoot.resolve("mods/example.jar"), "mod");
        Files.writeString(this.gameRoot.resolve("config/notes.txt"), "notes");
        this.resolver = GameDirectoryActionPathResolverFixture.create(this.gameRoot, this.minecraftRoot);
    }

    @AfterEach
    void tearDown() {
        if (this.server != null) this.server.stop(0);
        // Blocked actions queue their dialogs, which no client ticks in tests
        MainThreadTaskExecutor.getAndClearQueue(MainThreadTaskExecutor.ExecuteTiming.POST_CLIENT_TICK);
    }

    @Test
    void writeAndCreateCanNotAddAnythingToTheModsFolderOfEitherRoot() {
        WriteFileAction write = new WriteFileAction();
        CreateFileAction create = new CreateFileAction();

        assertAll(
                () -> assertBlocked(SafetyBlockedException.Reason.MODS_FOLDER, () -> write.executeWithResolver("/mods/evil.jar|||code|||false", this.resolver)),
                () -> assertBlocked(SafetyBlockedException.Reason.MODS_FOLDER, () -> write.executeWithResolver("/mods/readme.txt|||text|||false", this.resolver)),
                () -> assertBlocked(SafetyBlockedException.Reason.MODS_FOLDER, () -> write.executeWithResolver("/MODS/readme.txt|||text|||false", this.resolver)),
                () -> assertBlocked(SafetyBlockedException.Reason.MODS_FOLDER, () -> write.executeWithResolver("/mods/example.jar|||overwritten|||false", this.resolver)),
                () -> assertBlocked(SafetyBlockedException.Reason.MODS_FOLDER, () -> write.executeWithResolver(".minecraft/mods/readme.txt|||text|||false", this.resolver)),
                () -> assertBlocked(SafetyBlockedException.Reason.MODS_FOLDER, () -> create.executeWithResolver("/mods/new.txt", this.resolver)),
                () -> assertBlocked(SafetyBlockedException.Reason.MODS_FOLDER, () -> create.executeWithResolver("/mods", this.resolver)));

        assertAll(
                () -> assertEquals("mod", Files.readString(this.gameRoot.resolve("mods/example.jar"))),
                () -> assertFalse(Files.exists(this.gameRoot.resolve("mods/evil.jar"))),
                () -> assertFalse(Files.exists(this.gameRoot.resolve("mods/readme.txt"))),
                () -> assertFalse(Files.exists(this.minecraftRoot.resolve("mods/readme.txt"))),
                () -> assertFalse(Files.exists(this.gameRoot.resolve("mods/new.txt"))));
    }

    @Test
    void writeAndCreateCanNotCreateProgramsScriptsOrAppBundles() throws Exception {
        WriteFileAction write = new WriteFileAction();
        CreateFileAction create = new CreateFileAction();

        assertAll(
                () -> assertBlocked(SafetyBlockedException.Reason.PROGRAM_FILE, () -> write.executeWithResolver("/config/run.cmd|||@echo off|||false", this.resolver)),
                () -> assertBlocked(SafetyBlockedException.Reason.PROGRAM_FILE, () -> write.executeWithResolver("/config/run.CMD.|||@echo off|||false", this.resolver)),
                () -> assertBlocked(SafetyBlockedException.Reason.PROGRAM_FILE, () -> write.executeWithResolver("/config/Game.app/Contents/MacOS/run|||#!/bin/sh|||false", this.resolver)),
                () -> assertBlocked(SafetyBlockedException.Reason.PROGRAM_FILE, () -> create.executeWithResolver("/config/payload.jar", this.resolver)),
                () -> assertBlocked(SafetyBlockedException.Reason.PROGRAM_FILE, () -> create.executeWithResolver(".minecraft/shortcut.lnk", this.resolver)));

        write.executeWithResolver("/config/output.txt|||Hello|||false", this.resolver);
        create.executeWithResolver("/config/empty.json", this.resolver);

        assertAll(
                () -> assertFalse(Files.exists(this.gameRoot.resolve("config/run.cmd"))),
                () -> assertFalse(Files.exists(this.gameRoot.resolve("config/Game.app"))),
                () -> assertFalse(Files.exists(this.gameRoot.resolve("config/payload.jar"))),
                () -> assertEquals("Hello", Files.readString(this.gameRoot.resolve("config/output.txt"))),
                () -> assertTrue(Files.isRegularFile(this.gameRoot.resolve("config/empty.json"))));
    }

    @Test
    void gameAndLauncherFilesStayReadableButCanNotChange() throws Exception {
        Files.createDirectories(this.gameRoot.resolve("versions/1.21"));
        Files.writeString(this.gameRoot.resolve("versions/1.21/1.21.json"), "version");
        Files.writeString(this.minecraftRoot.resolve("launcher_profiles.json"), "profiles");
        Files.writeString(this.gameRoot.resolve("minecraftinstance.json"), "instance");
        Files.writeString(this.gameRoot.resolve("instance.json"), "instance");
        WriteFileAction write = new WriteFileAction();
        DeleteFileAction delete = new DeleteFileAction();
        RenameFileAction rename = new RenameFileAction();
        CopyFileAction copy = new CopyFileAction();

        assertAll(
                () -> assertBlocked(SafetyBlockedException.Reason.READ_ONLY, () -> write.executeWithResolver("/versions/1.21/1.21.json|||{}|||false", this.resolver)),
                () -> assertBlocked(SafetyBlockedException.Reason.READ_ONLY, () -> write.executeWithResolver("/libraries/lib.txt|||text|||false", this.resolver)),
                () -> assertBlocked(SafetyBlockedException.Reason.READ_ONLY, () -> write.executeWithResolver("/runtime/info.txt|||text|||false", this.resolver)),
                () -> assertBlocked(SafetyBlockedException.Reason.READ_ONLY, () -> write.executeWithResolver(".minecraft/launcher_profiles.json|||{}|||false", this.resolver)),
                () -> assertBlocked(SafetyBlockedException.Reason.READ_ONLY, () -> write.executeWithResolver("/Launcher_Settings.json|||{}|||false", this.resolver)),
                () -> assertBlocked(SafetyBlockedException.Reason.READ_ONLY, () -> write.executeWithResolver("/minecraftinstance.json|||{}|||false", this.resolver)),
                () -> assertBlocked(SafetyBlockedException.Reason.READ_ONLY, () -> write.executeWithResolver("/instance.cfg|||x|||false", this.resolver)),
                () -> assertBlocked(SafetyBlockedException.Reason.READ_ONLY, () -> write.executeWithResolver("/mmc-pack.json|||{}|||false", this.resolver)),
                () -> assertBlocked(SafetyBlockedException.Reason.READ_ONLY, () -> delete.executeWithResolver("/instance.json", this.resolver)),
                () -> assertBlocked(SafetyBlockedException.Reason.READ_ONLY, () -> delete.executeWithResolver("/versions", this.resolver)),
                () -> assertBlocked(SafetyBlockedException.Reason.READ_ONLY, () -> rename.executeWithResolver(".minecraft/launcher_profiles.json||profiles.json", this.resolver)),
                () -> assertBlocked(SafetyBlockedException.Reason.READ_ONLY, () -> copy.executeWithResolver("/config/notes.txt||/versions/notes.txt", this.resolver)));

        copy.executeWithResolver("/versions/1.21/1.21.json||/config/version_copy.json", this.resolver);
        copy.executeWithResolver(".minecraft/launcher_profiles.json||/config/profiles_copy.json", this.resolver);

        assertAll(
                () -> assertEquals("version", Files.readString(this.gameRoot.resolve("config/version_copy.json"))),
                () -> assertEquals("profiles", Files.readString(this.gameRoot.resolve("config/profiles_copy.json"))),
                () -> assertEquals("profiles", Files.readString(this.minecraftRoot.resolve("launcher_profiles.json"))),
                () -> assertTrue(Files.exists(this.gameRoot.resolve("instance.json"))),
                () -> assertFalse(Files.exists(this.gameRoot.resolve("versions/notes.txt"))));
    }

    @Test
    void restrictedFoldersCanNeitherGetReadNorChanged() throws Exception {
        Files.createDirectories(this.gameRoot.resolve("bin"));
        Files.writeString(this.gameRoot.resolve("bin/version.json"), "technic");
        Files.createDirectories(this.gameRoot.resolve(".fabric/processedMods"));
        Files.createDirectories(this.gameRoot.resolve(".cache/jij"));
        CopyFileAction copy = new CopyFileAction();
        WriteFileAction write = new WriteFileAction();
        DeleteFileAction delete = new DeleteFileAction();
        OpenFileFolderAction open = new OpenFileFolderAction();

        assertAll(
                () -> assertBlocked(SafetyBlockedException.Reason.RESTRICTED_FOLDER, () -> copy.executeWithResolver("/bin/version.json||/config/version.json", this.resolver)),
                () -> assertBlocked(SafetyBlockedException.Reason.RESTRICTED_FOLDER, () -> copy.executeWithResolver("/config/notes.txt||/.fabric/processedMods/notes.txt", this.resolver)),
                () -> assertBlocked(SafetyBlockedException.Reason.RESTRICTED_FOLDER, () -> write.executeWithResolver("/.cache/jij/notes.txt|||text|||false", this.resolver)),
                () -> assertBlocked(SafetyBlockedException.Reason.RESTRICTED_FOLDER, () -> write.executeWithResolver("/.quilt/notes.txt|||text|||false", this.resolver)),
                () -> assertBlocked(SafetyBlockedException.Reason.RESTRICTED_FOLDER, () -> write.executeWithResolver(".minecraft/BIN/notes.txt|||text|||false", this.resolver)),
                () -> assertBlocked(SafetyBlockedException.Reason.RESTRICTED_FOLDER, () -> delete.executeWithResolver("/bin", this.resolver)),
                () -> assertBlocked(SafetyBlockedException.Reason.RESTRICTED_FOLDER, () -> open.resolveWithResolver("/bin/version.json", this.resolver)),
                () -> assertBlocked(SafetyBlockedException.Reason.RESTRICTED_FOLDER, () -> copy.executeWithResolver("/*||/config/everything", this.resolver)));

        assertAll(
                () -> assertTrue(Files.exists(this.gameRoot.resolve("bin/version.json"))),
                () -> assertFalse(Files.exists(this.gameRoot.resolve("config/version.json"))),
                () -> assertFalse(Files.exists(this.gameRoot.resolve("config/everything"))),
                () -> assertFalse(Files.exists(this.gameRoot.resolve(".cache/jij/notes.txt"))));
    }

    @Test
    void deleteAndMoveCanNotRemoveAnythingFromTheModsFolder() {
        DeleteFileAction delete = new DeleteFileAction();
        MoveFileAction move = new MoveFileAction();

        assertAll(
                () -> assertBlocked(SafetyBlockedException.Reason.MODS_FOLDER, () -> delete.executeWithResolver("/mods/example.jar", this.resolver)),
                () -> assertBlocked(SafetyBlockedException.Reason.MODS_FOLDER, () -> delete.executeWithResolver("/mods/*", this.resolver)),
                () -> assertBlocked(SafetyBlockedException.Reason.MODS_FOLDER, () -> delete.executeWithResolver("/mods", this.resolver)),
                () -> assertBlocked(SafetyBlockedException.Reason.MODS_FOLDER, () -> move.executeWithResolver("/mods/example.jar||/config/example.jar", this.resolver)),
                () -> assertBlocked(SafetyBlockedException.Reason.MODS_FOLDER, () -> move.executeWithResolver("/mods/*||/config/backup", this.resolver)),
                () -> assertBlocked(SafetyBlockedException.Reason.MODS_FOLDER, () -> move.executeWithResolver("/mods||/config/old_mods", this.resolver)));

        assertAll(
                () -> assertTrue(Files.exists(this.gameRoot.resolve("mods/example.jar"))),
                () -> assertFalse(Files.exists(this.gameRoot.resolve("config/example.jar"))),
                () -> assertFalse(Files.exists(this.gameRoot.resolve("config/old_mods"))));
    }

    @Test
    void moveAndCopyCanNotBringFilesIntoTheModsFolderOrCreatePrograms() throws Exception {
        Files.writeString(this.gameRoot.resolve("config/payload.dat"), "payload");
        Path folderWithScript = Files.createDirectories(this.gameRoot.resolve("config/pack/scripts"));
        Files.writeString(folderWithScript.resolve("run.bat"), "@echo off");
        Files.createDirectories(this.gameRoot.resolve("config/replacement_mods"));
        MoveFileAction move = new MoveFileAction();
        CopyFileAction copy = new CopyFileAction();

        assertAll(
                () -> assertBlocked(SafetyBlockedException.Reason.MODS_FOLDER, () -> move.executeWithResolver("/config/payload.dat||/mods/payload.jar", this.resolver)),
                () -> assertBlocked(SafetyBlockedException.Reason.MODS_FOLDER, () -> move.executeWithResolver("/config/*||/mods", this.resolver)),
                () -> assertBlocked(SafetyBlockedException.Reason.MODS_FOLDER, () -> copy.executeWithResolver("/config/payload.dat||/mods/payload.dat", this.resolver)),
                () -> assertBlocked(SafetyBlockedException.Reason.MODS_FOLDER, () -> copy.executeWithResolver("/config/*||/mods", this.resolver)),
                () -> assertBlocked(SafetyBlockedException.Reason.MODS_FOLDER, () -> copy.executeWithResolver("/config/replacement_mods||.minecraft/mods/replacement", this.resolver)),
                () -> assertBlocked(SafetyBlockedException.Reason.PROGRAM_FILE, () -> move.executeWithResolver("/config/payload.dat||/config/payload.exe", this.resolver)),
                () -> assertBlocked(SafetyBlockedException.Reason.PROGRAM_FILE, () -> copy.executeWithResolver("/config/payload.dat||/config/payload.exe", this.resolver)),
                () -> assertBlocked(SafetyBlockedException.Reason.PROGRAM_FILE, () -> move.executeWithResolver("/config/pack||/config/moved_pack", this.resolver)),
                () -> assertBlocked(SafetyBlockedException.Reason.PROGRAM_FILE, () -> copy.executeWithResolver("/config/pack||/config/copied_pack", this.resolver)),
                () -> assertBlocked(SafetyBlockedException.Reason.PROGRAM_FILE, () -> copy.executeWithResolver("/config/pack/scripts/*||/config/copied_scripts", this.resolver)));

        assertAll(
                () -> assertFalse(Files.exists(this.gameRoot.resolve("mods/payload.jar"))),
                () -> assertFalse(Files.exists(this.gameRoot.resolve("mods/payload.dat"))),
                () -> assertFalse(Files.exists(this.minecraftRoot.resolve("mods/replacement"))),
                () -> assertFalse(Files.exists(this.gameRoot.resolve("config/payload.exe"))),
                () -> assertTrue(Files.exists(this.gameRoot.resolve("config/pack/scripts/run.bat"))),
                () -> assertFalse(Files.exists(this.gameRoot.resolve("config/moved_pack"))),
                () -> assertFalse(Files.exists(this.gameRoot.resolve("config/copied_pack"))),
                () -> assertFalse(Files.exists(this.gameRoot.resolve("config/copied_scripts"))));
    }

    @Test
    void aFolderMovedInPlaceOfAMissingModsFolderCanNotBecomeIt() throws Exception {
        Files.delete(this.gameRoot.resolve("mods/example.jar"));
        Files.delete(this.gameRoot.resolve("mods"));
        Files.createDirectories(this.gameRoot.resolve("config/evil_mods"));
        Files.writeString(this.gameRoot.resolve("config/evil_mods/payload.dat"), "payload");
        MoveFileAction move = new MoveFileAction();
        RenameFileAction rename = new RenameFileAction();

        assertAll(
                () -> assertBlocked(SafetyBlockedException.Reason.MODS_FOLDER, () -> move.executeWithResolver("/config/evil_mods||/mods", this.resolver)),
                () -> assertBlocked(SafetyBlockedException.Reason.MODS_FOLDER, () -> move.executeWithResolver("/config/evil_mods||/Mods", this.resolver)));
        move.executeWithResolver("/config/evil_mods||/evil_mods", this.resolver);
        assertBlocked(SafetyBlockedException.Reason.MODS_FOLDER, () -> rename.executeWithResolver("/evil_mods||mods", this.resolver));

        assertFalse(Files.exists(this.gameRoot.resolve("mods")));
    }

    @Test
    void renamingInsideTheModsFolderStaysUnrestricted() throws Exception {
        Files.writeString(this.gameRoot.resolve("mods/readme.txt"), "readme");
        Files.createDirectories(this.gameRoot.resolve("mods/subfolder"));
        RenameFileAction rename = new RenameFileAction();

        rename.executeWithResolver("/mods/example.jar||example.jar.disabled", this.resolver);
        assertTrue(Files.exists(this.gameRoot.resolve("mods/example.jar.disabled")));
        rename.executeWithResolver("/mods/example.jar.disabled||example.jar", this.resolver);
        assertTrue(Files.exists(this.gameRoot.resolve("mods/example.jar")));
        rename.executeWithResolver("/mods/readme.txt||readme.exe", this.resolver);
        rename.executeWithResolver("/mods/subfolder||renamed_subfolder", this.resolver);

        assertAll(
                () -> assertTrue(Files.exists(this.gameRoot.resolve("mods/readme.exe"))),
                () -> assertTrue(Files.isDirectory(this.gameRoot.resolve("mods/renamed_subfolder"))),
                () -> assertBlocked(SafetyBlockedException.Reason.MODS_FOLDER, () -> rename.executeWithResolver("/mods||mods_old", this.resolver)),
                () -> assertBlocked(SafetyBlockedException.Reason.PROGRAM_FILE, () -> rename.executeWithResolver("/config/notes.txt||notes.cmd", this.resolver)),
                () -> assertTrue(Files.isDirectory(this.gameRoot.resolve("mods"))),
                () -> assertTrue(Files.exists(this.gameRoot.resolve("config/notes.txt"))));
    }

    @Test
    void extractingCanNotPutFilesIntoTheModsFolderOrCreatePrograms() throws Exception {
        Path modsZip = createZip("mods.zip", Map.of("mods/payload.jar", "payload", "config/innocent.txt", "text"));
        Path scriptZip = createZip("script.zip", Map.of("readme.txt", "readme", "tools/run.cmd", "@echo off"));
        Path safeZip = createZip("safe.zip", Map.of("readme.txt", "readme", "images/logo.png", "png"));
        ExtractZipFileAction extract = new ExtractZipFileAction();

        assertAll(
                () -> assertBlocked(SafetyBlockedException.Reason.MODS_FOLDER, () -> extract.extractZip(this.resolver.resolve(modsZip.toString()), this.resolver.resolve("/"))),
                () -> assertBlocked(SafetyBlockedException.Reason.PROGRAM_FILE, () -> extract.extractZip(this.resolver.resolve(scriptZip.toString()), this.resolver.resolve("/config/extracted"))),
                () -> assertBlocked(SafetyBlockedException.Reason.MODS_FOLDER, () -> extract.extractZip(this.resolver.resolve(safeZip.toString()), this.resolver.resolve("/mods/extracted"))));
        extract.extractZip(this.resolver.resolve(safeZip.toString()), this.resolver.resolve("/config/safe"));

        assertAll(
                () -> assertFalse(Files.exists(this.gameRoot.resolve("mods/payload.jar"))),
                () -> assertFalse(Files.exists(this.gameRoot.resolve("config/innocent.txt"))),
                () -> assertFalse(Files.exists(this.gameRoot.resolve("config/extracted"))),
                () -> assertFalse(Files.exists(this.gameRoot.resolve("mods/extracted"))),
                () -> assertEquals("png", Files.readString(this.gameRoot.resolve("config/safe/images/logo.png"))));
    }

    @Test
    void downloadsCanNotLandInTheModsFolderOrBecomePrograms() throws Exception {
        this.server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        this.server.createContext("/file", exchange -> {
            String fileName = exchange.getRequestURI().getQuery();
            byte[] body = "downloaded".getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Disposition", "attachment; filename=\"" + fileName + "\"");
            exchange.sendResponseHeaders(200, body.length);
            try (OutputStream output = exchange.getResponseBody()) {
                output.write(body);
            }
        });
        this.server.start();
        String url = "http://127.0.0.1:" + this.server.getAddress().getPort() + "/file?";
        DownloadFileAction download = new DownloadFileAction();

        assertAll(
                () -> assertBlocked(SafetyBlockedException.Reason.MODS_FOLDER, () -> download.downloadFile(url + "update.jar", this.resolver.resolve("/mods"), targetPath -> {})),
                () -> assertBlocked(SafetyBlockedException.Reason.PROGRAM_FILE, () -> download.downloadFile(url + "update.exe", this.resolver.resolve("/config"), targetPath -> {})));
        download.downloadFile(url + "update.txt", this.resolver.resolve("/config"), targetPath -> {});

        try (var files = Files.list(this.gameRoot.resolve("config"))) {
            assertEquals(2, files.count(), "Only notes.txt and update.txt, without leftover temporary files");
        }
        assertAll(
                () -> assertEquals("downloaded", Files.readString(this.gameRoot.resolve("config/update.txt"))),
                () -> assertFalse(Files.exists(this.gameRoot.resolve("mods/update.jar"))),
                () -> assertFalse(Files.exists(this.gameRoot.resolve("config/update.exe"))));
    }

    @Test
    void selectedFilesCanNotGetCopiedIntoTheModsFolderOrBecomePrograms() throws Exception {
        Path selectedFile = Files.writeString(this.temporaryDirectory.resolve("selected.dat"), "selected");
        SelectFileAction select = new SelectFileAction();

        assertAll(
                () -> assertBlocked(SafetyBlockedException.Reason.MODS_FOLDER, () -> select.copySelectedFileWithResolver(selectedFile, "/mods/selected.jar", false, this.resolver)),
                () -> assertBlocked(SafetyBlockedException.Reason.PROGRAM_FILE, () -> select.copySelectedFileWithResolver(selectedFile, "/config/selected.bat", false, this.resolver)));
        select.copySelectedFileWithResolver(selectedFile, "/config/selected.dat", false, this.resolver);

        assertAll(
                () -> assertFalse(Files.exists(this.gameRoot.resolve("mods/selected.jar"))),
                () -> assertFalse(Files.exists(this.gameRoot.resolve("config/selected.bat"))),
                () -> assertEquals("selected", Files.readString(this.gameRoot.resolve("config/selected.dat"))));
    }

    @Test
    void linksCanNotGetAroundTheModsFolderRules() throws Exception {
        Files.delete(this.gameRoot.resolve("mods/example.jar"));
        Files.delete(this.gameRoot.resolve("mods"));
        Path relocatedMods = Files.createDirectories(this.gameRoot.resolve("shared/mods_storage"));
        createSymbolicLinkOrSkip(this.gameRoot.resolve("mods"), relocatedMods);
        createSymbolicLinkOrSkip(this.gameRoot.resolve("config/mods_link"), this.gameRoot.resolve("mods"));
        GameDirectoryActionPathResolver linkedResolver = GameDirectoryActionPathResolverFixture.create(this.gameRoot, this.minecraftRoot);
        WriteFileAction write = new WriteFileAction();

        assertAll(
                () -> assertBlocked(SafetyBlockedException.Reason.MODS_FOLDER, () -> write.executeWithResolver("/mods/readme.txt|||text|||false", linkedResolver)),
                () -> assertBlocked(SafetyBlockedException.Reason.MODS_FOLDER, () -> write.executeWithResolver("/shared/mods_storage/readme.txt|||text|||false", linkedResolver)),
                () -> assertBlocked(SafetyBlockedException.Reason.MODS_FOLDER, () -> write.executeWithResolver("/config/mods_link/readme.txt|||text|||false", linkedResolver)),
                () -> assertBlocked(SafetyBlockedException.Reason.PROTECTED_PARENT, () -> new DeleteFileAction().executeWithResolver("/shared", linkedResolver)));

        assertFalse(Files.exists(relocatedMods.resolve("readme.txt")));
    }

    @Test
    void foldersThatContainAnotherRootCanNotChange() throws Exception {
        Path instancesFolder = Files.createDirectories(this.minecraftRoot.resolve("instances"));
        Path nestedGameRoot = Files.createDirectories(instancesFolder.resolve("pack"));
        GameDirectoryActionPathResolver nestedResolver = GameDirectoryActionPathResolverFixture.create(nestedGameRoot, this.minecraftRoot);

        assertAll(
                () -> assertBlocked(SafetyBlockedException.Reason.PROTECTED_PARENT, () -> new DeleteFileAction().executeWithResolver(".minecraft/instances", nestedResolver)),
                () -> assertBlocked(SafetyBlockedException.Reason.PROTECTED_PARENT, () -> new RenameFileAction().executeWithResolver(".minecraft/instances||old_instances", nestedResolver)),
                () -> assertTrue(Files.isDirectory(nestedGameRoot)));
    }

    @Test
    void versionIsolatedGameDirectoriesFollowTheirOwnRulesAndProtectTheirLauncherFiles() throws Exception {
        Path versionRoot = Files.createDirectories(this.minecraftRoot.resolve("versions/1.20.1-forge"));
        Files.createDirectories(versionRoot.resolve("mods"));
        Files.createDirectories(versionRoot.resolve("config"));
        Files.writeString(versionRoot.resolve("mods/example.jar"), "mod");
        Files.writeString(versionRoot.resolve("1.20.1-forge.json"), "{}");
        Files.writeString(versionRoot.resolve("hmclversion.cfg"), "{}");
        Files.createDirectories(this.minecraftRoot.resolve("versions/other"));
        GameDirectoryActionPathResolver versionResolver = GameDirectoryActionPathResolverFixture.create(versionRoot, this.minecraftRoot);
        WriteFileAction write = new WriteFileAction();
        RenameFileAction rename = new RenameFileAction();

        write.executeWithResolver("/config/settings.txt|||settings|||false", versionResolver);
        rename.executeWithResolver("/mods/example.jar||example.jar.disabled", versionResolver);

        assertAll(
                () -> assertEquals("settings", Files.readString(versionRoot.resolve("config/settings.txt"))),
                () -> assertTrue(Files.exists(versionRoot.resolve("mods/example.jar.disabled"))),
                () -> assertBlocked(SafetyBlockedException.Reason.MODS_FOLDER, () -> write.executeWithResolver("/mods/payload.txt|||payload|||false", versionResolver)),
                () -> assertBlocked(SafetyBlockedException.Reason.READ_ONLY, () -> write.executeWithResolver("/1.20.1-forge.json|||{}|||false", versionResolver)),
                () -> assertBlocked(SafetyBlockedException.Reason.READ_ONLY, () -> write.executeWithResolver("/hmclversion.cfg|||{}|||false", versionResolver)),
                () -> assertBlocked(SafetyBlockedException.Reason.READ_ONLY, () -> write.executeWithResolver("/PCL/Setup.ini|||x|||false", versionResolver)),
                () -> assertBlocked(SafetyBlockedException.Reason.RESTRICTED_FOLDER, () -> write.executeWithResolver("/1.20.1-forge-natives/notes.txt|||x|||false", versionResolver)),
                () -> assertBlocked(SafetyBlockedException.Reason.RESTRICTED_FOLDER, () -> write.executeWithResolver("/natives-windows-x86_64/notes.txt|||x|||false", versionResolver)),
                () -> assertBlocked(SafetyBlockedException.Reason.READ_ONLY, () -> write.executeWithResolver(".minecraft/versions/other/other.json|||{}|||false", versionResolver)),
                () -> assertBlocked(SafetyBlockedException.Reason.READ_ONLY, () -> new DeleteFileAction().executeWithResolver(".minecraft/versions", versionResolver)),
                () -> assertEquals("{}", Files.readString(versionRoot.resolve("hmclversion.cfg"))));
    }

    @Test
    void launcherAssetAndNativeFoldersStayProtected() {
        WriteFileAction write = new WriteFileAction();

        assertAll(
                () -> assertBlocked(SafetyBlockedException.Reason.READ_ONLY, () -> write.executeWithResolver(".minecraft/assets/log_configs/client-1.12.xml|||<Configuration/>|||false", this.resolver)),
                () -> assertBlocked(SafetyBlockedException.Reason.READ_ONLY, () -> write.executeWithResolver(".minecraft/launcher/minecraft-launcher|||#!/bin/sh|||false", this.resolver)),
                () -> assertBlocked(SafetyBlockedException.Reason.READ_ONLY, () -> write.executeWithResolver("/config.json|||{}|||false", this.resolver)),
                () -> assertBlocked(SafetyBlockedException.Reason.RESTRICTED_FOLDER, () -> write.executeWithResolver("/natives/notes.txt|||x|||false", this.resolver)),
                () -> assertFalse(Files.exists(this.minecraftRoot.resolve("assets"))),
                () -> assertFalse(Files.exists(this.minecraftRoot.resolve("launcher"))));
    }

    @Test
    void lettersThatFileSystemsFoldCanNotHideProtectedNames() throws Exception {
        Files.delete(this.gameRoot.resolve("mods/example.jar"));
        Files.delete(this.gameRoot.resolve("mods"));
        GameDirectoryActionPathResolver resolverWithoutMods = GameDirectoryActionPathResolverFixture.create(this.gameRoot, this.minecraftRoot);
        WriteFileAction write = new WriteFileAction();

        assertAll(
                () -> assertBlocked(SafetyBlockedException.Reason.MODS_FOLDER, () -> write.executeWithResolver("/mod\u017F/readme.txt|||text|||false", resolverWithoutMods)),
                () -> assertBlocked(SafetyBlockedException.Reason.MODS_FOLDER, () -> write.executeWithResolver("/mo\u200Bds/readme.txt|||text|||false", resolverWithoutMods)),
                () -> assertBlocked(SafetyBlockedException.Reason.READ_ONLY, () -> write.executeWithResolver("/ver\u017Fions/1.21/1.21.json|||{}|||false", resolverWithoutMods)),
                () -> assertBlocked(SafetyBlockedException.Reason.PROGRAM_FILE, () -> write.executeWithResolver("/config/run.vb\u017F|||code|||false", resolverWithoutMods)));
    }

    @Test
    void executableFilesCanNotGetOverwritten() throws Exception {
        Path tool = Files.writeString(this.gameRoot.resolve("config/tool"), "#!/bin/sh");
        PosixFileAttributeView attributes = Files.getFileAttributeView(tool, PosixFileAttributeView.class);
        assumeTrue(attributes != null, "This file system has no executable permission");
        attributes.setPermissions(PosixFilePermissions.fromString("rwxr-xr-x"));
        WriteFileAction write = new WriteFileAction();

        assertBlocked(SafetyBlockedException.Reason.PROGRAM_FILE, () -> write.executeWithResolver("/config/tool|||echo payload|||false", this.resolver));
        assertBlocked(SafetyBlockedException.Reason.PROGRAM_FILE, () -> write.executeWithResolver("/config/tool|||echo payload|||true", this.resolver));
        assertEquals("#!/bin/sh", Files.readString(tool));
    }

    private static void assertBlocked(SafetyBlockedException.Reason reason, Executable executable) {
        SafetyBlockedException blocked = assertThrows(SafetyBlockedException.class, executable);
        assertEquals(reason, blocked.getReason(), blocked.getMessage());
    }

    private Path createZip(String name, Map<String, String> entries) throws IOException {
        Path zip = this.gameRoot.resolve("config").resolve(name);
        try (ZipOutputStream output = new ZipOutputStream(Files.newOutputStream(zip))) {
            for (Map.Entry<String, String> entry : entries.entrySet()) {
                output.putNextEntry(new ZipEntry(entry.getKey()));
                output.write(entry.getValue().getBytes(StandardCharsets.UTF_8));
                output.closeEntry();
            }
        }
        return zip;
    }

    private static void createSymbolicLinkOrSkip(Path link, Path target) {
        try {
            Files.createSymbolicLink(link, target);
        } catch (IOException | UnsupportedOperationException | SecurityException ex) {
            assumeTrue(false, "Symbolic links are unavailable in this test environment: " + ex.getMessage());
        }
    }

}

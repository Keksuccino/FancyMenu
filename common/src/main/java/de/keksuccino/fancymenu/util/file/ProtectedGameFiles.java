package de.keksuccino.fancymenu.util.file;

import de.keksuccino.fancymenu.util.safety.SafetyBlockedException;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFileAttributeView;
import java.nio.file.attribute.PosixFilePermission;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

/**
 * Knows the parts of the game directory and of the default '.minecraft' directory that FancyMenu features must not touch, because the game,
 * the launcher or the mod loader run code from them, or keep their settings in them. Changing them could make the next game start run
 * any file as code, without the malware scans of the mod platforms ever seeing it.
 *
 * <ul>
 *     <li>Restricted folders can neither get read nor changed.</li>
 *     <li>Read-only files and folders can get read, but never changed.</li>
 *     <li>Nothing can get added to or removed from the mods folder, and the mods folder itself can't change.
 *     Renaming files and folders inside the mods folder stays possible, so setups can disable mods with a ".disabled" suffix.</li>
 *     <li>Folders that contain any of these, like the root of the game directory, can't get changed as a whole.</li>
 *     <li>New files and folders can't get names of programs or scripts, see {@link FileTypeRules#isProgramName(String)},
 *     and files that are executable already can't get overwritten.</li>
 *     <li>Files and folders FancyMenu just opened can't change for a few seconds, see {@link RecentlyOpenedPaths}.</li>
 * </ul>
 *
 * <p>All of these sit at the top level of a root. Paths get checked by their lexical path, by their real path with all links resolved,
 * and against the real targets of protected entries that are links themselves, so neither links nor different spellings of a name
 * (case, trailing dots or spaces on Windows) can get around the rules.</p>
 *
 * <p>Launchers like HMCL and PCL2 can isolate versions, which makes the folder of a version, inside the 'versions' folder of the
 * default '.minecraft' directory, the game directory. Paths inside such a game directory follow the rules of the game directory
 * instead of being read-only like the rest of the 'versions' folder, and the files the launcher keeps there are protected.</p>
 */
public final class ProtectedGameFiles {

    private static final Logger LOGGER = LogManager.getLogger();

    /**
     * Folders FancyMenu must neither read nor change: native libraries of the launchers (bin and natives folders), the modpack files of the
     * Technic launcher (bin), and the caches of Fabric, Quilt and NeoForge, which keep copies of the mods they load.
     */
    private static final Set<String> RESTRICTED_ENTRIES = Set.of("bin", "natives", ".fabric", ".quilt", ".cache");
    private static final String RESTRICTED_NATIVES_PREFIX = "natives-";
    private static final String RESTRICTED_NATIVES_SUFFIX = "-natives";
    /**
     * Files and folders FancyMenu may read, but never change. Launchers load the game, its libraries, its assets and logging config,
     * and its Java from them, or keep the settings of the launcher and its instances in them, which include the Java program and its
     * arguments (vanilla launcher, CurseForge, ATLauncher, FTB App, GDLauncher, Prism Launcher, MultiMC, HMCL and PCL2).
     */
    private static final Set<String> READ_ONLY_ENTRIES = Set.of("versions", "libraries", "assets", "runtime", "launcher", "minecraftinstance.json",
            "instance.json", "config.json", "instance.cfg", "mmc-pack.json", "hmclversion.cfg", "pcl");
    /** Files of the vanilla launcher, like launcher_profiles.json, which sets the Java program and its arguments. */
    private static final String READ_ONLY_PREFIX = "launcher_";
    /** The version JSON and game JAR in the folder of a version are named like the folder, which matters when that folder is the game directory. */
    private static final Set<String> READ_ONLY_VERSION_FILE_EXTENSIONS = Set.of(".json", ".jar");
    private static final String MODS_ENTRY = "mods";
    private static final Set<PosixFilePermission> EXECUTE_PERMISSIONS = Set.of(PosixFilePermission.OWNER_EXECUTE, PosixFilePermission.GROUP_EXECUTE, PosixFilePermission.OTHERS_EXECUTE);

    private final List<Root> roots = new ArrayList<>();
    private final List<Path> lexicalRootPaths = new ArrayList<>();
    private final List<Path> realRootPaths = new ArrayList<>();

    /**
     * @param gameDirectory The resolver of the game directory.
     * @param minecraftDirectory The resolver of the default '.minecraft' directory, if the caller can reach it.
     */
    ProtectedGameFiles(@NotNull ConfinedPathResolver gameDirectory, @Nullable ConfinedPathResolver minecraftDirectory) {
        this.roots.add(Root.capture(gameDirectory, "/"));
        if (minecraftDirectory != null) this.roots.add(Root.capture(minecraftDirectory, ".minecraft/"));
        for (Root root : this.roots) {
            this.lexicalRootPaths.add(root.lexicalPath);
            this.realRootPaths.add(root.realPath);
        }
    }

    /**
     * @param lexicalPath The normalized absolute path inside one of the roots.
     * @param realPath The real path of the same path, see {@link ConfinedPathResolver.ResolvedPath#realPath()}.
     * @throws SafetyBlockedException if FancyMenu must not read the path.
     */
    void checkRead(@NotNull Path lexicalPath, @NotNull Path realPath) {
        if (this.classify(lexicalPath, realPath) == Area.RESTRICTED) throw this.blocked(SafetyBlockedException.Reason.RESTRICTED_FOLDER, lexicalPath);
    }

    /**
     * Checks if FancyMenu may change, overwrite, move away or delete the file or folder at the path.
     *
     * @throws SafetyBlockedException if it must not.
     */
    void checkChange(@NotNull Path lexicalPath, @NotNull Path realPath) {
        switch (this.classify(lexicalPath, realPath)) {
            case RESTRICTED -> throw this.blocked(SafetyBlockedException.Reason.RESTRICTED_FOLDER, lexicalPath);
            case READ_ONLY -> throw this.blocked(SafetyBlockedException.Reason.READ_ONLY, lexicalPath);
            case MODS_FOLDER, INSIDE_MODS -> throw this.blocked(SafetyBlockedException.Reason.MODS_FOLDER, lexicalPath);
            case PROTECTED_PARENT -> throw this.blocked(SafetyBlockedException.Reason.PROTECTED_PARENT, lexicalPath);
            case NONE -> {}
        }
        if (RecentlyOpenedPaths.isOpenedAtOrBelow(realPath)) throw this.blocked(SafetyBlockedException.Reason.RECENTLY_OPENED, lexicalPath);
    }

    /**
     * Checks if FancyMenu may create or write the file or folder at the path, including the folders it needs to create for it.
     *
     * @throws SafetyBlockedException if it must not.
     */
    void checkCreate(@NotNull Path lexicalPath, @NotNull Path realPath) {
        this.checkChange(lexicalPath, realPath);
        Path realName = realPath.getFileName();
        if ((realName != null) && FileTypeRules.isProgramName(realName.toString())) throw this.blocked(SafetyBlockedException.Reason.PROGRAM_FILE, lexicalPath);
        Root root = this.findLexicalRoot(lexicalPath);
        if (root != null) {
            for (Path name : root.lexicalPath.relativize(lexicalPath)) {
                if (FileTypeRules.isProgramName(name.toString())) throw this.blocked(SafetyBlockedException.Reason.PROGRAM_FILE, lexicalPath);
            }
        }
        // Overwriting keeps the permissions of a file, so overwriting an executable file without a program name would still create a program
        if (isExecutableFile(realPath)) throw this.blocked(SafetyBlockedException.Reason.PROGRAM_FILE, lexicalPath);
    }

    /**
     * @return If the path points to something inside a mods folder, but not to the mods folder itself.
     */
    boolean isInsideModsFolder(@NotNull Path lexicalPath, @NotNull Path realPath) {
        return this.classify(lexicalPath, realPath) == Area.INSIDE_MODS;
    }

    /**
     * @return The path the way FancyMenu's features take it: "/" for the game directory and ".minecraft/" for the default '.minecraft'
     * directory, followed by the path inside it.
     */
    @NotNull
    String getDisplayPath(@NotNull Path lexicalPath) {
        Root root = this.findLexicalRoot(lexicalPath);
        if (root == null) return lexicalPath.toString();
        return root.displayPrefix + root.lexicalPath.relativize(lexicalPath).toString().replace('\\', '/');
    }

    @NotNull
    private SafetyBlockedException blocked(@NotNull SafetyBlockedException.Reason reason, @NotNull Path lexicalPath) {
        return new SafetyBlockedException(reason, this.getDisplayPath(lexicalPath));
    }

    @Nullable
    private Root findLexicalRoot(@NotNull Path lexicalPath) {
        for (Root root : this.roots) {
            if (lexicalPath.startsWith(root.lexicalPath)) return root;
        }
        return null;
    }

    @NotNull
    private Area classify(@NotNull Path lexicalPath, @NotNull Path realPath) {
        Area area = Area.NONE;
        for (Root root : this.roots) {
            area = Area.worst(area, classifyInsideRoot(root.lexicalPath, lexicalPath, this.lexicalRootPaths));
            area = Area.worst(area, classifyInsideRoot(root.realPath, realPath, this.realRootPaths));
            for (ProtectedTarget target : root.linkedTargets) {
                if (realPath.startsWith(target.realPath)) {
                    area = Area.worst(area, ((target.area == Area.MODS_FOLDER) && !realPath.equals(target.realPath)) ? Area.INSIDE_MODS : target.area);
                } else if (target.realPath.startsWith(realPath)) {
                    area = Area.worst(area, Area.PROTECTED_PARENT);
                }
            }
        }
        return area;
    }

    /**
     * @param allRoots All roots of the same kind (lexical or real) as the root, to find roots nested inside it.
     */
    @NotNull
    private static Area classifyInsideRoot(@NotNull Path rootPath, @NotNull Path path, @NotNull List<Path> allRoots) {
        if (rootPath.startsWith(path)) return Area.PROTECTED_PARENT;
        if (!path.startsWith(rootPath)) return Area.NONE;
        Path relativePath = rootPath.relativize(path);
        Area area = classifyTopLevelName(relativePath.getName(0).toString(), rootPath);
        if ((area == Area.MODS_FOLDER) && (relativePath.getNameCount() > 1)) return Area.INSIDE_MODS;
        // A game directory inside a read-only folder of another root, like a version folder isolated by HMCL or PCL2, follows its own rules
        if (area == Area.READ_ONLY) {
            for (Path otherRoot : allRoots) {
                if (!otherRoot.equals(rootPath) && otherRoot.startsWith(rootPath) && path.startsWith(otherRoot)) return Area.NONE;
            }
        }
        return area;
    }

    @NotNull
    private static Area classifyTopLevelName(@NotNull String name, @NotNull Path rootPath) {
        String normalizedName = FileTypeRules.normalizeName(name);
        if (RESTRICTED_ENTRIES.contains(normalizedName) || normalizedName.startsWith(RESTRICTED_NATIVES_PREFIX) || normalizedName.endsWith(RESTRICTED_NATIVES_SUFFIX)) return Area.RESTRICTED;
        if (READ_ONLY_ENTRIES.contains(normalizedName) || normalizedName.startsWith(READ_ONLY_PREFIX) || isVersionFileOfRoot(normalizedName, rootPath)) return Area.READ_ONLY;
        if (normalizedName.equals(MODS_ENTRY)) return Area.MODS_FOLDER;
        return Area.NONE;
    }

    private static boolean isVersionFileOfRoot(@NotNull String normalizedName, @NotNull Path rootPath) {
        Path rootName = rootPath.getFileName();
        if (rootName == null) return false;
        String normalizedRootName = FileTypeRules.normalizeName(rootName.toString());
        for (String extension : READ_ONLY_VERSION_FILE_EXTENSIONS) {
            if (normalizedName.equals(normalizedRootName + extension)) return true;
        }
        return false;
    }

    private static boolean isExecutableFile(@NotNull Path realPath) {
        PosixFileAttributeView attributes = Files.getFileAttributeView(realPath, PosixFileAttributeView.class, LinkOption.NOFOLLOW_LINKS);
        if ((attributes == null) || !Files.isRegularFile(realPath, LinkOption.NOFOLLOW_LINKS)) return false;
        try {
            Set<PosixFilePermission> permissions = attributes.readAttributes().permissions();
            for (PosixFilePermission permission : EXECUTE_PERMISSIONS) {
                if (permissions.contains(permission)) return true;
            }
            return false;
        } catch (IOException ex) {
            // A file whose permissions can't get read could be executable
            return true;
        }
    }

    /**
     * Ordered from harmless to most restricted.
     */
    private enum Area {

        NONE,
        PROTECTED_PARENT,
        INSIDE_MODS,
        MODS_FOLDER,
        READ_ONLY,
        RESTRICTED;

        @NotNull
        private static Area worst(@NotNull Area first, @NotNull Area second) {
            return (first.ordinal() >= second.ordinal()) ? first : second;
        }

    }

    /**
     * @param linkedTargets The real targets of protected top-level entries that are links to somewhere else.
     */
    private record Root(@NotNull Path lexicalPath, @NotNull Path realPath, @NotNull String displayPrefix, @NotNull List<ProtectedTarget> linkedTargets) {

        @NotNull
        private static Root capture(@NotNull ConfinedPathResolver resolver, @NotNull String displayPrefix) {
            Path lexicalPath = resolver.rootPath();
            Path realPath = resolver.realRootPath();
            List<ProtectedTarget> linkedTargets = new ArrayList<>();
            if (Files.isDirectory(realPath)) {
                try (Stream<Path> entries = Files.list(realPath)) {
                    for (Path entry : entries.toList()) {
                        Area area = classifyTopLevelName(entry.getFileName().toString(), realPath);
                        if (area == Area.NONE) continue;
                        Path entryRealPath;
                        try {
                            entryRealPath = ConfinedPathResolver.projectRealPath(entry);
                        } catch (IOException ignored) {
                            continue;
                        }
                        if (!entryRealPath.equals(realPath.resolve(entry.getFileName()))) linkedTargets.add(new ProtectedTarget(entryRealPath, area));
                    }
                } catch (IOException | RuntimeException ex) {
                    // The rules by name and path still apply, only protected entries that are links to somewhere else stay unknown
                    LOGGER.warn("[FANCYMENU] Failed to look for linked game and launcher folders in: {}", realPath, ex);
                }
            }
            return new Root(lexicalPath, realPath, displayPrefix, List.copyOf(linkedTargets));
        }

    }

    private record ProtectedTarget(@NotNull Path realPath, @NotNull Area area) {
    }

}

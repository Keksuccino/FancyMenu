package de.keksuccino.fancymenu.util.file;

import org.jetbrains.annotations.NotNull;

import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Decides which file types FancyMenu may open with the default program of the system, and which ones FancyMenu must never create
 * because they can run code.
 *
 * <p>Opening uses an allowlist, because the default program of countless file types runs code (shortcuts, scripts, installers, app
 * bundles, documents with macros and so on). Every allowed type opens in a viewer, player or text editor by default. Files FancyMenu writes
 * also lack the "downloaded from the internet" mark of the operating system, so the system would not warn the user before running them.</p>
 *
 * <p>Creating uses a blocklist, which is the second layer behind the opening allowlist. It keeps FancyMenu from leaving programs behind
 * that the user could start by accident, and from creating app bundles (folders ending with {@code .app} and similar).</p>
 */
public final class FileTypeRules {

    private static final Set<String> OPENABLE_EXTENSIONS = Set.of(
            // Images
            "png", "apng", "jpg", "jpeg", "jpe", "jfif", "gif", "bmp", "webp", "tif", "tiff", "ico", "avif", "heic", "heif", "tga",
            // Audio
            "mp3", "ogg", "oga", "opus", "wav", "flac", "m4a", "aac", "aif", "aiff", "mid", "midi",
            // Video
            "mp4", "m4v", "webm", "mkv", "mov", "avi", "ogv", "mpg", "mpeg",
            // Text and config files
            "txt", "log", "json", "json5", "jsonc", "md", "toml", "yml", "yaml", "properties", "cfg", "conf", "ini", "mcmeta", "lang", "snbt", "mcfunction", "fsh", "vsh", "glsl"
    );

    private static final Set<String> PROGRAM_EXTENSIONS = Set.of(
            // Windows programs, installers and libraries
            "exe", "com", "scr", "pif", "cpl", "msc", "msi", "msp", "mst", "msix", "msixbundle", "appx", "appxbundle", "appinstaller",
            "application", "appref-ms", "gadget", "xbap", "dll", "ocx", "sys", "drv", "diagcab", "diagcfg", "diagpkg",
            // Windows scripts
            "bat", "cmd", "ps1", "psm1", "psd1", "ps1xml", "psc1", "pssc", "cdxml", "msh", "msh1", "msh2", "mshxml", "msh1xml", "msh2xml",
            "vb", "vbs", "vbe", "js", "jse", "mjs", "cjs", "ws", "wsf", "wsc", "wsh", "sct", "hta", "chm", "hlp", "reg", "inf", "ins", "isp",
            "its", "ahk", "au3",
            // Windows shortcuts and shell files
            "lnk", "url", "website", "scf", "shb", "shs", "library-ms", "search-ms", "searchconnector-ms", "settingcontent-ms",
            // Office files that can contain macros
            "doc", "dot", "docm", "dotm", "xls", "xlt", "xlsm", "xltm", "xlsb", "xlam", "xla", "xll", "ppt", "pot", "pps", "pptm", "potm",
            "ppam", "ppsm", "sldm", "mdb", "mde", "accdb", "accde", "ade", "adp", "iqy", "slk",
            // Java
            "jar", "class", "jnlp",
            // Native libraries of other systems
            "so", "dylib", "jnilib",
            // macOS apps, scripts, installers and shortcuts
            "app", "command", "tool", "terminal", "workflow", "action", "scpt", "scptd", "applescript", "osax", "pkg", "mpkg", "dmg",
            "webloc", "inetloc", "fileloc", "kext", "prefpane", "plugin", "bundle", "framework", "saver", "qlgenerator", "mdimporter", "xpc", "appex",
            // Linux scripts, launchers and packages
            "sh", "bash", "zsh", "csh", "tcsh", "ksh", "fish", "run", "desktop", "appimage", "deb", "rpm", "flatpak", "flatpakref", "snap",
            // Other script languages
            "py", "pyw", "pyc", "pyo", "pyz", "pyzw", "rb", "rbw", "pl", "pm", "php", "phar", "lua", "tcl", "groovy", "gvy", "jsh"
    );

    /** Versioned native libraries of Linux, like "libexample.so.1". */
    private static final Pattern VERSIONED_NATIVE_LIBRARY = Pattern.compile(".*\\.so(\\.[0-9]+)+");
    /** Characters the file systems of macOS ignore in names, so they could hide inside a protected name. */
    private static final Pattern IGNORED_NAME_CHARACTERS = Pattern.compile("[\\u200B-\\u200F\\u202A-\\u202E\\u2060-\\u206F\\uFEFF]");

    private FileTypeRules() {
    }

    /**
     * @return If a file with this name can be opened with the default program of the system without starting a program.
     */
    public static boolean isOpenableFileName(@NotNull String fileName) {
        return OPENABLE_EXTENSIONS.contains(getExtension(normalizeName(fileName)));
    }

    /**
     * @return If a file or folder with this name can run code, like programs, scripts, app bundles or libraries.
     */
    public static boolean isProgramName(@NotNull String fileName) {
        String normalizedName = normalizeName(fileName);
        return PROGRAM_EXTENSIONS.contains(getExtension(normalizedName)) || VERSIONED_NATIVE_LIBRARY.matcher(normalizedName).matches();
    }

    /**
     * Checks if a folder can be opened in the file manager of the system without starting a program.
     * macOS starts app bundles instead of showing them, and every bundle has an Info.plist in its Contents folder.
     * Windows treats folders whose names end with a class ID in curly brackets as shell objects instead of normal folders.
     *
     * @param realDirectory The real path of the folder, with all links resolved.
     */
    public static boolean isOpenableDirectory(@NotNull Path realDirectory) {
        Path fileName = realDirectory.getFileName();
        if (fileName != null) {
            String normalizedName = normalizeName(fileName.toString());
            if (isProgramName(fileName.toString())) return false;
            if (normalizedName.endsWith("}") && normalizedName.contains("{")) return false;
        }
        return !Files.exists(realDirectory.resolve("Contents").resolve("Info.plist"), LinkOption.NOFOLLOW_LINKS);
    }

    /**
     * Normalizes a file name the way file systems compare names: Windows and macOS ignore the case of names, macOS ignores some invisible
     * characters, and Windows ignores dots and spaces at the end of names. Converting to upper case before lower case also folds letters
     * like the long s (ſ) and the dotless i (ı), which the file systems treat as s and i.
     */
    @NotNull
    public static String normalizeName(@NotNull String fileName) {
        String visibleName = IGNORED_NAME_CHARACTERS.matcher(fileName).replaceAll("");
        int end = visibleName.length();
        while ((end > 0) && ((visibleName.charAt(end - 1) == '.') || (visibleName.charAt(end - 1) == ' '))) {
            end--;
        }
        return visibleName.substring(0, end).toUpperCase(Locale.ROOT).toLowerCase(Locale.ROOT);
    }

    @NotNull
    private static String getExtension(@NotNull String normalizedName) {
        int dot = normalizedName.lastIndexOf('.');
        return (dot >= 0) ? normalizedName.substring(dot + 1) : "";
    }

}

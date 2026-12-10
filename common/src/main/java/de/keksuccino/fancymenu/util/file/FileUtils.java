package de.keksuccino.fancymenu.util.file;

import de.keksuccino.fancymenu.util.safety.SafetyBlockNotifier;
import de.keksuccino.fancymenu.util.safety.SafetyBlockedException;
import de.keksuccino.fancymenu.util.window.OffscreenTestClient;
import net.minecraft.network.chat.Component;
import net.minecraft.Util;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.NotNull;

import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

public class FileUtils extends de.keksuccino.konkrete.file.FileUtils {

    private static final Logger LOGGER = LogManager.getLogger();

    /**
     * Reads every UTF-8 text line from the given stream. The caller retains ownership of the stream and must close it.
     *
     * @throws IOException if the complete stream cannot be read; partially read lines are never returned
     */
    @NotNull
    public static List<String> readTextLinesFrom(@NotNull InputStream in) throws IOException {
        Objects.requireNonNull(in);
        List<String> lines = new ArrayList<>();
        BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
        for (String line = reader.readLine(); line != null; line = reader.readLine()) {
            lines.add(line);
        }
        return lines;
    }

    /**
     * Opens the given file, reads every UTF-8 text line and closes the internally owned stream.
     *
     * @throws IOException if the file cannot be opened, completely read or closed; partially read lines are never returned
     */
    @NotNull
    public static List<String> readTextLinesFrom(@NotNull File file) throws IOException {
        return readTextLinesFrom(file, source -> Files.newInputStream(source.toPath()));
    }

    /**
     * Keeps the complete owned-stream lifecycle deterministic and testable without depending on platform file-lock behavior.
     */
    @NotNull
    static List<String> readTextLinesFrom(@NotNull File file, @NotNull OwnedInputStreamOpener inputStreamOpener) throws IOException {
        Objects.requireNonNull(file);
        Objects.requireNonNull(inputStreamOpener);
        try (InputStream in = inputStreamOpener.open(file)) {
            return readTextLinesFrom(in);
        }
    }

    /**
     * Replaces the content of the given file with the given UTF-8 text, without ever leaving an empty or half-written file behind.
     * The text first gets written to a temporary file next to the target, which then replaces the target in one step.
     *
     * @throws IOException if the text could not be written; the target file then keeps its old content
     */
    public static void writeTextToFileAtomically(@NotNull File file, @NotNull String text) throws IOException {
        Path target = file.toPath().toAbsolutePath();
        Files.createDirectories(target.getParent());
        Path temporaryFile = target.resolveSibling(target.getFileName() + ".tmp");
        try {
            Files.writeString(temporaryFile, text, StandardCharsets.UTF_8, StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING, StandardOpenOption.WRITE, StandardOpenOption.SYNC);
            try {
                Files.move(temporaryFile, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException ex) {
                Files.move(temporaryFile, target, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException | RuntimeException ex) {
            try {
                Files.deleteIfExists(temporaryFile);
            } catch (IOException cleanupEx) {
                ex.addSuppressed(cleanupEx);
            }
            throw ex;
        }
    }

    @NotNull
    public static File generateUniqueFileName(@NotNull File fileOrFolder, boolean isDirectory) {
        if (isDirectory && !fileOrFolder.isDirectory()) return fileOrFolder;
        if (!isDirectory && !fileOrFolder.isFile()) return fileOrFolder;
        File f = new File(fileOrFolder.getPath());
        int count = 1;
        while ((isDirectory && f.isDirectory()) || (!isDirectory && f.isFile())) {
            f = new File(fileOrFolder.getPath() + "_" + count);
            count++;
        }
        return f;
    }

    /**
     * Creates the given directory and returns it.
     */
    @NotNull
    public static File createDirectory(@NotNull File directory) {
        try {
            if (!directory.isDirectory()) {
                directory.mkdirs();
            }
        } catch (Exception ex) {
            LOGGER.error("[FANCYMENU] Failed to create directory: " + directory.getAbsolutePath(), ex);
        }
        if (directory.getName().startsWith(".")) {
            try {
                Files.setAttribute(directory.toPath(), "dos:hidden", true);
            } catch (Exception ignore) {}
        }
        return directory;
    }

    /**
     * Opens the folder or file with the default program of the system, if this can't start a program, see {@link #openSafely(Path, String)}.
     * Tells the user with a dialog when it got blocked.
     */
    public static void openFile(@NotNull File file) {
        try {
            openSafely(file.toPath(), file.getAbsolutePath());
        } catch (SafetyBlockedException ex) {
            SafetyBlockNotifier.notifyBlocked(Component.translatable("fancymenu.actions.open_file_folder"), ex);
        } catch (Exception ex) {
            LOGGER.error("[FANCYMENU] Failed to open file: " + file.getAbsolutePath(), ex);
        }
    }

    /**
     * Opens the folder or file with the default program of the system. Only folders and files of types that can't start programs
     * get opened, see {@link FileTypeRules}. Links get followed first, so the checks see what really gets opened.
     *
     * @param displayPath The path the way the user should see it when it gets blocked.
     * @throws SafetyBlockedException if opening it could start a program.
     */
    public static void openSafely(@NotNull Path path, @NotNull String displayPath) throws IOException {
        Path realPath = requireOpenable(path, displayPath);
        RecentlyOpenedPaths.add(realPath);
        // Test clients must never open anything on the screen of the user, see TESTING_GUIDELINES.md
        if (OffscreenTestClient.isEnabled()) {
            LOGGER.info("[FANCYMENU] Off-screen test client mode: Skipped opening {}", realPath);
            return;
        }
        // Give the system the checked real path, so swapping a link afterwards can't redirect what gets opened
        Util.getPlatform().openFile(realPath.toFile());
    }

    /**
     * @return The real path of the folder or file, if opening it with the default program of the system can't start a program.
     * @throws SafetyBlockedException if opening it could start a program.
     */
    @NotNull
    static Path requireOpenable(@NotNull Path path, @NotNull String displayPath) throws IOException {
        Path realPath = path.toRealPath();
        boolean openable = Files.isDirectory(realPath) ? FileTypeRules.isOpenableDirectory(realPath) : (Files.isRegularFile(realPath) && FileTypeRules.isOpenableFileName(realPath.getFileName().toString()));
        if (!openable) throw new SafetyBlockedException(SafetyBlockedException.Reason.UNSAFE_FILE_TYPE, displayPath);
        return realPath;
    }

    @FunctionalInterface
    interface OwnedInputStreamOpener {

        @NotNull
        InputStream open(@NotNull File file) throws IOException;

    }

}

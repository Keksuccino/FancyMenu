package de.keksuccino.fancymenu.customization.action.actions.file;

import de.keksuccino.fancymenu.customization.action.Action;
import de.keksuccino.fancymenu.customization.action.ActionInstance;
import de.keksuccino.fancymenu.customization.listener.listeners.Listeners;
import de.keksuccino.fancymenu.util.cycle.CommonCycles;
import de.keksuccino.fancymenu.util.file.GameDirectoryActionPathResolver;
import de.keksuccino.fancymenu.util.rendering.ui.pipwindow.PiPWindow;
import de.keksuccino.fancymenu.util.rendering.ui.pipwindow.PiPWindowHandler;
import de.keksuccino.fancymenu.util.rendering.ui.pipwindow.PiPCellWindowBody;
import de.keksuccino.fancymenu.util.rendering.ui.screen.texteditor.TextEditorWindowBody;
import de.keksuccino.fancymenu.util.rendering.ui.widget.button.CycleButton;
import de.keksuccino.fancymenu.util.safety.SafetyBlockNotifier;
import de.keksuccino.fancymenu.util.safety.SafetyBlockedException;
import de.keksuccino.fancymenu.util.rendering.gui.VanillaTooltip;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.network.chat.Component;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.PointerBuffer;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.util.tinyfd.TinyFileDialogs;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.function.Consumer;

public class SelectFileAction extends Action {

    private static final Logger LOGGER = LogManager.getLogger();
    private static final String VALUE_SEPARATOR = "|||";
    private static final String LIST_SEPARATOR_REGEX = "[;,]";
    private static final String DEFAULT_FILTER_DESCRIPTION = "All Files (*.*)";

    public SelectFileAction() {
        super("select_file_to_game_dir");
    }

    @Override
    public boolean canRunAsync() {
        return false;
    }

    @Override
    public boolean hasValue() {
        return true;
    }

    @Override
    public boolean hasRawValue() {
        return true;
    }

    @Override
    public void execute(@Nullable String value) {
        SelectFileConfig config = SelectFileConfig.parse(value);
        if (config == null) {
            LOGGER.error("[FANCYMENU] SelectFileAction: Failed to parse configuration!");
            this.notifyFileSelectionResult(null, null, false, false, "invalid_configuration");
            return;
        }
        if (!config.hasValidTargetPath()) {
            LOGGER.error("[FANCYMENU] SelectFileAction: No target path configured!");
            this.notifyFileSelectionResult(null, config.targetPath, false, false, "missing_target_path");
            return;
        }

        GameDirectoryActionPathResolver.ResolvedPath target;
        try {
            GameDirectoryActionPathResolver resolver = GameDirectoryActionPathResolver.create();
            target = resolver.resolve(config.targetPath).requireDescendant().requireCreateAccess();
        } catch (Exception ex) {
            if (ex instanceof SafetyBlockedException blocked) {
                SafetyBlockNotifier.notifyBlocked(this.getDisplayName(), blocked);
            } else {
                LOGGER.error("[FANCYMENU] SelectFileAction: Failed to resolve target path '{}'", config.targetPath, ex);
            }
            this.notifyFileSelectionResult(null, config.targetPath, false, false, ex.getMessage());
            return;
        }
        Path targetPath = target.path();

        String dialogTitle = Component.translatable("fancymenu.actions.select_file.dialog_title").getString();
        if (dialogTitle.isBlank()) {
            dialogTitle = this.getDisplayName().getString();
        }

        List<String> filterPatterns = config.buildFilterPatterns();
        String filterDescription = config.getEffectiveFilterDescription();
        String selectedFilePath;

        if (filterPatterns.isEmpty()) {
            selectedFilePath = TinyFileDialogs.tinyfd_openFileDialog(dialogTitle, null, null, filterDescription, false);
        } else {
            try (MemoryStack stack = MemoryStack.stackPush()) {
                PointerBuffer filterBuffer = stack.mallocPointer(filterPatterns.size());
                for (String pattern : filterPatterns) {
                    filterBuffer.put(stack.UTF8(pattern));
                }
                filterBuffer.flip();
                selectedFilePath = TinyFileDialogs.tinyfd_openFileDialog(dialogTitle, null, filterBuffer, filterDescription, false);
            }
        }

        if (selectedFilePath == null) {
            this.notifyFileSelectionResult(null, targetPath.toString(), false, true, null);
            return;
        }

        Path sourcePath;
        try {
            sourcePath = Paths.get(selectedFilePath).toAbsolutePath().normalize();
        } catch (Exception ex) {
            LOGGER.error("[FANCYMENU] SelectFileAction: Invalid source path returned from dialog: {}", selectedFilePath, ex);
            this.notifyFileSelectionResult(selectedFilePath, targetPath.toString(), false, false, "invalid_source_path");
            return;
        }

        if (!Files.exists(sourcePath) || Files.isDirectory(sourcePath)) {
            LOGGER.error("[FANCYMENU] SelectFileAction: Source path does not point to a readable file: {}", sourcePath);
            this.notifyFileSelectionResult(sourcePath.toString(), targetPath.toString(), false, false, "source_not_file");
            return;
        }

        try {
            this.copySelectedFile(sourcePath, target, config.overwriteExisting);
            LOGGER.info("[FANCYMENU] SelectFileAction: Copied '{}' to '{}'", sourcePath, targetPath);
            this.notifyFileSelectionResult(sourcePath.toString(), targetPath.toString(), true, false, null);
        } catch (Exception ex) {
            if (ex instanceof SafetyBlockedException blocked) {
                SafetyBlockNotifier.notifyBlocked(this.getDisplayName(), blocked);
            } else {
                LOGGER.error("[FANCYMENU] SelectFileAction: Failed to copy '{}' to '{}'", sourcePath, targetPath, ex);
            }
            this.notifyFileSelectionResult(sourcePath.toString(), targetPath.toString(), false, false, ex.getMessage());
        }
    }

    void copySelectedFileWithResolver(@NotNull Path sourcePath, @NotNull String rawTargetPath, boolean overwriteExisting, @NotNull GameDirectoryActionPathResolver resolver) throws IOException {
        GameDirectoryActionPathResolver.ResolvedPath target = resolver.resolve(rawTargetPath).requireDescendant();
        this.copySelectedFile(sourcePath, target, overwriteExisting);
    }

    void copySelectedFile(@NotNull Path sourcePath, @NotNull GameDirectoryActionPathResolver.ResolvedPath target, boolean overwriteExisting) throws IOException {
        if (!Files.exists(sourcePath) || Files.isDirectory(sourcePath)) {
            throw new FileNotFoundException("Source path does not point to a readable file: " + sourcePath);
        }
        target.requireCreateAccess();
        Path targetPath = target.path();
        Path parent = targetPath.getParent();
        if (parent != null) {
            target.revalidate();
            Files.createDirectories(parent);
        }
        target.revalidate();
        if (Files.exists(targetPath, LinkOption.NOFOLLOW_LINKS)) {
            if (Files.isSameFile(sourcePath, targetPath)) {
                if (!overwriteExisting) {
                    throw new FileAlreadyExistsException("Destination exists already: " + targetPath);
                }
                return;
            }
            if (!overwriteExisting) {
                throw new FileAlreadyExistsException("Destination exists already: " + targetPath);
            }
        }
        try (InputStream input = Files.newInputStream(sourcePath, StandardOpenOption.READ)) {
            target.revalidate();
            if (overwriteExisting) {
                try (OutputStream output = Files.newOutputStream(targetPath, StandardOpenOption.CREATE, StandardOpenOption.WRITE, StandardOpenOption.TRUNCATE_EXISTING, LinkOption.NOFOLLOW_LINKS)) {
                    input.transferTo(output);
                }
            } else {
                try (OutputStream output = Files.newOutputStream(targetPath, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE, LinkOption.NOFOLLOW_LINKS)) {
                    input.transferTo(output);
                }
            }
        }
    }

    private void notifyFileSelectionResult(@Nullable String selectedFilePath, @Nullable String targetFilePath, boolean successful, boolean cancelled, @Nullable String failureReason) {
        if (Listeners.ON_FILE_SELECTED.hasInstancesListening()) {
            Listeners.ON_FILE_SELECTED.onFileSelectionResult(selectedFilePath, targetFilePath, successful, cancelled, failureReason);
        }
    }

    @Override
    public @NotNull Component getDisplayName() {
        return Component.translatable("fancymenu.actions.select_file");
    }

    @Override
    public @NotNull Component getDescription() {
        return Component.translatable("fancymenu.actions.select_file.desc");
    }

    @Override
    public Component getValueDisplayName() {
        return Component.empty();
    }

    @Override
    public String getValuePreset() {
        return "/config/fancymenu/assets/background.png|||Image Files (*.png;*.jpg)|||png;jpg|||true";
    }

    @Override
    public void editValue(@NotNull ActionInstance instance, @NotNull Action.ActionEditingCompletedFeedback onEditingCompleted, @NotNull Action.ActionEditingCanceledFeedback onEditingCanceled) {
        String oldValue = instance.value;
        boolean[] handled = {false};
        final PiPWindow[] windowHolder = new PiPWindow[1];
        SelectFileActionValueScreen screen = new SelectFileActionValueScreen(
                Objects.requireNonNullElse(instance.value, this.getValuePreset()),
                value -> {
                    if (handled[0]) {
                        return;
                    }
                    handled[0] = true;
                    if (value != null) {
                        instance.value = value;
                        onEditingCompleted.accept(instance, oldValue, value);
                    } else {
                        onEditingCanceled.accept(instance);
                    }
                    PiPWindow window = windowHolder[0];
                    if (window != null) {
                        window.close();
                    }
                });
        PiPWindow window = new PiPWindow(screen.getTitle())
                .setScreen(screen)
                .setForceFancyMenuUiScale(true)
                .setAlwaysOnTop(true)
                .setBlockMinecraftScreenInputs(true)
                .setForceFocus(true)
                .setMinSize(TextEditorWindowBody.PIP_WINDOW_WIDTH, TextEditorWindowBody.PIP_WINDOW_HEIGHT)
                .setSize(TextEditorWindowBody.PIP_WINDOW_WIDTH, TextEditorWindowBody.PIP_WINDOW_HEIGHT);
        windowHolder[0] = window;
        PiPWindowHandler.INSTANCE.openWindowCentered(window, null);
        window.addCloseCallback(() -> {
            if (handled[0]) {
                return;
            }
            handled[0] = true;
            onEditingCanceled.accept(instance);
        });
    }

    public static class SelectFileConfig {

        public String targetPath = "";
        public String filterDescription = DEFAULT_FILTER_DESCRIPTION;
        public String extensionsRaw = "";
        public boolean overwriteExisting = true;

        public boolean hasValidTargetPath() {
            return (this.targetPath != null) && !this.targetPath.isBlank();
        }

        @Nullable
        public static SelectFileConfig parse(@Nullable String value) {
            SelectFileConfig config = new SelectFileConfig();
            if (value == null || value.isEmpty()) {
                return config;
            }

            String[] parts = value.split("\\Q" + VALUE_SEPARATOR + "\\E", -1);

            try {
                if (parts.length >= 1) config.targetPath = parts[0];
                if (parts.length >= 2) config.filterDescription = parts[1].isEmpty() ? DEFAULT_FILTER_DESCRIPTION : parts[1];
                if (parts.length >= 3) config.extensionsRaw = parts[2];
                if (parts.length >= 4) config.overwriteExisting = Boolean.parseBoolean(parts[3]);
            } catch (Exception ex) {
                LOGGER.error("[FANCYMENU] SelectFileAction: Failed to parse configuration string: {}", value, ex);
                return new SelectFileConfig();
            }

            return config;
        }

        public @NotNull String serialize() {
            return String.join(VALUE_SEPARATOR,
                    Objects.toString(this.targetPath, ""),
                    Objects.toString(this.filterDescription, ""),
                    Objects.toString(this.extensionsRaw, ""),
                    Boolean.toString(this.overwriteExisting));
        }

        public @NotNull List<String> buildFilterPatterns() {
            List<String> patterns = new ArrayList<>();
            if (this.extensionsRaw == null) {
                return patterns;
            }

            String raw = this.extensionsRaw.trim();
            if (raw.isEmpty()) {
                return patterns;
            }

            String[] splitted = raw.split(LIST_SEPARATOR_REGEX);
            for (String ext : splitted) {
                String trimmed = ext.trim();
                if (trimmed.isEmpty()) continue;

                String normalized = normalizeExtension(trimmed);
                if (normalized.equals("*") || normalized.equals("*.*")) {
                    patterns.clear();
                    return patterns;
                }
                patterns.add(normalized);
            }
            return patterns;
        }

        @Nullable
        public String getEffectiveFilterDescription() {
            return (this.filterDescription == null || this.filterDescription.isBlank()) ? null : this.filterDescription;
        }

        private @NotNull String normalizeExtension(@NotNull String input) {
            String normalized = input.trim();
            if (normalized.isEmpty()) {
                return "*.*";
            }
            if (normalized.equals("*") || normalized.equals("*.*")) {
                return "*.*";
            }
            if (normalized.indexOf('*') >= 0 || normalized.indexOf('?') >= 0) {
                return normalized;
            }
            if (normalized.startsWith(".")) {
                normalized = normalized.substring(1);
            }
            normalized = normalized.toLowerCase(Locale.ROOT);
            if (normalized.isEmpty()) {
                return "*.*";
            }
            return "*." + normalized;
        }
    }

    public static class SelectFileActionValueScreen extends PiPCellWindowBody {

        protected SelectFileConfig config;
        protected final Consumer<String> callback;

        protected SelectFileActionValueScreen(@NotNull String value, @NotNull Consumer<String> callback) {
            super(Component.translatable("fancymenu.actions.select_file.edit_value"));
            this.callback = callback;
            SelectFileConfig parsed = SelectFileConfig.parse(value);
            this.config = Objects.requireNonNullElseGet(parsed, SelectFileConfig::new);
            this.setInitialTextInputFocusEnabled(true);
        }

        @Override
        protected void initCells() {
            this.addStartEndSpacerCell();

            this.addLabelCell(Component.translatable("fancymenu.actions.select_file.edit.target_path"));
            TextInputCell targetPathCell = this.addTextInputCell(null, true, true)
                    .setEditListener(text -> this.config.targetPath = text)
                    .setText(this.config.targetPath);
            targetPathCell.editBox.setVanillaTooltip_FancyMenu(VanillaTooltip.create(Component.translatable("fancymenu.actions.select_file.edit.target_path.desc")));

            this.addCellGroupEndSpacerCell();

            this.addLabelCell(Component.translatable("fancymenu.actions.select_file.edit.filter_description"));
            TextInputCell filterDescriptionCell = this.addTextInputCell(null, true, true)
                    .setEditListener(text -> this.config.filterDescription = text)
                    .setText(this.config.filterDescription);
            filterDescriptionCell.editBox.setVanillaTooltip_FancyMenu(VanillaTooltip.create(Component.translatable("fancymenu.actions.select_file.edit.filter_description.desc")));

            this.addCellGroupEndSpacerCell();

            this.addLabelCell(Component.translatable("fancymenu.actions.select_file.edit.extensions"));
            TextInputCell extensionsCell = this.addTextInputCell(null, true, true)
                    .setEditListener(text -> this.config.extensionsRaw = text)
                    .setText(this.config.extensionsRaw);
            extensionsCell.editBox.setVanillaTooltip_FancyMenu(VanillaTooltip.create(Component.translatable("fancymenu.actions.select_file.edit.extensions.desc")));

            this.addCellGroupEndSpacerCell();

            CycleButton<CommonCycles.CycleEnabledDisabled> overwriteButton = new CycleButton<>(0, 0, 20, 20,
                    CommonCycles.cycleEnabledDisabled("fancymenu.actions.select_file.edit.overwrite", this.config.overwriteExisting),
                    (cycleValue, button) -> this.config.overwriteExisting = cycleValue.getAsBoolean());
            overwriteButton.setVanillaTooltip_FancyMenu(VanillaTooltip.create(Component.translatable("fancymenu.actions.select_file.edit.overwrite.desc")));
            this.addWidgetCell(overwriteButton, true);

            this.addStartEndSpacerCell();
        }

        @Override
        public boolean allowDone() {
            return this.config.hasValidTargetPath();
        }

        @Override
        protected void onCancel() {
            this.callback.accept(null);
        }

        @Override
        protected void onDone() {
            this.callback.accept(this.config.serialize());
        }

        @Override
        protected void autoScaleScreen(AbstractWidget topRightSideWidget) {
        }
    }
}

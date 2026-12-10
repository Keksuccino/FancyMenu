package de.keksuccino.fancymenu.customization.action.actions.file;

import de.keksuccino.fancymenu.customization.action.Action;
import de.keksuccino.fancymenu.customization.action.ActionInstance;
import de.keksuccino.fancymenu.util.file.GameDirectoryActionPathResolver;
import de.keksuccino.fancymenu.util.rendering.ui.dialog.Dialogs;
import de.keksuccino.fancymenu.util.rendering.ui.screen.DualTextInputWindowBody;
import de.keksuccino.fancymenu.util.safety.SafetyBlockNotifier;
import de.keksuccino.fancymenu.util.safety.SafetyBlockedException;
import net.minecraft.network.chat.Component;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;

public class RenameFileAction extends Action {

    private static final Logger LOGGER = LogManager.getLogger();

    public RenameFileAction() {
        super("rename_file_in_game_dir");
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
        try {
            this.executeWithResolver(value, GameDirectoryActionPathResolver.create());
        } catch (SafetyBlockedException ex) {
            SafetyBlockNotifier.notifyBlocked(this.getDisplayName(), ex);
        } catch (Exception ex) {
            LOGGER.error("[FANCYMENU] Failed to rename file in game directory via RenameFileAction: " + value, ex);
        }
    }

    void executeWithResolver(@Nullable String value, @NotNull GameDirectoryActionPathResolver resolver) throws IOException {
        if ((value == null) || !value.contains("||")) {
            return;
        }
        String[] valueArray = value.split("\\|\\|", 2);
        String filePath = valueArray[0];
        String newFileName = valueArray[1];
        if (newFileName.isEmpty()) {
            throw new IllegalArgumentException("New name cannot be empty!");
        }
        GameDirectoryActionPathResolver.ResolvedPath source = resolver.resolve(filePath).requireDescendant();
        GameDirectoryActionPathResolver.ResolvedPath target = source.resolveSingleComponentSibling(newFileName).requireDescendant();
        Path sourcePath = source.path();
        Path targetPath = target.path();
        if (!Files.exists(sourcePath, LinkOption.NOFOLLOW_LINKS)) {
            throw new FileNotFoundException("Source not found! Can't rename: " + sourcePath);
        }
        if (Files.exists(targetPath, LinkOption.NOFOLLOW_LINKS)) {
            throw new FileAlreadyExistsException("Target already exists! Can't rename to: " + targetPath);
        }
        source.requireRenameAccess(target);
        source.revalidate();
        target.revalidate();
        Files.move(sourcePath, targetPath);
    }

    @Override
    public @NotNull Component getDisplayName() {
        return Component.translatable("fancymenu.actions.rename_file");
    }

    @Override
    public @NotNull Component getDescription() {
        return Component.translatable("fancymenu.actions.rename_file.desc");
    }

    @Override
    public Component getValueDisplayName() {
        return Component.empty(); // We handle the display names in the custom value edit screen
    }

    @Override
    public String getValuePreset() {
        return "/config/some_mod_folder/old_name.txt||new_name.txt";
    }

    @Override
    public void editValue(@NotNull ActionInstance instance, @NotNull Action.ActionEditingCompletedFeedback onEditingCompleted, @NotNull Action.ActionEditingCanceledFeedback onEditingCanceled) {
        String oldValue = instance.value;
        boolean[] handled = {false};

        DualTextInputWindowBody s = DualTextInputWindowBody.build(
                this.getDisplayName(),
                Component.translatable("fancymenu.actions.rename_file.value.filepath"),
                Component.translatable("fancymenu.actions.rename_file.value.new_name"), null, callback -> {
                    if (handled[0]) {
                        return;
                    }
                    handled[0] = true;
                    if (callback != null) {
                        String newValue = callback.getFirst() + "||" + callback.getSecond();
                        instance.value = newValue;
                        onEditingCompleted.accept(instance, oldValue, newValue);
                    } else {
                        onEditingCanceled.accept(instance);
                    }
                });

        String val = instance.value;
        if ((val != null) && val.contains("||")) {
            String[] array = val.split("\\|\\|", 2);
            s.setFirstText(array[0]);
            s.setSecondText(array[1]);
        }

        var opened = Dialogs.openGeneric(s, this.getDisplayName(), null, DualTextInputWindowBody.PIP_WINDOW_WIDTH, DualTextInputWindowBody.PIP_WINDOW_HEIGHT);
        opened.getSecond().addCloseCallback(() -> {
            if (handled[0]) {
                return;
            }
            handled[0] = true;
            onEditingCanceled.accept(instance);
        });

    }

}

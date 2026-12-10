package de.keksuccino.fancymenu.util.safety;

import de.keksuccino.fancymenu.util.ScreenUtils;
import de.keksuccino.fancymenu.util.rendering.ui.dialog.Dialogs;
import de.keksuccino.fancymenu.util.rendering.ui.dialog.message.MessageDialogBody;
import de.keksuccino.fancymenu.util.rendering.ui.pipwindow.PiPWindow;
import de.keksuccino.fancymenu.util.rendering.ui.pipwindow.PiPWindowHandler;
import de.keksuccino.fancymenu.util.threading.MainThreadTaskExecutor;
import net.minecraft.network.chat.Component;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.HashSet;
import java.util.Set;

/**
 * Tells the user when FancyMenu blocked something for safety reasons, so pack makers notice it right away and players know why something
 * didn't happen. Every block gets logged, and a warning dialog explains it.
 *
 * <p>Listeners and placeholders can run the same blocked action over and over, also with a different target every time, so the dialog only
 * opens once per game session for the same action and reason, and never while another one of these dialogs is still open. Windows only get
 * input while a screen is open, so blocks that happen while playing show their dialog once the next screen opens.</p>
 */
public final class SafetyBlockNotifier {

    private static final Logger LOGGER = LogManager.getLogger();

    // Only touched in the main thread
    private static final Set<String> HANDLED_BLOCKS = new HashSet<>();
    @Nullable
    private static PiPWindow openDialogWindow;

    private SafetyBlockNotifier() {
    }

    /**
     * Logs the block and shows the user a dialog about it. Can get called from any thread.
     *
     * @param source What got blocked, like the display name of an action.
     */
    public static void notifyBlocked(@NotNull Component source, @NotNull SafetyBlockedException blocked) {
        LOGGER.warn("[FANCYMENU] Blocked '{}' to keep the computer safe. {}", source.getString(), blocked.getMessage());
        MainThreadTaskExecutor.executeInMainThread(() -> {
            // Every action and reason only gets one dialog, so blocks that repeat can't pile up while they wait for a screen
            if (HANDLED_BLOCKS.add(source.getString() + "|" + blocked.getReason())) showDialogWhenPossible(source, blocked);
        }, MainThreadTaskExecutor.ExecuteTiming.POST_CLIENT_TICK);
    }

    private static void showDialogWhenPossible(@NotNull Component source, @NotNull SafetyBlockedException blocked) {
        boolean dialogOpen = (openDialogWindow != null) && PiPWindowHandler.INSTANCE.getOpenWindows().contains(openDialogWindow);
        if (dialogOpen || (ScreenUtils.getScreen() == null)) {
            MainThreadTaskExecutor.executeInMainThread(() -> showDialogWhenPossible(source, blocked), MainThreadTaskExecutor.ExecuteTiming.POST_CLIENT_TICK);
            return;
        }
        Component message = Component.translatable("fancymenu.safety.blocked", source, Component.literal(blocked.getTarget()), blocked.getReason().getDescription());
        MessageDialogBody dialog = Dialogs.openWarningMessage(message);
        openDialogWindow = dialog.getWindow();
    }

}

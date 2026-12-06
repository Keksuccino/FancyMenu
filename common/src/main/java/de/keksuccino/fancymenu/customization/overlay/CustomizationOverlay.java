package de.keksuccino.fancymenu.customization.overlay;

import de.keksuccino.fancymenu.FancyMenu;
import de.keksuccino.fancymenu.events.screen.AfterScreenRenderingEvent;
import de.keksuccino.fancymenu.events.screen.ScreenKeyPressedEvent;
import de.keksuccino.fancymenu.util.ConsumingSupplier;
import de.keksuccino.fancymenu.util.ScreenUtils;
import de.keksuccino.fancymenu.util.auth.ModValidator;
import de.keksuccino.fancymenu.util.event.acara.EventHandler;
import de.keksuccino.fancymenu.util.event.acara.EventListener;
import de.keksuccino.fancymenu.util.input.InputUtils;
import de.keksuccino.fancymenu.events.screen.InitOrResizeScreenCompletedEvent;
import de.keksuccino.fancymenu.customization.ScreenCustomization;
import de.keksuccino.fancymenu.customization.customgui.CustomGuiHandler;
import de.keksuccino.fancymenu.customization.layout.Layout;
import de.keksuccino.fancymenu.customization.layout.LayoutHandler;
import de.keksuccino.fancymenu.customization.screen.ScreenConstructionContext;
import de.keksuccino.fancymenu.customization.screen.ScreenInstanceFactory;
import de.keksuccino.fancymenu.customization.screen.identifier.ScreenIdentifierHandler;
import de.keksuccino.fancymenu.util.rendering.ui.contextmenu.v2.ContextMenuHandler;
import de.keksuccino.fancymenu.util.rendering.ui.screen.ScreenOverlayHandler;
import de.keksuccino.fancymenu.util.threading.MainThreadTaskExecutor;
import de.keksuccino.fancymenu.mixin.mixins.common.client.IMixinPauseScreen;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.Screen;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;

@SuppressWarnings("unused")
public class CustomizationOverlay {

    private static final boolean IS_VALID_FANCYMENU_BUILD = ModValidator.isFancyMenuMetadataValid();
	private static final Map<String, ConsumingSupplier<Screen, Boolean>> OVERLAY_VISIBILITY_CONTROLLERS = new HashMap<>();

	private static CustomizationOverlayMenuBar overlayMenuBar;
	@Nullable
	private static Screen overlayMenuBarScreen;
	private static boolean keepMenuBar = false;
	private static DebugOverlay debugOverlay;

    static {

        // This makes the clear version of the Pause screen not show the customization overlay
        registerOverlayVisibilityController(screen -> (screen instanceof PauseScreen) ? ((IMixinPauseScreen) screen).get_showPauseMenu_FancyMenu() : true);

    }

	public static void init() {
		EventHandler.INSTANCE.registerListenersOf(new CustomizationOverlay());
	}

	/**
	 * Builds a new menu bar for the current screen and closes the open context menu, because it could be a dropdown of the old menu bar.<br>
	 * Does nothing while {@link #runKeepingMenuBar(Runnable)} keeps the menu bar of the current screen.
	 */
	public static void refreshMenuBar() {
        Screen currentScreen = ScreenUtils.getScreen();
        if (shouldKeepMenuBar(currentScreen)) return;
        ContextMenuHandler.INSTANCE.removeCurrent();
		overlayMenuBar = CustomizationOverlayUI.buildMenuBar((overlayMenuBar == null) || overlayMenuBar.isExpanded());
        overlayMenuBarScreen = currentScreen;
        ScreenOverlayHandler.INSTANCE.addOverlayWithId(ScreenOverlays.CUSTOMIZATION_MENU_BAR, overlayMenuBar);
        ScreenOverlayHandler.INSTANCE.setVisibilityControllerFor(ScreenOverlays.CUSTOMIZATION_MENU_BAR, screen -> {
            if (!isOverlayVisible(screen)) return false;
            if (ScreenCustomization.isScreenBlacklisted(screen)) return false;
            return true;
        });
	}

	/**
	 * Runs the task and keeps the current menu bar through all menu bar refreshes it causes, like re-inits of the current screen,
	 * so the open menu bar dropdown and other open context menus stay open.<br>
	 * The menu bar does not get rebuilt then, so only use this for tasks that keep its content valid.
	 * It still gets rebuilt when the task opens another screen.
	 */
	public static void runKeepingMenuBar(@NotNull Runnable task) {
		boolean keptBefore = keepMenuBar;
		keepMenuBar = true;
		try {
			task.run();
		} finally {
			keepMenuBar = keptBefore;
		}
	}

	static boolean shouldKeepMenuBar(@Nullable Screen currentScreen) {
		return keepMenuBar && (overlayMenuBar != null) && (overlayMenuBarScreen == currentScreen);
	}

	public static void refreshDebugOverlay() {
        if (debugOverlay != null) debugOverlay.resetOverlay();
		debugOverlay = CustomizationOverlayUI.buildDebugOverlay();
        ScreenOverlayHandler.INSTANCE.addOverlayWithId(ScreenOverlays.CUSTOMIZATION_DEBUG_OVERLAY, debugOverlay);
        ScreenOverlayHandler.INSTANCE.setVisibilityControllerFor(ScreenOverlays.CUSTOMIZATION_DEBUG_OVERLAY, screen -> {
            if (!isOverlayVisible(screen)) return false;
            if (!FancyMenu.getOptions().showDebugOverlay.getValue()) return false;
            if (ScreenCustomization.isScreenBlacklisted(screen)) return false;
            return true;
        });
	}

	@Nullable
	public static CustomizationOverlayMenuBar getCurrentMenuBarInstance() {
		return overlayMenuBar;
	}

	@Nullable
	public static DebugOverlay getCurrentDebugOverlayInstance() {
		return debugOverlay;
	}

	public static boolean isOverlayVisible(@Nullable Screen currentScreen) {
		if (FancyMenu.getOptions().modpackMode.getValue()) return false;
		if (!FancyMenu.getOptions().showCustomizationOverlay.getValue()) return false;
		if (currentScreen == null) return false;
		for (ConsumingSupplier<Screen, Boolean> s : OVERLAY_VISIBILITY_CONTROLLERS.values()) {
			if (!s.get(currentScreen)) return false;
		}
		return true;
	}

	/**
	 * Registers a new overlay visibility controller that lets you control if the menu bar should be visible in certain screens and situations.
	 * @return The unique identifier of the controller. Useful for when you need to unregister the controller later.
	 */
	@NotNull
	public static String registerOverlayVisibilityController(@NotNull ConsumingSupplier<Screen, Boolean> visibilityController) {
		String id = ScreenCustomization.generateUniqueIdentifier();
		OVERLAY_VISIBILITY_CONTROLLERS.put(id, Objects.requireNonNull(visibilityController));
		return id;
	}

	public static void unregisterOverlayVisibilityController(@NotNull String identifier) {
		OVERLAY_VISIBILITY_CONTROLLERS.remove(Objects.requireNonNull(identifier));
	}

	@EventListener(priority = -1000)
	public void onInitScreenPost(InitOrResizeScreenCompletedEvent e) {
        refreshMenuBar();
        refreshDebugOverlay();
	}

	@EventListener
	public void onRenderPost(AfterScreenRenderingEvent e) {
		if (!IS_VALID_FANCYMENU_BUILD) {
			ModValidator.renderInvalidError(e.getGraphics());
		}
	}

	@EventListener
	public void onScreenKeyPressed(ScreenKeyPressedEvent e) {

		if (!ScreenCustomization.isScreenBlacklisted(e.getScreen())) {

			int shortcutKey = e.getShortcutKey();
			boolean guiShortcutModifierDown = InputUtils.isGuiShortcutModifierDown(e.getModifiers());
			boolean altDown = (e.getModifiers() & GLFW.GLFW_MOD_ALT) != 0;

			if (!FancyMenu.getOptions().modpackMode.getValue()) {

				//Toggle Menu Bar
				if ((shortcutKey == GLFW.GLFW_KEY_C) && guiShortcutModifierDown && altDown) {
					FancyMenu.getOptions().showCustomizationOverlay.setValue(!FancyMenu.getOptions().showCustomizationOverlay.getValue());
					ScreenCustomization.reInitCurrentScreen();
				}

				//Toggle Debug Overlay
				if ((shortcutKey == GLFW.GLFW_KEY_D) && guiShortcutModifierDown && altDown) {
					FancyMenu.getOptions().showDebugOverlay.setValue(!FancyMenu.getOptions().showDebugOverlay.getValue());
					ScreenCustomization.reInitCurrentScreen();
				}

				//Reload FancyMenu
				if ((shortcutKey == GLFW.GLFW_KEY_R) && guiShortcutModifierDown && altDown) {
					ScreenCustomization.reloadFancyMenu();
				}

				//Open last edited layout
				if ((shortcutKey == GLFW.GLFW_KEY_L) && guiShortcutModifierDown && altDown) {
					Layout lastEdited = LayoutHandler.getLastEditedLayout();
					if (lastEdited != null) {
						Screen layoutTargetScreen = null;
						if (!lastEdited.isUniversalLayout()) {
							Screen currentScreen = e.getScreen();
							if ((currentScreen != null) && (lastEdited.screenIdentifier != null) && ScreenIdentifierHandler.isIdentifierOfScreen(lastEdited.screenIdentifier, currentScreen)) {
								layoutTargetScreen = currentScreen;
							} else if (lastEdited.screenIdentifier != null) {
								if (CustomGuiHandler.guiExists(lastEdited.screenIdentifier)) {
									layoutTargetScreen = CustomGuiHandler.constructInstance(lastEdited.screenIdentifier, currentScreen, null);
								}
								if (layoutTargetScreen == null) {
									layoutTargetScreen = ScreenInstanceFactory.tryConstruct(lastEdited.screenIdentifier, ScreenConstructionContext.preview(currentScreen));
								}
							}
						}
						Screen finalLayoutTargetScreen = layoutTargetScreen;
						MainThreadTaskExecutor.executeInMainThread(() -> LayoutHandler.openLayoutEditor(lastEdited, finalLayoutTargetScreen), MainThreadTaskExecutor.ExecuteTiming.POST_CLIENT_TICK);
					}
				}

			}

		}

	}

}

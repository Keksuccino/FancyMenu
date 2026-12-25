package de.keksuccino.fancymenu;

import java.io.File;
import de.keksuccino.fancymenu.util.ObjectUtils;
import de.keksuccino.fancymenu.util.WebUtils;
import de.keksuccino.fancymenu.util.auth.ModValidator;
import de.keksuccino.fancymenu.util.event.acara.EventHandler;
import de.keksuccino.fancymenu.platform.Services;
import de.keksuccino.fancymenu.util.file.FileUtils;
import de.keksuccino.fancymenu.util.file.GameDirectoryUtils;
import de.keksuccino.fancymenu.util.file.type.types.FileTypes;
import de.keksuccino.fancymenu.util.launcher.GameLauncherDetector;
import de.keksuccino.fancymenu.util.rinku.BrowserHandler;
import de.keksuccino.fancymenu.util.rinku.RinkuUtil;
import de.keksuccino.fancymenu.util.rendering.text.color.colors.TextColorFormatters;
import de.keksuccino.fancymenu.util.rendering.text.smooth.SmoothFontManager;
import de.keksuccino.fancymenu.util.rendering.ui.cursor.CursorHandler;
import de.keksuccino.fancymenu.util.rendering.ui.theme.themes.UIThemes;
import de.keksuccino.fancymenu.util.rendering.video.rinku.RinkuVideoManager;
import de.keksuccino.fancymenu.util.resource.resources.audio.AudioEngineReloadHandler;
import de.keksuccino.fancymenu.util.resource.resources.texture.afma.AfmaIoHelper;
import de.keksuccino.fancymenu.util.window.WindowHandler;
import de.keksuccino.fancymenu.customization.decorationoverlay.preview.DecorationOverlayPreview;
import de.keksuccino.fancymenu.util.window.preview.WindowPreview;
import de.keksuccino.fancymenu.util.video.preview.VideoPreview;
import de.keksuccino.fancymenu.customization.customlocals.CustomLocalsHandler;
import de.keksuccino.fancymenu.customization.profile.ProfileHandler;
import de.keksuccino.fancymenu.customization.server.ServerCache;
import net.minecraft.SharedConstants;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.NotNull;

public class FancyMenu {

	private static final Logger LOGGER = LogManager.getLogger();

	public static final String VERSION = "3.11.3";
	public static final String MOD_LOADER = Services.PLATFORM.getPlatformName();
	public static final String MOD_ID = "fancymenu";

	// Paths relative to the game directory. They must stay compile-time constants, so path confinement can use them without initializing this class.
	public static final String MOD_DIR_PATH = "config/fancymenu";
	public static final String INSTANCE_DATA_DIR_PATH = "fancymenu_data";
	public static final File MOD_DIR = createDirectory(new File(GameDirectoryUtils.getGameDirectory(), MOD_DIR_PATH));
	public static final File INSTANCE_DATA_DIR = createDirectory(new File(GameDirectoryUtils.getGameDirectory(), INSTANCE_DATA_DIR_PATH));
	public static final File TEMP_DATA_DIR = ObjectUtils.build(() -> {
		File f = new File(INSTANCE_DATA_DIR, "/fancymenu_temp");
		if (f.isDirectory()) org.apache.commons.io.FileUtils.deleteQuietly(f);
		return createDirectory(f);
	});

	private static Options options;

	public static void init() {

		if (Services.PLATFORM.isOnClient()) {
			// Has to run before anything reads the config directory, because it completes or rolls back profile switches that got interrupted by a crash
			ProfileHandler.init();
			// Has to run before the active profile can change, so only the profile that is active at launch takes part in migrating legacy files into or out of the profiles
			LegacyHandler.migrateLegacyFilesAtLaunch();
		}

		AfmaIoHelper.configureBaseTempDirectory(TEMP_DATA_DIR);

		if (Services.PLATFORM.isOnClient()) {
			LOGGER.info("[FANCYMENU] Loading v" + VERSION + " in client-side mode on " + MOD_LOADER.toUpperCase() + "!");
			LOGGER.info("[FANCYMENU] Game launcher: " + GameLauncherDetector.getLauncherInfo().describeWithSandbox());
		} else {
			LOGGER.info("[FANCYMENU] Loading v" + VERSION + " in server-side mode on " + MOD_LOADER.toUpperCase() + "!");
		}

		WebUtils.init();

		if (Services.PLATFORM.isOnClient()) {

            FileTypes.registerAll();

            if (RinkuUtil.isRinkuLoaded()) {
                BrowserHandler.init();
                RinkuVideoManager.getInstance().initialize();
            }

            TextColorFormatters.registerAll();

            WindowHandler.init();

            SmoothFontManager.registerReloadListener();
            AudioEngineReloadHandler.register();

			EventHandler.INSTANCE.registerListenersOf(new Test());

			if (!ModValidator.isFancyMenuMetadataValid()) {
				ModValidator.printInfo();
			}

		}

		Compat.printInfoLog();

	}

	public static void lateClientInit() {

		LOGGER.info("[FANCYMENU] Starting late client initialization phase..");

		UIThemes.registerAll();

		WindowHandler.updateCustomWindowIcon();

		WindowHandler.handleForceFullscreen();

		CursorHandler.init();

		CustomLocalsHandler.init();

		ServerCache.init();

		DecorationOverlayPreview.startIfRequested();

		WindowPreview.startIfRequested();

		VideoPreview.startIfRequested();

	}

	public static Options getOptions() {
		if (options == null) {
			reloadOptions();
		}
		return options;
	}

	public static void reloadOptions() {
		options = new Options();
	}

	public static String getMinecraftVersion() {
		return SharedConstants.getCurrentVersion().getName();
	}

	private static File createDirectory(@NotNull File directory) {
		return FileUtils.createDirectory(directory);
	}

}

package de.keksuccino.fancymenu.util.window;

import java.awt.image.BufferedImage;
import java.io.File;
import java.io.FileNotFoundException;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.IntBuffer;
import javax.imageio.ImageIO;
import com.mojang.blaze3d.platform.MacosUtil;
import com.mojang.blaze3d.platform.TextureUtil;
import de.keksuccino.fancymenu.FancyMenu;
import de.keksuccino.fancymenu.customization.ScreenCustomization;
import de.keksuccino.fancymenu.customization.placeholder.PlaceholderParser;
import de.keksuccino.fancymenu.events.ticking.ClientTickEvent;
import de.keksuccino.fancymenu.util.event.acara.EventHandler;
import de.keksuccino.fancymenu.util.event.acara.EventListener;
import de.keksuccino.fancymenu.util.file.LocalSourcePathResolver;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.PackType;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.glfw.GLFWImage;
import org.lwjgl.stb.STBImage;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;

public class WindowHandler {

	private static final Logger LOGGER = LogManager.getLogger();
	private static final CustomWindowTitleController CUSTOM_WINDOW_TITLE = new CustomWindowTitleController(() -> FancyMenu.getOptions().customWindowTitle.getValue(), PlaceholderParser::containsPlaceholders, ScreenCustomization::isInitialized, PlaceholderParser::replacePlaceholdersPreservingFormattingCodes, WindowHandler::updateWindowTitle);

	private static boolean initialized = false;

	public static void init() {
		if (initialized) return;
		initialized = true;
		EventHandler.INSTANCE.registerListenersOf(WindowHandler.class);
	}

	public static void handleForceFullscreen() {
		try {
			if (FancyMenu.getOptions().forceFullscreen.getValue()) {
				if (!Minecraft.getInstance().getWindow().isFullscreen()) {
					Minecraft.getInstance().getWindow().toggleFullScreen();
					LOGGER.info("[FANCYMENU] Forced window to fullscreen!");
				}
			}
		} catch (Exception e) {
			e.printStackTrace();
		}
	}

	public static boolean isCustomWindowIconEnabled() {
		return FancyMenu.getOptions().showCustomWindowIcon.getValue();
	}

	@Nullable
	public static File getCustomWindowIcon16() {
		String path = FancyMenu.getOptions().customWindowIcon16.getValue();
		return resolveCustomWindowIcon(path);
	}

	@Nullable
	public static File getCustomWindowIcon32() {
		String path = FancyMenu.getOptions().customWindowIcon32.getValue();
		return resolveCustomWindowIcon(path);
	}

	@Nullable
	public static File getCustomWindowIconMacOS() {
		String path = FancyMenu.getOptions().customWindowIconMacOS.getValue();
		return resolveCustomWindowIcon(path);
	}

	/**
	 * Window icons come from the game directory like all local sources, so they can't get read from outside of it,
	 * or from folders no FancyMenu feature may use.
	 */
	@Nullable
	private static File resolveCustomWindowIcon(@NotNull String path) {
		if (path.replace(" ", "").isEmpty()) return null;
		try {
			return LocalSourcePathResolver.createForGameDirectory().resolve(path).path().toFile();
		} catch (Exception ex) {
			LOGGER.error("[FANCYMENU] Failed to find custom window icon: {}", path, ex);
			return null;
		}
	}

	public static boolean allCustomWindowIconsSetAndFound() {
		File i16 = getCustomWindowIcon16();
		File i32 = getCustomWindowIcon32();
		File iMacOS = getCustomWindowIconMacOS();
		return ((i16 != null) && (i32 != null) && (iMacOS != null) && i16.isFile() && i32.isFile() && iMacOS.isFile());
	}

	public static void updateCustomWindowIcon() {
		if (Minecraft.ON_OSX) {
			updateCustomWindowIconMacOS();
		} else {
			updateCustomWindowIconWindowsLinux();
		}
	}

	private static void updateCustomWindowIconMacOS() {
		File iMacOS = getCustomWindowIconMacOS();
		if (isCustomWindowIconEnabled() && (iMacOS != null)) {
			try {
				if (!iMacOS.isFile()) {
					LOGGER.error("[FANCYMENU] Unable to set custom window icons! 16x16 icon or 32x32 icon not found!");
					return;
				}
                try (InputStream iconStream = new FileInputStream(iMacOS)) {
                    MacosUtil.loadIcon(iconStream);
                }
			} catch (Exception ex) {
				LOGGER.error("[FANCYMENU] Failed to set custom window icon!");
				ex.printStackTrace();
			}
		}
	}

	private static void updateCustomWindowIconWindowsLinux() {
		File i16 = getCustomWindowIcon16();
		File i32 = getCustomWindowIcon32();
		if (isCustomWindowIconEnabled() && (i16 != null) && (i32 != null)) {
			try {
				if (!i16.exists() || !i32.exists()) {
					LOGGER.error("[FANCYMENU] Unable to set custom window icons! 16x16 icon or 32x32 icon not found!");
					return;
				}
				BufferedImage i16buff = ImageIO.read(i16);
				if ((i16buff.getHeight() != 16) || (i16buff.getWidth() != 16)) {
					LOGGER.error("[FANCYMENU] Unable to set custom window icons! 16x16 icon has wrong resolution! Has To be exactly 16x16 pixels!");
					return;
				}
				BufferedImage i32buff = ImageIO.read(i32);
				if ((i32buff.getHeight() != 32) || (i32buff.getWidth() != 32)) {
					LOGGER.error("[FANCYMENU] Unable to set custom window icons! 32x32 icon has wrong resolution! Has To be exactly 32x32 pixels!");
					return;
				}
                try (InputStream icon16Stream = new FileInputStream(i16); InputStream icon32Stream = new FileInputStream(i32)) {
                    setIcon(icon16Stream, icon32Stream);
                }
				LOGGER.info("[FANCYMENU] Custom window icon successfully updated!");
			} catch (Exception e) {
				LOGGER.error("[FANCYMENU] Failed to set custom window icon!");
				e.printStackTrace();
			}
		}
	}

	protected static void setIcon(InputStream $$0, InputStream $$1) {
		try (MemoryStack $$2 = MemoryStack.stackPush()) {
			IntBuffer $$3 = $$2.mallocInt(1);
			IntBuffer $$4 = $$2.mallocInt(1);
			IntBuffer $$5 = $$2.mallocInt(1);
			GLFWImage.Buffer $$6 = GLFWImage.malloc(2, $$2);
			ByteBuffer $$7 = readIconPixels($$0, $$3, $$4, $$5);
			if ($$7 == null) {
				throw new IllegalStateException("Could not load icon: " + STBImage.stbi_failure_reason());
			}
			$$6.position(0);
			$$6.width($$3.get(0));
			$$6.height($$4.get(0));
			$$6.pixels($$7);
			ByteBuffer $$8 = readIconPixels($$1, $$3, $$4, $$5);
			if ($$8 == null) {
				STBImage.stbi_image_free($$7);
				throw new IllegalStateException("Could not load icon: " + STBImage.stbi_failure_reason());
			}
			$$6.position(1);
			$$6.width($$3.get(0));
			$$6.height($$4.get(0));
			$$6.pixels($$8);
			$$6.position(0);
			GLFW.glfwSetWindowIcon(Minecraft.getInstance().getWindow().getWindow(), $$6);
			STBImage.stbi_image_free($$7);
			STBImage.stbi_image_free($$8);
		} catch (IOException var12) {
			LOGGER.error("Couldn't set icon", (Throwable)var12);
		}
	}

	@Nullable
	protected static ByteBuffer readIconPixels(InputStream $$0, IntBuffer $$1, IntBuffer $$2, IntBuffer $$3) throws IOException {
		ByteBuffer $$4 = null;
		ByteBuffer var7;
		try {
			$$4 = TextureUtil.readResource($$0);
			$$4.rewind();
			var7 = STBImage.stbi_load_from_memory($$4, $$1, $$2, $$3, 0);
		} finally {
            $$0.close();
			if ($$4 != null) {
				MemoryUtil.memFree($$4);
			}
		}
		return var7;
	}

	public static void resetWindowIcon() {
		try {
			if (Minecraft.ON_OSX) {
				MacosUtil.loadIcon(getVanillaWindowIconFile("icons", "minecraft.icns"));
			} else {
				setIcon(getVanillaWindowIconFile("icons", "icon_16x16.png"), getVanillaWindowIconFile("icons", "icon_32x32.png"));
			}
		} catch (Exception ex) {
			ex.printStackTrace();
		}
	}

	private static InputStream getVanillaWindowIconFile(String... $$0) throws IOException {
        String path = String.join("/", $$0);
        InputStream stream = Minecraft.getInstance().getClientPackSource().getVanillaPack().getResource(PackType.CLIENT_RESOURCES, new ResourceLocation(path));
        if (stream == null) {
            throw new FileNotFoundException(path);
        }
        return stream;
	}

	public static void updateWindowTitle() {
		Minecraft.getInstance().updateTitle();
	}

	/**
	 * Returns the custom window title with all placeholders replaced, or {@code null} if the vanilla title should be used.
	 */
	@Nullable
	public static String getCustomWindowTitle() {
		return CUSTOM_WINDOW_TITLE.createTitle();
	}

	@EventListener
	public static void onClientTickPost(ClientTickEvent.Post e) {
		CUSTOM_WINDOW_TITLE.tick();
	}

}

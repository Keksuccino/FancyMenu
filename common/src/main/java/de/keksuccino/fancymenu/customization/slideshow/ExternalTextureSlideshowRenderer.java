package de.keksuccino.fancymenu.customization.slideshow;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import com.mojang.blaze3d.systems.RenderSystem;
import de.keksuccino.fancymenu.util.SerializationHelper;
import de.keksuccino.fancymenu.util.file.GameDirectoryUtils;
import de.keksuccino.fancymenu.util.resource.ResourceSupplier;
import de.keksuccino.fancymenu.util.resource.resources.texture.ITexture;
import de.keksuccino.konkrete.math.MathUtils;
import de.keksuccino.fancymenu.util.properties.PropertyContainer;
import de.keksuccino.fancymenu.util.properties.PropertiesParser;
import de.keksuccino.fancymenu.util.properties.PropertyContainerSet;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.resources.Identifier;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

@SuppressWarnings("unused")
public class ExternalTextureSlideshowRenderer {

	private static final Logger LOGGER = LogManager.getLogger();
	/** How long the previous image takes to fade out at a fade speed of {@code 1.0}. */
	protected static final float FADE_DURATION_MILLIS = 5000.0F;

	public List<ResourceSupplier<ITexture>> images = new ArrayList<>();
	@Nullable
	public ResourceSupplier<ITexture> overlayTexture;
	protected String name = null;
	public String dir;
	protected boolean prepared = false;
	protected double imageDuration = 10.0D;
	protected float fadeSpeed = 1.0F;
	protected int originalWidth = 10;
	protected int originalHeight = 10;
	protected boolean randomize = false;
	public int width = 50;
	public int height = 50;
	public int x = 0;
	public int y = 0;
	protected float opacity = 1.0F;
	protected int frameCounter = -1;
	protected long lastChange = -1;
	protected boolean firstLoop = true;
	public float slideshowOpacity = 1.0F;
	protected ResourceSupplier<ITexture> previous;
	protected ResourceSupplier<ITexture> current;

	public ExternalTextureSlideshowRenderer(String slideshowDir) {

		this.dir = slideshowDir;
		File props = findPropertiesFile(this.dir);

		if (props.isFile()) {

			PropertyContainerSet s;
			try {
				s = PropertiesParser.deserializeSetFromFile(props.getPath());
			} catch (IOException ex) {
				LOGGER.error("[FANCYMENU] Failed to read slideshow properties: " + props.getAbsolutePath(), ex);
				return;
			}

			if (s != null) {
				List<PropertyContainer> l = s.getContainersOfType("slideshow-meta");
				if (!l.isEmpty()) {
					this.name = l.get(0).getValue("name");

					String dur = l.get(0).getValue("duration");
					if ((dur != null) && MathUtils.isDouble(dur)) {
						this.imageDuration = Double.parseDouble(dur);
					}

					String fs = l.get(0).getValue("fadespeed");
					if ((fs != null) && MathUtils.isFloat(fs)) {
						this.fadeSpeed = this.validateFadeSpeed(Float.parseFloat(fs));
					}

					String sx = l.get(0).getValue("x");
					if ((sx != null) && MathUtils.isInteger(sx)) {
						this.x = Integer.parseInt(sx);
					}

					String sy = l.get(0).getValue("y");
					if ((sy != null) && MathUtils.isInteger(sy)) {
						this.y = Integer.parseInt(sy);
					}

					String sw = l.get(0).getValue("width");
					if ((sw != null) && MathUtils.isInteger(sw)) {
						this.width = Integer.parseInt(sw);
					}

					String sh = l.get(0).getValue("height");
					if ((sh != null) && MathUtils.isInteger(sh)) {
						this.height = Integer.parseInt(sh);
					}

					this.randomize = SerializationHelper.INSTANCE.deserializeBoolean(this.randomize, l.get(0).getValue("randomize"));

				}
			}

		}
	}

	/**
	 * Returns the properties file of a slideshow folder, which is {@code properties.txt}, or {@code properties.txt.txt} when there is no {@code properties.txt}.<br>
	 * The fallback exists because Windows hides known file extensions by default, so a text file renamed to {@code properties.txt} in the File Explorer is often really called {@code properties.txt.txt}.<br>
	 * The returned file is not guaranteed to exist, so check it with {@link File#isFile()}.
	 */
	@NotNull
	public static File findPropertiesFile(@NotNull String slideshowDir) {
		File props = new File(slideshowDir, "properties.txt");
		if (!props.isFile()) props = new File(slideshowDir, "properties.txt.txt");
		return props;
	}

	public void prepareSlideshow() {

		if (!this.prepared && (this.name != null)) {

			File imagesDir = new File(GameDirectoryUtils.getAbsoluteGameDirectoryPath(this.dir + "/images"));

			if (imagesDir.exists() && imagesDir.isDirectory()) {

				String[] list = imagesDir.list();
				List<String> images = (list != null) ? Arrays.asList(list) : new ArrayList<>();

				if (!images.isEmpty()) {

					images.sort(String.CASE_INSENSITIVE_ORDER);

					for (String s : images) {
						File f = new File(imagesDir.getPath() + "/" + s);
						if (f.exists() && f.isFile() && (f.getPath().toLowerCase().endsWith(".jpg") || f.getPath().toLowerCase().endsWith(".png"))) {
							this.images.add(ResourceSupplier.image(f.getPath()));
						}
					}
					if (!this.images.isEmpty()) {
						ITexture t = this.images.get(0).get();
						if (t != null) {
							t.waitForReady(5000);
							this.originalWidth = t.getWidth();
							this.originalHeight = t.getHeight();
						}
					}

					File overlay = new File(this.dir + "/overlay.png");
					if (overlay.exists()) {
						this.overlayTexture = ResourceSupplier.image(overlay.getPath());
					}

				}

				this.prepared = true;

			}

		}

	}

	public void render(GuiGraphicsExtractor graphics) {
		try {
			if (!this.images.isEmpty()) {
				this.tick(System.currentTimeMillis());
				this.renderCurrent(graphics);
				this.renderPrevious(graphics);
				this.renderOverlay(graphics);
			}
		} catch (Exception ex) {
			LOGGER.error("[FANCYMENU] Failed to render slideshow!", ex);
		}
	}

	protected void tick(long time) {

		if (!this.images.isEmpty()) {

			long duration = (long) (1000 * this.imageDuration);

			if (this.firstLoop) {
				duration = duration / 2;
			}

			//switch to next frame
			if ((this.previous == null) && ((this.lastChange + duration) < time)) {
				if (!this.randomize) {
					this.frameCounter++;
				} else {
					//pick next random frame that is NOT the previous frame (except slideshow has only one frame)
					if (this.images.size() > 1) {
						int i = this.frameCounter;
						while (i == this.frameCounter) {
							this.frameCounter = de.keksuccino.fancymenu.util.MathUtils.getRandomNumberInRange(0, this.images.size()-1);
						}
					} else {
						this.frameCounter = 0;
					}
				}
				if (this.frameCounter > this.images.size()-1) {
					this.frameCounter = 0;
				}
				this.lastChange = time;
				this.opacity = 1.0F;
				this.previous = this.current;
				this.current = this.images.get(this.frameCounter);
			}

			//fade out the previous image by the time since the image changed, so the fade takes the same time at every frame rate
			if ((this.previous != null) && (this.opacity > 0.0F)) {
				this.firstLoop = false;
				this.opacity = getFadeOpacity(time - this.lastChange, this.fadeSpeed);
			} else {
				this.previous = null;
			}

		}

	}

	/**
	 * Returns the opacity of the previous image, {@code millisSinceChange} milliseconds after the image changed.<br>
	 * Always returns a value between {@code 0.0} and {@code 1.0}, also for an infinite or NaN fade speed, which fades out instantly.
	 */
	protected static float getFadeOpacity(long millisSinceChange, float fadeSpeed) {
		float opacity = 1.0F - ((millisSinceChange * fadeSpeed) / FADE_DURATION_MILLIS);
		return (opacity > 0.0F) ? Math.min(opacity, 1.0F) : 0.0F;
	}

	protected void renderPrevious(GuiGraphicsExtractor graphics) {
		if ((this.previous != null) && (this.current != this.previous)) {
			graphics.pose().pushMatrix();
			com.mojang.blaze3d.opengl.GlStateManager._enableBlend();
			float o = this.opacity;
			if (o > this.slideshowOpacity) {
				o = this.slideshowOpacity;
			}
			de.keksuccino.fancymenu.util.rendering.RenderingUtils.setShaderColor(graphics, 1.0F, 1.0F, 1.0F, o);
			ITexture t = this.previous.get();
			Identifier loc = (t != null) ? t.getResourceLocation() : null;
			if (loc != null) {
				graphics.blit(net.minecraft.client.renderer.RenderPipelines.GUI_TEXTURED, loc, this.x, this.y, 0.0F, 0.0F, this.width, this.height, this.width, this.height);
			}
			de.keksuccino.fancymenu.util.rendering.RenderingUtils.setShaderColor(graphics, 1.0F, 1.0F, 1.0F, 1.0F);
			graphics.pose().popMatrix();
		}
	}

	protected void renderCurrent(GuiGraphicsExtractor graphics) {
		if (this.current != null) {
			com.mojang.blaze3d.opengl.GlStateManager._enableBlend();
			de.keksuccino.fancymenu.util.rendering.RenderingUtils.setShaderColor(graphics, 1.0F, 1.0F, 1.0F, this.slideshowOpacity);
			ITexture t = this.current.get();
			Identifier loc = (t != null) ? t.getResourceLocation() : null;
			if (loc != null) {
				graphics.blit(net.minecraft.client.renderer.RenderPipelines.GUI_TEXTURED, loc, this.x, this.y, 0.0F, 0.0F, this.width, this.height, this.width, this.height);
			}
		}
	}

	protected void renderOverlay(GuiGraphicsExtractor graphics) {
		if (this.overlayTexture != null) {
			com.mojang.blaze3d.opengl.GlStateManager._enableBlend();
			de.keksuccino.fancymenu.util.rendering.RenderingUtils.setShaderColor(graphics, 1.0F, 1.0F, 1.0F, 1.0F);
			ITexture t = this.overlayTexture.get();
			Identifier loc = (t != null) ? t.getResourceLocation() : null;
			if (loc != null) {
				graphics.blit(net.minecraft.client.renderer.RenderPipelines.GUI_TEXTURED, loc, this.x, this.y, 0.0F, 0.0F, this.width, this.height, this.width, this.height);
			}
		}
	}

	public String getName() {
		return this.name;
	}

	public void setDuration(double duration) {
		this.imageDuration = duration;
	}

	/**
	 * A fade speed of 0 or lower never finishes the fade between two images, and the next image change waits for that fade,
	 * so the slideshow would stop on its current image. Such speeds get logged and replaced by the default speed of 1.0.
	 */
	private float validateFadeSpeed(float speed) {
		if (Float.isNaN(speed) || (speed <= 0.0F)) {
			LOGGER.warn("[FANCYMENU] Invalid fadespeed of slideshow '" + this.name + "': " + speed + " (it has to be above 0), using 1.0 instead");
			return 1.0F;
		}
		return speed;
	}

	public void setFadeSpeed(float speed) {
		this.fadeSpeed = this.validateFadeSpeed(speed);
	}

	public boolean isReady() {
		return this.prepared;
	}

	public int getImageWidth() {
		return this.originalWidth;
	}

	public int getImageHeight() {
		return this.originalHeight;
	}

	public int getImageCount() {
		return this.images.size();
	}

}

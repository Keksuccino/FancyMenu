package de.keksuccino.fancymenu.customization.element.elements.progressbar;

import com.mojang.blaze3d.systems.RenderSystem;
import de.keksuccino.fancymenu.customization.element.AbstractElement;
import de.keksuccino.fancymenu.customization.element.ElementBuilder;
import de.keksuccino.fancymenu.util.enums.LocalizedCycleEnum;
import de.keksuccino.fancymenu.util.properties.Property;
import de.keksuccino.fancymenu.util.rendering.DrawableColor;
import de.keksuccino.fancymenu.util.rendering.RenderingUtils;
import de.keksuccino.fancymenu.util.resource.ResourceSupplier;
import de.keksuccino.fancymenu.util.resource.resources.texture.ITexture;
import de.keksuccino.konkrete.math.MathUtils;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;
import net.minecraft.util.Mth;
import org.apache.commons.lang3.StringUtils;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.awt.*;

/**
 * A progress bar element that renders a filled bar based on a progress value.
 * <p>
 * It supports rendering with either a solid color or a texture, in four possible directions.
 * The filling can be smoothly interpolated (lerped) or set directly based on a toggle.
 */
public class ProgressBarElement extends AbstractElement {

    private static final Logger LOGGER = LogManager.getLogger();
    /** Share of the gap to the target progress that the smooth filling animation closes per frame at 60 FPS. */
    private static final double SMOOTHING_SHARE_PER_60_FPS_FRAME = 0.05D;
    /** How fast the gap to the target progress shrinks: after {@code t} seconds, {@code e^(-rate * t)} of it is left. */
    private static final double SMOOTHING_RATE_PER_SECOND = -60.0D * Math.log(1.0D - SMOOTHING_SHARE_PER_60_FPS_FRAME);
    /** Longest time a single smoothing step counts, so the bar does not jump after the game froze or the bar was hidden. Matches 10 FPS, the lowest frame rate limit of the video settings. */
    private static final float MAX_SMOOTHING_STEP_SECONDS = 0.1F;

    public BarDirection direction = BarDirection.RIGHT;
    @Nullable
    public ResourceSupplier<ITexture> barTextureSupplier;
    public boolean barNineSlice = false;
    public final Property.IntegerProperty barNineSliceBorderTop = putProperty(Property.integerProperty("bar_nine_slice_border_top", 5, "fancymenu.elements.progress_bar.bar_texture.nine_slice.border.top"));
    public final Property.IntegerProperty barNineSliceBorderRight = putProperty(Property.integerProperty("bar_nine_slice_border_right", 5, "fancymenu.elements.progress_bar.bar_texture.nine_slice.border.right"));
    public final Property.IntegerProperty barNineSliceBorderBottom = putProperty(Property.integerProperty("bar_nine_slice_border_bottom", 5, "fancymenu.elements.progress_bar.bar_texture.nine_slice.border.bottom"));
    public final Property.IntegerProperty barNineSliceBorderLeft = putProperty(Property.integerProperty("bar_nine_slice_border_left", 5, "fancymenu.elements.progress_bar.bar_texture.nine_slice.border.left"));
    @Nullable
    public ResourceSupplier<ITexture> backgroundTextureSupplier;
    public boolean backgroundNineSlice = false;
    public final Property.IntegerProperty backgroundNineSliceBorderTop = putProperty(Property.integerProperty("background_nine_slice_border_top", 5, "fancymenu.elements.progress_bar.background_texture.nine_slice.border.top"));
    public final Property.IntegerProperty backgroundNineSliceBorderRight = putProperty(Property.integerProperty("background_nine_slice_border_right", 5, "fancymenu.elements.progress_bar.background_texture.nine_slice.border.right"));
    public final Property.IntegerProperty backgroundNineSliceBorderBottom = putProperty(Property.integerProperty("background_nine_slice_border_bottom", 5, "fancymenu.elements.progress_bar.background_texture.nine_slice.border.bottom"));
    public final Property.IntegerProperty backgroundNineSliceBorderLeft = putProperty(Property.integerProperty("background_nine_slice_border_left", 5, "fancymenu.elements.progress_bar.background_texture.nine_slice.border.left"));
    public boolean useProgressForElementAnchor = false;
    public final Property.FloatProperty progressSource = putProperty(Property.floatProperty("progress_source", 50.0F, "fancymenu.elements.progress_bar.source"));
    public ProgressValueMode progressValueMode = ProgressValueMode.PERCENTAGE;
    public boolean smoothFillingAnimation = true;

    public final Property.ColorProperty barColor = putProperty(Property.hexColorProperty("bar_color", DrawableColor.of(new Color(82, 149, 255)).getHex(), true, "fancymenu.elements.progress_bar.bar_color"));
    public final Property.ColorProperty backgroundColor = putProperty(Property.hexColorProperty("background_color", DrawableColor.of(new Color(171, 200, 247)).getHex(), true, "fancymenu.elements.progress_bar.background_color"));

    protected int lastRenderedProgressX = 0;
    protected int lastRenderedProgressY = 0;
    protected int lastRenderedProgressWidth = 0;
    protected int lastRenderedProgressHeight = 0;
    /** {@link System#nanoTime()} of the last smoothing step of this instance, or {@link Long#MIN_VALUE} before its first one. */
    protected long lastSmoothingStepNanos = Long.MIN_VALUE;

    public ProgressBarElement(@NotNull ElementBuilder<?, ?> builder) {
        super(builder);
        this.allowDepthTestManipulation = true;
    }

    /**
     * Render the progress bar element.
     */
    @Override
    public void extractRenderState(@NotNull GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partial) {

        if (!this.shouldRender()) return;

        // First, render the background.
        extractBackground(graphics);
        // Then, render the progress (filled portion).
        renderProgress(graphics);

    }

    /**
     * Renders the progress (filled) portion of the bar.
     */
    protected void renderProgress(@NotNull GuiGraphicsExtractor graphics) {

        // Clamp the actual progress between 0.0 and 1.0.
        float targetProgress = Math.max(0.0F, Math.min(1.0F, getCurrentProgress()));
        float smoothedProgress = this.getSmoothedProgress();
        float smoothingStepSeconds = this.startNextSmoothingStep();

        // Update the smoothed progress value based on the smoothFillingAnimation toggle.
        if (!smoothFillingAnimation) {
            // No smoothing: set progress directly.
            smoothedProgress = targetProgress;
        } else {
            smoothedProgress = smoothProgress(smoothedProgress, targetProgress, smoothingStepSeconds);
        }

        // Get the full dimensions and position of the element.
        int fullWidth = getAbsoluteWidth();
        int fullHeight = getAbsoluteHeight();
        int progressX = getAbsoluteX();
        int progressY = getAbsoluteY();
        int progressWidth = fullWidth;
        int progressHeight = fullHeight;

        // Adjust width/height based on the bar fill direction.
        if (direction == BarDirection.LEFT || direction == BarDirection.RIGHT) {
            progressWidth = (int) (fullWidth * smoothedProgress);
            // If we're aiming for 100% and the remaining gap is very small, fill it completely.
            if ((targetProgress == 1.0F) && (progressWidth >= ((float)fullWidth - ((float)fullWidth * 0.01F)))) {
                progressWidth = fullWidth;
            }
        }
        if (direction == BarDirection.UP || direction == BarDirection.DOWN) {
            progressHeight = (int) (fullHeight * smoothedProgress);
            // If target is 100% and the gap is very small, snap to full height
            if ((targetProgress == 1.0F) && (progressHeight >= ((float)fullHeight - ((float)fullHeight * 0.01F)))) {
                progressHeight = fullHeight;
            }
        }
        // For left/up directions, adjust the starting point.
        if (direction == BarDirection.LEFT) {
            progressX += fullWidth - progressWidth;
        }
        if (direction == BarDirection.UP) {
            progressY += fullHeight - progressHeight;
        }

        // Cache the computed progress bar area.
        lastRenderedProgressX = progressX;
        lastRenderedProgressY = progressY;
        lastRenderedProgressWidth = progressWidth;
        lastRenderedProgressHeight = progressHeight;

        // Enable blending for transparency.
        com.mojang.blaze3d.opengl.GlStateManager._enableBlend();

        // Render using a texture if available.
        if (barTextureSupplier != null) {
            ITexture texture = barTextureSupplier.get();
            if (texture != null) {
                Identifier loc = texture.getResourceLocation();
                if (loc != null) {
                    DrawableColor.WHITE.setAsShaderColor(graphics, this.opacity);
                    if (progressWidth > 0 && progressHeight > 0) {
                        graphics.enableScissor(progressX, progressY, progressX + progressWidth, progressY + progressHeight);
                        if (this.barNineSlice) {
                            int textureWidth = Math.max(1, texture.getWidth());
                            int textureHeight = Math.max(1, texture.getHeight());
                            RenderingUtils.blitNineSlicedTexture(graphics, loc, getAbsoluteX(), getAbsoluteY(), fullWidth, fullHeight,
                                    textureWidth, textureHeight,
                                    this.barNineSliceBorderTop.getInteger(), this.barNineSliceBorderRight.getInteger(), this.barNineSliceBorderBottom.getInteger(), this.barNineSliceBorderLeft.getInteger());
                        } else {
                            graphics.blit(net.minecraft.client.renderer.RenderPipelines.GUI_TEXTURED, loc, getAbsoluteX(), getAbsoluteY(), 0.0F, 0.0F, fullWidth, fullHeight, fullWidth, fullHeight);
                        }
                        graphics.disableScissor();
                    }
                }
            }
        }
        // Otherwise, render a solid colored bar.
        else {
            DrawableColor c = this.barColor.getDrawable();
            float colorAlpha = Math.min(1.0F, Math.max(0.0F, (float) ARGB.alpha(c.getColorInt()) / 255.0F));
            if (opacity <= colorAlpha) {
                colorAlpha = opacity;
            }
            graphics.fill(progressX, progressY, progressX + progressWidth, progressY + progressHeight, c.getColorIntWithAlpha(colorAlpha));
        }

        de.keksuccino.fancymenu.util.rendering.RenderingUtils.setShaderColor(graphics, 1.0F, 1.0F, 1.0F, 1.0F);

        this.setSmoothedProgress(smoothedProgress);

    }

    /**
     * Renders the background of the progress bar element.
     */
    protected void extractBackground(@NotNull GuiGraphicsExtractor graphics) {
        com.mojang.blaze3d.opengl.GlStateManager._enableBlend();
        if (backgroundTextureSupplier != null) {
            backgroundTextureSupplier.forRenderable((texture, location) -> {
                DrawableColor.WHITE.setAsShaderColor(graphics, this.opacity);
                if (this.backgroundNineSlice) {
                    int textureWidth = Math.max(1, texture.getWidth());
                    int textureHeight = Math.max(1, texture.getHeight());
                    RenderingUtils.blitNineSlicedTexture(graphics, location,
                            getAbsoluteX(), getAbsoluteY(), getAbsoluteWidth(), getAbsoluteHeight(),
                            textureWidth, textureHeight,
                            this.backgroundNineSliceBorderTop.getInteger(), this.backgroundNineSliceBorderRight.getInteger(),
                            this.backgroundNineSliceBorderBottom.getInteger(), this.backgroundNineSliceBorderLeft.getInteger());
                } else {
                    graphics.blit(net.minecraft.client.renderer.RenderPipelines.GUI_TEXTURED, location, getAbsoluteX(), getAbsoluteY(), 0.0F, 0.0F, getAbsoluteWidth(), getAbsoluteHeight(), getAbsoluteWidth(), getAbsoluteHeight());
                }
            });
        } else {
            DrawableColor c = this.backgroundColor.getDrawable();
            float colorAlpha = Math.min(1.0F, Math.max(0.0F, (float) ARGB.alpha(c.getColorInt()) / 255.0F));
            if (opacity <= colorAlpha) {
                colorAlpha = opacity;
            }
            graphics.fill(getAbsoluteX(), getAbsoluteY(), getAbsoluteX() + getAbsoluteWidth(), getAbsoluteY() + getAbsoluteHeight(), c.getColorIntWithAlpha(colorAlpha));
        }
        de.keksuccino.fancymenu.util.rendering.RenderingUtils.setShaderColor(graphics, 1.0F, 1.0F, 1.0F, 1.0F);
    }

    /**
     * Returns the current progress value (from 0.0F to 1.0F).
     * <p>
     * In editor mode, a fixed value of 0.5 is returned.
     */
    public float getCurrentProgress() {
        if (isEditor()) return 0.5F;
        String progressString = this.progressSource.getAsString();
        if (progressString != null) {
            progressString = StringUtils.replace(progressString, " ", "");
            if (MathUtils.isFloat(progressString)) {
                float progressValue = Float.parseFloat(progressString);
                if (progressValueMode == ProgressValueMode.PERCENTAGE) {
                    return progressValue / 100.0F;
                }
                return progressValue;
            }
        }
        return 0.0F;
    }

    @Override
    public int getChildElementAnchorPointX() {
        if (useProgressForElementAnchor) {
            // Anchor on the progress bar's right edge for RIGHT direction, left edge otherwise.
            if (direction == BarDirection.RIGHT) return getProgressX() + getProgressWidth();
            return getProgressX();
        }
        return super.getChildElementAnchorPointX();
    }

    @Override
    public int getChildElementAnchorPointY() {
        if (useProgressForElementAnchor) {
            // Anchor on the progress bar's bottom edge for DOWN direction, top edge otherwise.
            if (direction == BarDirection.DOWN) return getProgressY() + getProgressHeight();
            return getProgressY();
        }
        return super.getChildElementAnchorPointY();
    }

    public int getProgressX() {
        return lastRenderedProgressX;
    }

    public int getProgressY() {
        return lastRenderedProgressY;
    }

    public int getProgressWidth() {
        return lastRenderedProgressWidth;
    }

    public int getProgressHeight() {
        return lastRenderedProgressHeight;
    }

    protected float getSmoothedProgress() {
        Float f = this.getMemory().getProperty("smoothed_progress", Float.class);
        if (f == null) f = 0.0F;
        return f;
    }

    protected void setSmoothedProgress(float progress) {
        this.getMemory().putProperty("smoothed_progress", progress);
    }

    /**
     * Starts the next smoothing step and returns the seconds since the last one.<br>
     * The first step of an instance counts no time. Elements get rebuilt every time their screen gets initialized or resized,
     * so the bar keeps filling from its remembered progress without jumping.
     */
    protected float startNextSmoothingStep() {
        long now = System.nanoTime();
        long last = this.lastSmoothingStepNanos;
        this.lastSmoothingStepNanos = now;
        if (last == Long.MIN_VALUE) return 0.0F;
        return (now - last) / 1.0E9F;
    }

    /**
     * Moves the shown progress towards the target progress.<br>
     * The bar closes the same share of the gap in the same time at every frame rate (5% of the gap per frame at 60 FPS)
     * and snaps to the target once the gap is negligible.
     */
    protected static float smoothProgress(float shownProgress, float targetProgress, float elapsedSeconds) {
        float stepSeconds = Mth.clamp(elapsedSeconds, 0.0F, MAX_SMOOTHING_STEP_SECONDS);
        float remainingGapShare = (float) Math.exp(-SMOOTHING_RATE_PER_SECOND * stepSeconds);
        float smoothedProgress = Mth.clamp(targetProgress + (shownProgress - targetProgress) * remainingGapShare, 0.0F, 1.0F);
        // If the difference is negligible, snap to target.
        if (Math.abs(smoothedProgress - targetProgress) < 0.001F) return targetProgress;
        return smoothedProgress;
    }

    public enum BarDirection implements LocalizedCycleEnum<BarDirection> {

        LEFT("left"),
        RIGHT("right"),
        UP("up"),
        DOWN("down");

        private final String name;

        BarDirection(String name) {
            this.name = name;
        }

        @Override
        public @NotNull String getLocalizationKeyBase() {
            return "fancymenu.elements.progress_bar.direction";
        }

        @Override
        public @NotNull Style getValueComponentStyle() {
            return WARNING_TEXT_STYLE.get();
        }

        @Override
        public @NotNull String getName() {
            return this.name;
        }

        @Override
        public @NotNull BarDirection[] getValues() {
            return BarDirection.values();
        }

        @Override
        public @Nullable BarDirection getByNameInternal(@NotNull String name) {
            return getByName(name);
        }

        @Nullable
        public static BarDirection getByName(@NotNull String name) {
            for (BarDirection d : BarDirection.values()) {
                if (d.name.equals(name)) return d;
            }
            return null;
        }

    }

    public enum ProgressValueMode implements LocalizedCycleEnum<ProgressValueMode> {

        PERCENTAGE("percentage"),
        FLOATING_POINT("float");

        private final String name;

        ProgressValueMode(String name) {
            this.name = name;
        }

        @Override
        public @NotNull String getLocalizationKeyBase() {
            return "fancymenu.elements.progress_bar.mode";
        }

        @Override
        public @NotNull Style getValueComponentStyle() {
            return WARNING_TEXT_STYLE.get();
        }

        @Override
        public @NotNull String getName() {
            return this.name;
        }

        @Override
        public @NotNull ProgressValueMode[] getValues() {
            return ProgressValueMode.values();
        }

        @Override
        public @Nullable ProgressValueMode getByNameInternal(@NotNull String name) {
            return getByName(name);
        }

        @Nullable
        public static ProgressValueMode getByName(@NotNull String name) {
            for (ProgressValueMode d : ProgressValueMode.values()) {
                if (d.name.equals(name)) return d;
            }
            return null;
        }

    }

}

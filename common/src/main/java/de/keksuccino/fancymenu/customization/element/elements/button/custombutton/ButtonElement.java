package de.keksuccino.fancymenu.customization.element.elements.button.custombutton;

import de.keksuccino.fancymenu.customization.action.blocks.GenericExecutableBlock;
import de.keksuccino.fancymenu.customization.element.AbstractElement;
import de.keksuccino.fancymenu.customization.element.ElementBuilder;
import de.keksuccino.fancymenu.customization.element.ExecutableElement;
import de.keksuccino.fancymenu.customization.element.elements.WidgetTooltipText;
import de.keksuccino.fancymenu.customization.element.elements.WidgetSoundSettings;
import de.keksuccino.fancymenu.customization.element.elements.button.vanillawidget.VanillaWidgetElement;
import de.keksuccino.fancymenu.customization.layer.ScreenCustomizationLayer;
import de.keksuccino.fancymenu.customization.layer.ScreenCustomizationLayerHandler;
import de.keksuccino.fancymenu.customization.requirement.internal.RequirementContainer;
import de.keksuccino.fancymenu.mixin.mixins.common.client.IMixinAbstractWidget;
import de.keksuccino.fancymenu.mixin.mixins.common.client.IMixinButton;
import de.keksuccino.fancymenu.util.enums.LocalizedCycleEnum;
import de.keksuccino.fancymenu.util.properties.Property;
import de.keksuccino.fancymenu.util.rendering.DrawableColor;
import de.keksuccino.fancymenu.util.rendering.RenderingUtils;
import de.keksuccino.fancymenu.util.rendering.gui.VanillaTooltip;
import de.keksuccino.fancymenu.util.rendering.ui.widget.CustomizableSlider;
import de.keksuccino.fancymenu.util.rendering.ui.widget.CustomizableWidget;
import de.keksuccino.fancymenu.util.rendering.ui.widget.NavigatableWidget;
import de.keksuccino.fancymenu.util.rendering.ui.widget.UniqueWidget;
import de.keksuccino.fancymenu.util.rendering.ui.widget.WidgetLabelAlignment;
import de.keksuccino.fancymenu.util.rendering.ui.widget.WidgetWithVanillaTooltip;
import de.keksuccino.fancymenu.util.rendering.ui.widget.button.ExtendedButton;
import de.keksuccino.fancymenu.util.rendering.ui.widget.slider.v2.AbstractExtendedSlider;
import de.keksuccino.fancymenu.util.rendering.ui.widget.slider.v2.RangeSlider;
import de.keksuccino.fancymenu.util.resource.RenderableResource;
import de.keksuccino.fancymenu.util.resource.ResourceSupplier;
import de.keksuccino.fancymenu.util.resource.resources.audio.IAudio;
import de.keksuccino.fancymenu.util.resource.resources.texture.ITexture;
import de.keksuccino.fancymenu.util.resource.resources.texture.PngTexture;
import de.keksuccino.fancymenu.util.threading.MainThreadTaskExecutor;
import de.keksuccino.fancymenu.util.rendering.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.List;

public class ButtonElement extends AbstractElement implements ExecutableElement {

    private static final Logger LOGGER = LogManager.getLogger();

    @Nullable
    private AbstractWidget widget;
    private final RangeSlider templateDummySlider = new RangeSlider(0, 0, 0, 0, Component.empty(), 0.0D, 1.0D, 0.5D);

    public ResourceSupplier<IAudio> clickSound;
    public final WidgetSoundSettings clickSoundSettings = new WidgetSoundSettings(this, "click_sound");
    public ResourceSupplier<IAudio> hoverSound;
    public final WidgetSoundSettings hoverSoundSettings = new WidgetSoundSettings(this, "hover_sound");
    @Nullable
    public String label;
    @Nullable
    public String hoverLabel;
    public final Property.ColorProperty labelBaseColor = putProperty(Property.hexColorProperty("label_base_color", null, true, "fancymenu.elements.widgets.label.base_color"));
    public final Property.ColorProperty labelHoverColor = putProperty(Property.hexColorProperty("label_hover_color", null, true, "fancymenu.elements.widgets.label.hover_color"));
    public final Property.FloatProperty labelScale = putProperty(Property.floatProperty("label_scale", 1.0F, "fancymenu.elements.widgets.label.scale"));
    public final Property<WidgetLabelAlignment> labelAlignment = putProperty(WidgetLabelAlignment.buildProperty());
    public final Property.BooleanProperty labelShadow = putProperty(Property.booleanProperty("label_shadow", true, "fancymenu.elements.widgets.label.shadow"));
    public String tooltip;
    public ResourceSupplier<ITexture> backgroundTextureNormal;
    public ResourceSupplier<ITexture> backgroundTextureHover;
    public ResourceSupplier<ITexture> backgroundTextureInactive;
    public ResourceSupplier<ITexture> iconTextureNormal;
    public ResourceSupplier<ITexture> iconTextureHover;
    public ResourceSupplier<ITexture> iconTextureInactive;
    public boolean underlineLabelOnHover = false;
    public boolean transparentBackground = false;
    public boolean restartBackgroundAnimationsOnHover = true;
    public boolean nineSliceCustomBackground = false;
    public final Property.IntegerProperty nineSliceBorderX = putProperty(Property.integerProperty("nine_slice_border_x", 5, "fancymenu.elements.buttons.textures.nine_slice.border_x"));
    public final Property.IntegerProperty nineSliceBorderY = putProperty(Property.integerProperty("nine_slice_border_y", 5, "fancymenu.elements.buttons.textures.nine_slice.border_y"));
    public boolean navigatable = true;
    @NotNull
    public GenericExecutableBlock actionExecutor = new GenericExecutableBlock();
    @NotNull
    public RequirementContainer activeStateSupplier = new RequirementContainer();
    public boolean isTemplate = false;
    public boolean templateApplyWidth = false;
    public boolean templateApplyHeight = false;
    public boolean templateApplyPosX = false;
    public boolean templateApplyPosY = false;
    public boolean templateApplyOpacity = false;
    public boolean templateApplyVisibility = false;
    public boolean templateApplyLabel = false;
    @NotNull
    public TemplateSharing templateShareWith = TemplateSharing.BUTTONS;
    public ResourceSupplier<ITexture> sliderBackgroundTextureNormal;
    public ResourceSupplier<ITexture> sliderBackgroundTextureHighlighted;
    public boolean nineSliceSliderHandle = false;
    public final Property.IntegerProperty nineSliceSliderHandleBorderX = putProperty(Property.integerProperty("nine_slice_slider_handle_border_x", 5, "fancymenu.elements.slider.v2.handle.textures.nine_slice.border_x"));
    public final Property.IntegerProperty nineSliceSliderHandleBorderY = putProperty(Property.integerProperty("nine_slice_slider_handle_border_y", 5, "fancymenu.elements.slider.v2.handle.textures.nine_slice.border_y"));
    public final Property<ResourceSupplier<IAudio>> unhoverAudio = putProperty(Property.resourceSupplierProperty(IAudio.class, "unhover_audio", null, "fancymenu.elements.widgets.unhover_audio", true, true, true, null));
    public final WidgetSoundSettings unhoverSoundSettings = new WidgetSoundSettings(this, "unhover_sound");

    private static final LayerScopedTemplateCache<ScreenCustomizationLayer, ButtonElement> TEMPLATE_CACHE = new LayerScopedTemplateCache<>(100L);

    public ButtonElement(ElementBuilder<ButtonElement, ButtonEditorElement> builder) {
        super(builder);
        this.allowDepthTestManipulation = true;
    }

    @Override
    public void afterConstruction() {

        ScreenCustomizationLayer activeLayer = ScreenCustomizationLayerHandler.getActiveLayer();
        if (activeLayer != null) {
            resetTemplateCache(activeLayer);
        } else {
            resetTemplateCache();
        }

        if (this.getWidget() == null) return;
        //This is mainly to make Vanilla buttons not flicker for the first frame when hidden
        this.updateWidget();

    }

    @Override
    public void render(@NotNull GuiGraphics graphics, int mouseX, int mouseY, float partial) {

        if (this.getWidget() == null) return;

        this.updateWidget();

        if (!this.shouldRender()) return;

        if (isEditor()) {
            IMixinButton buttonAccessor = (this.getWidget() instanceof Button button) ? (IMixinButton)button : null;
            Button.OnTooltip cachedVanillaTooltip = (buttonAccessor != null) ? buttonAccessor.get_onTooltip_FancyMenu() : null;
            boolean cachedVisible = this.getWidget().visible;
            boolean cachedActive = this.getWidget().active;
            this.getWidget().visible = true;
            this.getWidget().active = true;
            if (buttonAccessor != null) buttonAccessor.set_onTooltip_FancyMenu((button, poseStack, i, j) -> {});
            MainThreadTaskExecutor.executeInMainThread(() -> {
                this.getWidget().visible = cachedVisible;
                this.getWidget().active = cachedActive;
                if (buttonAccessor != null) buttonAccessor.set_onTooltip_FancyMenu(cachedVanillaTooltip);
            }, MainThreadTaskExecutor.ExecuteTiming.POST_CLIENT_TICK);
        }

        this.renderElementWidget(graphics, mouseX, mouseY, partial);

        RenderingUtils.resetShaderColor(graphics);

    }

    @Override
    public void tickVisibleInvisible() {
        super.tickVisibleInvisible();
        if (this.getWidget() != null) this.updateWidget();
    }

    protected void renderElementWidget(@NotNull GuiGraphics graphics, int mouseX, int mouseY, float partial) {
        if ((this.getWidget() != null) && (!this.isTemplate || isEditor())) {
            //Prevents crashes related to dividing by zero
            if (this.getWidget().getHeight() <= 0) return;
            if (this.getWidget().getWidth() <= 0) return;
            this.getWidget().render(graphics.pose(), mouseX, mouseY, partial);
        }
    }

    @Override
    public @Nullable List<GuiEventListener> getWidgetsToRegister() {
        if (this.isTemplate) return null;
        if (this.getWidget() == null) return null;
        return List.of(this.getWidget());
    }

    /**
     * An active template that shares its width replaces the width of the element on its own.<br>
     * This is part of the own width and not of {@link #getAbsoluteWidth()}, so containers that arrange their children still give the element their width.
     */
    @Override
    protected int getOwnWidth() {
        ButtonElement source = this.getPropertySource();
        if ((source != this) && source.templateApplyWidth) return source.getAbsoluteWidth();
        return super.getOwnWidth();
    }

    /** The height counterpart of {@link #getOwnWidth()}. */
    @Override
    protected int getOwnHeight() {
        ButtonElement source = this.getPropertySource();
        if ((source != this) && source.templateApplyHeight) return source.getAbsoluteHeight();
        return super.getOwnHeight();
    }

    @Override
    public int getAbsoluteWidth() {
        int w = super.getAbsoluteWidth();
        if (this.isCopyrightButton()) {
            if (w < 60) {
                w = 60;
            }
        }
        return w;
    }

    @Override
    public int getAbsoluteHeight() {
        int h = super.getAbsoluteHeight();
        if (this.isCopyrightButton()) {
            if (h < 6) {
                h = 6;
            }
        }
        return h;
    }

    @Override
    protected int getAbsoluteX(boolean includeParallax) {
        int x = super.getAbsoluteX(includeParallax);
        if (this.isCopyrightButton()) {
            if (x < 0) {
                x = 0;
            }
            if (x > (getScreenWidth() - this.getAbsoluteWidth())) {
                x = getScreenWidth() - this.getAbsoluteWidth();
            }
        }
        return x;
    }

    @Override
    public int getAbsoluteX() {
        ButtonElement template = this.getPositionTemplate();
        if ((template != null) && template.templateApplyPosX) return template.getAbsoluteX();
        return super.getAbsoluteX();
    }

    @Override
    public int getAbsoluteXWithoutParallax() {
        ButtonElement template = this.getPositionTemplate();
        if ((template != null) && template.templateApplyPosX) return template.getAbsoluteXWithoutParallax();
        return super.getAbsoluteXWithoutParallax();
    }

    @Override
    protected int getAbsoluteY(boolean includeParallax) {
        int y = super.getAbsoluteY(includeParallax);
        if (this.isCopyrightButton()) {
            if (y < 0) {
                y = 0;
            }
            if (y > (getScreenHeight() - this.getAbsoluteHeight())) {
                y = getScreenHeight() - this.getAbsoluteHeight();
            }
        }
        return y;
    }

    @Override
    public int getAbsoluteY() {
        ButtonElement template = this.getPositionTemplate();
        if ((template != null) && template.templateApplyPosY) return template.getAbsoluteY();
        return super.getAbsoluteY();
    }

    @Override
    public int getAbsoluteYWithoutParallax() {
        ButtonElement template = this.getPositionTemplate();
        if ((template != null) && template.templateApplyPosY) return template.getAbsoluteYWithoutParallax();
        return super.getAbsoluteYWithoutParallax();
    }

    /**
     * Returns the active template this element can take its position from, or NULL if there is none.<br>
     * A container that arranges its children decides where they are, so templates don't move an element such a container placed.
     */
    @Nullable
    private ButtonElement getPositionTemplate() {
        if (this.isPlacedByContainer()) return null;
        ButtonElement source = this.getPropertySource();
        return (source != this) ? source : null;
    }

    @Override
    public boolean shouldRender() {
        if (!this.isTemplate && this.isTemplateActive()) {
            ButtonElement template = getTopActiveTemplateElement(this.isSlider());
            if ((template != null) && template.templateApplyVisibility) return template.shouldRender();
        }
        return super.shouldRender();
    }

    public void updateWidget() {
        this.updateWidgetActiveState();
        this.updateWidgetVisibility();
        this.updateWidgetAlpha();
        this.updateWidgetTooltip();
        this.updateWidgetLabels();
        this.updateWidgetLabelUnderline();
        this.updateWidgetLabelShadow();
        this.updateWidgetLabelBaseColor();
        this.updateWidgetLabelHoverColor();
        this.updateWidgetLabelScale();
        this.updateWidgetLabelAlignment();
        this.updateWidgetHoverSound();
        this.updateWidgetUnhoverSound();
        this.updateWidgetClickSound();
        this.updateWidgetTexture();
        this.updateWidgetSize();
        this.updateWidgetPosition();
        this.updateWidgetHitboxRotation();
        this.updateWidgetNavigatable();
    }

    public void updateWidgetActiveState() {
        if (this.getWidget() == null) return;
        this.getWidget().active = this.activeStateSupplier.requirementsMet();
    }

    public void updateWidgetNavigatable() {
        if (this.getWidget() instanceof NavigatableWidget w) {
            w.setNavigatable(this.navigatable);
        }
    }

    public void updateWidgetVisibility() {
        if (this.getWidget() instanceof CustomizableWidget w) {
            w.setHiddenFancyMenu(!this.shouldRender());
        }
    }

    public void updateWidgetAlpha() {
        if (this.getWidget() == null) return;
        this.getWidget().setAlpha(this.getOpacity());
    }

    public void updateWidgetPosition() {
        if (this.getWidget() == null) return;
        this.getWidget().x = this.getAbsoluteX();
        this.getWidget().y = this.getAbsoluteY();
    }

    public void updateWidgetHitboxRotation() {
        if (this.getWidget() instanceof CustomizableWidget w) {
            w.setHitboxRotationFancyMenu(this.getRotationDegrees(), this.getVerticalTiltDegrees(), this.getHorizontalTiltDegrees());
        }
    }

    public void updateWidgetSize() {
        if (this.getWidget() == null) return;
        this.getWidget().setWidth(this.getAbsoluteWidth());
        ((IMixinAbstractWidget) this.getWidget()).setHeightFancyMenu(this.getAbsoluteHeight());
    }

    public void updateWidgetTooltip() {
        if ((this.getWidget() instanceof WidgetWithVanillaTooltip widgetWithVanillaTooltip) && (this.tooltip != null) && this.shouldRender() && !isEditor()) {
            String t = WidgetTooltipText.replacePlaceholdersAndFormattingCodes(this.tooltip).replace("%n%", "\n").replace("\\n", "\n");
            widgetWithVanillaTooltip.setVanillaTooltip_FancyMenu(VanillaTooltip.create(Component.literal(t)));
        }
    }

    public void updateWidgetLabels() {
        String l = this.getLabel();
        String h = this.getHoverLabel();
        if (this.getWidget() == null) return;
        if (l != null) {
            this.getWidget().setMessage(buildComponent(l));
        } else {
            this.getWidget().setMessage(Component.empty());
        }
        if ((h != null) && this.getWidget().isHoveredOrFocused() && this.getWidget().active) {
            this.getWidget().setMessage(buildComponent(h));
        }
    }

    public void updateWidgetLabelUnderline() {
        if (this.getWidget() instanceof CustomizableWidget w) {
            boolean underline = this.isUnderlineLabelOnHover();
            if (underline || w.isUnderlineLabelOnHoverFancyMenu()) {
                w.setUnderlineLabelOnHoverFancyMenu(underline);
            }
        }
    }

    public void updateWidgetLabelShadow() {
        AbstractWidget widget = this.getWidget();
        if (widget == null) return;
        ButtonElement template = this.getPropertySource();
        boolean templateAppliesLabel = (template != null) && template.templateApplyLabel && (template != this);
        boolean shadow = this.isLabelShadowEnabled();
        boolean shouldApply = templateAppliesLabel ? !template.labelShadow.isDefault() : !this.labelShadow.isDefault();
        if (!shouldApply && (widget instanceof CustomizableWidget w)) {
            shouldApply = w.isLabelShadowFancyMenu() != shadow;
        }
        if (shouldApply) {
            if (widget instanceof ExtendedButton b) {
                b.setLabelShadowEnabled(shadow);
            }
            if (widget instanceof AbstractExtendedSlider s) {
                s.setLabelShadow(shadow);
            }
            if (widget instanceof CustomizableWidget w) {
                w.setLabelShadowFancyMenu(shadow);
            }
        }
    }

    public void updateWidgetLabelHoverColor() {
        if (this.getWidget() instanceof CustomizableWidget w) {
            DrawableColor color = this.getLabelHoverColor();
            if (color != null) {
                w.setLabelHoverColorFancyMenu(color);
            } else if (w.getLabelHoverColorFancyMenu() != null) {
                w.setLabelHoverColorFancyMenu(null);
            }
        }
    }

    public void updateWidgetLabelBaseColor() {
        if (this.getWidget() instanceof CustomizableWidget w) {
            DrawableColor color = this.getLabelBaseColor();
            if (color != null) {
                w.setLabelBaseColorFancyMenu(color);
            } else if (w.getLabelBaseColorFancyMenu() != null) {
                w.setLabelBaseColorFancyMenu(null);
            }
        }
    }

    public void updateWidgetLabelScale() {
        if (this.getWidget() instanceof CustomizableWidget w) {
            ButtonElement template = this.getPropertySource();
            boolean templateAppliesLabel = (template != null) && template.templateApplyLabel && (template != this);
            float scale = this.getLabelScale();
            boolean shouldApply = templateAppliesLabel ? !template.labelScale.isDefault() : !this.labelScale.isDefault();
            if (!shouldApply && Float.compare(w.getLabelScaleFancyMenu(), scale) != 0) {
                shouldApply = true;
            }
            if (shouldApply) {
                w.setLabelScaleFancyMenu(scale);
            }
        }
    }

    public void updateWidgetLabelAlignment() {
        if (this.getWidget() instanceof CustomizableWidget w) {
            w.setLabelAlignmentFancyMenu(this.getLabelAlignment());
        }
    }

    public void updateWidgetHoverSound() {
        if (this.getWidget() instanceof CustomizableWidget w) {
            ButtonElement propertySource = this.getPropertySource();
            w.setHoverSoundFancyMenu((propertySource.hoverSound != null) ? propertySource.hoverSound.get() : null);
            w.setHoverSoundVolumeFancyMenu(propertySource.hoverSoundSettings.getVolume());
            w.setHoverSoundChannelFancyMenu(propertySource.hoverSoundSettings.getChannel());
        }
    }

    public void updateWidgetUnhoverSound() {
        if (this.getWidget() instanceof CustomizableWidget w) {
            ButtonElement propertySource = this.getPropertySource();
            ResourceSupplier<IAudio> supplier = propertySource.unhoverAudio.get();
            w.setUnhoverSoundFancyMenu((supplier != null) ? supplier.get() : null);
            w.setUnhoverSoundVolumeFancyMenu(propertySource.unhoverSoundSettings.getVolume());
            w.setUnhoverSoundChannelFancyMenu(propertySource.unhoverSoundSettings.getChannel());
        }
    }

    public void updateWidgetClickSound() {
        if (this.getWidget() instanceof CustomizableWidget w) {
            ButtonElement propertySource = this.getPropertySource();
            w.setCustomClickSoundFancyMenu((propertySource.clickSound != null) ? propertySource.clickSound.get() : null);
            w.setCustomClickSoundVolumeFancyMenu(propertySource.clickSoundSettings.getVolume());
            w.setCustomClickSoundChannelFancyMenu(propertySource.clickSoundSettings.getChannel());
        }
    }

    public void updateWidgetTexture() {

        ButtonElement propertySource = this.getPropertySource();
        RenderableResource backNormal = null;
        RenderableResource backHover = null;
        RenderableResource backInactive = null;
        RenderableResource iconNormal = null;
        RenderableResource iconHover = null;
        RenderableResource iconInactive = null;
        boolean transparentBackground = propertySource.transparentBackground;
        RenderableResource transparentResource = null;

        //Normal
        if (propertySource.backgroundTextureNormal != null) {
            backNormal = propertySource.backgroundTextureNormal.get();
        }
        //Hover
        if (propertySource.backgroundTextureHover != null) {
            backHover = propertySource.backgroundTextureHover.get();
        }
        //Inactive
        if (propertySource.backgroundTextureInactive != null) {
            backInactive = propertySource.backgroundTextureInactive.get();
        }
        //Icon Normal
        if (propertySource.iconTextureNormal != null) {
            iconNormal = propertySource.iconTextureNormal.get();
        }
        //Icon Hover
        if (propertySource.iconTextureHover != null) {
            iconHover = propertySource.iconTextureHover.get();
        }
        //Icon Inactive
        if (propertySource.iconTextureInactive != null) {
            iconInactive = propertySource.iconTextureInactive.get();
        }
        if (transparentBackground && !(this.getWidget() instanceof CustomizableSlider)) {
            transparentResource = PngTexture.FULLY_TRANSPARENT_PNG_TEXTURE_SUPPLIER.get();
            backNormal = transparentResource;
            backHover = transparentResource;
            backInactive = transparentResource;
        }

        if (this.getWidget() instanceof CustomizableWidget w) {
            if (this.getWidget() instanceof CustomizableSlider s) {
                s.setNineSliceCustomSliderBackground_FancyMenu(!transparentBackground && propertySource.nineSliceCustomBackground);
                s.setNineSliceSliderBackgroundBorderX_FancyMenu(propertySource.nineSliceBorderX.getInteger());
                s.setNineSliceSliderBackgroundBorderY_FancyMenu(propertySource.nineSliceBorderY.getInteger());
            } else {
                w.setNineSliceCustomBackground_FancyMenu(!transparentBackground && propertySource.nineSliceCustomBackground);
                w.setNineSliceBorderX_FancyMenu(propertySource.nineSliceBorderX.getInteger());
                w.setNineSliceBorderY_FancyMenu(propertySource.nineSliceBorderY.getInteger());
            }
            w.setCustomBackgroundNormalFancyMenu(backNormal);
            w.setCustomBackgroundHoverFancyMenu(backHover);
            w.setCustomBackgroundInactiveFancyMenu(backInactive);
            w.setCustomBackgroundResetBehaviorFancyMenu(propertySource.restartBackgroundAnimationsOnHover ? CustomizableWidget.CustomBackgroundResetBehavior.RESET_ON_HOVER : CustomizableWidget.CustomBackgroundResetBehavior.RESET_NEVER);
        }
        if (this.getWidget() instanceof ExtendedButton b) {
            b.setIconNormal(iconNormal);
            b.setIconHover(iconHover);
            b.setIconInactive(iconInactive);
        }

        //-------------------------------------

        RenderableResource sliderBackNormal = null;
        RenderableResource sliderBackHighlighted = null;

        //Normal
        if (propertySource.sliderBackgroundTextureNormal != null) {
            sliderBackNormal = propertySource.sliderBackgroundTextureNormal.get();
        }
        //Highlighted
        if (propertySource.sliderBackgroundTextureHighlighted != null) {
            sliderBackHighlighted = propertySource.sliderBackgroundTextureHighlighted.get();
        }
        if (transparentBackground && (this.getWidget() instanceof CustomizableSlider)) {
            if (transparentResource == null) {
                transparentResource = PngTexture.FULLY_TRANSPARENT_PNG_TEXTURE_SUPPLIER.get();
            }
            sliderBackNormal = transparentResource;
            sliderBackHighlighted = transparentResource;
        }

        if (this.getWidget() instanceof CustomizableSlider w) {
            w.setNineSliceCustomSliderHandle_FancyMenu(propertySource.nineSliceSliderHandle);
            w.setNineSliceSliderHandleBorderX_FancyMenu(propertySource.nineSliceSliderHandleBorderX.getInteger());
            w.setNineSliceSliderHandleBorderY_FancyMenu(propertySource.nineSliceSliderHandleBorderY.getInteger());
            w.setCustomSliderBackgroundNormalFancyMenu(sliderBackNormal);
            w.setCustomSliderBackgroundHighlightedFancyMenu(sliderBackHighlighted);
        }

    }

    @Nullable
    public AbstractWidget getWidget() {
        if (isEditor() && this.isTemplate && (this.templateShareWith == TemplateSharing.SLIDERS)) {
            return this.templateDummySlider;
        }
        return this.widget;
    }

    public void setWidget(@Nullable AbstractWidget widget) {
        this.widget = widget;
    }

    @Override
    public @NotNull GenericExecutableBlock getExecutableBlock() {
        return this.actionExecutor;
    }

    public boolean isButton() {
        return (this.getWidget() instanceof AbstractButton);
    }

    public boolean isSlider() {
        return (this.getWidget() instanceof CustomizableSlider);
    }

    public boolean isCopyrightButton() {
        if (this instanceof VanillaWidgetElement w) {
            if (w.widgetMeta == null) return false;
            String compId = ((UniqueWidget)w.widgetMeta.getWidget()).getWidgetIdentifierFancyMenu();
            return ((compId != null) && compId.equals("title_screen_copyright_button"));
        }
        return false;
    }

    public float getOpacity() {
        if (this.isTemplate) return this.opacity;
        ButtonElement template = getTopActiveTemplateElement(this.isSlider());
        if ((template != null) && template.templateApplyOpacity) return template.opacity;
        return this.opacity;
    }

    @Nullable
    public String getLabel() {
        if (this.isTemplate) return this.label;
        ButtonElement template = getTopActiveTemplateElement(this.isSlider());
        if ((template != null) && template.templateApplyLabel) return template.label;
        return this.label;
    }

    @Nullable
    public String getHoverLabel() {
        if (this.isTemplate) return this.hoverLabel;
        ButtonElement template = getTopActiveTemplateElement(this.isSlider());
        if ((template != null) && template.templateApplyLabel) return template.hoverLabel;
        return this.hoverLabel;
    }

    public boolean isUnderlineLabelOnHover() {
        if (this.isTemplate) return this.underlineLabelOnHover;
        ButtonElement template = getTopActiveTemplateElement(this.isSlider());
        if ((template != null) && template.templateApplyLabel) return template.underlineLabelOnHover;
        return this.underlineLabelOnHover;
    }

    public boolean isLabelShadowEnabled() {
        if (this.isTemplate) return this.labelShadow.getBoolean();
        ButtonElement template = getTopActiveTemplateElement(this.isSlider());
        if ((template != null) && template.templateApplyLabel) return template.labelShadow.getBoolean();
        return this.labelShadow.getBoolean();
    }

    @Nullable
    public DrawableColor getLabelHoverColor() {
        if (this.isTemplate) {
            return (this.labelHoverColor.get() != null) ? this.labelHoverColor.getDrawable() : null;
        }
        ButtonElement template = getTopActiveTemplateElement(this.isSlider());
        if ((template != null) && template.templateApplyLabel) {
            return (template.labelHoverColor.get() != null) ? template.labelHoverColor.getDrawable() : null;
        }
        return (this.labelHoverColor.get() != null) ? this.labelHoverColor.getDrawable() : null;
    }

    @Nullable
    public DrawableColor getLabelBaseColor() {
        if (this.isTemplate) {
            return (this.labelBaseColor.get() != null) ? this.labelBaseColor.getDrawable() : null;
        }
        ButtonElement template = getTopActiveTemplateElement(this.isSlider());
        if ((template != null) && template.templateApplyLabel) {
            return (template.labelBaseColor.get() != null) ? template.labelBaseColor.getDrawable() : null;
        }
        return (this.labelBaseColor.get() != null) ? this.labelBaseColor.getDrawable() : null;
    }

    public float getLabelScale() {
        if (this.isTemplate) return this.labelScale.getFloat();
        ButtonElement template = getTopActiveTemplateElement(this.isSlider());
        if ((template != null) && template.templateApplyLabel) {
            return template.labelScale.getFloat();
        }
        return this.labelScale.getFloat();
    }

    @NotNull
    public WidgetLabelAlignment getLabelAlignment() {
        if (this.isTemplate) return this.labelAlignment.tryGetNonNullElse(WidgetLabelAlignment.CENTERED);
        ButtonElement template = getTopActiveTemplateElement(this.isSlider());
        if ((template != null) && template.templateApplyLabel) {
            return template.labelAlignment.tryGetNonNullElse(WidgetLabelAlignment.CENTERED);
        }
        return this.labelAlignment.tryGetNonNullElse(WidgetLabelAlignment.CENTERED);
    }

    @NotNull
    public ButtonElement getPropertySource() {
        if (this.isTemplate) return this;
        ButtonElement template = getTopActiveTemplateElement(this.isSlider());
        if (template != null) {
            if (this.isSlider() && (template.templateShareWith == TemplateSharing.BUTTONS)) return this;
            if (this.isButton() && (template.templateShareWith == TemplateSharing.SLIDERS)) return this;
            return template;
        }
        return this;
    }

    public boolean isTemplateActive() {
        if (this.isTemplate) return false;
        return (getTopActiveTemplateElement(this.isSlider()) != null);
    }

    @Nullable
    public static ButtonElement getTopActiveTemplateElement(boolean forSlider) {
        ScreenCustomizationLayer layer = ScreenCustomizationLayerHandler.getActiveLayer();
        if (layer == null) return null;
        return TEMPLATE_CACHE.resolve(layer, forSlider, () -> findTopActiveTemplateElement(layer.allElements, forSlider));
    }

    /**
     * Returns the first template of the given elements that applies to buttons or sliders.<br>
     * A template is active while it renders. Templates that share their visibility stay active while they're hidden,
     * because the buttons and sliders that use them need to hide with them.
     */
    @Nullable
    static ButtonElement findTopActiveTemplateElement(@NotNull List<AbstractElement> elements, boolean forSlider) {
        for (AbstractElement e : elements) {
            if (e instanceof ButtonElement b) {
                boolean validTemplate = true;
                if (forSlider && (b.templateShareWith == TemplateSharing.BUTTONS)) validTemplate = false;
                if (!forSlider && (b.templateShareWith == TemplateSharing.SLIDERS)) validTemplate = false;
                if (b.isTemplate && validTemplate && (b.templateApplyVisibility || b.shouldRender())) return b;
            }
        }
        return null;
    }

    public static void resetTemplateCache() {
        TEMPLATE_CACHE.clear();
    }

    public static void resetTemplateCache(@NotNull ScreenCustomizationLayer layer) {
        TEMPLATE_CACHE.invalidate(layer);
    }

    public enum TemplateSharing implements LocalizedCycleEnum<TemplateSharing> {

        BUTTONS("buttons"),
        SLIDERS("sliders");

        private final String name;

        TemplateSharing(@NotNull String name) {
            this.name = name;
        }

        @Override
        public @NotNull String getLocalizationKeyBase() {
            return "fancymenu.elements.button.template.share_with";
        }

        @Override
        public @NotNull String getName() {
            return this.name;
        }

        @Override
        public @NotNull Style getValueComponentStyle() {
            return WARNING_TEXT_STYLE.get();
        }

        @Override
        public @NotNull TemplateSharing[] getValues() {
            return TemplateSharing.values();
        }

        @Override
        public @Nullable TemplateSharing getByNameInternal(@NotNull String name) {
            return getByName(name);
        }

        @Nullable
        public static TemplateSharing getByName(@NotNull String name) {
            for (TemplateSharing sharing : TemplateSharing.values()) {
                if (sharing.name.equals(name)) return sharing;
            }
            return null;
        }

    }

}

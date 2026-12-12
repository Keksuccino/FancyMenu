package de.keksuccino.fancymenu.customization.element.elements.slider.v2;

import de.keksuccino.fancymenu.customization.action.ValuePlaceholderHolder;
import de.keksuccino.fancymenu.customization.action.blocks.GenericExecutableBlock;
import de.keksuccino.fancymenu.customization.element.AbstractElement;
import de.keksuccino.fancymenu.customization.element.ElementBuilder;
import de.keksuccino.fancymenu.customization.element.ExecutableElement;
import de.keksuccino.fancymenu.customization.element.elements.WidgetTooltipText;
import de.keksuccino.fancymenu.customization.element.elements.WidgetSoundSettings;
import de.keksuccino.fancymenu.customization.element.elements.button.custombutton.ButtonElement;
import de.keksuccino.fancymenu.customization.requirement.internal.RequirementContainer;
import de.keksuccino.fancymenu.customization.placeholder.PlaceholderParser;
import de.keksuccino.fancymenu.customization.variables.VariableHandler;
import de.keksuccino.fancymenu.customization.variables.VariableType;
import de.keksuccino.fancymenu.mixin.mixins.common.client.IMixinAbstractWidget;
import de.keksuccino.fancymenu.util.enums.LocalizedCycleEnum;
import de.keksuccino.fancymenu.util.properties.Property;
import de.keksuccino.fancymenu.util.rendering.DrawableColor;
import de.keksuccino.fancymenu.util.rendering.GuiMouse;
import de.keksuccino.fancymenu.util.rendering.ui.widget.CustomizableSlider;
import de.keksuccino.fancymenu.util.rendering.ui.widget.CustomizableWidget;
import de.keksuccino.fancymenu.util.rendering.ui.widget.WidgetLabelAlignment;
import de.keksuccino.fancymenu.util.rendering.ui.widget.slider.v2.AbstractExtendedSlider;
import de.keksuccino.fancymenu.util.rendering.ui.widget.slider.v2.ListSlider;
import de.keksuccino.fancymenu.util.rendering.ui.widget.slider.v2.RangeSlider;
import de.keksuccino.fancymenu.util.resource.RenderableResource;
import de.keksuccino.fancymenu.util.resource.ResourceSupplier;
import de.keksuccino.fancymenu.util.resource.resources.audio.IAudio;
import de.keksuccino.fancymenu.util.resource.resources.texture.ITexture;
import de.keksuccino.fancymenu.util.resource.resources.texture.PngTexture;
import de.keksuccino.konkrete.math.MathUtils;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.NotNull;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.minecraft.client.gui.screens.Screen;
import org.jetbrains.annotations.Nullable;

public class SliderElement extends AbstractElement implements ExecutableElement {

    public static final String VALUE_PLACEHOLDER_NAME = "value";

    public AbstractExtendedSlider slider;
    @NotNull
    public SliderType type = SliderType.INTEGER_RANGE;
    @Nullable
    public String preSelectedValue;
    @NotNull
    public List<String> listValues = new ArrayList<>();
    /** The name of a list variable the slider takes its values from instead of {@link #listValues}, or {@code null} to use {@link #listValues}. */
    public final Property.StringProperty listVariable = putProperty(Property.stringProperty("list_variable", null, false, false, "fancymenu.elements.slider.v2.type.list.list_variable")
            .setInputSuggestions(() -> VariableHandler.getVariableNames(VariableType.LIST)));
    /** The entries of the list variable the slider values got built from. The variables hand out the same list until it changes. */
    @Nullable
    private List<String> syncedListVariableEntries;
    /** The {@link VariableHandler#getRevision()} of the last check if the list variable changed. */
    private long syncedVariableRevision = -1L;
    public final Property.DoubleProperty minRangeValue = putProperty(Property.doubleProperty("min_range_value", 0.0D, "fancymenu.elements.slider.v2.type.range.set_min"));
    public final Property.DoubleProperty maxRangeValue = putProperty(Property.doubleProperty("max_range_value", 20.0D, "fancymenu.elements.slider.v2.type.range.set_max"));
    public final Property.IntegerProperty roundingDecimalPlace = putProperty(Property.integerProperty("rounding_decimal_place", 2, "fancymenu.elements.slider.v2.type.range.decimal.round"));
    @Nullable
    public String label;
    public final Property.ColorProperty labelBaseColor = putProperty(Property.hexColorProperty("label_base_color", null, true, "fancymenu.elements.widgets.label.base_color"));
    public final Property.ColorProperty labelHoverColor = putProperty(Property.hexColorProperty("label_hover_color", null, true, "fancymenu.elements.widgets.label.hover_color"));
    public final Property.FloatProperty labelScale = putProperty(Property.floatProperty("label_scale", 1.0F, "fancymenu.elements.widgets.label.scale"));
    public final Property<WidgetLabelAlignment> labelAlignment = putProperty(WidgetLabelAlignment.buildProperty());
    public final Property.BooleanProperty labelShadow = putProperty(Property.booleanProperty("label_shadow", true, "fancymenu.elements.widgets.label.shadow"));
    public String tooltip;
    public ResourceSupplier<ITexture> handleTextureNormal;
    public ResourceSupplier<ITexture> handleTextureHover;
    public ResourceSupplier<ITexture> handleTextureInactive;
    public ResourceSupplier<ITexture> sliderBackgroundTextureNormal;
    public ResourceSupplier<ITexture> sliderBackgroundTextureHighlighted;
    public boolean underlineLabelOnHover = false;
    public boolean transparentBackground = false;
    public boolean restartBackgroundAnimationsOnHover = true;
    public boolean nineSliceCustomBackground = false;
    public final Property.IntegerProperty nineSliceBorderX = putProperty(Property.integerProperty("nine_slice_border_x", 5, "fancymenu.elements.buttons.textures.nine_slice.border_x"));
    public final Property.IntegerProperty nineSliceBorderY = putProperty(Property.integerProperty("nine_slice_border_y", 5, "fancymenu.elements.buttons.textures.nine_slice.border_y"));
    public boolean nineSliceSliderHandle = false;
    public final Property.IntegerProperty nineSliceSliderHandleBorderX = putProperty(Property.integerProperty("nine_slice_slider_handle_border_x", 5, "fancymenu.elements.slider.v2.handle.textures.nine_slice.border_x"));
    public final Property.IntegerProperty nineSliceSliderHandleBorderY = putProperty(Property.integerProperty("nine_slice_slider_handle_border_y", 5, "fancymenu.elements.slider.v2.handle.textures.nine_slice.border_y"));
    public boolean navigatable = true;
    @NotNull
    public GenericExecutableBlock executableBlock = new GenericExecutableBlock();
    @NotNull
    public RequirementContainer activeStateSupplier = new RequirementContainer();
    public ResourceSupplier<IAudio> clickSound;
    public final WidgetSoundSettings clickSoundSettings = new WidgetSoundSettings(this, "click_sound");
    public ResourceSupplier<IAudio> hoverSound;
    public final WidgetSoundSettings hoverSoundSettings = new WidgetSoundSettings(this, "hover_sound");

    public final Property<ResourceSupplier<IAudio>> unhoverAudio = putProperty(Property.resourceSupplierProperty(IAudio.class, "unhover_audio", null, "fancymenu.elements.widgets.unhover_audio", true, true, true, null));
    public final WidgetSoundSettings unhoverSoundSettings = new WidgetSoundSettings(this, "unhover_sound");

    public SliderElement(@NotNull ElementBuilder<?, ?> builder) {
        super(builder);
        this.buildSlider();
        this.prepareExecutableBlock();
        this.allowDepthTestManipulation = true;
        this.minRangeValue.addValueSetListener((oldValue, newValue) -> this.buildSlider());
        this.maxRangeValue.addValueSetListener((oldValue, newValue) -> this.buildSlider());
        this.roundingDecimalPlace.addValueSetListener((oldValue, newValue) -> this.buildSlider());
        this.listVariable.addValueSetListener((oldValue, newValue) -> this.buildSlider());
    }

    /**
     * Call this after setting a new block instance.
     */
    public void prepareExecutableBlock() {
        this.executableBlock.addValuePlaceholder("value", () -> (this.slider != null) ? this.slider.getValueDisplayText() : "");
    }

    /**
     * Call this after setting a new container instance.
     */
    public void prepareLoadingRequirementContainer() {
        this.requirementContainer.addValuePlaceholder("value", () -> (this.slider != null) ? this.slider.getValueDisplayText() : "");
    }

    /**
     * This should only get called on init or in the editor, because the new slider will
     * not get registered as {@link Screen} widget by calling this method.
     */
    public void buildSlider() {

        String preSelectedString = (this.preSelectedValue != null) ? PlaceholderParser.replacePlaceholders(this.preSelectedValue) : null;

        //Build slider instance based on element's slider type
        if (this.type == SliderType.INTEGER_RANGE) {
            int min = (int) this.minRangeValue.getDouble();
            int max = (int) this.maxRangeValue.getDouble();
            int preSelected = min;
            if ((preSelectedString != null) && MathUtils.isDouble(preSelectedString)) {
                preSelected = (int) Double.parseDouble(preSelectedString);
            }
            this.slider = new RangeSlider(this.getAbsoluteX(), this.getAbsoluteY(), this.getAbsoluteWidth(), this.getAbsoluteHeight(), Component.empty(), min, max, preSelected);
            ((RangeSlider)this.slider).setShowAsInteger(true);
        }
        if (this.type == SliderType.DECIMAL_RANGE) {
            double minRange = this.minRangeValue.getDouble();
            double maxRange = this.maxRangeValue.getDouble();
            double preSelected = minRange;
            if ((preSelectedString != null) && MathUtils.isDouble(preSelectedString)) {
                preSelected = Double.parseDouble(preSelectedString);
            }
            this.slider = new RangeSlider(this.getAbsoluteX(), this.getAbsoluteY(), this.getAbsoluteWidth(), this.getAbsoluteHeight(), Component.empty(), minRange, maxRange, preSelected);
            ((RangeSlider)this.slider).setRoundingDecimalPlace(this.roundingDecimalPlace.getInteger());
        }
        if (this.type == SliderType.LIST) {
            List<String> values = this.buildListSliderValues();
            int preSelectedIndex = (preSelectedString != null) ? values.indexOf(preSelectedString) : 0;
            if (preSelectedIndex < 0) preSelectedIndex = 0;
            this.slider = new ListSlider<>(this.getAbsoluteX(), this.getAbsoluteY(), this.getAbsoluteWidth(), this.getAbsoluteHeight(), Component.empty(), values, preSelectedIndex);
        }

        //Set label supplier and value update listener
        if (this.slider != null) {
            this.slider.setLabelSupplier(this::getSliderLabel);
            this.slider.setSliderValueUpdateListener((slider1, valueDisplayText, value) -> this.onChangeSliderValue());
        }

    }

    /**
     * Returns the values of the list slider: the entries of the list variable, or the {@link #listValues} without one.
     */
    @NotNull
    protected List<String> buildListSliderValues() {
        String variableName = this.getListVariableName();
        if (variableName == null) {
            this.syncedListVariableEntries = null;
            fillUpListValues(this.listValues);
            return this.listValues;
        }
        // The revision gets read before the list, so a change while reading it still counts as change in the next frame
        this.syncedVariableRevision = VariableHandler.getRevision();
        this.syncedListVariableEntries = VariableHandler.getListEntries(variableName);
        return toListSliderValues(this.syncedListVariableEntries);
    }

    /**
     * Gives the slider the new entries of its list variable when the list changed. While no variable changes, this only reads the revision of the variables.
     */
    @SuppressWarnings("unchecked")
    protected void syncListVariableValues() {
        if ((this.type != SliderType.LIST) || !(this.slider instanceof ListSlider<?> listSlider)) return;
        String variableName = this.getListVariableName();
        if (variableName == null) return;
        long revision = VariableHandler.getRevision();
        if (revision == this.syncedVariableRevision) return;
        this.syncedVariableRevision = revision;
        List<String> entries = VariableHandler.getListEntries(variableName);
        // Same instance means same entries, because the variables hand out a new list for every change
        if (entries == this.syncedListVariableEntries) return;
        this.syncedListVariableEntries = entries;
        ((ListSlider<String>) listSlider).replaceListValues(toListSliderValues(entries));
    }

    /**
     * @return The name of the list variable the slider takes its values from, or {@code null} if it uses its {@link #listValues}.
     */
    @Nullable
    public String getListVariableName() {
        String name = this.listVariable.get();
        if (name == null) return null;
        name = VariableHandler.normalizeVariableReferenceName(name);
        return name.isEmpty() ? null : name;
    }

    /**
     * @param entries The entries of the list variable, or {@code null} if it doesn't exist or is no list.
     */
    @NotNull
    protected static List<String> toListSliderValues(@Nullable List<String> entries) {
        if ((entries != null) && (entries.size() >= 2)) return entries;
        List<String> values = (entries != null) ? new ArrayList<>(entries) : new ArrayList<>(2);
        fillUpListValues(values);
        return values;
    }

    /**
     * List sliders need at least two values, so this fills too short lists up with placeholder values.
     */
    protected static void fillUpListValues(@NotNull List<String> values) {
        if (values.isEmpty()) values.addAll(List.of("placeholder_1", "placeholder_2"));
        if (values.size() < 2) values.add("placeholder_1");
    }

    @NotNull
    protected Component getSliderLabel(@NotNull AbstractExtendedSlider slider) {
        String labelValueReplaced = (this.label != null) ? ValuePlaceholderHolder.applyValuePlaceholders(this.label, Map.of(VALUE_PLACEHOLDER_NAME, slider::getValueDisplayText)) : "";
        return buildComponent(labelValueReplaced);
    }

    protected void onChangeSliderValue() {
        this.executableBlock.execute();
    }

    @Override
    public @Nullable List<GuiEventListener> getWidgetsToRegister() {
        return !isEditor() ? List.of(this.slider) : null;
    }

    @Override
    public void extractRenderState(@NotNull GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partial) {

        if (this.slider == null) return;

        this.slider.setNavigatable(this.navigatable);

        this.slider.setVisible(this.shouldRender());
        this.slider.setAlpha(this.getOpacity());

        if (!this.shouldRender()) return;

        this.syncListVariableValues();

        this.updateWidgetBounds();

        this.updateWidget();

        GuiMouse.extractRenderState(graphics, this.slider, mouseX, mouseY);

    }

    @Override
    public void afterConstruction() {
        this.updateWidgetBounds();
    }

    public void updateWidgetBounds() {
        if (this.slider == null) return;
        this.slider.setX(this.getAbsoluteX());
        this.slider.setY(this.getAbsoluteY());
        this.slider.setWidth(this.getAbsoluteWidth());
        ((IMixinAbstractWidget)this.slider).setHeightFancyMenu(this.getAbsoluteHeight());
    }

    public void updateWidget() {
        if (this.slider == null) return;
        this.updateWidgetHoverSound();
        this.updateWidgetUnhoverSound();
        this.updateWidgetClickSound();
        this.updateWidgetActiveState();
        this.updateWidgetTooltip();
        this.updateWidgetTexture();
        this.updateWidgetLabelUnderline();
        this.updateWidgetLabelShadow();
        this.updateWidgetLabelBaseColor();
        this.updateWidgetLabelHoverColor();
        this.updateWidgetLabelScale();
        this.updateWidgetLabelAlignment();
        this.updateWidgetHitboxRotation();
        this.slider.updateMessage();
    }

    public void updateWidgetHoverSound() {
        if (this.slider instanceof CustomizableWidget w) {
            ButtonElement propertySource = this.getPropertySource();
            ResourceSupplier<IAudio> supplier = this.getTemplateProperty(propertySource, template -> template.hoverSound, this.hoverSound);
            WidgetSoundSettings settings = this.getTemplateProperty(propertySource, template -> template.hoverSoundSettings, this.hoverSoundSettings);
            w.setHoverSoundFancyMenu((supplier != null) ? supplier.get() : null);
            w.setHoverSoundVolumeFancyMenu(settings.getVolume());
            w.setHoverSoundChannelFancyMenu(settings.getChannel());
        }
    }

    public void updateWidgetUnhoverSound() {
        if (this.slider instanceof CustomizableWidget w) {
            ButtonElement propertySource = this.getPropertySource();
            ResourceSupplier<IAudio> supplier = this.getTemplateProperty(propertySource, template -> template.unhoverAudio.get(), this.unhoverAudio.get());
            WidgetSoundSettings settings = this.getTemplateProperty(propertySource, template -> template.unhoverSoundSettings, this.unhoverSoundSettings);
            w.setUnhoverSoundFancyMenu((supplier != null) ? supplier.get() : null);
            w.setUnhoverSoundVolumeFancyMenu(settings.getVolume());
            w.setUnhoverSoundChannelFancyMenu(settings.getChannel());
        }
    }

    public void updateWidgetClickSound() {
        if (this.slider instanceof CustomizableWidget w) {
            ButtonElement propertySource = this.getPropertySource();
            ResourceSupplier<IAudio> supplier = this.getTemplateProperty(propertySource, template -> template.clickSound, this.clickSound);
            WidgetSoundSettings settings = this.getTemplateProperty(propertySource, template -> template.clickSoundSettings, this.clickSoundSettings);
            w.setCustomClickSoundFancyMenu((supplier != null) ? supplier.get() : null);
            w.setCustomClickSoundVolumeFancyMenu(settings.getVolume());
            w.setCustomClickSoundChannelFancyMenu(settings.getChannel());
        }
    }

    public void updateWidgetActiveState() {
        if (this.slider == null) return;
        this.slider.active = this.activeStateSupplier.requirementsMet();
    }

    public void updateWidgetTooltip() {
        if ((this.tooltip != null) && (this.slider != null) && this.shouldRender() && !isEditor()) {
            String t = WidgetTooltipText.replacePlaceholdersAndFormattingCodes(this.tooltip).replace("%n%", "\n").replace("\\n", "\n");
            this.slider.setTooltip(Tooltip.create(Component.literal(t)));
        }
    }

    public void updateWidgetTexture() {

        ButtonElement propertySource = this.getPropertySource();
        RenderableResource sliderBackNormal = null;
        RenderableResource sliderBackHighlighted = null;
        ResourceSupplier<ITexture> sliderBackNormalSupplier = this.getTemplateProperty(propertySource, template -> template.sliderBackgroundTextureNormal, this.sliderBackgroundTextureNormal);
        ResourceSupplier<ITexture> sliderBackHighlightedSupplier = this.getTemplateProperty(propertySource, template -> template.sliderBackgroundTextureHighlighted, this.sliderBackgroundTextureHighlighted);
        boolean transparentBackground = this.getTemplateProperty(propertySource, template -> template.transparentBackground, this.transparentBackground);
        RenderableResource transparentResource = null;

        //Normal Slider Background
        if (sliderBackNormalSupplier != null) {
            sliderBackNormal = sliderBackNormalSupplier.get();
        }
        //Highlighted Slider Background
        if (sliderBackHighlightedSupplier != null) {
            sliderBackHighlighted = sliderBackHighlightedSupplier.get();
        }
        if (transparentBackground) {
            transparentResource = PngTexture.FULLY_TRANSPARENT_PNG_TEXTURE_SUPPLIER.get();
            sliderBackNormal = transparentResource;
            sliderBackHighlighted = transparentResource;
        }

        if (this.slider instanceof CustomizableSlider w) {
            w.setCustomSliderBackgroundNormalFancyMenu(sliderBackNormal);
            w.setCustomSliderBackgroundHighlightedFancyMenu(sliderBackHighlighted);
        }

        RenderableResource handleTextureNormal = null;
        RenderableResource handleTextureHover = null;
        RenderableResource handleTextureInactive = null;
        ResourceSupplier<ITexture> handleTextureNormalSupplier = this.getTemplateProperty(propertySource, template -> template.backgroundTextureNormal, this.handleTextureNormal);
        ResourceSupplier<ITexture> handleTextureHoverSupplier = this.getTemplateProperty(propertySource, template -> template.backgroundTextureHover, this.handleTextureHover);
        ResourceSupplier<ITexture> handleTextureInactiveSupplier = this.getTemplateProperty(propertySource, template -> template.backgroundTextureInactive, this.handleTextureInactive);

        //Normal
        if (handleTextureNormalSupplier != null) {
            handleTextureNormal = handleTextureNormalSupplier.get();
        }
        //Hover
        if (handleTextureHoverSupplier != null) {
            handleTextureHover = handleTextureHoverSupplier.get();
        }
        //Inactive
        if (handleTextureInactiveSupplier != null) {
            handleTextureInactive = handleTextureInactiveSupplier.get();
        }
        if (this.slider instanceof CustomizableWidget w) {
            if (this.slider instanceof CustomizableSlider s) {
                s.setNineSliceCustomSliderBackground_FancyMenu(!transparentBackground && this.getTemplateProperty(propertySource, template -> template.nineSliceCustomBackground, this.nineSliceCustomBackground));
                s.setNineSliceSliderBackgroundBorderX_FancyMenu(this.getTemplateProperty(propertySource, template -> template.nineSliceBorderX.getInteger(), this.nineSliceBorderX.getInteger()));
                s.setNineSliceSliderBackgroundBorderY_FancyMenu(this.getTemplateProperty(propertySource, template -> template.nineSliceBorderY.getInteger(), this.nineSliceBorderY.getInteger()));
                s.setNineSliceCustomSliderHandle_FancyMenu(this.getTemplateProperty(propertySource, template -> template.nineSliceSliderHandle, this.nineSliceSliderHandle));
                s.setNineSliceSliderHandleBorderX_FancyMenu(this.getTemplateProperty(propertySource, template -> template.nineSliceSliderHandleBorderX.getInteger(), this.nineSliceSliderHandleBorderX.getInteger()));
                s.setNineSliceSliderHandleBorderY_FancyMenu(this.getTemplateProperty(propertySource, template -> template.nineSliceSliderHandleBorderY.getInteger(), this.nineSliceSliderHandleBorderY.getInteger()));
            }
            w.setCustomBackgroundNormalFancyMenu(handleTextureNormal);
            w.setCustomBackgroundHoverFancyMenu(handleTextureHover);
            w.setCustomBackgroundInactiveFancyMenu(handleTextureInactive);
            w.setCustomBackgroundResetBehaviorFancyMenu(this.getTemplateProperty(propertySource, template -> template.restartBackgroundAnimationsOnHover, this.restartBackgroundAnimationsOnHover) ? CustomizableWidget.CustomBackgroundResetBehavior.RESET_ON_HOVER : CustomizableWidget.CustomBackgroundResetBehavior.RESET_NEVER);
        }

    }

    @Override
    public @NotNull GenericExecutableBlock getExecutableBlock() {
        return this.executableBlock;
    }

    public void setExecutableBlock(@NotNull GenericExecutableBlock executableBlock) {
        this.executableBlock = executableBlock;
        this.prepareExecutableBlock();
    }

    /**
     * An active template that shares its width replaces the width of the slider on its own.<br>
     * This is part of the own width and not of {@link #getAbsoluteWidth()}, so containers that arrange their children still give the slider their width.
     */
    @Override
    protected int getOwnWidth() {
        ButtonElement template = this.getPropertySource();
        if ((template != null) && template.templateApplyWidth) return template.getAbsoluteWidth();
        return super.getOwnWidth();
    }

    /** The height counterpart of {@link #getOwnWidth()}. */
    @Override
    protected int getOwnHeight() {
        ButtonElement template = this.getPropertySource();
        if ((template != null) && template.templateApplyHeight) return template.getAbsoluteHeight();
        return super.getOwnHeight();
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
     * Returns the active template this slider can take its position from, or NULL if there is none.<br>
     * A container that arranges its children decides where they are, so templates don't move a slider such a container placed.
     */
    @Nullable
    private ButtonElement getPositionTemplate() {
        return this.isPlacedByContainer() ? null : this.getPropertySource();
    }

    @Override
    public boolean shouldRender() {
        if (this.isTemplateActive()) {
            ButtonElement template = this.getPropertySource();
            if ((template != null) && template.templateApplyVisibility) return template.shouldRender();
        }
        return super.shouldRender();
    }

    public ResourceSupplier<ITexture> getHandleTextureNormal() {
        return this.getTemplateProperty(template -> template.backgroundTextureNormal, this.handleTextureNormal);
    }

    public ResourceSupplier<ITexture> getHandleTextureHover() {
        return this.getTemplateProperty(template -> template.backgroundTextureHover, this.handleTextureHover);
    }

    public ResourceSupplier<ITexture> getHandleTextureInactive() {
        return this.getTemplateProperty(template -> template.backgroundTextureInactive, this.handleTextureInactive);
    }

    public ResourceSupplier<ITexture> getSliderBackgroundTextureNormal() {
        return this.getTemplateProperty(template -> template.sliderBackgroundTextureNormal, this.sliderBackgroundTextureNormal);
    }

    public ResourceSupplier<ITexture> getSliderBackgroundTextureHighlighted() {
        return this.getTemplateProperty(template -> template.sliderBackgroundTextureHighlighted, this.sliderBackgroundTextureHighlighted);
    }

    public void updateWidgetLabelUnderline() {
        if (this.slider instanceof CustomizableWidget w) {
            boolean underline = this.isUnderlineLabelOnHover();
            if (underline || w.isUnderlineLabelOnHoverFancyMenu()) {
                w.setUnderlineLabelOnHoverFancyMenu(underline);
            }
        }
    }

    public void updateWidgetLabelShadow() {
        if (this.slider == null) return;
        ButtonElement template = this.getPropertySource();
        boolean templateAppliesLabel = (template != null) && template.templateApplyLabel;
        boolean shadow = this.isLabelShadowEnabled();
        boolean shouldApply = templateAppliesLabel ? !template.labelShadow.isDefault() : !this.labelShadow.isDefault();
        if (!shouldApply && (this.slider instanceof CustomizableWidget w)) {
            shouldApply = w.isLabelShadowFancyMenu() != shadow;
        }
        if (shouldApply) {
            if (this.slider instanceof CustomizableWidget w) {
                w.setLabelShadowFancyMenu(shadow);
            }
            this.slider.setLabelShadow(shadow);
        }
    }

    public void updateWidgetLabelHoverColor() {
        if (this.slider instanceof CustomizableWidget w) {
            DrawableColor color = this.getLabelHoverColor();
            if (color != null) {
                w.setLabelHoverColorFancyMenu(color);
            } else if (w.getLabelHoverColorFancyMenu() != null) {
                w.setLabelHoverColorFancyMenu(null);
            }
        }
    }

    public void updateWidgetLabelBaseColor() {
        if (this.slider instanceof CustomizableWidget w) {
            DrawableColor color = this.getLabelBaseColor();
            if (color != null) {
                w.setLabelBaseColorFancyMenu(color);
            } else if (w.getLabelBaseColorFancyMenu() != null) {
                w.setLabelBaseColorFancyMenu(null);
            }
        }
    }

    public void updateWidgetLabelScale() {
        if (this.slider instanceof CustomizableWidget w) {
            ButtonElement template = this.getPropertySource();
            boolean templateAppliesLabel = (template != null) && template.templateApplyLabel;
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
        if (this.slider instanceof CustomizableWidget w) {
            w.setLabelAlignmentFancyMenu(this.getLabelAlignment());
        }
    }

    public void updateWidgetHitboxRotation() {
        if (this.slider instanceof CustomizableWidget w) {
            w.setHitboxRotationFancyMenu(this.getRotationDegrees(), this.getVerticalTiltDegrees(), this.getHorizontalTiltDegrees());
        }
    }

    public boolean isTransparentBackground() {
        return this.getTemplateProperty(template -> template.transparentBackground, this.transparentBackground);
    }

    public boolean isRestartBackgroundAnimationsOnHover() {
        return this.getTemplateProperty(template -> template.restartBackgroundAnimationsOnHover, this.restartBackgroundAnimationsOnHover);
    }

    public boolean isNineSliceCustomBackground() {
        return this.getTemplateProperty(template -> template.nineSliceCustomBackground, this.nineSliceCustomBackground);
    }

    public int getNineSliceBorderX() {
        return this.getTemplateProperty(template -> template.nineSliceBorderX.getInteger(), this.nineSliceBorderX.getInteger());
    }

    public int getNineSliceBorderY() {
        return this.getTemplateProperty(template -> template.nineSliceBorderY.getInteger(), this.nineSliceBorderY.getInteger());
    }

    public boolean isNineSliceSliderHandle() {
        return this.getTemplateProperty(template -> template.nineSliceSliderHandle, this.nineSliceSliderHandle);
    }

    public int getNineSliceSliderHandleBorderX() {
        return this.getTemplateProperty(template -> template.nineSliceSliderHandleBorderX.getInteger(), this.nineSliceSliderHandleBorderX.getInteger());
    }

    public int getNineSliceSliderHandleBorderY() {
        return this.getTemplateProperty(template -> template.nineSliceSliderHandleBorderY.getInteger(), this.nineSliceSliderHandleBorderY.getInteger());
    }

    public float getOpacity() {
        ButtonElement template = this.getPropertySource();
        if ((template != null) && template.templateApplyOpacity) return template.opacity;
        return this.opacity;
    }

    @Nullable
    public String getLabel() {
        ButtonElement template = this.getPropertySource();
        if ((template != null) && template.templateApplyLabel) return template.label;
        return this.label;
    }

    public boolean isUnderlineLabelOnHover() {
        ButtonElement template = this.getPropertySource();
        if ((template != null) && template.templateApplyLabel) return template.underlineLabelOnHover;
        return this.underlineLabelOnHover;
    }

    public boolean isLabelShadowEnabled() {
        ButtonElement template = this.getPropertySource();
        if ((template != null) && template.templateApplyLabel) return template.labelShadow.getBoolean();
        return this.labelShadow.getBoolean();
    }

    @Nullable
    public DrawableColor getLabelHoverColor() {
        ButtonElement template = this.getPropertySource();
        if ((template != null) && template.templateApplyLabel) {
            return (template.labelHoverColor.get() != null) ? template.labelHoverColor.getDrawable() : null;
        }
        return (this.labelHoverColor.get() != null) ? this.labelHoverColor.getDrawable() : null;
    }

    @Nullable
    public DrawableColor getLabelBaseColor() {
        ButtonElement template = this.getPropertySource();
        if ((template != null) && template.templateApplyLabel) {
            return (template.labelBaseColor.get() != null) ? template.labelBaseColor.getDrawable() : null;
        }
        return (this.labelBaseColor.get() != null) ? this.labelBaseColor.getDrawable() : null;
    }

    public float getLabelScale() {
        ButtonElement template = this.getPropertySource();
        if ((template != null) && template.templateApplyLabel) {
            return template.labelScale.getFloat();
        }
        return this.labelScale.getFloat();
    }

    @NotNull
    public WidgetLabelAlignment getLabelAlignment() {
        ButtonElement template = this.getPropertySource();
        if ((template != null) && template.templateApplyLabel) {
            return template.labelAlignment.tryGetNonNullElse(WidgetLabelAlignment.CENTERED);
        }
        return this.labelAlignment.tryGetNonNullElse(WidgetLabelAlignment.CENTERED);
    }

    protected <T> T getTemplateProperty(@NotNull TemplatePropertyGetter<T> templatePropertyGetter, @Nullable T defaultProperty) {
        return this.getTemplateProperty(this.getPropertySource(), templatePropertyGetter, defaultProperty);
    }

    protected <T> T getTemplateProperty(@Nullable ButtonElement propertySource, @NotNull TemplatePropertyGetter<T> templatePropertyGetter, @Nullable T defaultProperty) {
        if (propertySource != null) return templatePropertyGetter.get(propertySource);
        return defaultProperty;
    }

    @Nullable
    public ButtonElement getPropertySource() {
        ButtonElement template = ButtonElement.getTopActiveTemplateElement(true);
        if (template != null) {
            if (template.templateShareWith == ButtonElement.TemplateSharing.BUTTONS) return null;
            return template;
        }
        return null;
    }

    public boolean isTemplateActive() {
        return (this.getPropertySource() != null);
    }

    @FunctionalInterface
    protected interface TemplatePropertyGetter<T> {
        T get(@NotNull ButtonElement template);
    }

    public enum SliderType implements LocalizedCycleEnum<SliderType> {

        LIST("list"),
        INTEGER_RANGE("integer_range"),
        DECIMAL_RANGE("decimal_range");

        final String name;

        SliderType(String name) {
            this.name = name;
        }

        @NotNull
        public String getName() {
            return this.name;
        }

        @Override
        public @NotNull SliderType[] getValues() {
            return SliderType.values();
        }

        @Override
        @Nullable
        public SliderType getByNameInternal(@NotNull String name) {
            return getByName(name);
        }

        @Nullable
        public static SliderType getByName(@NotNull String name) {
            for (SliderType i : SliderType.values()) {
                if (i.getName().equals(name)) {
                    return i;
                }
            }
            return null;
        }

        @Override
        public @NotNull String getLocalizationKeyBase() {
            return "fancymenu.elements.slider.v2.type";
        }

    }

}

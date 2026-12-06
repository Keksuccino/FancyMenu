package de.keksuccino.fancymenu.customization.layout.editor.widget;

import de.keksuccino.fancymenu.FancyMenu;
import de.keksuccino.fancymenu.customization.layout.editor.LayoutEditorScreen;
import de.keksuccino.fancymenu.util.file.FileUtils;
import de.keksuccino.fancymenu.util.input.CharacterFilter;
import de.keksuccino.fancymenu.util.properties.PropertiesParser;
import de.keksuccino.fancymenu.util.properties.PropertyContainer;
import de.keksuccino.fancymenu.util.properties.PropertyContainerSet;
import de.keksuccino.konkrete.math.MathUtils;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.File;
import java.util.List;
import java.util.Map;
import java.util.Objects;

public abstract class AbstractLayoutEditorWidgetBuilder<T extends AbstractLayoutEditorWidget> {

    private static final Logger LOGGER = LogManager.getLogger();

    public static final File WIDGET_SETTINGS_DIR = FileUtils.createDirectory(new File(FancyMenu.MOD_DIR, "/layout_editor/widgets"));

    private final String identifier;

    /**
     * @param identifier Needs to be as unique as possible. Only characters [a-z], [0-9], [-] and [_] are supported. No spaces!
     */
    public AbstractLayoutEditorWidgetBuilder(@NotNull String identifier) {
        if (!CharacterFilter.buildOnlyLowercaseFileNameFilter().isAllowedText(identifier)) {
            throw new RuntimeException("Invalid characters in identifier! Only characters [a-z], [0-9], [-] and [_] are supported. No spaces!");
        }
        this.identifier = identifier;
    }

    public String getIdentifier() {
        return this.identifier;
    }

    public abstract void applySettings(@NotNull LayoutEditorScreen editor, @NotNull WidgetSettings settings, @NotNull T applyTo);

    /**
     * Builds the widget with its saved settings. When there are no saved settings yet, or they are unreadable, the widget gets built
     * with its default settings instead, so it never goes missing in the editor. The next save then replaces the unreadable settings.
     *
     * @return the widget, or NULL if not even the default instance could get built
     */
    @Nullable
    public T buildWithSettingsInternal(@NotNull LayoutEditorScreen editor) {
        Objects.requireNonNull(editor);
        WidgetSettings settings = this.readSettingsInternal();
        if (settings != null) {
            try {
                T widget = Objects.requireNonNull(this.buildDefaultInstance(editor));
                this.applySavedSettings(editor, settings, widget);
                return widget;
            } catch (Exception ex) {
                LOGGER.error("[FANCYMENU] Failed to build layout editor widget with saved settings, so it uses its default settings: " + this.identifier, ex);
            }
        }
        try {
            return Objects.requireNonNull(this.buildDefaultInstance(editor));
        } catch (Exception ex) {
            LOGGER.error("[FANCYMENU] Failed to build layout editor widget: " + this.identifier, ex);
        }
        return null;
    }

    private void applySavedSettings(@NotNull LayoutEditorScreen editor, @NotNull WidgetSettings settings, @NotNull T widget) {

        this.applySettings(editor, settings, widget);

        String offsetX = settings.getValue("offset_x");
        if ((offsetX != null) && MathUtils.isFloat(offsetX)) {
            widget.setUnscaledWidgetOffsetX(Float.parseFloat(offsetX), true);
        }

        String offsetY = settings.getValue("offset_y");
        if ((offsetY != null) && MathUtils.isFloat(offsetY)) {
            widget.setUnscaledWidgetOffsetY(Float.parseFloat(offsetY), true);
        }

        String innerWidth = settings.getValue("inner_width");
        if ((innerWidth != null) && MathUtils.isFloat(innerWidth)) {
            widget.setBodyWidth(Float.parseFloat(innerWidth));
        }

        String innerHeight = settings.getValue("inner_height");
        if ((innerHeight != null) && MathUtils.isFloat(innerHeight)) {
            widget.setBodyHeight(Float.parseFloat(innerHeight));
        }

        String snappingSide = settings.getValue("snapping_side");
        if (snappingSide != null) {
            AbstractLayoutEditorWidget.SnappingSide s = AbstractLayoutEditorWidget.SnappingSide.getByName(snappingSide);
            if (s != null) widget.snappingSide = s;
        }

        String expanded = settings.getValue("expanded");
        if (expanded != null) {
            if (expanded.equals("true")) {
                widget.setExpanded(true);
            } else if (expanded.equals("false")) {
                widget.setExpanded(false);
            }
        }

        String visible = settings.getValue("visible");
        if (visible != null) {
            if (visible.equals("true")) {
                widget.setVisible(true);
            } else if (visible.equals("false")) {
                widget.setVisible(false);
            }
        }

    }

    @NotNull
    public abstract T buildDefaultInstance(@NotNull LayoutEditorScreen editor);

    public abstract void writeSettings(@NotNull WidgetSettings settings, @NotNull T widgetInstance);

    @SuppressWarnings("unchecked")
    public void writeSettingsInternal(@NotNull AbstractLayoutEditorWidget widgetInstance) {
        try {

            WidgetSettings settings = new WidgetSettings();
            settings.putProperty("offset_x", "" + widgetInstance.getUnscaledWidgetOffsetX());
            settings.putProperty("offset_y", "" + widgetInstance.getUnscaledWidgetOffsetY());
            settings.putProperty("inner_width", "" + widgetInstance.getBodyWidth());
            settings.putProperty("inner_height", "" + widgetInstance.getBodyHeight());
            settings.putProperty("snapping_side", "" + widgetInstance.snappingSide.name);
            settings.putProperty("expanded", "" + widgetInstance.isExpanded());
            settings.putProperty("visible", "" + widgetInstance.isVisible());

            this.writeSettings(settings, (T) widgetInstance);

            PropertyContainerSet set = new PropertyContainerSet("layout_editor_widget_settings");
            set.putContainer(settings);

            FileUtils.writeTextToFileAtomically(this.getSettingsFile(), PropertiesParser.serializeSetToFancyString(set));

        } catch (Exception ex) {
            LOGGER.error("[FANCYMENU] Failed to write layout editor widget settings: " + this.identifier, ex);
        }
    }

    /**
     * @return the saved settings, or NULL if there are no saved settings yet or they are unreadable
     */
    @Nullable
    public WidgetSettings readSettingsInternal() {
        File savedSettingsFile = this.getSettingsFile();
        if (!savedSettingsFile.isFile()) return null;
        try {
            PropertyContainerSet set = PropertiesParser.deserializeSetFromFile(savedSettingsFile.getAbsolutePath());
            if (set != null) {
                List<PropertyContainer> containers = set.getContainersOfType("settings");
                if (!containers.isEmpty()) {
                    return WidgetSettings.convertContainerToSettings(containers.get(0));
                }
            }
            LOGGER.warn("[FANCYMENU] Saved layout editor widget settings are unreadable, so the widget uses its default settings: " + savedSettingsFile.getAbsolutePath());
        } catch (Exception ex) {
            LOGGER.error("[FANCYMENU] Failed to read layout editor widget settings, so the widget uses its default settings: " + this.identifier, ex);
        }
        return null;
    }

    public File getSettingsFile() {
        return new File(WIDGET_SETTINGS_DIR, "/" + this.getIdentifier() + ".lewidget");
    }

    public static class WidgetSettings extends PropertyContainer {

        public WidgetSettings() {
            super("settings");
        }

        @NotNull
        public static WidgetSettings convertContainerToSettings(@NotNull PropertyContainer container) {
            WidgetSettings settings = new WidgetSettings();
            for (Map.Entry<String, String> m : container.getProperties().entrySet()) {
                settings.putProperty(m.getKey(), m.getValue());
            }
            return settings;
        }

    }

}

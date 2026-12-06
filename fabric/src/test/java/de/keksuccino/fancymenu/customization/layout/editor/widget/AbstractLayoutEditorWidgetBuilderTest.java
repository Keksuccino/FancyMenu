package de.keksuccino.fancymenu.customization.layout.editor.widget;

import de.keksuccino.fancymenu.customization.layout.editor.LayoutEditorScreen;
import de.keksuccino.fancymenu.test.ScreenTestFactory;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AbstractLayoutEditorWidgetBuilderTest {

    private static final LayoutEditorScreen EDITOR = ScreenTestFactory.allocateScreen(LayoutEditorScreen.class);

    @TempDir
    Path temporaryDirectory;

    @ParameterizedTest
    @ValueSource(strings = {"", "\n  \n", "offset_x = 50\n", "type = layout_editor_widget_settings\n\n"})
    void unreadableSavedSettingsStillBuildWidgetWithDefaultSettings(String savedSettings) throws Exception {
        TestWidgetBuilder builder = this.createBuilder();
        Files.writeString(builder.getSettingsFile().toPath(), savedSettings, StandardCharsets.UTF_8);

        assertNull(builder.readSettingsInternal());
        assertDefaultSettings(builder.buildWithSettingsInternal(EDITOR));
    }

    @Test
    void missingSavedSettingsBuildWidgetWithDefaultSettingsWithoutWritingFile() {
        TestWidgetBuilder builder = this.createBuilder();

        assertDefaultSettings(builder.buildWithSettingsInternal(EDITOR));
        assertFalse(builder.getSettingsFile().exists());
    }

    @Test
    void savedSettingsGetRestoredWithoutLeavingTemporaryFile() {
        TestWidgetBuilder builder = this.createBuilder();
        TestWidget saved = builder.buildDefaultInstance(EDITOR);
        saved.setUnscaledWidgetOffsetX(-42.5F, true);
        saved.setUnscaledWidgetOffsetY(17.0F, true);
        saved.setBodyWidth(123.0F);
        saved.setBodyHeight(456.0F);
        saved.snappingSide = AbstractLayoutEditorWidget.SnappingSide.TOP_LEFT;
        saved.setExpanded(false);
        saved.setVisible(false);

        builder.writeSettingsInternal(saved);
        TestWidget restored = builder.buildWithSettingsInternal(EDITOR);

        assertNotNull(restored);
        assertAll(
                () -> assertEquals(-42.5F, restored.getUnscaledWidgetOffsetX()),
                () -> assertEquals(17.0F, restored.getUnscaledWidgetOffsetY()),
                () -> assertEquals(123.0F, restored.getBodyWidth()),
                () -> assertEquals(456.0F, restored.getBodyHeight()),
                () -> assertEquals(AbstractLayoutEditorWidget.SnappingSide.TOP_LEFT, restored.snappingSide),
                () -> assertFalse(restored.isExpanded()),
                () -> assertFalse(restored.isVisible()),
                () -> assertFalse(Files.exists(this.temporaryDirectory.resolve("test_widget.lewidget.tmp")))
        );
    }

    @Test
    void savingReplacesUnreadableSavedSettings() throws Exception {
        TestWidgetBuilder builder = this.createBuilder();
        Files.writeString(builder.getSettingsFile().toPath(), "", StandardCharsets.UTF_8);
        TestWidget widget = builder.buildWithSettingsInternal(EDITOR);
        assertNotNull(widget);
        widget.setBodyWidth(321.0F);

        builder.writeSettingsInternal(widget);

        AbstractLayoutEditorWidgetBuilder.WidgetSettings settings = builder.readSettingsInternal();
        assertNotNull(settings);
        assertEquals("321.0", settings.getValue("inner_width"));
    }

    @Test
    void failingToApplySavedSettingsFallsBackToFreshDefaultWidget() {
        TestWidgetBuilder builder = this.createBuilder();
        TestWidget saved = builder.buildDefaultInstance(EDITOR);
        saved.setExpanded(false);
        builder.writeSettingsInternal(saved);
        builder.failApplySettings = true;
        builder.defaultInstanceBuilds = 0;

        TestWidget widget = builder.buildWithSettingsInternal(EDITOR);

        assertDefaultSettings(widget);
        assertEquals(2, builder.defaultInstanceBuilds);
    }

    private TestWidgetBuilder createBuilder() {
        return new TestWidgetBuilder(this.temporaryDirectory.resolve("test_widget.lewidget").toFile());
    }

    private static void assertDefaultSettings(TestWidget widget) {
        assertNotNull(widget);
        assertAll(
                () -> assertEquals(0.0F, widget.getUnscaledWidgetOffsetX()),
                () -> assertEquals(0.0F, widget.getUnscaledWidgetOffsetY()),
                () -> assertEquals(TestWidgetBuilder.DEFAULT_BODY_WIDTH, widget.getBodyWidth()),
                () -> assertEquals(TestWidgetBuilder.DEFAULT_BODY_HEIGHT, widget.getBodyHeight()),
                () -> assertEquals(AbstractLayoutEditorWidget.SnappingSide.TOP_RIGHT, widget.snappingSide),
                () -> assertTrue(widget.isExpanded()),
                () -> assertTrue(widget.isVisible())
        );
    }

    private static final class TestWidget extends AbstractLayoutEditorWidget {

        private TestWidget(@NotNull LayoutEditorScreen editor, @NotNull AbstractLayoutEditorWidgetBuilder<?> builder) {
            super(editor, builder);
        }

        @Override
        protected void renderBody(@NotNull GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partial) {
        }

    }

    private static final class TestWidgetBuilder extends AbstractLayoutEditorWidgetBuilder<TestWidget> {

        private static final float DEFAULT_BODY_WIDTH = 200.0F;
        private static final float DEFAULT_BODY_HEIGHT = 300.0F;

        private final File settingsFile;
        private boolean failApplySettings;
        private int defaultInstanceBuilds;

        private TestWidgetBuilder(@NotNull File settingsFile) {
            super("test_widget");
            this.settingsFile = settingsFile;
        }

        @Override
        public void applySettings(@NotNull LayoutEditorScreen editor, @NotNull WidgetSettings settings, @NotNull TestWidget applyTo) {
            if (this.failApplySettings) throw new IllegalStateException("simulated apply failure");
        }

        @Override
        public @NotNull TestWidget buildDefaultInstance(@NotNull LayoutEditorScreen editor) {
            this.defaultInstanceBuilds++;
            TestWidget widget = new TestWidget(editor, this);
            widget.setBodyWidth(DEFAULT_BODY_WIDTH);
            widget.setBodyHeight(DEFAULT_BODY_HEIGHT);
            return widget;
        }

        @Override
        public void writeSettings(@NotNull WidgetSettings settings, @NotNull TestWidget widgetInstance) {
        }

        @Override
        public File getSettingsFile() {
            return this.settingsFile;
        }

    }

}

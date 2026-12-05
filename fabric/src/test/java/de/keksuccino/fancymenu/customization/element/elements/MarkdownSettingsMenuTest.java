package de.keksuccino.fancymenu.customization.element.elements;

import com.google.gson.JsonObject;
import de.keksuccino.fancymenu.customization.element.elements.MarkdownSettingsTest.TestElement;
import de.keksuccino.fancymenu.testing.TestLocalizations;
import de.keksuccino.fancymenu.util.properties.Property;
import de.keksuccino.fancymenu.util.rendering.text.markdown.style.MarkdownLook;
import de.keksuccino.fancymenu.util.rendering.text.markdown.style.MarkdownStyleOption;
import de.keksuccino.fancymenu.util.rendering.text.markdown.style.MarkdownStyleOption.EnumOption;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The menu itself needs a running game, but its layout and the texts it asks for do not.
 */
class MarkdownSettingsMenuTest {

    private static final String MENU_LOCALIZATION_KEY_BASE = "fancymenu.elements.text.markdown.style.menu.";

    @Test
    void everyStyleOptionHasExactlyOneEntry() {
        TestElement element = new TestElement();
        List<MarkdownStyleOption<?>> entries = new ArrayList<>();
        collectOptions(MarkdownSettingsMenu.LAYOUT, element, entries);

        List<MarkdownStyleOption<?>> leftOut = optionsWithoutEffect(element);
        for (MarkdownStyleOption<?> option : element.style().getOptions()) {
            assertEquals(leftOut.contains(option) ? 0 : 1, entries.stream().filter(entry -> entry == option).count(), option::getKey);
        }
        assertEquals(element.style().getOptions().size() - leftOut.size(), entries.size());
    }

    @Test
    void optionsWithoutAnEntryAreTheOnesForTheUiFont() {
        // Elements never draw their text with the smooth UI font, so the menu leaves its options out
        TestElement element = new TestElement();
        assertEquals(List.of(element.style().fullLineHeight), optionsWithoutEffect(element));
    }

    @Test
    void everySwitchOfTheSettingsHasExactlyOneEntry() {
        TestElement element = new TestElement();
        List<Property.BooleanProperty> toggles = new ArrayList<>();
        collectToggles(MarkdownSettingsMenu.LAYOUT, element, toggles);

        assertEquals(4, toggles.size());
        assertEquals(Set.of(element.settings.parseMarkdown, element.settings.extendedListMarkers, element.settings.numberedLists, element.settings.callouts), new HashSet<>(toggles));
    }

    @Test
    void entriesOfTheSameMenuHaveIdentifiersOfTheirOwn() {
        TestElement element = new TestElement();

        assertUniqueIdentifiers(MarkdownSettingsMenu.LAYOUT, element, "root");
    }

    @Test
    void onlyOptionsWithManyValuesNeedAListToPickFrom() {
        TestElement element = new TestElement();

        // A cycle through too many values is slow to use, and a list for two values is one click more than a cycle
        for (MarkdownStyleOption<?> option : element.style().getOptions()) {
            if (option instanceof EnumOption<?> enumOption) assertTrue(enumOption.getValues().length >= 2, option::getKey);
        }
        assertTrue(element.style().listLevel(1).markerShape.getValues().length > MarkdownSettingsMenu.MOST_VALUES_TO_CYCLE_THROUGH);
        assertTrue(element.style().headline(1).decoration.getValues().length <= MarkdownSettingsMenu.MOST_VALUES_TO_CYCLE_THROUGH);
    }

    @Test
    void everyTextOfTheMenuExistsInEnglish() throws IOException {
        JsonObject english = TestLocalizations.readEnglish();
        TestElement element = new TestElement();
        List<String> missing = new ArrayList<>();

        List<MarkdownStyleOption<?>> leftOut = optionsWithoutEffect(element);
        for (MarkdownStyleOption<?> option : element.style().getOptions()) {
            String key = element.property(option).getContextMenuEntryLocalizationKeyBase();
            if (leftOut.contains(option)) {
                // An option without an entry needs no name
                assertFalse(english.has(key), key);
                continue;
            }
            if (!english.has(key)) {
                missing.add(key);
                continue;
            }
            // Entries of switches and of options that show their value put it where the placeholder stands
            boolean showsValue = (option.getType() == MarkdownStyleOption.Type.BOOLEAN) || (option.getType() == MarkdownStyleOption.Type.ENUM);
            assertEquals(showsValue, english.get(key).getAsString().contains("%s"), key);
            if (option instanceof EnumOption<?> enumOption) {
                for (Enum<?> value : enumOption.getValues()) {
                    requireKey(english, MarkdownSettings.getValueLocalizationKey(value), missing);
                }
            }
        }
        for (Property.BooleanProperty toggle : List.of(element.settings.parseMarkdown, element.settings.extendedListMarkers, element.settings.numberedLists, element.settings.callouts)) {
            requireKey(english, toggle.getContextMenuEntryLocalizationKeyBase(), missing);
            if (english.has(toggle.getContextMenuEntryLocalizationKeyBase())) assertTrue(english.get(toggle.getContextMenuEntryLocalizationKeyBase()).getAsString().contains("%s"));
        }
        requireKey(english, element.settings.look.getContextMenuEntryLocalizationKeyBase(), missing);
        requireKey(english, element.settings.textScale.getContextMenuEntryLocalizationKeyBase(), missing);
        for (MarkdownLook look : MarkdownLook.values()) {
            requireKey(english, MarkdownSettings.getValueLocalizationKey(look), missing);
        }
        collectMissingMenuNames(MarkdownSettingsMenu.LAYOUT, english, missing);
        requireKey(english, "fancymenu.context_menu.entries.color.no_color", missing);

        assertTrue(missing.isEmpty(), () -> "missing in en_us.json: " + missing);
    }

    @NotNull
    private static List<MarkdownStyleOption<?>> optionsWithoutEffect(@NotNull TestElement element) {
        List<MarkdownStyleOption<?>> options = new ArrayList<>();
        MarkdownSettingsMenu.WITHOUT_EFFECT_IN_ELEMENTS.forEach(option -> options.add(option.apply(element.style())));
        return options;
    }

    private static void requireKey(@NotNull JsonObject english, @NotNull String key, @NotNull List<String> missing) {
        if (!english.has(key) && !missing.contains(key)) missing.add(key);
    }

    private static void collectOptions(@NotNull List<MarkdownSettingsMenu.Item> items, @NotNull TestElement element, @NotNull List<MarkdownStyleOption<?>> options) {
        for (MarkdownSettingsMenu.Item item : items) {
            if (item instanceof MarkdownSettingsMenu.OptionItem optionItem) options.add(optionItem.option().apply(element.style()));
            if (item instanceof MarkdownSettingsMenu.MenuItem menuItem) collectOptions(menuItem.items(), element, options);
        }
    }

    private static void collectToggles(@NotNull List<MarkdownSettingsMenu.Item> items, @NotNull TestElement element, @NotNull List<Property.BooleanProperty> toggles) {
        for (MarkdownSettingsMenu.Item item : items) {
            if (item instanceof MarkdownSettingsMenu.ToggleItem toggleItem) toggles.add(toggleItem.property().apply(element.settings));
            if (item instanceof MarkdownSettingsMenu.MenuItem menuItem) collectToggles(menuItem.items(), element, toggles);
        }
    }

    private static void collectMissingMenuNames(@NotNull List<MarkdownSettingsMenu.Item> items, @NotNull JsonObject english, @NotNull List<String> missing) {
        for (MarkdownSettingsMenu.Item item : items) {
            if (item instanceof MarkdownSettingsMenu.MenuItem menuItem) {
                requireKey(english, MENU_LOCALIZATION_KEY_BASE + menuItem.name(), missing);
                assertFalse(menuItem.items().isEmpty(), menuItem::name);
                collectMissingMenuNames(menuItem.items(), english, missing);
            }
        }
    }

    /**
     * Menus of several selected elements get merged by the identifiers of their entries, so two entries of one menu must never share one.
     */
    private static void assertUniqueIdentifiers(@NotNull List<MarkdownSettingsMenu.Item> items, @NotNull TestElement element, @NotNull String menuName) {
        Set<String> identifiers = new HashSet<>();
        for (MarkdownSettingsMenu.Item item : items) {
            String identifier = null;
            if (item instanceof MarkdownSettingsMenu.OptionItem optionItem) identifier = element.property(optionItem.option().apply(element.style())).getKey();
            if (item instanceof MarkdownSettingsMenu.ToggleItem toggleItem) identifier = toggleItem.property().apply(element.settings).getKey();
            if (item instanceof MarkdownSettingsMenu.MenuItem menuItem) {
                identifier = "menu " + menuItem.name();
                assertUniqueIdentifiers(menuItem.items(), element, menuItem.name());
            }
            if (identifier != null) {
                String described = identifier;
                assertTrue(identifiers.add(identifier), () -> described + " stands twice in " + menuName);
            }
        }
    }

}

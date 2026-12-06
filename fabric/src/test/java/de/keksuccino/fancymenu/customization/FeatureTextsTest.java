package de.keksuccino.fancymenu.customization;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import de.keksuccino.fancymenu.customization.action.Action;
import de.keksuccino.fancymenu.customization.action.actions.Actions;
import de.keksuccino.fancymenu.customization.listener.AbstractListener;
import de.keksuccino.fancymenu.customization.listener.listeners.Listeners;
import de.keksuccino.fancymenu.customization.placeholder.placeholders.Placeholders;
import de.keksuccino.fancymenu.customization.placeholder.placeholders.world.AbstractWorldPlaceholder;
import de.keksuccino.fancymenu.customization.requirement.Requirement;
import de.keksuccino.fancymenu.customization.requirement.requirements.Requirements;
import de.keksuccino.fancymenu.testing.TestLocalizations;
import net.minecraft.SharedConstants;
import net.minecraft.network.chat.Component;
import net.minecraft.server.Bootstrap;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

/**
 * Checks the names and descriptions of every action, listener and world placeholder, and the names of every requirement, against the
 * English language file. No two world placeholders may share a name. Other placeholders and the descriptions of requirements are left
 * out, because some of them need a running game.
 *
 * <p>Tests run without FancyMenu's translations, so every translated text shows up as its localization key. A text that is no
 * localization key is not translated at all.</p>
 */
class FeatureTextsTest {

    private static final Pattern LOCALIZATION_KEY = Pattern.compile("fancymenu\\.[A-Za-z0-9_.\\-]+");
    private static final Pattern DOCUMENTED_VARIABLE = Pattern.compile("\\$\\$([A-Za-z0-9_]+)");

    private static JsonObject english;

    @BeforeAll
    static void setUp() throws IOException {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        english = TestLocalizations.readEnglish();
    }

    @Test
    void everyActionHasEnglishTexts() throws IllegalAccessException {
        List<String> problems = new ArrayList<>();
        for (Action action : features(Actions.class, Action.class)) {
            String owner = "action " + action.getIdentifier();
            checkText(problems, owner, action.getDisplayName());
            checkText(problems, owner, action.getDescription());
            // Actions with their own value editor have no value name
            if (action.hasValue() && !isEmpty(action.getValueDisplayName())) checkText(problems, owner, action.getValueDisplayName());
        }
        assertEquals(List.of(), problems);
    }

    @Test
    void everyRequirementHasAnEnglishName() throws IllegalAccessException {
        List<String> problems = new ArrayList<>();
        for (Requirement requirement : features(Requirements.class, Requirement.class)) {
            String owner = "requirement " + requirement.getIdentifier();
            checkText(problems, owner, requirement.getDisplayName());
            if (requirement.hasValue() && !isEmpty(requirement.getValueDisplayName())) checkText(problems, owner, requirement.getValueDisplayName());
        }
        assertEquals(List.of(), problems);
    }

    @Test
    void everyListenerHasEnglishTexts() throws IllegalAccessException {
        List<String> problems = new ArrayList<>();
        for (AbstractListener listener : features(Listeners.class, AbstractListener.class)) {
            String owner = "listener " + listener.getIdentifier();
            checkText(problems, owner, listener.getDisplayName());
            for (Component line : listener.getDescription()) checkText(problems, owner, line);
        }
        assertEquals(List.of(), problems);
    }

    @Test
    void everyListenerDescriptionNamesAllVariablesOfTheListener() throws IllegalAccessException {
        List<String> problems = new ArrayList<>();
        for (AbstractListener listener : features(Listeners.class, AbstractListener.class)) {
            Set<String> documented = new TreeSet<>();
            for (Component line : listener.getDescription()) {
                JsonElement description = english.get(line.getString());
                if (description != null) DOCUMENTED_VARIABLE.matcher(description.getAsString()).results().forEach(result -> documented.add(result.group(1)));
            }
            Set<String> variables = new TreeSet<>();
            listener.getCustomVariables().forEach(variable -> variables.add(variable.name()));
            if (!documented.equals(variables)) problems.add("listener " + listener.getIdentifier() + " documents " + documented + " but has " + variables);
        }
        assertEquals(List.of(), problems);
    }

    @Test
    void everyWorldPlaceholderHasItsOwnEnglishTexts() throws ReflectiveOperationException {
        List<String> problems = new ArrayList<>();
        Map<String, String> ownersByName = new HashMap<>();
        for (AbstractWorldPlaceholder placeholder : worldPlaceholders()) {
            String owner = "placeholder " + placeholder.getIdentifier();
            String name = placeholder.getDisplayName();
            checkText(problems, owner, name);
            String nameOwner = ownersByName.putIfAbsent(name, owner);
            if (nameOwner != null) problems.add(owner + " has the same name as " + nameOwner + ": " + name);
            for (String line : placeholder.getDescription()) checkText(problems, owner, line);
        }
        assertEquals(List.of(), problems);
    }

    /**
     * Adds a problem if the text is no localization key, or one the English language file doesn't have.
     */
    private static void checkText(@NotNull List<String> problems, @NotNull String owner, @Nullable Component text) {
        checkText(problems, owner, (text != null) ? text.getString() : null);
    }

    /**
     * Adds a problem if the text is no localization key, or one the English language file doesn't have.
     */
    private static void checkText(@NotNull List<String> problems, @NotNull String owner, @Nullable String string) {
        if (string == null) {
            problems.add(owner + " has no text");
        } else if (!LOCALIZATION_KEY.matcher(string).matches()) {
            problems.add(owner + " has a text that isn't translated: " + string);
        } else if (!english.has(string)) {
            problems.add(owner + " uses " + string + ", which is missing in English");
        }
    }

    private static boolean isEmpty(@Nullable Component text) {
        return (text == null) || text.getString().isEmpty();
    }

    /**
     * @return The features in the public static fields of the class that holds and registers them.
     */
    @NotNull
    private static <T> List<T> features(@NotNull Class<?> holder, @NotNull Class<T> type) throws IllegalAccessException {
        List<T> features = new ArrayList<>();
        for (Field field : holder.getFields()) {
            if (Modifier.isStatic(field.getModifiers()) && type.isAssignableFrom(field.getType())) features.add(type.cast(field.get(null)));
        }
        assertFalse(features.isEmpty(), "Found no " + type.getSimpleName() + " in " + holder.getSimpleName());
        return features;
    }

    /**
     * Makes a new instance of every world placeholder that {@link Placeholders} holds, by the types of its fields.
     * This never loads {@link Placeholders} itself, because some of its other placeholders need a running game when they get created.
     */
    @NotNull
    private static List<AbstractWorldPlaceholder> worldPlaceholders() throws ReflectiveOperationException {
        List<AbstractWorldPlaceholder> placeholders = new ArrayList<>();
        for (Field field : Placeholders.class.getFields()) {
            if (Modifier.isStatic(field.getModifiers()) && AbstractWorldPlaceholder.class.isAssignableFrom(field.getType())) {
                placeholders.add(field.getType().asSubclass(AbstractWorldPlaceholder.class).getDeclaredConstructor().newInstance());
            }
        }
        assertFalse(placeholders.isEmpty(), "Found no AbstractWorldPlaceholder in Placeholders");
        return placeholders;
    }

}

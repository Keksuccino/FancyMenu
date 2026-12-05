package de.keksuccino.fancymenu.customization.action.actions.variables;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * What all list actions share: their identifiers, values, index checks and localizations.
 */
class ListActionsTest {


    private static List<AbstractListAction> actions() {
        return List.of(new AddToListAction(), new SetListEntryAction(), new RemoveFromListAction(), new ClearListAction(), new SetListAction(), new ArrangeListAction());
    }

    @Test
    void everyActionHasARawValueAndAUsablePreset() {
        for (AbstractListAction action : actions()) {
            String preset = action.getValuePreset();
            assertAll(action.getIdentifier(), () -> assertTrue(action.hasValue()), () -> assertTrue(action.hasRawValue()), () -> assertFalse(preset.isBlank()), () -> assertTrue(preset.startsWith("my_list")));
        }
    }

    @Test
    void indexInputsMustBeWholeNumbersUnlessTheyHavePlaceholders() {
        assertAll(() -> assertTrue(AbstractListAction.isValidIndexInput("0", false)), () -> assertTrue(AbstractListAction.isValidIndexInput("-1", false)), () -> assertTrue(AbstractListAction.isValidIndexInput(" 2.0 ", false)),
                () -> assertFalse(AbstractListAction.isValidIndexInput("1.5", false)), () -> assertFalse(AbstractListAction.isValidIndexInput("abc", false)), () -> assertFalse(AbstractListAction.isValidIndexInput("99999999999", false)),
                () -> assertTrue(AbstractListAction.isValidIndexInput("{\"placeholder\":\"calc\",\"values\":{\"expression\":\"1+1\"}}", false)), () -> assertTrue(AbstractListAction.isValidIndexInput("$$position", false)),
                () -> assertFalse(AbstractListAction.isValidIndexInput("", false)), () -> assertFalse(AbstractListAction.isValidIndexInput("  ", false)), () -> assertTrue(AbstractListAction.isValidIndexInput("", true)), () -> assertTrue(AbstractListAction.isValidIndexInput(" ", true)));
    }

    @Test
    void valuesSplitIntoPartsWithTheRestInTheLastOne() {
        assertAll(() -> assertArrayEquals(new String[] {"a", "b", "c|||d"}, AbstractListAction.splitValue("a|||b|||c|||d", 3)), () -> assertArrayEquals(new String[] {"a", ""}, AbstractListAction.splitValue("a|||", 3)),
                () -> assertArrayEquals(new String[] {""}, AbstractListAction.splitValue("", 3)), () -> assertArrayEquals(new String[] {"a", "|b"}, AbstractListAction.splitValue("a||||b", 3)));
    }

    @Test
    void booleanPartsFallBackWhenTheyAreNoBooleans() {
        assertAll(() -> assertTrue(AbstractListAction.parseBoolean("true", false)), () -> assertTrue(AbstractListAction.parseBoolean(" TRUE ", false)), () -> assertFalse(AbstractListAction.parseBoolean("false", true)),
                () -> assertTrue(AbstractListAction.parseBoolean("yes", true)), () -> assertFalse(AbstractListAction.parseBoolean("", false)));
    }

}

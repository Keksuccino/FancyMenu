package de.keksuccino.fancymenu.customization.listener.listeners;

import de.keksuccino.fancymenu.customization.action.ValuePlaceholderHolder;
import de.keksuccino.fancymenu.customization.listener.ListenerInstance;
import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.assertEquals;

class OnPositionChangedListenerTest {

    private static final List<String> EXPECTED_VARIABLE_NAMES = List.of("$$old_pos_x", "$$old_pos_y", "$$old_pos_z", "$$new_pos_x", "$$new_pos_y", "$$new_pos_z");

    @Test
    void positionEventMapsOldAndNewCoordinatesToRuntimeVariables() {
        OnPositionChangedListener listener = new OnPositionChangedListener();
        ListenerInstance instance = listener.createFreshInstance();
        instance.registerSelfToParent();

        listener.onPositionChanged(new BlockPos(-12, 64, 320), new BlockPos(-11, 65, 319));

        Map<String, Supplier<String>> variables = instance.getActionScript().getValuePlaceholders();
        assertEquals("-12", variables.get("old_pos_x").get());
        assertEquals("64", variables.get("old_pos_y").get());
        assertEquals("320", variables.get("old_pos_z").get());
        assertEquals("-11", variables.get("new_pos_x").get());
        assertEquals("65", variables.get("new_pos_y").get());
        assertEquals("319", variables.get("new_pos_z").get());
        assertEquals("-12|64|320|-11|65|319", ValuePlaceholderHolder.applyValuePlaceholders(String.join("|", EXPECTED_VARIABLE_NAMES), variables));
    }

}

package de.keksuccino.fancymenu.customization.action.actions.other;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

class ShowToastActionTest {

    @Test
    void parsedWidthsUseDocumentedDefaultAndInclusiveClampBounds() {
        ShowToastAction.ToastConfig defaultConfig = ShowToastAction.ToastConfig.parse(null);
        assertNotNull(defaultConfig);
        assertEquals(160, defaultConfig.width);
        assertEquals(120, parseWidth(Integer.MIN_VALUE));
        assertEquals(120, parseWidth(120));
        assertEquals(160, parseWidth(160));
        assertEquals(320, parseWidth(320));
        assertEquals(320, parseWidth(Integer.MAX_VALUE));
    }

    private static int parseWidth(int width) {
        ShowToastAction.ToastConfig config = ShowToastAction.ToastConfig.parse("{\"width\":" + width + "}");
        assertNotNull(config);
        return config.width;
    }

}

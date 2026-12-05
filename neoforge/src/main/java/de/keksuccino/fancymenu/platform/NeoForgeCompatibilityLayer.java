package de.keksuccino.fancymenu.platform;

import de.keksuccino.fancymenu.platform.services.IPlatformCompatibilityLayer;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.internal.BrandingControl;
import java.util.ArrayList;
import java.util.List;

public class NeoForgeCompatibilityLayer implements IPlatformCompatibilityLayer {

    @Override
    public List<Component> getTitleScreenBrandingLines() {
        // FancyMenu lists the lines from top to bottom, so they get collected in their natural order and with Minecraft's line.
        // The reversed order is only for title screens that place line index zero at the bottom.
        List<Component> lines = new ArrayList<>();
        BrandingControl.forEachLine(true, false, (lineIndex, line) -> lines.add(Component.literal(line)));
        return lines;
    }

}

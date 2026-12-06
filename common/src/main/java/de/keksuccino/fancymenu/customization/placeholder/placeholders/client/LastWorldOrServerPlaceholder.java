package de.keksuccino.fancymenu.customization.placeholder.placeholders.client;

import de.keksuccino.fancymenu.customization.placeholder.DeserializedPlaceholderString;
import de.keksuccino.fancymenu.customization.placeholder.Placeholder;
import de.keksuccino.fancymenu.customization.world.LastWorldHandler;
import de.keksuccino.fancymenu.util.LocalizationUtils;
import de.keksuccino.fancymenu.util.SerializationHelper;
import net.minecraft.client.resources.language.I18n;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.io.File;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Objects;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

public class LastWorldOrServerPlaceholder extends Placeholder {

    @NotNull
    private final Supplier<String> lastWorldSupplier;
    @NotNull
    private final BooleanSupplier lastWorldIsServerSupplier;

    public LastWorldOrServerPlaceholder() {
        this(LastWorldHandler::getLastWorld, LastWorldHandler::isLastWorldServer);
    }

    LastWorldOrServerPlaceholder(@NotNull Supplier<String> lastWorldSupplier, @NotNull BooleanSupplier lastWorldIsServerSupplier) {
        super("last_world_server");
        this.lastWorldSupplier = Objects.requireNonNull(lastWorldSupplier);
        this.lastWorldIsServerSupplier = Objects.requireNonNull(lastWorldIsServerSupplier);
    }

    @Override
    public boolean canRunAsync() {
        return false;
    }

    /**
     * Server addresses always get returned as they are. 'full_world_path' only shortens world paths.
     */
    @Override
    public String getReplacementFor(DeserializedPlaceholderString dps) {
        String type = dps.values.get("type");
        boolean fullPath = SerializationHelper.INSTANCE.deserializeBoolean(true, dps.values.get("full_world_path"));
        String lastWorld = this.lastWorldSupplier.get();
        boolean isServer = this.lastWorldIsServerSupplier.getAsBoolean();
        if ("both".equals(type)) {
            return isServer ? lastWorld : formatWorld(lastWorld, fullPath);
        }
        if ("server".equals(type)) {
            return isServer ? lastWorld : "";
        }
        if ("world".equals(type)) {
            return isServer ? "" : formatWorld(lastWorld, fullPath);
        }
        return "";
    }

    /**
     * World folders have no file extension, so the world name is the full last path segment, even if it contains dots.
     */
    @NotNull
    private static String formatWorld(@NotNull String worldPath, boolean fullPath) {
        return fullPath ? worldPath : new File(worldPath).getName();
    }

    @Override
    public @Nullable List<String> getValueNames() {
        return List.of("type", "full_world_path");
    }

    @Override
    public @NotNull String getDisplayName() {
        return I18n.get("fancymenu.placeholders.last_world_server");
    }

    @Override
    public List<String> getDescription() {
        return Arrays.asList(LocalizationUtils.splitLocalizedStringLines("fancymenu.placeholders.last_world_server.desc"));
    }

    @Override
    public String getCategory() {
        return I18n.get("fancymenu.requirements.categories.client");
    }

    @Override
    public @NotNull DeserializedPlaceholderString getDefaultPlaceholderString() {
        LinkedHashMap<String, String> values = new LinkedHashMap<>();
        values.put("type", "both");
        values.put("full_world_path", "true");
        return new DeserializedPlaceholderString(this.getIdentifier(), values, "");
    }

}

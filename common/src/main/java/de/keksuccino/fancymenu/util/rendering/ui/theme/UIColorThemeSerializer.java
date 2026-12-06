package de.keksuccino.fancymenu.util.rendering.ui.theme;

import com.google.gson.*;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonWriter;
import de.keksuccino.fancymenu.util.file.FileUtils;
import de.keksuccino.fancymenu.util.rendering.DrawableColor;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.util.Objects;

public class UIColorThemeSerializer {

    private static final Logger LOGGER = LogManager.getLogger();

    public static final TypeAdapter<DrawableColor> DRAWABLE_COLOR_TYPE_ADAPTER = new TypeAdapter<>() {
        @Override
        public void write(JsonWriter out, DrawableColor value) throws IOException {
            out.beginObject();
            out.name("hex").value(value.getHex());
            out.endObject();
        }
        @Override
        public DrawableColor read(JsonReader in) throws IOException {
            String hex = null;
            in.beginObject();
            while(in.hasNext()) {
                String name = in.nextName();
                if (name.equals("hex")) {
                    hex = in.nextString();
                    break;
                }
            }
            in.endObject();
            return (hex != null) ? DrawableColor.of(hex) : DrawableColor.WHITE;
        }
    };

    @Nullable
    public static UITheme deserializeTheme(@NotNull String json) {
        Objects.requireNonNull(json);
        try {
            Gson gson = buildGsonInstance();
            return validateDeserializedTheme(gson.fromJson(json, UITheme.class));
        } catch (Exception ex) {
            LOGGER.error("[FANCYMENU] Failed to deserialize FancyMenu theme!", ex);
        }
        return null;
    }

    /**
     * Theme JSON files can be written by hand, so they can miss fields that themes made in code always have.
     * Rejects themes without identifier, because the theme registry and the theme option need one,
     * and gives themes without display name their identifier as display name, so theme lists can still show them.
     */
    @Nullable
    private static UITheme validateDeserializedTheme(@Nullable UITheme theme) {
        if (theme == null) {
            LOGGER.error("[FANCYMENU] Failed to deserialize FancyMenu theme! The theme JSON is empty.");
            return null;
        }
        if ((theme.identifier == null) || theme.identifier.isBlank()) {
            LOGGER.error("[FANCYMENU] Failed to deserialize FancyMenu theme! The theme has no identifier.");
            return null;
        }
        if ((theme.display_name == null) || theme.display_name.isBlank()) {
            LOGGER.warn("[FANCYMENU] FancyMenu theme '" + theme.identifier + "' has no display name! Using its identifier as display name.");
            theme.display_name = theme.identifier;
        }
        return theme;
    }

    @Nullable
    public static UITheme deserializeThemeFromResource(@NotNull ResourceLocation resource) {
        try (InputStream in = Objects.requireNonNull(Minecraft.getInstance().getResourceManager().open(resource))) {
            StringBuilder json = new StringBuilder();
            for (String s : FileUtils.readTextLinesFrom(in)) {
                json.append(s);
            }
            return deserializeTheme(json.toString());
        } catch (Exception ex) {
            LOGGER.error("[FANCYMENU] Failed to deserialize FancyMenu theme from ResourceLocation: " + resource, ex);
        }
        return null;
    }

    @Nullable
    public static UITheme deserializeThemeFromFile(@NotNull File file) {
        try {
            StringBuilder json = new StringBuilder();
            for (String s : FileUtils.readTextLinesFrom(file)) {
                json.append(s);
            }
            return deserializeTheme(json.toString());
        } catch (IOException ex) {
            LOGGER.error("[FANCYMENU] Failed to deserialize FancyMenu theme from file: " + file.getAbsolutePath(), ex);
            return null;
        }
    }

    @Nullable
    public static String serializeTheme(@NotNull UITheme theme) {
        Objects.requireNonNull(theme);
        try {
            Gson gson = buildGsonInstance();
            return gson.toJson(theme);
        } catch (Exception ex) {
            LOGGER.error("[FANCYMENU] Failed to serialize FancyMenu theme!", ex);
        }
        return null;
    }

    public static void serializeThemeToFile(@NotNull UITheme theme, @NotNull File file) {
        Objects.requireNonNull(theme);
        Objects.requireNonNull(file);
        try {
            Gson gson = buildGsonInstance();
            String json = gson.toJson(theme);
            if (json != null) {
                FileUtils.writeTextToFile(file, false, json);
            }
        } catch (Exception ex) {
            LOGGER.error("[FANCYMENU] Failed to serialize FancyMenu theme to file!", ex);
        }
    }

    private static Gson buildGsonInstance() {
        GsonBuilder gsonBuilder = new GsonBuilder();
        gsonBuilder.setPrettyPrinting();
        gsonBuilder.registerTypeAdapter(DrawableColor.class, DRAWABLE_COLOR_TYPE_ADAPTER);
        return gsonBuilder.create();
    }

}

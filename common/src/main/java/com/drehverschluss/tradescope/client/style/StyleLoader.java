package com.drehverschluss.tradescope.client.style;

import com.drehverschluss.tradescope.Constants;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import java.io.Reader;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.function.Function;
import javax.annotation.Nullable;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimplePreparableReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;

/**
 * Reads every {@code assets/<namespace>/tradescope/styles/<name>.json}. A file that is no JSON object is left out. A wrong
 * value, an unknown key or a picture that does not exist is reported, and the value of the vanilla style is used instead.
 */
public final class StyleLoader extends SimplePreparableReloadListener<Map<ResourceLocation, Style>> {
    private static final String FOLDER = "tradescope/styles", EXTENSION = ".json";

    @Override
    protected Map<ResourceLocation, Style> prepare(ResourceManager resources, ProfilerFiller profiler) {
        Styles.beginReload();
        Map<ResourceLocation, Style> styles = new HashMap<>();
        for (Map.Entry<ResourceLocation, Resource> file : resources.listResources(FOLDER, path -> path.getPath().endsWith(EXTENSION)).entrySet()) {
            String path = file.getKey().getPath();
            ResourceLocation id = file.getKey().withPath(path.substring(FOLDER.length() + 1, path.length() - EXTENSION.length()));
            try (Reader reader = file.getValue().openAsReader()) {
                styles.put(id, new Reading(file.getKey(), resources).read(id, JsonParser.parseReader(reader).getAsJsonObject()));
            } catch (Exception e) {
                Constants.LOG.warn("Style file {} from {} cannot be read and is left out: {}", file.getKey(), file.getValue().sourcePackId(), e.toString());
            }
        }
        return styles;
    }

    @Override
    protected void apply(Map<ResourceLocation, Style> styles, ResourceManager resources, ProfilerFiller profiler) {
        Styles.finishReload(styles);
        Constants.LOG.debug("Loaded styles: {}", styles.keySet());
    }

    private record Reading(ResourceLocation file, ResourceManager resources) {
        Style read(ResourceLocation id, JsonObject root) {
            Component name = text(root, "name");
            int order = 1000;
            if (root.has("order")) {
                if (root.get("order") instanceof JsonPrimitive number && number.isNumber()) order = number.getAsInt();
                else warn("order", "expected a number");
            }

            Map<StyleSprite, ResourceLocation> sprites = new EnumMap<>(StyleSprite.class);
            entries(root, "sprites", StyleSprite.values(), StyleSprite::key, (sprite, value) -> {
                ResourceLocation location = picture(value, "sprites." + sprite.key(), s -> s.withPath("textures/gui/sprites/" + s.getPath() + ".png"));
                if (location != null) sprites.put(sprite, location);
            });
            Map<StyleColor, Integer> colors = new EnumMap<>(StyleColor.class);
            entries(root, "colors", StyleColor.values(), StyleColor::key, (color, value) -> {
                Integer argb = color(string(value));
                if (argb != null) colors.put(color, argb);
                else warn("colors." + color.key(), "expected \"#RRGGBB\" or \"#AARRGGBB\"");
            });
            return new Style(id, name == null ? Component.literal(id.toString()) : name, text(root, "description"), order,
                background(root), sprites, colors);
        }

        private Style.Picture background(JsonObject root) {
            JsonObject section = section(root, "background");
            if (section == null) return Style.VANILLA.background();
            ResourceLocation texture = section.has("texture") ? picture(section.get("texture"), "background.texture", location -> location) : null;
            String filter = section.has("filter") ? string(section.get("filter")) : "nearest";
            if (!filter.equals("linear") && !filter.equals("nearest")) warn("background.filter", "expected \"linear\" or \"nearest\"");
            return new Style.Picture(texture == null ? Style.VANILLA.background().texture() : texture, filter.equals("linear"));
        }

        private <E extends Enum<E>> void entries(JsonObject root, String name, E[] known, Function<E, String> key, BiConsumer<E, JsonElement> use) {
            JsonObject section = section(root, name);
            if (section == null) return;
            Map<String, E> byKey = new HashMap<>();
            for (E value : known) byKey.put(key.apply(value), value);
            for (Map.Entry<String, JsonElement> entry : section.entrySet()) {
                E value = byKey.get(entry.getKey());
                if (value == null) warn(name + "." + entry.getKey(), "unknown key");
                else use.accept(value, entry.getValue());
            }
        }

        @Nullable
        private JsonObject section(JsonObject root, String key) {
            if (!root.has(key)) return null;
            if (root.get(key) instanceof JsonObject section) return section;
            warn(key, "expected an object");
            return null;
        }

        /** A translation key or plain text. */
        @Nullable
        private Component text(JsonObject root, String key) {
            if (!root.has(key)) return null;
            String text = string(root.get(key));
            return Component.translatableWithFallback(text, text);
        }

        private static String string(JsonElement element) {
            return element.isJsonPrimitive() ? element.getAsString() : "";
        }

        /** The id, if its file exists. */
        @Nullable
        private ResourceLocation picture(JsonElement element, String key, Function<ResourceLocation, ResourceLocation> toFile) {
            ResourceLocation id = element.isJsonPrimitive() ? ResourceLocation.tryParse(element.getAsString()) : null;
            if (id != null && resources.getResource(toFile.apply(id)).isPresent()) return id;
            warn(key, id == null ? "expected an id such as \"mypack:trade/button\"" : "there is no " + toFile.apply(id));
            return null;
        }

        private void warn(String key, String problem) {
            Constants.LOG.warn("Style file {}: {}: {}, using the vanilla style for it", file, key, problem);
        }
    }

    @Nullable
    private static Integer color(String text) {
        if (!text.matches("#([0-9a-fA-F]{2})?[0-9a-fA-F]{6}")) return null;
        long value = Long.parseLong(text.substring(1), 16);
        return (int) (text.length() == 7 ? 0xFF000000L | value : value);
    }
}

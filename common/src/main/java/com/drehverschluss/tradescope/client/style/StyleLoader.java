package com.drehverschluss.tradescope.client.style;

import com.drehverschluss.tradescope.Constants;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import java.io.Reader;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.Locale;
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
 * value, an unknown key or a picture that does not exist is reported, and the default is used instead: the value of the
 * vanilla style, or "slot" for "slot_list".
 */
public final class StyleLoader extends SimplePreparableReloadListener<Map<ResourceLocation, Style>> {
    private static final String FOLDER = "tradescope/styles", EXTENSION = ".json", NOT_DRAWN = "none";
    private static final int MAX_MARGIN = 16, MAX_OFFSET = 4;
    /** Whoever draws the slots of the game decides how all windows look. */
    private static final ResourceLocation SLOT = ResourceLocation.withDefaultNamespace("textures/gui/sprites/container/slot.png");

    @Override
    protected Map<ResourceLocation, Style> prepare(ResourceManager resources, ProfilerFiller profiler) {
        Styles.beginReload();
        Map<ResourceLocation, Style> styles = new HashMap<>();
        String guiPack = guiPack(resources);
        for (Map.Entry<ResourceLocation, Resource> file : resources.listResources(FOLDER, path -> path.getPath().endsWith(EXTENSION)).entrySet()) {
            String path = file.getKey().getPath();
            ResourceLocation id = file.getKey().withPath(path.substring(FOLDER.length() + 1, path.length() - EXTENSION.length()));
            try (Reader reader = file.getValue().openAsReader()) {
                styles.put(id, new Reading(file.getKey(), resources, guiPack).read(id, JsonParser.parseReader(reader).getAsJsonObject()));
            } catch (Exception e) {
                Constants.LOG.warn("Style file {} from {} cannot be read and is left out: {}", file.getKey(), file.getValue().sourcePackId(), e.toString());
            }
        }
        return styles;
    }

    @Override
    protected void apply(Map<ResourceLocation, Style> styles, ResourceManager resources, ProfilerFiller profiler) {
        Styles.finishReload(styles, guiPack(resources));
        Constants.LOG.debug("Loaded styles: {}", styles.keySet());
    }

    private static String guiPack(ResourceManager resources) {
        return resources.getResource(SLOT).map(Resource::sourcePackId).orElse("").toLowerCase(Locale.ROOT);
    }

    private record Reading(ResourceLocation file, ResourceManager resources, String guiPack) {
        Style read(ResourceLocation id, JsonObject root) {
            Component name = text(root, "name");
            int order = number(root, "", "order", Integer.MIN_VALUE, Integer.MAX_VALUE, 1000);

            Map<StyleSprite, ResourceLocation> sprites = new EnumMap<>(StyleSprite.class);
            sprites(root, sprites);
            // With its resource pack the style takes the pictures of that pack and only adds what the pack cannot know, like the frame of the window.
            JsonObject pack = section(root, "resource_pack");
            String packName = pack == null ? null : resourcePack(pack);
            if (packName != null && guiPack.contains(packName)) sprites(pack, sprites);
            Map<StyleColor, Integer> colors = new EnumMap<>(StyleColor.class);
            entries(root, "colors", StyleColor.values(), StyleColor::key, (color, value) -> {
                Integer argb = color(string(value));
                if (argb != null) colors.put(color, argb);
                else warn("colors." + color.key(), "expected \"#RRGGBB\" or \"#AARRGGBB\"");
            });
            return new Style(id, name == null ? Component.literal(id.toString()) : name, text(root, "description"), order, packName,
                background(root), textShadow(root), offsets(root), StyleSprite.withDefaults(sprites), colors);
        }

        private void sprites(JsonObject from, Map<StyleSprite, ResourceLocation> sprites) {
            entries(from, "sprites", StyleSprite.values(), StyleSprite::key, (sprite, value) -> {
                if (sprite == StyleSprite.SLOT && string(value).equals(NOT_DRAWN)) {
                    sprites.put(sprite, null);
                    return;
                }
                ResourceLocation location = picture(value, "sprites." + sprite.key(), s -> s.withPath("textures/gui/sprites/" + s.getPath() + ".png"));
                if (location != null) sprites.put(sprite, location);
            });
        }

        /** A part of the name of a resource pack. */
        @Nullable
        private String resourcePack(JsonObject pack) {
            String name = pack.has("name") ? string(pack.get("name")).trim().toLowerCase(Locale.ROOT) : "";
            if (!name.isEmpty()) return name;
            warn("resource_pack.name", "expected a part of the name of a resource pack");
            return null;
        }

        private boolean textShadow(JsonObject root) {
            if (!root.has("text_shadow")) return false;
            if (root.get("text_shadow") instanceof JsonPrimitive value && value.isBoolean()) return value.getAsBoolean();
            warn("text_shadow", "expected true or false");
            return false;
        }

        private Style.Offsets offsets(JsonObject root) {
            JsonObject section = section(root, "offsets");
            if (section == null) return Style.Offsets.NONE;
            for (String key : section.keySet()) if (!key.equals("headings") && !key.equals("search")) warn("offsets." + key, "unknown key");
            return new Style.Offsets(number(section, "offsets.", "headings", -MAX_OFFSET, MAX_OFFSET, 0), number(section, "offsets.", "search", -MAX_OFFSET, MAX_OFFSET, 0));
        }

        /** A whole number in this range. */
        private int number(JsonObject section, String path, String key, int min, int max, int fallback) {
            if (!section.has(key)) return fallback;
            if (section.get(key) instanceof JsonPrimitive value && value.isNumber()) {
                double number = value.getAsDouble();
                if (number == Math.rint(number) && number >= min && number <= max) return (int) number;
            }
            warn(path + key, "expected a whole number" + (min == Integer.MIN_VALUE ? "" : " from " + min + " to " + max));
            return fallback;
        }

        private Style.Picture background(JsonObject root) {
            JsonObject section = section(root, "background");
            if (section == null) return Style.VANILLA.background();
            ResourceLocation texture = window(section, "texture");
            String filter = section.has("filter") ? string(section.get("filter")) : "nearest";
            if (!filter.equals("linear") && !filter.equals("nearest")) warn("background.filter", "expected \"linear\" or \"nearest\"");
            int margin = number(section, "background.", "margin", 0, MAX_MARGIN, 0);
            Style.Picture vanilla = Style.VANILLA.background();
            if (texture == null) return new Style.Picture(vanilla.texture(), vanilla.editor(), vanilla.hotbar(), vanilla.editorHotbar(), vanilla.players(), vanilla.stalls(), filter.equals("linear"), margin);
            Map<String, ResourceLocation> stalls = new HashMap<>();
            for (String page : Style.STALL_PAGES) if (window(section, page) instanceof ResourceLocation picture) stalls.put(page, picture);
            return new Style.Picture(texture, window(section, "editor"), window(section, "hotbar"), window(section, "editor_hotbar"), window(section, "players"), stalls, filter.equals("linear"), margin);
        }

        /** The picture of one of the windows, null if the style has none. */
        @Nullable
        private ResourceLocation window(JsonObject section, String key) {
            return section.has(key) ? picture(section.get(key), "background." + key, location -> location) : null;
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
            Constants.LOG.warn("Style file {}: {}: {}, using the default for it", file, key, problem);
        }
    }

    @Nullable
    private static Integer color(String text) {
        if (!text.matches("#([0-9a-fA-F]{2})?[0-9a-fA-F]{6}")) return null;
        long value = Long.parseLong(text.substring(1), 16);
        return (int) (text.length() == 7 ? 0xFF000000L | value : value);
    }
}

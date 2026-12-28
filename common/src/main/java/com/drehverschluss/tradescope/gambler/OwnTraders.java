package com.drehverschluss.tradescope.gambler;

import com.drehverschluss.tradescope.Constants;
import com.drehverschluss.tradescope.gambler.OwnTrader.Appears;
import com.drehverschluss.tradescope.gambler.OwnTrader.Look;
import com.drehverschluss.tradescope.skin.Requires;
import com.drehverschluss.tradescope.skin.Skins;
import com.drehverschluss.tradescope.stall.StallData;
import com.drehverschluss.tradescope.stall.StallForm;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import java.io.IOException;
import java.io.Reader;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import javax.annotation.Nullable;
import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.FileToIdConverter;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

/** All traders there is a file for, read at the start of the server and with /reload. A mistake never stops anything: the gambler is always there, every other one is left out. */
public final class OwnTraders {
    private static final FileToIdConverter FILES = FileToIdConverter.json("tradescope/custom_traders");
    private static final Set<String> KEYS = Set.of("name", "clothes", "profession", "shop", "appears", "stay", "requires"), APPEARS = Set.of("chance", "chance_step", "most_chance", "pause", "distance");
    private static final OwnTrader GAMBLER = new OwnTrader(Look.GAMBLER, Gambler.ID, null, null);
    private static final int MOST_MINUTES = 100_000, MOST_BLOCKS = 100_000, PROBLEMS_IN_CHAT = 3;
    /** Read from other threads as well. */
    private static volatile Map<ResourceLocation, OwnTrader> all = Map.of(Gambler.ID, GAMBLER);

    private OwnTraders() {}

    public static Map<ResourceLocation, OwnTrader> all() {
        return all;
    }

    /** Null if there is no file with this name, or not any more. */
    @Nullable
    public static OwnTrader get(ResourceLocation kind) {
        return all.get(kind);
    }

    public static void clear() {
        all = Map.of(Gambler.ID, GAMBLER);
    }

    /** Before the trader files, they are about these. Returns what is wrong. */
    public static List<String> apply(MinecraftServer server) {
        List<String> problems = new ArrayList<>();
        Map<ResourceLocation, OwnTrader> next = new TreeMap<>(Map.of(Gambler.ID, GAMBLER));
        FILES.listMatchingResources(server.getResourceManager()).forEach((path, resource) -> {
            ResourceLocation kind = FILES.fileToId(path);
            String file = "data/" + path.getNamespace() + "/" + path.getPath();
            try (Reader reader = resource.openAsReader()) {
                OwnTrader trader = read(server, kind, JsonParser.parseReader(reader), file, problems);
                if (trader != null) next.put(kind, trader);
            } catch (IOException | JsonParseException e) {
                problems.add(file + ": is no valid JSON, the whole file is left out: " + (e.getCause() == null ? e : e.getCause()).getMessage());
            }
        });
        all = Map.copyOf(next);
        problems.forEach(problem -> Constants.LOG.warn("Own trader {}", problem));
        return problems;
    }

    /** Null if it is not used. */
    @Nullable
    private static OwnTrader read(MinecraftServer server, ResourceLocation kind, JsonElement json, String file, List<String> problems) {
        if (!(json instanceof JsonObject root)) {
            problems.add(file + ": expected { ... } around everything");
            return null;
        }
        if (!Requires.areThere(root)) return null;
        if (BuiltInRegistries.VILLAGER_PROFESSION.containsKey(kind) || BuiltInRegistries.ENTITY_TYPE.containsKey(kind) && !kind.equals(Gambler.ID)) {
            problems.add(file + ": " + kind + " is the name of a villager or another creature already, use another name for the file");
            return null;
        }
        for (String key : root.keySet()) if (!KEYS.contains(key)) problems.add(file + ", " + key + ": unknown setting, not used");
        boolean gambler = kind.equals(Gambler.ID);
        String name = text(root, "name", file, problems);
        if (name == null) name = gambler ? Look.GAMBLER.name() : kind.getPath();
        String written = text(root, "clothes", file, problems);
        ResourceLocation clothes = written == null ? gambler ? Gambler.ID : null : ResourceLocation.tryParse(written);
        if (written != null && clothes == null) problems.add(file + ", clothes: expected a name like \"mypack:hunter\" for assets/mypack/textures/entity/trader/hunter.png, found \"" + written + "\"");
        String like = text(root, "profession", file, problems);
        ResourceLocation profession = like == null ? Look.NONE : ResourceLocation.tryParse(like);
        if (profession == null || !BuiltInRegistries.VILLAGER_PROFESSION.containsKey(profession)) {
            problems.add(file + ", profession: there is no profession \"" + like + "\"");
            profession = Look.NONE;
        }
        ResourceLocation shop = gambler ? Gambler.ID : shop(server, text(root, "shop", file, problems), file, problems);
        Appears appears = null;
        if (gambler && root.has("appears")) problems.add(file + ", appears: the settings of the server say how often the gambler comes, not used");
        else if (root.get("appears") instanceof JsonObject own) {
            for (String key : own.keySet()) if (!APPEARS.contains(key)) problems.add(file + ", appears." + key + ": unknown setting, not used");
            appears = new Appears(whole(own, "chance", 0, 100, 10, file, problems), whole(own, "chance_step", 0, 100, 5, file, problems), whole(own, "most_chance", 0, 100, 50, file, problems),
                whole(own, "pause", 0, MOST_MINUTES, 120, file, problems), whole(own, "distance", 0, MOST_BLOCKS, 256, file, problems));
        } else if (root.has("appears")) problems.add(file + ", appears: expected { \"chance\": 10, \"chance_step\": 5, \"most_chance\": 50 }, found " + root.get("appears") + "; he never comes by himself");
        Integer stay = root.has("stay") ? whole(root, "stay", 1, MOST_MINUTES, 0, file, problems) : null;
        return new OwnTrader(new Look(kind, name, Optional.ofNullable(clothes), profession), shop, appears, stay != null && stay == 0 ? null : stay);
    }

    /** Any type of shop, also the one of the gambler: he only looks like that while he works there. */
    private static ResourceLocation shop(MinecraftServer server, @Nullable String written, String file, List<String> problems) {
        if (written == null) return StallData.MARKET;
        ResourceLocation form = ResourceLocation.tryParse(written);
        if (form == null || !StallForm.all(server.registryAccess()).contains(form) || Skins.get(form) != null && !form.equals(StallData.MARKET)) problems.add(file + ", shop: there is no shop \"" + written + "\", the market is used");
        else return form;
        return StallData.MARKET;
    }

    @Nullable
    private static String text(JsonObject json, String key, String file, List<String> problems) {
        if (!json.has(key)) return null;
        if (json.get(key) instanceof JsonPrimitive text && text.isString() && !text.getAsString().isBlank()) return text.getAsString();
        problems.add(file + ", " + key + ": expected text in quotes, found " + json.get(key));
        return null;
    }

    private static int whole(JsonObject json, String key, int least, int most, int usual, String file, List<String> problems) {
        if (!json.has(key)) return usual;
        if (json.get(key) instanceof JsonPrimitive number && number.isNumber() && number.getAsDouble() == Math.rint(number.getAsDouble()) && number.getAsDouble() >= least && number.getAsDouble() <= most) return number.getAsInt();
        problems.add(file + ", " + key + ": expected a whole number from " + least + " to " + most + ", found " + json.get(key));
        return usual;
    }

    /** For everyone who may change something about it. */
    public static void tell(MinecraftServer server, List<String> problems) {
        if (problems.isEmpty()) return;
        List<Component> lines = new ArrayList<>(List.of(Component.translatableWithFallback("tradescope.traders.problems", "Tradescope: %s problems with own traders.", problems.size()).withStyle(ChatFormatting.YELLOW)));
        problems.stream().limit(PROBLEMS_IN_CHAT).forEach(problem -> lines.add(Component.literal("- " + problem).withStyle(ChatFormatting.GRAY)));
        for (ServerPlayer player : server.getPlayerList().getPlayers()) if (player.hasPermissions(2)) lines.forEach(player::sendSystemMessage);
    }
}

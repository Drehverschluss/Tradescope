package com.drehverschluss.tradescope.coin;

import com.drehverschluss.tradescope.Constants;
import com.drehverschluss.tradescope.platform.Services;
import com.drehverschluss.tradescope.trade.Currency;
import com.drehverschluss.tradescope.trade.Currency.Coin;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import java.io.IOException;
import java.io.Reader;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import javax.annotation.Nullable;
import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

/**
 * What the coins are: one file of a data pack, {@code data/tradescope/tradescope/currency.json}. The highest pack that has it wins. With any mistake in it the coins of Tradescope are used,
 * so nobody ever pays with half a currency. Whether there are coins at all is a setting of the server.
 * All of it is decided when the server starts and stays until it stops, so no money ever changes while somebody trades.
 */
public final class CurrencyFile {
    public static final ResourceLocation PLACE = ResourceLocation.fromNamespaceAndPath(Constants.MOD_ID, "tradescope/currency.json");
    private static final Set<String> KEYS = Set.of("emerald_value", "coins"), COIN = Set.of("item", "value", "name");
    private static final int MOST_COINS = 3, MOST_VALUE = 1_000_000_000, MOST_EMERALD = 1_000_000, PROBLEMS_IN_CHAT = 3;
    /** While somebody writes the file it can be empty or half done for a moment. */
    private static final int TICKS_UNTIL_TOLD = 20;

    /** @param coins the smallest first */
    private record Content(long emerald, List<Coin> coins) {}

    /** What counts until the server stops, and what the file says by now. */
    private static Content content = own(), next = content;
    /** For so many ticks the settings have been others than those in use. */
    private static int waiting;

    private CurrencyFile() {}

    /** The coins of Tradescope: 1 emerald = 1 silver = 10 bronze, 10 silver = 1 gold. */
    private static Content own() {
        return new Content(10, List.of(own(Coins.BRONZE, 1, "bronze"), own(Coins.SILVER, 10, "silver"), own(Coins.GOLD, 100, "gold")));
    }

    private static Coin own(ResourceLocation item, long value, String name) {
        return new Coin(BuiltInRegistries.ITEM.get(item), value, true, "tradescope.coin." + name);
    }

    /** Decides what everybody pays with. Before anything else that asks for it. */
    public static void start(MinecraftServer server) {
        Services.CONFIG.worldStarts();
        List<String> problems = new ArrayList<>();
        Content found = load(server, problems);
        content = next = found == null ? own() : found;
        if (found == null) problems.add("The coins of Tradescope are used instead.");
        warn(problems);
        use();
    }

    private static void use() {
        waiting = 0;
        Currency.use(Services.CONFIG.usesCoins() ? Currency.ofCoins(content.emerald, content.coins) : Currency.EMERALDS);
    }

    /** After /reload: only looks at the file, it counts from the next start. Returns what is wrong. */
    public static List<String> check(MinecraftServer server) {
        List<String> problems = new ArrayList<>();
        Content found = load(server, problems);
        next = found == null ? content : found;
        if (found == null) problems.add("Nothing changes for now, but with this file the next start uses the coins of Tradescope.");
        warn(problems);
        return problems;
    }

    private static void warn(List<String> problems) {
        problems.forEach(problem -> Constants.LOG.warn("Currency: {}", problem));
    }

    /** Null if anything is wrong with the file. Without one there are the coins of Tradescope. */
    @Nullable
    private static Content load(MinecraftServer server, List<String> problems) {
        Optional<Resource> file = server.getResourceManager().getResource(PLACE);
        if (file.isEmpty()) return own();
        Content found = null;
        try (Reader reader = file.get().openAsReader()) {
            found = read(JsonParser.parseReader(reader), problems);
        } catch (IOException | JsonParseException e) {
            problems.add("is no valid JSON: " + (e.getCause() == null ? e : e.getCause()).getMessage());
        }
        String name = "data/" + PLACE.getNamespace() + "/" + PLACE.getPath() + " (" + file.get().sourcePackId() + ")";
        problems.replaceAll(problem -> name + (problem.startsWith("is ") ? " " : ", ") + problem);
        return problems.isEmpty() ? found : null;
    }

    @Nullable
    private static Content read(JsonElement json, List<String> problems) {
        if (!(json instanceof JsonObject root)) {
            problems.add("expected { ... } around everything");
            return null;
        }
        for (String key : root.keySet()) if (!KEYS.contains(key)) problems.add(key + ": unknown setting");
        long emerald = whole(root, "emerald_value", "emerald_value", MOST_EMERALD, problems);
        if (!(root.get("coins") instanceof JsonArray list) || list.isEmpty() || list.size() > MOST_COINS) {
            problems.add("coins: expected a list of one to " + MOST_COINS + " coins");
            return null;
        }
        List<Coin> coins = new ArrayList<>();
        for (int i = 0; i < list.size(); i++) {
            String place = "coin " + (i + 1);
            if (!(list.get(i) instanceof JsonObject one)) {
                problems.add(place + ": expected { \"item\": \"mod:name\", \"value\": 1 }, found " + list.get(i));
                continue;
            }
            for (String key : one.keySet()) if (!COIN.contains(key)) problems.add(place + ", " + key + ": unknown setting");
            Item item = item(one, place, problems);
            long value = whole(one, "value", place + ", value", MOST_VALUE, problems);
            String name = one.get("name") instanceof JsonPrimitive text && text.isString() ? text.getAsString() : "";
            if (one.has("name") && name.isBlank()) problems.add(place + ", name: expected a text in quotes, found " + one.get("name"));
            if (item == null) continue;
            if (coins.stream().anyMatch(other -> other.item() == item)) problems.add(place + ", item: " + BuiltInRegistries.ITEM.getKey(item) + " is there twice");
            if (value > 0) coins.add(new Coin(item, value, true, name));
        }
        coins.sort(Comparator.comparingLong(Coin::value));
        for (int i = 1; i < coins.size(); i++) {
            long less = coins.get(i - 1).value(), more = coins.get(i).value();
            if (more == less) problems.add("coins: two of them are worth " + more);
            else if (more % less != 0) problems.add("coins: " + more + " is no multiple of " + less + ", nobody could change one into the other");
        }
        return new Content(emerald, List.copyOf(coins));
    }

    @Nullable
    private static Item item(JsonObject coin, String place, List<String> problems) {
        ResourceLocation id = coin.get("item") instanceof JsonPrimitive text && text.isString() ? ResourceLocation.tryParse(text.getAsString()) : null;
        if (id != null && BuiltInRegistries.ITEM.containsKey(id) && BuiltInRegistries.ITEM.get(id) != Items.AIR) return BuiltInRegistries.ITEM.get(id);
        problems.add(place + ", item: " + (id == null ? "expected the name of an item, found " + coin.get("item") : "there's no item " + id));
        return null;
    }

    /** 0 if it is wrong. */
    private static long whole(JsonObject json, String key, String place, long most, List<String> problems) {
        if (json.get(key) instanceof JsonPrimitive number && number.isNumber() && number.getAsDouble() == Math.rint(number.getAsDouble()) && number.getAsDouble() >= 1 && number.getAsDouble() <= most) return number.getAsLong();
        problems.add(place + ": expected a whole number from 1 to " + most + ", found " + json.get(key));
        return 0;
    }

    /** Would the next start change what players pay with, or the preset? */
    private static boolean isWaiting() {
        boolean coins = Services.CONFIG.usesCoinsNext();
        return Services.CONFIG.presetChangesNext() || coins != Services.CONFIG.usesCoins() || coins && !next.equals(content);
    }

    /** Whoever changes the settings while the server runs hears once why nothing happens. If it is taken back, the next change is told again. */
    public static void tick(MinecraftServer server) {
        if (!isWaiting()) waiting = 0;
        else if (waiting <= TICKS_UNTIL_TOLD && waiting++ == TICKS_UNTIL_TOLD) {
            boolean own = server.isSingleplayer();
            Constants.LOG.info("The currency and the preset only change when {}.", own ? "the world is opened again" : "the server restarts");
            Component text = Component.translatable(own ? "tradescope.next_start.world" : "tradescope.next_start.server").withStyle(ChatFormatting.YELLOW);
            for (ServerPlayer player : server.getPlayerList().getPlayers()) if (player.hasPermissions(2) || server.isSingleplayerOwner(player.getGameProfile())) player.sendSystemMessage(text);
        }
    }

    public static void stopped() {
        Services.CONFIG.worldStopped();
        content = next = own();
        waiting = 0;
        Currency.use(Currency.EMERALDS);
    }

    /** For everyone who may change something about it. */
    public static void tell(MinecraftServer server, List<String> problems) {
        if (problems.isEmpty()) return;
        List<Component> lines = new ArrayList<>(List.of(Component.translatable("tradescope.coins.problems").withStyle(ChatFormatting.YELLOW)));
        problems.stream().limit(PROBLEMS_IN_CHAT).forEach(problem -> lines.add(Component.literal("- " + problem).withStyle(ChatFormatting.GRAY)));
        for (ServerPlayer player : server.getPlayerList().getPlayers()) if (player.hasPermissions(2)) lines.forEach(player::sendSystemMessage);
    }
}

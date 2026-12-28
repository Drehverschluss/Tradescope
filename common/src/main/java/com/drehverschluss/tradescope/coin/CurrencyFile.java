package com.drehverschluss.tradescope.coin;

import com.drehverschluss.tradescope.trader.OfferLocks;
import com.drehverschluss.tradescope.value.Values;
import com.drehverschluss.tradescope.value.Resale;
import com.drehverschluss.tradescope.trader.TraderFiles;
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
 */
public final class CurrencyFile {
    public static final ResourceLocation PLACE = ResourceLocation.fromNamespaceAndPath(Constants.MOD_ID, "tradescope/currency.json");
    private static final Set<String> KEYS = Set.of("emerald_value", "coins"), COIN = Set.of("item", "value", "name");
    private static final int MOST_COINS = 3, MOST_VALUE = 1_000_000_000, MOST_EMERALD = 1_000_000, PROBLEMS_IN_CHAT = 3;

    /** @param coins the smallest first */
    private record Content(long emerald, List<Coin> coins) {}

    private record Setting(boolean coins, Content content) {}

    @Nullable
    private static Content content;
    @Nullable
    private static Setting used;
    /** Something has changed that open windows do not show yet. */
    private static boolean news;

    private CurrencyFile() {}

    /** The coins of Tradescope: 1 emerald = 1 silver = 10 bronze, 10 silver = 1 gold. */
    private static Content own() {
        return new Content(10, List.of(own(Coins.BRONZE, 1, "bronze"), own(Coins.SILVER, 10, "silver"), own(Coins.GOLD, 100, "gold")));
    }

    private static Coin own(ResourceLocation item, long value, String name) {
        return new Coin(BuiltInRegistries.ITEM.get(item), value, true, "tradescope.coin." + name);
    }

    /** Reads the file. Returns what is wrong, the coins of Tradescope are used then. */
    public static List<String> apply(MinecraftServer server) {
        List<String> problems = new ArrayList<>();
        content = null;
        Optional<Resource> file = server.getResourceManager().getResource(PLACE);
        String name = "data/" + PLACE.getNamespace() + "/" + PLACE.getPath() + file.map(found -> " (" + found.sourcePackId() + ")").orElse("");
        if (file.isPresent()) {
            try (Reader reader = file.get().openAsReader()) {
                content = read(JsonParser.parseReader(reader), problems);
            } catch (IOException | JsonParseException e) {
                problems.add("is no valid JSON: " + (e.getCause() == null ? e : e.getCause()).getMessage());
            }
        }
        if (content == null || !problems.isEmpty()) content = own();
        problems.replaceAll(problem -> name + (problem.startsWith("is ") ? " " : ", ") + problem);
        if (!problems.isEmpty()) problems.add("The coins of Tradescope are used instead.");
        problems.forEach(problem -> Constants.LOG.warn("Currency: {}", problem));
        news |= update();
        return problems;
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
        problems.add(place + ", item: " + (id == null ? "expected the name of an item, found " + coin.get("item") : "there is no item " + id));
        return null;
    }

    /** 0 if it is wrong. */
    private static long whole(JsonObject json, String key, String place, long most, List<String> problems) {
        if (json.get(key) instanceof JsonPrimitive number && number.isNumber() && number.getAsDouble() == Math.rint(number.getAsDouble()) && number.getAsDouble() >= 1 && number.getAsDouble() <= most) return number.getAsLong();
        problems.add(place + ": expected a whole number from 1 to " + most + ", found " + json.get(key));
        return 0;
    }

    /** Whenever the settings may have changed. True if something else counts now. */
    private static boolean update() {
        Setting now = new Setting(Services.CONFIG.usesCoins(), content == null ? own() : content);
        if (now.equals(used)) return false;
        used = now;
        Currency before = Currency.current();
        Currency.use(now.coins ? Currency.ofCoins(now.content.emerald, now.content.coins) : Currency.EMERALDS);
        return !before.equals(Currency.current());
    }

    /** An operator can change it at any time, windows that are open show it at once. */
    public static void tick(MinecraftServer server) {
        boolean changed = update();
        if (changed || news) {
            news = false;
            Purses.tick(server); // first the currency, then what is counted in it
            if (changed) { // some offers are only there with coins, and prices are finer
                TraderFiles.apply(server);
                if (Values.isReady()) Values.reload(server);
                Resale.clear();
            } else OfferLocks.refreshOpenMenus(server);
        }
    }

    public static void stopped() {
        used = null;
        content = null;
        news = false;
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

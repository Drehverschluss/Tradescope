package com.drehverschluss.tradescope.trader;

import com.drehverschluss.tradescope.Constants;
import com.drehverschluss.tradescope.gambler.Gambler;
import com.drehverschluss.tradescope.gambler.OwnTraders;
import com.drehverschluss.tradescope.mixin.AbstractVillagerAccessor;
import com.drehverschluss.tradescope.trader.OriginalOffers.Original;
import com.drehverschluss.tradescope.trader.OriginalOffers.OriginalPool;
import com.drehverschluss.tradescope.trader.OriginalOffers.Terms;
import com.drehverschluss.tradescope.trader.TraderFile.Pick;
import com.drehverschluss.tradescope.trader.TraderFileReader.Defaults;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.serialization.JsonOps;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.IntStream;
import javax.annotation.Nullable;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.npc.AbstractVillager;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.npc.VillagerData;
import net.minecraft.world.entity.npc.VillagerType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.trading.Merchant;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.item.trading.MerchantOffers;
import net.minecraft.world.phys.Vec3;

/**
 * Writes start files: what a trader offers without a file, ready to be changed. Every normal entry is asked for offers many
 * times. If they are always the same it becomes a line with item and price, otherwise the line refers to the original entry and
 * stays random. A line is only written if reading it again gives the very same offer.
 */
public final class TraderExport {
    /** Often enough to notice anything random, a multiple of the seven villager types. */
    private static final int SAMPLES = 42;
    /** The same for the range of a price: only a few of 100 books have the lowest one. */
    private static final int RANGE = 1000;
    /** Milliseconds for trying out one entry. If a mod needs longer the entry stays random, and nobody waits for it. */
    private static final int PATIENCE = 500;
    /** New merchants that are made to see what really comes out, and the share of their offers that may be something else than expected: rare luck is no other mod. */
    private static final int MERCHANTS = 14;
    private static final double UNKNOWN = 0.2;

    private TraderExport() {}

    public enum Outcome { WRITTEN, HAS_FILE, UNKNOWN, FAILED }

    /** @param file the new file, or the one that is there already, @param warning what the file does not have, null if nothing is missing */
    public record Result(ResourceLocation trader, Outcome outcome, String file, int entries, int originals, @Nullable Component warning) {
        Result(ResourceLocation trader, Outcome outcome, String file) {
            this(trader, outcome, file, 0, 0, null);
        }
    }

    /** Apotheosis and others look for the nearest player, so there has to be one. */
    public static Result write(ServerPlayer player, ResourceLocation trader) {
        return write(player, trader, true);
    }

    /** @param copies own traders have no other offers than those of a file: it is copied out of its data pack, to be changed */
    public static Result write(ServerPlayer player, ResourceLocation trader, boolean copies) {
        TraderFile used = TraderFiles.isWritten(TraderFiles.file(trader)) ? TraderFiles.file(trader) : null;
        if (used != null && copies && Traders.isOwn(trader) && !used.source().startsWith("config/")) return copy(trader, used);
        if (used != null) return new Result(trader, Outcome.HAS_FILE, used.source());
        Path path = TraderFiles.folder().resolve(EditorFiles.fileName(trader) + ".json");
        String shown = "config/tradescope/traders/" + path.getFileName();
        if (Files.exists(path)) return new Result(trader, Outcome.HAS_FILE, shown);
        Seen seen = new Seen();
        JsonObject file = create(player, trader, seen);
        if (file == null) return new Result(trader, Outcome.UNKNOWN, "");
        if (file.get("levels") instanceof JsonObject levels) TraderFiles.addBase(trader, levels);
        try {
            Files.createDirectories(path.getParent());
            Files.writeString(path, TraderFileWriter.write(file), java.nio.file.StandardOpenOption.CREATE_NEW);
        } catch (IOException e) {
            Constants.LOG.error("Cannot write {}", path, e);
            return new Result(trader, Outcome.FAILED, shown);
        }
        return new Result(trader, Outcome.WRITTEN, shown, seen.entries, seen.originals, seen.warning == null ? null : seen.warning.component());
    }

    private static Result copy(ResourceLocation trader, TraderFile used) {
        Path path = TraderFiles.folder().resolve(EditorFiles.fileName(trader) + ".json");
        String shown = "config/tradescope/traders/" + path.getFileName();
        if (Files.exists(path)) return new Result(trader, Outcome.HAS_FILE, shown);
        try {
            Files.createDirectories(path.getParent());
            Files.writeString(path, TraderFileWriter.write(used.raw()), java.nio.file.StandardOpenOption.CREATE_NEW);
        } catch (IOException e) {
            Constants.LOG.error("Cannot write {}", path, e);
            return new Result(trader, Outcome.FAILED, shown);
        }
        return new Result(trader, Outcome.WRITTEN, shown, used.entries().size(), 0, null);
    }

    /** What was noticed while a file was made. */
    static final class Seen {
        private int entries, originals;
        /** Something the trader offers now is not in the file. */
        @Nullable
        Message warning;
        /** By level or group: what each entry has offered when it was tried out. */
        private final Map<String, List<Known>> known = new HashMap<>();
    }

    /** @param fixed always the same offer, @param open nobody can say what it offers, @param map to a structure */
    record Known(List<MerchantOffer> samples, boolean fixed, boolean open, boolean map) {
        boolean makes(MerchantOffer offer) {
            if (map) return offer.getResult().is(Items.FILLED_MAP); // nobody tries one out, but what it is about is clear
            return open || samples.stream().anyMatch(sample -> fixed ? TraderEntry.sameTerms(sample, offer)
                : sample.getResult().is(offer.getResult().getItem()) && sample.getBaseCostA().is(offer.getBaseCostA().getItem()) && sample.getCostB().is(offer.getCostB().getItem()));
        }
    }

    /** @param most so many offers of a level can be there at most */
    record Usual(int most, List<Known> known) {}

    /** What the levels of a villager offer without a file. Null if another mod changes that in a way nobody can read. */
    @Nullable
    static Map<Integer, Usual> usual(ServerPlayer player, ResourceLocation trader) {
        Seen seen = new Seen();
        JsonObject file = create(player, trader, seen);
        if (file == null || seen.warning != null || !(file.get("levels") instanceof JsonObject levels)) return null;
        Map<Integer, Usual> usual = new HashMap<>();
        for (String level : levels.keySet()) {
            JsonObject json = levels.getAsJsonObject(level);
            int most = most(json);
            if (json.get("groups") instanceof JsonObject groups) for (String group : groups.keySet()) most += most(groups.getAsJsonObject(group));
            if (json.has("max_offers")) most = Math.min(most, json.get("max_offers").getAsInt());
            usual.put(Integer.parseInt(level), new Usual(most, seen.known.getOrDefault(level, List.of())));
        }
        return usual;
    }

    /** How many offers come out of one group. */
    private static int most(JsonObject group) {
        int all = 0;
        for (String list : List.of("sells", "buys")) if (group.get(list) instanceof JsonArray entries) all += entries.size();
        return Math.min(all, group.get("pick") instanceof JsonArray range ? range.get(1).getAsInt() : group.get("pick").getAsInt());
    }

    /** Null if nothing is known about the normal offers of this trader. */
    @Nullable
    static JsonObject create(ServerPlayer player, ResourceLocation trader, Seen seen) {
        Map<String, OriginalPool> pools = OriginalOffers.pools(trader, player.level().enabledFeatures());
        if (pools.isEmpty()) return null;
        JsonObject file = new JsonObject(), all = new JsonObject();
        file.addProperty("trader", trader.toString());
        file.addProperty("mode", "replace");
        file.add(Traders.isProfession(trader) ? "levels" : "groups", all);
        pools.forEach((name, pool) -> {
            JsonObject json = write(player, trader, name, name, pool, seen);
            if (pool.most() != null) json.addProperty("max_offers", pool.most());
            if (!pool.groups().isEmpty()) {
                JsonObject groups = new JsonObject();
                pool.groups().forEach((group, more) -> groups.add(group, write(player, trader, name, name + "/" + group, more, seen)));
                json.add("groups", groups);
            }
            all.add(name, json);
        });
        compare(player, trader, pools, all, seen);
        if (seen.warning == null || !Traders.isProfession(trader)) seen.warning = VillagerApi.warning(trader) != null ? VillagerApi.warning(trader) : seen.warning;
        return file;
    }

    /**
     * The table of the game only says what can be drawn. Other mods change how many offers there are, or what comes out in the end. So some new merchants are made the usual way:
     * another number is written into the file, and offers nobody can explain are a warning.
     */
    private static void compare(ServerPlayer player, ResourceLocation trader, Map<String, OriginalPool> pools, JsonObject file, Seen seen) {
        boolean profession = Traders.isProfession(trader);
        if (!profession && !trader.equals(Traders.WANDERING_TRADER)) return; // goblins are asked with all their settings
        int offers = 0, unknown = 0;
        Map<String, Integer> measured = new HashMap<>();
        for (List<String> together : profession ? pools.keySet().stream().map(List::of).toList() : List.of(List.copyOf(pools.keySet()))) {
            if (together.stream().map(pools::get).anyMatch(pool -> pool.all().anyMatch(MapSearch::isMap))) continue; // a treasure map would search the whole world again and again
            Map<String, Set<Integer>> numbers = new HashMap<>();
            for (int i = 0; i < MERCHANTS; i++) {
                List<MerchantOffer> made = normal(player, trader, profession ? Integer.parseInt(together.getFirst()) : 1, i);
                if (made == null) return;
                Map<String, Integer> found = new HashMap<>();
                for (MerchantOffer offer : made) {
                    offers++;
                    together.stream().filter(name -> seen.known.get(name).stream().anyMatch(known -> known.makes(offer))).findFirst().ifPresent(name -> found.merge(name, 1, Integer::sum));
                }
                unknown += made.size() - found.values().stream().mapToInt(Integer::intValue).sum();
                for (String name : together) numbers.computeIfAbsent(name, n -> new HashSet<>()).add(found.getOrDefault(name, 0));
            }
            // The groups of Villager API say themselves how many are drawn.
            numbers.forEach((name, all) -> { if (all.size() == 1 && pools.get(name).terms().isEmpty()) measured.put(name, all.iterator().next()); });
        }
        if (offers == 0) return;
        if (unknown > UNKNOWN * offers) {
            seen.warning = new Message("other_mod", "Another mod changes the offers of this trader when they are made. That cannot be read, so it is not shown. A file for this trader replaces it.");
            return;
        }
        boolean same = measured.values().stream().distinct().count() == 1;
        for (String name : pools.keySet()) {
            // Levels with maps were left out. If all others have the same number, they have it as well.
            Integer number = measured.containsKey(name) ? measured.get(name) : profession && same && pools.get(name).terms().isEmpty() ? measured.values().iterator().next() : null;
            int size = pools.get(name).entries().size(), usual = Math.min(size, pools.get(name).pick().max());
            if (number != null && Math.min(number, size) != usual) file.getAsJsonObject(name).addProperty("pick", number);
        }
    }

    /** What a new merchant has without a file on this level. Null if that cannot be found out. */
    @Nullable
    private static List<MerchantOffer> normal(ServerPlayer player, ResourceLocation trader, int level, int number) {
        List<VillagerType> types = BuiltInRegistries.VILLAGER_TYPE.stream().toList();
        if (!(merchant(player, trader, level, types.get(number % types.size())) instanceof AbstractVillager merchant)) return null;
        AbstractVillagerAccessor access = (AbstractVillagerAccessor) merchant;
        access.tradescope$offers(new MerchantOffers());
        try {
            TraderOffers.withoutFiles(access::tradescope$updateTrades);
        } catch (RuntimeException | LinkageError e) {
            Constants.LOG.warn("New offers of {} cannot be tried out: {}", trader, e.toString());
            return null;
        }
        return merchant.getOffers().stream().filter(offer -> !OfferMark.isStanding(offer)).toList();
    }

    /** One group. @param name the level or group it belongs to, @param id what its written ids begin with */
    private static JsonObject write(ServerPlayer player, ResourceLocation trader, String name, String id, OriginalPool pool, Seen seen) {
        JsonObject json = new JsonObject();
        if (pool.chance() < 1) json.addProperty("group_chance", pool.chance());
        json.add("pick", pick(pool.pick()));
        JsonArray sells = new JsonArray(), buys = new JsonArray();
        for (int i = 0; i < pool.entries().size(); i++) {
            Original original = pool.entries().get(i);
            List<MerchantOffer> samples = samples(player, trader, Traders.isProfession(trader) ? Integer.parseInt(name) : 1, original);
            boolean wanted = !samples.isEmpty() && samples.stream().allMatch(offer -> isEmeralds(offer.getResult()) && !isEmeralds(offer.getBaseCostA()));
            JsonObject line = original.depends() || samples.size() < SAMPLES || !samples.stream().allMatch(offer -> TraderEntry.sameTerms(offer, samples.getFirst())) ? null
                : line(player, samples.getFirst(), wanted, trader, name);
            if (line == null) {
                line = new JsonObject();
                line.addProperty("original", original.key());
                seen.originals++;
            }
            seen.known.computeIfAbsent(name, n -> new ArrayList<>()).add(new Known(samples, !line.has("original"), samples.isEmpty() || original.depends(), MapSearch.isMap(original)));
            write(line, pool.terms(i));
            (wanted ? buys : sells).add(line);
            seen.entries++;
        }
        if (!sells.isEmpty()) json.add("sells", sells);
        if (!buys.isEmpty()) json.add("buys", buys);
        nameTwins(player, trader, name, id, json);
        return json;
    }

    private static void write(JsonObject line, Terms terms) {
        if (terms.weight() != Terms.USUAL.weight()) {
            TraderFileReader.CHANCES.entrySet().stream().filter(word -> word.getValue() == terms.weight()).findFirst()
                .ifPresentOrElse(word -> line.addProperty("chance", word.getKey()), () -> line.addProperty("chance", terms.weight()));
        }
        types(line, "types", terms.kinds().only());
        types(line, "except_types", terms.kinds().except());
    }

    private static void types(JsonObject line, String key, Set<ResourceLocation> types) {
        if (types.isEmpty()) return;
        JsonArray list = new JsonArray();
        types.stream().map(ResourceLocation::toString).sorted().forEach(list::add);
        line.add(key, list);
    }

    private static JsonElement pick(Pick pick) {
        if (pick.min() == pick.max()) return new com.google.gson.JsonPrimitive(pick.min());
        JsonArray range = new JsonArray();
        range.add(pick.min());
        range.add(pick.max());
        return range;
    }

    /** What this entry offers to traders of all kinds; fewer than asked for if it sometimes offers nothing. */
    static List<MerchantOffer> samples(ServerPlayer player, ResourceLocation trader, int level, Original original) {
        return samples(player, trader, level, original, SAMPLES, RandomSource.create());
    }

    /** Enough of them to see the lowest and the highest price, and always the same ones: with other dice every time an enchanted book would cost 7 to 64 once and 6 to 64 a moment later. */
    static List<MerchantOffer> range(ServerPlayer player, ResourceLocation trader, int level, Original original) {
        return samples(player, trader, level, original, RANGE, RandomSource.create((trader + " " + original.key()).hashCode()));
    }

    private static List<MerchantOffer> samples(ServerPlayer player, ResourceLocation trader, int level, Original original, int count, RandomSource random) {
        if (MapSearch.isMap(original)) return List.of();
        List<VillagerType> types = BuiltInRegistries.VILLAGER_TYPE.stream().toList();
        List<Merchant> merchants = new ArrayList<>(); // for a range one of each type is enough
        List<MerchantOffer> samples = new ArrayList<>();
        long end = System.nanoTime() + PATIENCE * 1_000_000L;
        boolean map = false;
        MapSearch.begin();
        try {
            for (int i = 0; i < Math.max(count, 2 * types.size()) && System.nanoTime() < end; i++) {
                if (i < types.size() || count == SAMPLES) merchants.add(merchant(player, trader, level, types.get(i % types.size())));
                Merchant merchant = merchants.get(i < merchants.size() ? i : i % types.size());
                MerchantOffer offer = merchant == null ? null : original.create(merchant, random);
                if (offer == null) break;
                samples.add(offer);
            }
        } catch (RuntimeException | LinkageError e) {
            Constants.LOG.warn("The original offer {} of {} failed: {}", original.key(), trader, e.toString());
            samples.clear();
        } finally {
            map = MapSearch.end(original);
        }
        return map ? List.of() : samples;
    }

    /** A merchant that never enters the world. */
    @Nullable
    private static Merchant merchant(ServerPlayer player, ResourceLocation trader, int level, VillagerType type) {
        return merchant(player.serverLevel(), player.position(), trader, level, type);
    }

    @Nullable
    static Merchant merchant(ServerLevel world, Vec3 place, ResourceLocation trader, int level, VillagerType type) {
        Entity entity;
        if (Traders.isProfession(trader)) {
            Villager villager = new Villager(EntityType.VILLAGER, world, type);
            villager.setVillagerData(new VillagerData(type, BuiltInRegistries.VILLAGER_PROFESSION.get(trader), level));
            entity = villager;
        } else {
            entity = Traders.isOwn(trader) ? Gambler.of(world, OwnTraders.get(trader), level) : BuiltInRegistries.ENTITY_TYPE.get(trader).create(world);
        }
        if (entity != null) entity.setPos(place);
        if (entity instanceof Rolled rolled) rolled.tradescope$rolled(Long.MAX_VALUE); // no order is for this one
        return entity instanceof Merchant merchant ? merchant : null;
    }

    private static boolean isEmeralds(ItemStack stack) {
        return stack.is(Items.EMERALD) && stack.getComponentsPatch().isEmpty();
    }

    /** The offer as a line of a file, or null if the format cannot say exactly this. */
    @Nullable
    private static JsonObject line(ServerPlayer player, MerchantOffer offer, boolean wanted, ResourceLocation trader, String pool) {
        JsonObject line = new JsonObject();
        ItemStack first = offer.getBaseCostA(), second = offer.getCostB();
        JsonArray extra = new JsonArray();
        if (wanted) {
            item(player, line, first);
            line.addProperty("price", offer.getResult().getCount());
        } else {
            item(player, line, offer.getResult());
            if (isEmeralds(first)) line.addProperty("price", first.getCount());
            else extra.add(item(player, new JsonObject(), first));
        }
        if (!second.isEmpty()) extra.add(item(player, new JsonObject(), second));
        if (!extra.isEmpty()) line.add("extra", extra.size() == 1 ? extra.get(0) : extra);
        Defaults defaults = Defaults.of(trader, pool);
        if (offer.getMaxUses() != Defaults.limit(wanted)) line.addProperty("limit", offer.getMaxUses());
        if (offer.getXp() != defaults.xp(wanted)) line.addProperty("xp", offer.getXp());
        if (offer.getPriceMultiplier() != defaults.priceMultiplier()) line.addProperty("price_multiplier", offer.getPriceMultiplier());

        TraderEntry read = read(player, trader, pool, line, wanted);
        List<MerchantOffer> again = read == null ? List.of() : read.roll(trader, null, RandomSource.create());
        return again.size() == 1 && TraderEntry.sameTerms(again.getFirst(), offer) ? line : null;
    }

    private static JsonObject item(ServerPlayer player, JsonObject json, ItemStack stack) {
        json.addProperty("item", BuiltInRegistries.ITEM.getKey(stack.getItem()).toString());
        if (stack.getCount() != 1) json.addProperty("count", stack.getCount());
        if (!stack.getComponentsPatch().isEmpty()) {
            DataComponentPatch.CODEC.encodeStart(player.registryAccess().createSerializationContext(JsonOps.INSTANCE), stack.getComponentsPatch()).result().ifPresent(data -> json.add("components", data));
        }
        return json;
    }

    /** Reads single lines the way a file is read. */
    @Nullable
    private static TraderEntry read(ServerPlayer player, ResourceLocation trader, String pool, JsonObject line, boolean wanted) {
        JsonArray lines = new JsonArray();
        lines.add(line);
        JsonObject group = new JsonObject();
        group.add(wanted ? "buys" : "sells", lines);
        List<TraderEntry> entries = read(player, trader, pool, group);
        return entries.size() == 1 ? entries.getFirst() : null;
    }

    private static List<TraderEntry> read(ServerPlayer player, ResourceLocation trader, String pool, JsonObject group) {
        JsonObject file = new JsonObject(), pools = new JsonObject();
        file.addProperty("trader", trader.toString());
        pools.add(pool, group);
        file.add(Traders.isProfession(trader) ? "levels" : "groups", pools);
        TraderFile read = new TraderFileReader("", player.registryAccess(), id -> true, new Report()).read(file);
        return read == null ? List.of() : List.copyOf(read.entries().values());
    }

    /**
     * Entries that only differ in price or count get a written id. Otherwise their names would come from exactly these values,
     * and changing the price would turn them into something new.
     */
    private static void nameTwins(ServerPlayer player, ResourceLocation trader, String pool, String id, JsonObject json) {
        List<TraderEntry> entries = read(player, trader, pool, json);
        for (TraderEntry entry : entries) {
            if (entry.goods() instanceof TraderEntry.Goods.Original) continue;
            List<TraderEntry> twins = entries.stream().filter(other -> other.buys() == entry.buys() && other.goods().equals(entry.goods())).toList();
            if (twins.size() < 2) continue;
            int number = IntStream.range(0, twins.size()).filter(i -> twins.get(i) == entry).findFirst().orElseThrow() + 1;
            entry.raw().addProperty("id", id + "/" + ((TraderEntry.Goods.Single) entry.goods()).item().unwrapKey().orElseThrow().location().getPath() + "_" + number);
        }
    }
}

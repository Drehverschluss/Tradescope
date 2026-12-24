package com.drehverschluss.tradescope.trader;

import com.drehverschluss.tradescope.Constants;
import com.drehverschluss.tradescope.trader.OriginalOffers.Original;
import com.drehverschluss.tradescope.trader.OriginalOffers.OriginalPool;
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
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;
import javax.annotation.Nullable;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.npc.VillagerData;
import net.minecraft.world.entity.npc.VillagerType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.trading.Merchant;
import net.minecraft.world.item.trading.MerchantOffer;

/**
 * Writes start files: what a trader offers without a file, ready to be changed. Every normal entry is asked for offers many
 * times. If they are always the same it becomes a line with item and price, otherwise the line refers to the original entry and
 * stays random. A line is only written if reading it again gives the very same offer.
 */
public final class TraderExport {
    /** Often enough to notice anything random, a multiple of the seven villager types. */
    private static final int SAMPLES = 42;

    private TraderExport() {}

    public enum Outcome { WRITTEN, HAS_FILE, UNKNOWN, FAILED }

    /** @param file the new file, or the one that is there already */
    public record Result(ResourceLocation trader, Outcome outcome, String file, int entries, int originals) {}

    /** Apotheosis and others look for the nearest player, so there has to be one. */
    public static Result write(ServerPlayer player, ResourceLocation trader) {
        TraderFile used = TraderFiles.file(trader);
        if (used != null) return new Result(trader, Outcome.HAS_FILE, used.source(), 0, 0);
        Path path = TraderFiles.folder().resolve(trader.toString().replace(':', '_').replace('/', '_') + ".json");
        String shown = "config/tradescope/traders/" + path.getFileName();
        if (Files.exists(path)) return new Result(trader, Outcome.HAS_FILE, shown, 0, 0);
        int[] counts = new int[2];
        JsonObject file = create(player, trader, counts);
        if (file == null) return new Result(trader, Outcome.UNKNOWN, "", 0, 0);
        try {
            Files.createDirectories(path.getParent());
            Files.writeString(path, TraderFileWriter.write(file), java.nio.file.StandardOpenOption.CREATE_NEW);
        } catch (IOException e) {
            Constants.LOG.error("Cannot write {}", path, e);
            return new Result(trader, Outcome.FAILED, shown, 0, 0);
        }
        return new Result(trader, Outcome.WRITTEN, shown, counts[0], counts[1]);
    }

    /** Null if nothing is known about the normal offers of this trader. */
    @Nullable
    static JsonObject create(ServerPlayer player, ResourceLocation trader, int[] counts) {
        Map<String, OriginalPool> pools = OriginalOffers.pools(trader, player.level().enabledFeatures());
        if (pools.isEmpty()) return null;
        JsonObject file = new JsonObject(), all = new JsonObject();
        file.addProperty("trader", trader.toString());
        file.addProperty("mode", "replace");
        boolean profession = Traders.isProfession(trader);
        file.add(profession ? "levels" : "groups", all);
        pools.forEach((name, pool) -> {
            JsonObject json = new JsonObject();
            if (pool.chance() < 1) json.addProperty("group_chance", pool.chance());
            json.add("pick", pick(pool.pick()));
            JsonArray sells = new JsonArray(), buys = new JsonArray();
            for (Original original : pool.entries()) {
                List<MerchantOffer> samples = original.map() ? List.of() : samples(player, trader, profession ? Integer.parseInt(name) : 1, original);
                boolean wanted = !samples.isEmpty() && samples.stream().allMatch(offer -> isEmeralds(offer.getResult()) && !isEmeralds(offer.getBaseCostA()));
                JsonObject line = samples.size() < SAMPLES || !samples.stream().allMatch(offer -> TraderEntry.sameTerms(offer, samples.getFirst())) ? null
                    : line(player, samples.getFirst(), wanted, trader, name);
                if (line == null) {
                    line = new JsonObject();
                    line.addProperty("original", original.key());
                    counts[1]++;
                }
                (wanted ? buys : sells).add(line);
                counts[0]++;
            }
            if (!sells.isEmpty()) json.add("sells", sells);
            if (!buys.isEmpty()) json.add("buys", buys);
            nameTwins(player, trader, name, json);
            all.add(name, json);
        });
        return file;
    }

    private static JsonElement pick(Pick pick) {
        if (pick.min() == pick.max()) return new com.google.gson.JsonPrimitive(pick.min());
        JsonArray range = new JsonArray();
        range.add(pick.min());
        range.add(pick.max());
        return range;
    }

    /** What this entry offers to traders of all kinds; fewer than asked for if it sometimes offers nothing. */
    private static List<MerchantOffer> samples(ServerPlayer player, ResourceLocation trader, int level, Original original) {
        List<VillagerType> types = BuiltInRegistries.VILLAGER_TYPE.stream().toList();
        List<MerchantOffer> samples = new ArrayList<>();
        RandomSource random = RandomSource.create();
        try {
            for (int i = 0; i < Math.max(SAMPLES, 2 * types.size()); i++) {
                Merchant merchant = merchant(player, trader, level, types.get(i % types.size()));
                MerchantOffer offer = merchant == null ? null : original.create(merchant, random);
                if (offer == null) break;
                samples.add(offer);
            }
        } catch (RuntimeException | LinkageError e) {
            Constants.LOG.warn("The original offer {} of {} failed: {}", original.key(), trader, e.toString());
            return List.of();
        }
        return samples;
    }

    /** A merchant that never enters the world. */
    @Nullable
    private static Merchant merchant(ServerPlayer player, ResourceLocation trader, int level, VillagerType type) {
        Entity entity;
        if (Traders.isProfession(trader)) {
            Villager villager = new Villager(EntityType.VILLAGER, player.level(), type);
            villager.setVillagerData(new VillagerData(type, BuiltInRegistries.VILLAGER_PROFESSION.get(trader), level));
            entity = villager;
        } else {
            entity = BuiltInRegistries.ENTITY_TYPE.get(trader).create(player.level());
        }
        if (entity != null) entity.setPos(player.position());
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
    private static void nameTwins(ServerPlayer player, ResourceLocation trader, String pool, JsonObject json) {
        List<TraderEntry> entries = read(player, trader, pool, json);
        for (TraderEntry entry : entries) {
            if (entry.goods() instanceof TraderEntry.Goods.Original) continue;
            List<TraderEntry> twins = entries.stream().filter(other -> other.buys() == entry.buys() && other.goods().equals(entry.goods())).toList();
            if (twins.size() < 2) continue;
            int number = IntStream.range(0, twins.size()).filter(i -> twins.get(i) == entry).findFirst().orElseThrow() + 1;
            entry.raw().addProperty("id", pool + "/" + ((TraderEntry.Goods.Single) entry.goods()).item().unwrapKey().orElseThrow().location().getPath() + "_" + number);
        }
    }
}

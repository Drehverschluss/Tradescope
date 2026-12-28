package com.drehverschluss.tradescope.trader;

import com.drehverschluss.tradescope.Constants;
import com.drehverschluss.tradescope.platform.Services;
import com.drehverschluss.tradescope.server.Reroll;
import com.drehverschluss.tradescope.stall.StallWorker;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import javax.annotation.Nullable;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.npc.AbstractVillager;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.inventory.MerchantMenu;
import net.minecraft.world.item.trading.Merchant;
import net.minecraft.world.item.trading.MerchantOffers;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.storage.LevelResource;

/**
 * "New offers for all librarians": merchants that are loaded follow at once, all others as soon as somebody asks for their offers, wherever they were in the meantime. The world
 * remembers the number of the last order for each level, a merchant the number of the last one it has followed. Server thread only, except {@link #check}.
 */
public final class RollOrders extends SavedData {
    private static final String FILE = Constants.MOD_ID + "_rolls";
    /** Every merchant of the kind looks after itself: offers whose entry is gone. */
    private static final String ANY = "";
    /** The number of the last order by trader, for every thread: villagers of new villages roll their offers while the world is made. */
    private static volatile Map<ResourceLocation, Long> latest = Map.of();
    /** Merchants are made and asked while one of them is looked at. */
    private static boolean busy;

    /** Number of the last order by trader and level or group. */
    private final Map<ResourceLocation, Map<String, Long>> orders = new HashMap<>();
    /** What the levels that have changed since the last order were drawn from then, as a check sum. */
    private final Map<ResourceLocation, Map<String, String>> before = new HashMap<>();
    private long last;

    private RollOrders() {}

    @Nullable
    private static RollOrders of(@Nullable MinecraftServer server) {
        if (server == null || server.overworld() == null) return null; // the world is just being made
        return server.overworld().getDataStorage().computeIfAbsent(new Factory<>(RollOrders::new, RollOrders::load, DataFixTypes.SAVED_DATA_COMMAND_STORAGE), FILE);
    }

    /** As soon as there is a world, before anything in it is made or loaded. */
    public static void ready(MinecraftServer server) {
        RollOrders orders = of(server);
        if (orders != null) orders.tell();
    }

    public static void stopped() {
        latest = Map.of();
    }

    private void tell() {
        Map<ResourceLocation, Long> all = new HashMap<>();
        orders.forEach((trader, numbers) -> all.put(trader, numbers.get(ANY)));
        latest = Map.copyOf(all);
    }

    // ---------------------------------------------------------------- what has changed

    /** The files of a trader were read again. */
    static void note(MinecraftServer server, ResourceLocation trader, @Nullable TraderFile old, @Nullable TraderFile now) {
        RollOrders orders = of(server);
        if (orders == null || Traders.isOwn(trader) && (old == null || TraderOffers.isFixed(old)) && (now == null || TraderOffers.isFixed(now))) return; // they always have what stands in their file
        Set<String> pools = new HashSet<>(old == null ? Set.of() : old.pools().keySet());
        if (now != null) pools.addAll(now.pools().keySet());
        Map<String, String> known = orders.before.computeIfAbsent(trader, id -> new TreeMap<>());
        for (String pool : pools) {
            String was = sum(old, pool), is = sum(now, pool);
            if (!was.equals(is) && known.putIfAbsent(pool, was) == null) orders.setDirty();
            if (is.equals(known.get(pool))) { // changed and changed back
                known.remove(pool);
                orders.setDirty();
            }
        }
        if (known.isEmpty()) orders.before.remove(trader);
    }

    /** What decides which offers come out of a level. Prices, numbers and conditions reach every merchant without a roll. */
    private static String sum(@Nullable TraderFile file, String name) {
        TraderFile.Pool pool = file == null ? null : file.pools().get(name);
        if (pool == null) return ANY;
        StringBuilder text = new StringBuilder().append(file.add()).append(pool.most());
        for (TraderFile.Pool part : pool.parts()) {
            text.append('|').append(part.chance()).append(part.pick()).append(part.pickSells()).append(part.pickBuys());
            for (TraderEntry entry : part.all()) {
                text.append(';').append(entry.id()).append(entry.weight()).append(entry.kinds().only().stream().sorted().toList()).append(entry.kinds().except().stream().sorted().toList());
                for (String key : List.of("item", "components", "tag", "original")) text.append(',').append(entry.raw().get(key));
            }
        }
        return TraderFileReader.sum(text.toString());
    }

    /** Do other offers come out of these two? Not if only prices, numbers or conditions are different. */
    static boolean differs(@Nullable TraderFile one, @Nullable TraderFile other) {
        Set<String> pools = new HashSet<>(one == null ? Set.of() : one.pools().keySet());
        if (other != null) pools.addAll(other.pools().keySet());
        return pools.stream().anyMatch(pool -> !sum(one, pool).equals(sum(other, pool)));
    }

    /** Levels or groups all merchants of this kind need new offers for since the last order. */
    static List<String> changed(MinecraftServer server, ResourceLocation trader) {
        RollOrders orders = of(server);
        return orders == null ? List.of() : List.copyOf(new TreeSet<>(orders.before.getOrDefault(trader, Map.of()).keySet()));
    }

    // ---------------------------------------------------------------- the order

    /** @param rolled merchants with new offers, @param unclear merchants that kept theirs because nobody can tell what belongs to which level */
    public record Done(List<String> pools, int rolled, int unclear) {}

    /** All merchants of a kind, now or later. Whoever calls this has checked that the player may do it. */
    public static Done give(ServerPlayer player, ResourceLocation trader) {
        MinecraftServer server = player.server;
        RollOrders orders = of(server);
        List<String> pools = changed(server, trader);
        // Never the same number twice, also if the server dies before the world is saved.
        long number = orders.last = Math.max(orders.last + 1, System.currentTimeMillis());
        Map<String, Long> mine = orders.orders.computeIfAbsent(trader, id -> new TreeMap<>());
        mine.put(ANY, number);
        for (String pool : pools) mine.put(pool, number);
        orders.before.remove(trader);
        orders.setDirty();
        orders.tell();
        orders.save(server.getWorldPath(LevelResource.ROOT).resolve("data").resolve(FILE + ".dat").toFile(), server.registryAccess());

        List<Merchant> here = new ArrayList<>();
        for (ServerLevel level : server.getAllLevels()) for (Entity entity : level.getAllEntities()) if (entity instanceof Merchant merchant && trader.equals(Traders.idOf(merchant))) here.add(merchant);
        StallWorker.forEachMerchant(merchant -> { if (trader.equals(Traders.idOf(merchant))) here.add(merchant); });
        List<ServerPlayer> customers = server.getPlayerList().getPlayers().stream().filter(one -> one.containerMenu instanceof MerchantMenu menu && trader.equals(Traders.idOf(menu.trader))).toList();
        customers.forEach(one -> here.add(((MerchantMenu) one.containerMenu).trader)); // one inside of a block is nowhere else
        int rolled = 0, unclear = 0;
        List<Merchant> fresh = new ArrayList<>();
        for (Merchant merchant : new java.util.LinkedHashSet<>(here)) {
            if (!(merchant instanceof Rolled own) || own.tradescope$rolled() >= number) continue;
            LevelRolls.Outcome outcome = follow(merchant, own, own.tradescope$rolled(), player);
            if (outcome == LevelRolls.Outcome.ROLLED) {
                rolled++;
                fresh.add(merchant);
            }
            if (outcome == LevelRolls.Outcome.UNCLEAR) unclear++;
        }
        for (ServerPlayer one : customers) if (fresh.contains(((MerchantMenu) one.containerMenu).trader)) Reroll.shown(one, (MerchantMenu) one.containerMenu);
        Constants.LOG.info("{} has ordered new offers for all traders of the kind {}, {}: {} have them already, {} keep theirs because it is not clear which ones are meant, all others get them as soon as they are loaded",
            player.getGameProfile().getName(), trader, pools.isEmpty() ? "whatever is not in the file any more" : (Traders.hasLevels(trader) ? "levels " : "groups ") + String.join(", ", pools), rolled, unclear);
        return new Done(pools, rolled, unclear);
    }

    /** Only one merchant gets new offers for what has changed. False if it is not clear which offers that are. */
    public static boolean renew(ServerPlayer player, Merchant merchant) {
        return renew(merchant, new HashSet<>(changed(player.server, Traders.idOf(merchant))), player) != LevelRolls.Outcome.UNCLEAR;
    }

    /**
     * Call before the offers of a merchant are used, in any thread. One that already has some only follows in the thread of the server, otherwise the next time.
     *
     * @param hasOffers false if it is just about to get its first ones
     */
    public static void check(Merchant merchant, Rolled own, boolean hasOffers) {
        Map<ResourceLocation, Long> all = latest;
        ResourceLocation trader = all.isEmpty() ? null : Traders.idOf(merchant);
        Long number = trader == null ? null : all.get(trader);
        if (number == null) return;
        MinecraftServer server = ((Entity) merchant).getServer();
        boolean main = server != null && server.isSameThread();
        if (main && busy) return;
        if (!hasOffers) own.tradescope$rolled(number);
        else if (main && own.tradescope$rolled() < number) follow(merchant, own, own.tradescope$rolled(), null);
    }

    /** The number a merchant gets that has only new offers. */
    public static void isNew(Merchant merchant) {
        if (merchant instanceof Rolled own) check(merchant, own, false);
    }

    private static LevelRolls.Outcome follow(Merchant merchant, Rolled own, long from, @Nullable ServerPlayer player) {
        MinecraftServer server = ((Entity) merchant).getServer();
        Map<String, Long> mine = of(server).orders.get(Traders.idOf(merchant));
        Set<String> pools = new HashSet<>();
        mine.forEach((pool, number) -> { if (number > from) pools.add(pool); });
        pools.remove(ANY);
        ServerPlayer somebody = player != null ? player : server.getPlayerList().getPlayers().stream().findFirst().orElse(null);
        LevelRolls.Outcome outcome = renew(merchant, pools, somebody);
        if (outcome == LevelRolls.Outcome.LATER) return outcome;
        own.tradescope$rolled(mine.get(ANY)); // also if it was not clear: nobody is asked twice
        if (outcome == LevelRolls.Outcome.UNCLEAR) Constants.LOG.info("{} keeps its offers, it is not clear which ones belong to the levels {}", merchant, pools);
        return outcome;
    }

    private static LevelRolls.Outcome renew(Merchant merchant, Set<String> pools, @Nullable ServerPlayer player) {
        busy = true;
        try {
            MerchantOffers offers = merchant.getOffers();
            if (merchant instanceof Villager villager) return LevelRolls.renew(villager, offers, pools, player);
            // Nobody else has levels, and none of them lives for long.
            TraderFile file = TraderFiles.file(Traders.idOf(merchant));
            boolean old = !pools.isEmpty() || offers.stream().map(OfferMark::of).anyMatch(mark -> mark == null ? file != null && !file.add() : TraderFiles.entry(merchant, mark) == null);
            if (!old) return LevelRolls.Outcome.NOTHING;
            if (merchant instanceof Rerollable other) {
                other.tradescope$forgetOffers();
                merchant.getOffers();
            } else if (merchant instanceof AbstractVillager one) Reroll.roll(one);
            return LevelRolls.Outcome.ROLLED;
        } finally {
            busy = false;
        }
    }

    /** A villager has become a zombie or is healed: it keeps its offers, so it also keeps what it has followed. */
    public static void converted(Entity from, Entity to) {
        long number = from instanceof Rolled one ? one.tradescope$rolled() : Services.PLATFORM.persistentData(from).getLong(Rolled.KEY);
        if (number <= 0) return;
        if (to instanceof Rolled one) one.tradescope$rolled(number);
        else Services.PLATFORM.persistentData(to).putLong(Rolled.KEY, number);
    }

    // ---------------------------------------------------------------- saving

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        CompoundTag all = new CompoundTag(), changes = new CompoundTag();
        orders.forEach((trader, numbers) -> {
            CompoundTag one = new CompoundTag();
            numbers.forEach((pool, number) -> one.putLong("/" + pool, number));
            all.put(trader.toString(), one);
        });
        before.forEach((trader, pools) -> {
            CompoundTag one = new CompoundTag();
            pools.forEach((pool, sum) -> one.putString("/" + pool, sum));
            changes.put(trader.toString(), one);
        });
        tag.put("orders", all);
        tag.put("changes", changes);
        tag.putLong("last", last);
        return tag;
    }

    private static RollOrders load(CompoundTag tag, HolderLookup.Provider registries) {
        RollOrders data = new RollOrders();
        data.last = tag.getLong("last");
        CompoundTag all = tag.getCompound("orders"), changes = tag.getCompound("changes");
        for (String trader : all.getAllKeys()) {
            ResourceLocation id = ResourceLocation.tryParse(trader);
            Map<String, Long> numbers = new TreeMap<>();
            for (String pool : all.getCompound(trader).getAllKeys()) numbers.put(pool.substring(1), all.getCompound(trader).getLong(pool));
            if (id != null && numbers.containsKey(ANY)) data.orders.put(id, numbers);
        }
        for (String trader : changes.getAllKeys()) {
            ResourceLocation id = ResourceLocation.tryParse(trader);
            Map<String, String> pools = new TreeMap<>();
            for (String pool : changes.getCompound(trader).getAllKeys()) pools.put(pool.substring(1), changes.getCompound(trader).getString(pool));
            if (id != null && !pools.isEmpty()) data.before.put(id, pools);
        }
        return data;
    }
}

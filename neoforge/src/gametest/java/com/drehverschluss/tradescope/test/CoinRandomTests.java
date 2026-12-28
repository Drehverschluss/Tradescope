package com.drehverschluss.tradescope.test;

import static com.drehverschluss.tradescope.test.CoinTests.coin;
import static com.drehverschluss.tradescope.test.CoinTests.coins;
import static com.drehverschluss.tradescope.test.CoinTests.owned;
import static com.drehverschluss.tradescope.test.CoinTests.purse;
import static com.drehverschluss.tradescope.test.CoinTests.server;
import static com.drehverschluss.tradescope.test.Deals.offer;
import static com.drehverschluss.tradescope.test.Scene.check;
import static com.drehverschluss.tradescope.test.Scene.same;

import com.drehverschluss.tradescope.coin.Coins;
import com.drehverschluss.tradescope.config.ServerConfig;
import com.drehverschluss.tradescope.config.ServerConfig.Extra;
import com.drehverschluss.tradescope.limit.Funds;
import com.drehverschluss.tradescope.limit.MerchantFunds;
import com.drehverschluss.tradescope.network.PurseRequest;
import com.drehverschluss.tradescope.network.PurseRequest.Chosen;
import com.drehverschluss.tradescope.network.TradeRequest;
import com.drehverschluss.tradescope.sale.OfferSale;
import com.drehverschluss.tradescope.trade.Fraction;
import com.drehverschluss.tradescope.trade.SlotUse;
import com.drehverschluss.tradescope.trade.Started;
import com.drehverschluss.tradescope.trade.TradeLine;
import com.drehverschluss.tradescope.trade.TradeReason;
import com.drehverschluss.tradescope.trader.OfferMark;
import com.drehverschluss.tradescope.trader.Traders;
import com.drehverschluss.tradescope.wanted.WantedOffers;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.SplittableRandom;
import java.util.TreeMap;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.trading.ItemCost;
import net.minecraft.world.item.trading.MerchantOffer;

/**
 * Two players with coins, two merchants and everything that can happen in between: limits, funds, sales, found items, single pieces, the window of the game, new days, saving, dying and
 * another currency in the middle of it. All prices are worked out once more from what stands in the offers.
 */
final class CoinRandomTests {
    private static final long SEED = Long.getLong("tradescope.seed", 2020);
    private static final int SEQUENCES = Math.max(20, Integer.getInteger("tradescope.sequences", 1000) / 4);
    private static final String FILE = """
        {'trader': 'minecraft:butcher', 'levels': {'1': {'sells': [{'item': 'minecraft:cooked_beef', 'count': 3, 'price': 0.7}, {'item': 'minecraft:saddle', 'price': 1.5}],
            'buys': [{'item': 'minecraft:apple', 'count': 3, 'price': 0.7}, {'item': 'minecraft:wheat', 'count': 10, 'price': 1.3}, {'item': 'minecraft:emerald', 'price': 0.5}]}}}""";

    private CoinRandomTests() {}

    static void register() {
        TestList.add("coin31_random_rpg", scene -> random(scene, true));
        TestList.add("coin32_random_vanilla", scene -> random(scene, false));
    }

    /** What a player has got from one kind of merchant today. */
    private static final class Today {
        private final Map<String, Fraction> pieces = new HashMap<>(), money = new HashMap<>();
    }

    private static final class Run {
        private final Scene scene;
        private final SplittableRandom random;
        private final boolean rpg;
        private final List<Bot> bots = new ArrayList<>();
        private final Map<Bot, Today> today = new IdentityHashMap<>();
        private final Map<Bot, Villager> open = new IdentityHashMap<>();
        private List<Villager> villagers = List.of();
        private String what = "";
        private final Map<String, Integer> done = new TreeMap<>();

        private Run(Scene scene, SplittableRandom random, boolean rpg) {
            this.scene = scene;
            this.random = random;
            this.rpg = rpg;
        }

        private void note(String kind) {
            done.merge(kind, 1, Integer::sum);
        }
    }

    private static void random(Scene scene, boolean rpg) {
        Run run = new Run(scene, new SplittableRandom(SEED + (rpg ? 0 : 1)), rpg);
        try {
            for (int sequence = 0; sequence < SEQUENCES; sequence++) {
                begin(run);
                for (int step = 0; step < 16; step++) {
                    run.what = "seed " + SEED + ", sequence " + sequence + ", step " + step;
                    step(run);
                }
                end(run);
            }
        } finally {
            Files.delete();
            FoundTests.off();
            LimitTests.off(scene);
            CoinTests.off(server(scene));
            com.drehverschluss.tradescope.trader.TraderFiles.apply(server(scene));
        }
        TestMod.LOG.info("[INFO] coins, preset {}: {}", rpg ? "rpg" : "vanilla", run.done);
        if (rpg && SEQUENCES >= 250) check(run.done.getOrDefault("short", 0) > 0, "the funds were never short");
        for (String kind : rpg ? List.of("trade", "sale", "single", "found", "game", "day", "refused", "emeralds") : List.of("trade", "single", "game", "refused", "emeralds"))
            check(run.done.getOrDefault(kind, 0) > 0, "it never came to: " + kind);
    }

    private static void begin(Run run) {
        Scene scene = run.scene;
        scene.removeMerchants();
        scene.clearGround();
        LimitTests.on(scene);
        if (run.done.isEmpty()) {
            CoinTests.on(server(scene));
            same(FoundTests.on(scene, "{'values': {'minecraft:trident': 0.77, 'minecraft:mace': 2.35}, 'buyers': {'minecraft:farmer': ['#minecraft:enchantable/trident', '#minecraft:enchantable/mace']}}"), List.of(), "values");
            Files.use(scene, "butcher", FILE);
        }
        ServerConfig.PRESET.set(run.rpg ? ServerConfig.Preset.RPG : ServerConfig.Preset.VANILLA); // the helper above may have set another one
        if (run.rpg) {
            for (var one : List.of(ServerConfig.DAILY_LIMIT, ServerConfig.STEADY_PRICES, ServerConfig.DISCOUNT_LIMIT)) one.set(Extra.AUTOMATIC);
            ServerConfig.SALE_CHANCE.set(80.0);
            ServerConfig.SALE_LEVEL.set(1);
            ServerConfig.SALE_GOODS.set(1 + run.random.nextInt(4));
            ServerConfig.REGULAR_DAYS.set(1 + run.random.nextInt(2));
            int funds = run.random.nextBoolean() ? 1 + run.random.nextInt(2) : 16;
            ServerConfig.FUNDS_BY_LEVEL.set(List.of(funds, funds, funds, funds, funds));
        } else for (var one : List.of(ServerConfig.DAILY_LIMIT, ServerConfig.STEADY_PRICES, ServerConfig.DISCOUNT_LIMIT)) one.set(Extra.AUTOMATIC);
        ServerConfig.CURRENCY.set(run.rpg ? ServerConfig.Money.AUTOMATIC : ServerConfig.Money.COINS);
        com.drehverschluss.tradescope.coin.CurrencyFile.tick(server(scene));
        for (var one : List.of(ServerConfig.BUY_FOUND_ITEMS, ServerConfig.SALES, ServerConfig.REGULAR_SALES)) one.set(Extra.AUTOMATIC); // the test of found items turns them off
        SaleTests.oldVillage(scene, 1, 0);
        SaleTests.ready(scene);

        Villager farmer = scene.villager("minecraft:farmer", 1, Deals.of(offer(new ItemCost(Items.WHEAT, 20), null, new ItemStack(Items.EMERALD), 16, 2), offer(new ItemCost(Items.EMERALD, 1), null, new ItemStack(Items.BREAD, 6), 16, 1),
            offer(new ItemCost(Items.EMERALD, 1 + run.random.nextInt(9)), null, new ItemStack(Items.CAKE), 12, 1), offer(new ItemCost(Items.EMERALD, 64), new ItemCost(Items.EMERALD, 7), new ItemStack(Items.BELL), 5, 1),
            offer(new ItemCost(Items.COBBLESTONE, 10), null, new ItemStack(Items.CLAY_BALL, 5), 12, 1), offer(new ItemCost(Items.EMERALD, 1), new ItemCost(Items.COBBLESTONE, 10), new ItemStack(Items.CLAY_BALL, 10), 12, 1)));
        Villager butcher = scene.villager("minecraft:butcher", 1, null);
        butcher.setOffers(new net.minecraft.world.item.trading.MerchantOffers());
        Mods.call(butcher, "tradescope$updateTrades");
        run.villagers = List.of(farmer, butcher);
        while (run.bots.size() < 2) run.bots.add(scene.bot());
        run.open.clear();
        for (int i = 0; i < 2; i++) {
            Bot bot = run.bots.get(i);
            run.today.put(bot, new Today());
            LimitTests.bought(bot).load(new CompoundTag());
            stock(run, bot);
            purse(bot.player(), run.random.nextInt(5) == 0 ? 9_999_999 - run.random.nextInt(100) : run.random.nextInt(4000));
            open(run, bot, run.villagers.get(i));
        }
    }

    private static void stock(Run run, Bot bot) {
        bot.player().getInventory().clearContent();
        for (int slot = 0; slot < 36; slot++) bot.set(slot, switch (run.random.nextInt(19)) {
            case 0, 1 -> new ItemStack(Items.WHEAT, 1 + run.random.nextInt(64));
            case 2 -> new ItemStack(Items.APPLE, 1 + run.random.nextInt(64));
            case 3 -> new ItemStack(Items.EMERALD, 1 + run.random.nextInt(64));
            case 4 -> new ItemStack(Items.COBBLESTONE, 1 + run.random.nextInt(64));
            case 5 -> coins(List.of(Coins.BRONZE, Coins.SILVER, Coins.GOLD).get(run.random.nextInt(3)), 1 + run.random.nextInt(64));
            case 6, 7, 8 -> new ItemStack(run.random.nextBoolean() ? Items.TRIDENT : Items.MACE);
            default -> ItemStack.EMPTY;
        });
        bot.tick();
    }

    private static void end(Run run) {
        for (Bot bot : run.bots) if (bot.player().containerMenu != bot.player().inventoryMenu) bot.close();
    }

    private static void open(Run run, Bot bot, Villager villager) {
        if (bot.player().containerMenu != bot.player().inventoryMenu) bot.close();
        run.open.remove(bot);
        if (villager.isTrading()) return;
        if (bot.open(villager)) run.open.put(bot, villager);
        bot.tick();
    }

    // ---------------------------------------------------------------- one step

    private static void step(Run run) {
        SplittableRandom random = run.random;
        Bot bot = run.bots.get(random.nextInt(2));
        Bot other = run.bots.get(bot == run.bots.getFirst() ? 1 : 0);
        long foreign = owned(other.player());
        int emeralds = count(bot, Items.EMERALD);
        long before = owned(bot.player());
        int kind = random.nextInt(24);
        boolean trades = false;
        if (kind < 13) trades = trade(run, bot);
        else if (kind < 15) trades = game(run, bot);
        else if (kind == 15) {
            PurseRequest request = switch (random.nextInt(3)) {
                case 0 -> PurseRequest.storeAll();
                case 1 -> PurseRequest.store(random.nextInt(-2, 40));
                default -> PurseRequest.take(List.of(new Chosen(coin(Coins.GOLD), random.nextInt(-1, 8)), new Chosen(coin(Coins.SILVER), random.nextInt(80)), new Chosen(coin(Coins.BRONZE), random.nextInt(200))));
            };
            CoinTests.request(bot, request);
        } else if (kind == 16 && run.rpg) {
            LimitTests.sunrise(run.scene);
            run.today.values().forEach(day -> { day.pieces.clear(); day.money.clear(); });
            for (Bot one : run.bots) one.tick();
            run.note("day");
        } else if (kind == 17) run.villagers.get(random.nextInt(2)).restock();
        else if (kind == 18) {
            MerchantOffer offer = run.villagers.getFirst().getOffers().get(random.nextInt(4));
            offer.setSpecialPriceDiff(random.nextInt(-4, 3));
        } else if (kind == 19) {
            Villager next = run.villagers.get(random.nextInt(2));
            open(run, bot, next);
        } else if (kind == 20) { // to emeralds and back while windows are open
            CoinTests.off(server(run.scene));
            for (Bot one : run.bots) one.tick();
            ServerConfig.CURRENCY.set(run.rpg ? ServerConfig.Money.AUTOMATIC : ServerConfig.Money.COINS);
            com.drehverschluss.tradescope.coin.CurrencyFile.tick(server(run.scene));
            SaleTests.ready(run.scene);
            for (Bot one : run.bots) one.tick();
        } else if (kind == 21) { // out of the file of the player
            ServerPlayer player = bot.player();
            CompoundTag saved = new CompoundTag();
            player.addAdditionalSaveData(saved);
            purse(player, 0);
            LimitTests.bought(bot).load(new CompoundTag());
            player.readAdditionalSaveData(saved);
            bot.tick();
        } else if (kind == 22 && run.open.get(bot) != null) { // the merchant is saved and read
            Villager villager = run.open.get(bot);
            bot.close();
            run.open.remove(bot);
            CompoundTag saved = new CompoundTag();
            villager.addAdditionalSaveData(saved);
            villager.readAdditionalSaveData(saved);
        } else stock(run, bot);
        String what = run.what + ", kind " + kind;
        boolean anew = kind > 21 || kind == 16 && !run.rpg; // other things in the inventory
        if (!trades && !anew) same(owned(bot.player()), before, what + ": the money");
        if (!trades && !anew) same(count(bot, Items.EMERALD), emeralds, what + ": the emeralds");
        same(owned(other.player()), foreign, what + ": the money of the other one");
        check(purse(bot.player()) >= 0 && purse(bot.player()) <= 9_999_999, what + ": the purse");
        check(run.scene.ground().isEmpty(), what + ": something on the ground: " + run.scene.ground());
        bot.tick();
        String ghost = bot.client.difference(bot.player());
        check(ghost == null, what + ": the client shows something else: " + ghost);
        same(bot.client.purse.money(), purse(bot.player()), what + ": the client knows the purse");
    }

    private static int count(Bot bot, Item item) {
        return bot.player().getInventory().countItem(item);
    }

    // ---------------------------------------------------------------- what everything should cost

    /** Bronze for one trade, above 0 if the player pays. Only out of what stands in the offer, its mark and the sale. */
    private static Fraction price(Run run, MerchantOffer offer) {
        OfferMark mark = OfferMark.of(offer);
        WantedOffers.Data data = WantedOffers.data(offer);
        Fraction written = data != null ? data.price() : mark == null ? null : mark.price();
        long pays = Ledger.worth(offer.getResult());
        if (pays > 0 && Ledger.worth(offer.getCostA()) == 0) return (written != null ? written : Fraction.of(pays)).times(-10);
        if (Ledger.worth(offer.getCostA()) == 0) return Fraction.ZERO;
        int base = offer.getItemCostA().count(), demand = run.rpg ? 0 : Math.max(0, (int) Math.floor((float) (base * offer.getDemand()) * offer.getPriceMultiplier())), now = Math.clamp(base + demand + offer.getSpecialPriceDiff(), 1, 64);
        if (run.rpg) now = Math.max(now, (base + 1) / 2);
        long second = Ledger.worth(offer.getCostB());
        Fraction first = Fraction.of(now), rounded = written == null ? Fraction.ZERO : Fraction.of(base + second).minus(written);
        OfferSale sale = OfferSale.of(offer);
        if (sale != null) {
            Fraction less = Fraction.of(Math.clamp(base + offer.getSpecialPriceDiff(), 1, 64)).minus(sale.less()), half = new Fraction(base, 2);
            if (less.compareTo(half) < 0) less = half;
            if (less.compareTo(sale.floor()) < 0) less = sale.floor();
            if (less.compareTo(first) < 0) first = less;
        }
        Fraction all = first.plus(Fraction.of(second)).minus(rounded);
        if (run.rpg && written != null && all.compareTo(written.dividedBy(2)) < 0) all = written.dividedBy(2);
        return all.times(10);
    }

    private static boolean isSingle(MerchantOffer offer) {
        long pays = Ledger.worth(offer.getResult());
        return offer.getCostB().isEmpty() && (Ledger.worth(offer.getCostA()) > 0 != pays > 0 || WantedOffers.data(offer) != null) || Ledger.worth(offer.getCostB()) > 0;
    }

    private static String key(Villager villager, MerchantOffer offer) {
        boolean sold = Ledger.worth(offer.getResult()) > 0;
        return Traders.idOf(villager) + " " + sold + " " + item(offer);
    }

    /** What it is about, for the limit. */
    private static Item item(MerchantOffer offer) {
        if (WantedOffers.data(offer) instanceof WantedOffers.Data data) return WantedOffers.wanted(data).items().findFirst().orElseThrow();
        return Ledger.worth(offer.getResult()) > 0 ? offer.getCostA().getItem() : offer.getResult().getItem();
    }

    // ---------------------------------------------------------------- trades

    private static boolean trade(Run run, Bot bot) {
        SplittableRandom random = run.random;
        Villager villager = run.open.get(bot);
        if (villager == null || !(bot.player().containerMenu instanceof net.minecraft.world.inventory.MerchantMenu)) {
            open(run, bot, run.villagers.get(random.nextInt(2)));
            return false;
        }
        com.drehverschluss.tradescope.sale.Sales.apply(bot.player(), villager); // whoever has a window open sees a new day at once
        var offers = WantedOffers.view(villager.getOffers());
        int[] used = new int[36];
        List<TradeLine> lines = new ArrayList<>();
        Fraction sum = Fraction.ZERO, bought = Fraction.ZERO;
        Map<Item, Long> change = new HashMap<>();
        Map<String, Fraction> pieces = new HashMap<>();
        Map<MerchantOffer, Fraction> trades = new IdentityHashMap<>();
        Map<MerchantOffer, Fraction> before = new IdentityHashMap<>();
        boolean single = false, sale = false;
        for (MerchantOffer offer : villager.getOffers()) before.put(offer, Fraction.of(offer.getUses()).plus(Started.of(offer)));
        for (int at : random.ints(1 + random.nextInt(4), 0, offers.size()).distinct().toArray()) {
            MerchantOffer own = villager.getOffers().get(at), offer = offers.get(at);
            boolean sells = Ledger.worth(own.getResult()) > 0;
            Item item = item(own);
            int bundle = sells || WantedOffers.data(own) != null ? offer.getCostA().getCount() : own.getResult().getCount();
            int count = 1 + random.nextInt(random.nextInt(4) == 0 ? 100 : bundle * 3);
            if (!isSingle(own)) count = (count + bundle - 1) / bundle * bundle;
            List<SlotUse> uses = new ArrayList<>();
            for (ItemStack cost : List.of(offer.getCostA(), offer.getCostB())) {
                if (cost.isEmpty() || Ledger.worth(cost) > 0 && WantedOffers.data(own) == null) continue;
                int open = cost.getCount() * count / bundle;
                change.merge(cost.getItem(), (long) -open, Long::sum);
                for (int slot = 0; slot < 36 && open > 0; slot++) {
                    int here = Math.min(open, bot.item(slot).is(cost.getItem()) ? bot.item(slot).getCount() - used[slot] : 0);
                    if (here <= 0) continue;
                    uses.add(Deals.use(bot, slot, here));
                    used[slot] += here;
                    open -= here;
                }
            }
            if (!sells) change.merge(item, (long) count, Long::sum);
            Fraction part = new Fraction(count, bundle), money = price(run, own).times(part);
            sum = sum.minus(money);
            if (money.signum() > 0) bought = bought.plus(money);
            trades.put(own, part);
            int normal = sells ? own.getItemCostA().count() : own.getResult().getCount();
            pieces.merge(key(villager, own), part.times(normal), Fraction::plus);
            single |= count % bundle != 0;
            sale |= OfferSale.of(own) != null;
            lines.add(TradeLine.of(at, offer, count, uses));
        }
        List<SlotUse> found = new ArrayList<>();
        if (run.rpg && villager == run.villagers.getFirst() && random.nextInt(2) == 0) for (int slot = 0; slot < 36 && found.size() < 2; slot++) {
            boolean trident = bot.item(slot).is(Items.TRIDENT);
            if (!trident && !bot.item(slot).is(Items.MACE)) continue;
            found.add(Deals.use(bot, slot, 1));
            change.merge(bot.item(slot).getItem(), -1L, Long::sum);
            sum = sum.plus(new Fraction(trident ? 77 : 235, 10));
        }
        long money = owned(bot.player());
        int experience = villager.getVillagerXp();
        Map<Item, Integer> items = new HashMap<>();
        for (Item item : List.of(Items.WHEAT, Items.APPLE, Items.EMERALD, Items.COBBLESTONE, Items.TRIDENT, Items.MACE, Items.BREAD, Items.CAKE, Items.BELL, Items.CLAY_BALL, Items.COOKED_BEEF, Items.SADDLE)) items.put(item, count(bot, item));
        long expected = sum.floor();
        Fraction funds = MerchantFunds.of(bot.player(), villager) instanceof Funds now ? now.money() : null;
        TradeReason reason = bot.answer(new TradeRequest(bot.containerId(), bot.revision(), lines, found));
        boolean isShort = false;
        if (reason == TradeReason.FUNDS_CHANGED) { // the player agrees to what there is
            long rest = funds.times(10).floor();
            check(expected > rest, run.what + ": it asks although there is enough: " + expected + " of " + rest);
            same(owned(bot.player()), money, run.what + ": nothing yet");
            reason = bot.answer(new TradeRequest(bot.containerId(), bot.revision(), lines, found, rest * 100));
            check(reason != TradeReason.FUNDS_CHANGED, run.what + ": agreed to " + rest);
            expected = rest;
            isShort = true;
        }
        bot.tick();
        String what = run.what + " " + reason + " " + lines + found + ", offers " + before.keySet().stream().map(one -> one.getItemCostA().count() + " special " + one.getSpecialPriceDiff() + " demand " + one.getDemand() + " price " + one.getCostA() + " bronze " + price(run, one)).toList();
        check(reason != TradeReason.INVALID_REQUEST && reason != TradeReason.OFFERS_CHANGED, what);
        if (!reason.ok()) {
            run.note("refused");
            same(owned(bot.player()), money, what + ": the money");
            items.forEach((item, count) -> same(count(bot, item), count, what + ": " + item));
            before.forEach((offer, uses) -> same(Fraction.of(offer.getUses()).plus(Started.of(offer)), uses, what + ": stock"));
            same(villager.getVillagerXp(), experience, what + ": experience");
            return true;
        }
        run.note("trade");
        if (single) run.note("single");
        if (sale) run.note("sale");
        if (!found.isEmpty()) run.note("found");
        if (isShort) run.note("short");
        if (change.getOrDefault(Items.EMERALD, 0L) < 0) run.note("emeralds");
        same(owned(bot.player()) - money, expected, what + ": the money for " + sum);
        items.forEach((item, count) -> same((long) count(bot, item) - count, change.getOrDefault(item, 0L), what + ": " + item));
        int learned = 0;
        for (Map.Entry<MerchantOffer, Fraction> one : trades.entrySet()) {
            Fraction then = before.get(one.getKey()).plus(one.getValue()), part = before.get(one.getKey());
            learned += (int) (then.floor() - part.floor()) * one.getKey().getXp();
            same(Started.of(one.getKey()), then.minus(Fraction.of(then.floor())), what + ": what is started");
        }
        same(villager.getVillagerXp() - experience, learned, what + ": experience only for whole trades");
        Today today = run.today.get(bot);
        if (run.rpg) {
            pieces.forEach((key, count) -> {
                Fraction all = today.pieces.merge(key, count, Fraction::plus);
                long most = key.contains("true") ? switch (key.substring(key.lastIndexOf(' ') + 1)) { case "minecraft:apple" -> 48; case "minecraft:wheat" -> key.contains("farmer") ? 320 : 160; default -> 16; } : Long.MAX_VALUE;
                check(all.compareTo(Fraction.of(most)) <= 0, what + ": more than a day allows: " + all + " of " + key);
            });
            if (expected > 0) {
                Fraction all = today.money.merge("" + Traders.idOf(villager), Fraction.of(expected), Fraction::plus);
                check(all.compareTo(Fraction.of(ServerConfig.FUNDS_BY_LEVEL.get().getFirst() * 10L)) <= 0, what + ": more than the funds: " + all);
            }
        }
        return true;
    }

    /** The window of the game: whole emeralds as silver. */
    private static boolean game(Run run, Bot bot) {
        Villager villager = run.open.get(bot);
        if (villager == null || !(bot.player().containerMenu instanceof net.minecraft.world.inventory.MerchantMenu menu)) return false;
        for (MerchantOffer offer : villager.getOffers()) if (OfferSale.of(offer) != null) return false; // rounded up there, see coin19
        int at = run.random.nextInt(villager.getOffers().size());
        MerchantOffer offer = villager.getOffers().get(at);
        for (int slot = 9; slot < 11; slot++) bot.set(slot, coins(Coins.SILVER, 64));
        for (int slot = 24; slot < 36; slot++) bot.set(slot, ItemStack.EMPTY); // room for everything that comes back when the window is closed
        bot.tick();
        Map<MerchantOffer, Integer> uses = new IdentityHashMap<>();
        for (MerchantOffer one : villager.getOffers()) uses.put(one, one.getUses());
        long money = owned(bot.player());
        int emeralds = count(bot, Items.EMERALD), experience = villager.getVillagerXp();
        Fraction paid = MerchantFunds.of(bot.player(), villager) instanceof Funds before ? before.money() : Fraction.ZERO;
        bot.selectOffer(at);
        bot.click(2, 0, ClickType.QUICK_MOVE);
        long learned = (villager.getVillagerXp() - experience) / Math.max(1, offer.getXp());
        bot.tick();
        bot.close();
        run.open.remove(bot);
        for (net.minecraft.world.entity.item.ItemEntity left : run.scene.ground()) bot.player().getInventory().add(left.getItem().copy()); // a player without a real connection gets the payment thrown at the feet
        run.scene.clearGround();
        bot.tick();
        if (learned > 0) run.note("game");
        same(count(bot, Items.EMERALD), emeralds, run.what + ": emeralds have no part in it");
        long each = Ledger.worth(offer.getResult()) > 0 && Ledger.worth(offer.getCostA()) == 0 ? 10 * Ledger.worth(offer.getResult()) : -10 * (Ledger.worth(offer.getCostA()) + Ledger.worth(offer.getCostB()));
        if (WantedOffers.data(offer) != null) each = 0;
        // Another offer can fit the same coins, but never one that costs nothing.
        if (learned > 0 && each != 0) check((owned(bot.player()) - money) % 10 == 0, run.what + ": " + (owned(bot.player()) - money) + " for " + learned + " x " + each);
        if (learned == 0) same(owned(bot.player()), money, run.what + ": nothing was traded");
        Today today = run.today.get(bot);
        if (run.rpg && owned(bot.player()) > money) today.money.merge("" + Traders.idOf(villager), Fraction.of(owned(bot.player()) - money), Fraction::plus);
        if (run.rpg && learned > 0) today.pieces.merge(key(villager, offer), Fraction.of(learned * (Ledger.worth(offer.getResult()) > 0 ? offer.getItemCostA().count() : offer.getResult().getCount())), Fraction::plus);
        check(paid.signum() >= 0, "");
        return true;
    }
}

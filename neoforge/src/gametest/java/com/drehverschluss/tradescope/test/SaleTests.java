package com.drehverschluss.tradescope.test;

import com.drehverschluss.tradescope.trade.Currency;
import java.util.stream.LongStream;
import static com.drehverschluss.tradescope.test.Deals.*;
import static com.drehverschluss.tradescope.test.LimitTests.*;
import static com.drehverschluss.tradescope.test.Scene.check;
import static com.drehverschluss.tradescope.test.Scene.same;

import com.drehverschluss.tradescope.config.ServerConfig;
import com.drehverschluss.tradescope.config.ServerConfig.Extra;
import com.drehverschluss.tradescope.limit.PriceRules;
import com.drehverschluss.tradescope.limit.TradeDay;
import com.drehverschluss.tradescope.limit.Village;
import com.drehverschluss.tradescope.limit.Villages;
import com.drehverschluss.tradescope.network.SaleSigns;
import com.drehverschluss.tradescope.network.TradeRequest;
import com.drehverschluss.tradescope.sale.RegularDays;
import com.drehverschluss.tradescope.sale.SaleEvents;
import com.drehverschluss.tradescope.sale.SaleInfo;
import com.drehverschluss.tradescope.sale.SaleState;
import com.drehverschluss.tradescope.sale.SaleWatch;
import com.drehverschluss.tradescope.sale.Sales;
import com.drehverschluss.tradescope.stall.StallData;
import com.drehverschluss.tradescope.stall.StallEntity;
import com.drehverschluss.tradescope.stall.Stalls;
import com.drehverschluss.tradescope.trade.Fraction;
import com.drehverschluss.tradescope.trade.SlotUse;
import com.drehverschluss.tradescope.trade.TradeLine;
import com.drehverschluss.tradescope.trade.TradeReason;
import com.drehverschluss.tradescope.trader.AllOffers;
import com.drehverschluss.tradescope.trader.AllOffers.Known;
import com.drehverschluss.tradescope.trader.OfferLocks;
import com.drehverschluss.tradescope.trader.TraderFiles;
import com.drehverschluss.tradescope.value.Demand;
import com.drehverschluss.tradescope.value.DemandKinds;
import com.drehverschluss.tradescope.value.FoundItems;
import com.drehverschluss.tradescope.value.PriceCheck;
import com.drehverschluss.tradescope.value.Resale;
import com.drehverschluss.tradescope.value.Values;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.inventory.MerchantMenu;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.trading.ItemCost;
import net.minecraft.world.item.trading.Merchant;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.item.trading.MerchantOffers;

/** Sales for everybody and for regular customers, and what merchants look for among found items. */
final class SaleTests {
    private SaleTests() {}

    static void register() {
        add("sale1_prices", SaleTests::prices);
        add("sale2_dice", SaleTests::dice);
        add("sale3_same_for_everybody", SaleTests::everybody);
        add("sale4_level", SaleTests::levels);
        add("sale5_until_sunrise", SaleTests::sunrises);
        add("sale6_with_other_discounts", SaleTests::together);
        add("sale7_never_saved", SaleTests::neverSaved);
        add("sale8_never_below", SaleTests::floors);
        add("sale9_every_offer_there_is", SaleTests::everyOffer);
        add("sale10_visitors", SaleTests::visitors);
        TestList.addWith("goblintraders", "sale10_goblins", with(SaleTests::goblins));
        add("sale11_commands", SaleTests::commands);
        add("sale12_file", SaleTests::file);
        add("sale13_window_of_the_game", SaleTests::vanillaWindow);
        add("sale14_nothing_without_it", SaleTests::nothing);
        add("sale15_new_village", SaleTests::newVillage);
        add("sale16_signs", SaleTests::signs);
        add("sale17_many_merchants", SaleTests::many);
        add("sale18_new_goods", SaleTests::newGoods);
        TestList.addWith("easy_villagers", "sale19_in_a_block", with(SaleTests::inBlock));
        TestList.addWith("reliquified_artifacts", "sale20_hat", with(SaleTests::hat));
        add("regular1_days", SaleTests::days);
        add("regular2_the_own_sale", SaleTests::ownSale);
        add("regular3_both_sales", SaleTests::both);
        add("regular4_villages_and_professions", SaleTests::places);
        add("regular5_crash", SaleTests::crash);
        add("regular6_size", SaleTests::size);
        add("regular7_command", SaleTests::regularCommand);
        add("regular8_nothing_flowed", SaleTests::nothingFlowed);
        add("demand1_only_the_rarity", SaleTests::rarity);
        add("demand2_kinds", SaleTests::kinds);
        add("demand3_another_day", SaleTests::otherDay);
        add("demand4_no_money_out_of_nothing", SaleTests::noLoop);
        add("demand5_sold_with_the_same_rarity", SaleTests::soldLikeThis);
    }

    private static Consumer<Scene> with(Consumer<Scene> test) {
        return scene -> {
            on(scene);
            try {
                test.accept(scene);
            } finally {
                FoundTests.off();
                LimitTests.off(scene);
            }
        };
    }

    private static void add(String name, Consumer<Scene> test) {
        TestList.add(name, with(test));
    }

    // ---------------------------------------------------------------- helpers

    /** A sale every day, in a village that is there since yesterday. Nobody is a regular, and nothing is in demand. */
    static void on(Scene scene) {
        LimitTests.on(scene);
        ServerConfig.SALES.set(Extra.ON);
        ServerConfig.REGULAR_SALES.set(Extra.OFF);
        ServerConfig.DEMAND.set(Extra.OFF);
        ServerConfig.SALE_CHANCE.set(100.0);
        oldVillage(scene, 1, 0);
        forget();
        ready(scene);
    }

    /** What the merchants of other tests have paid. */
    private static void forget() {
        ((Map<?, ?>) Mods.get(Resale.class, "SEEN")).clear();
        Resale.clear();
    }

    static void off() {
        for (var one : List.of(ServerConfig.SALES, ServerConfig.REGULAR_SALES, ServerConfig.DEMAND)) one.set(Extra.AUTOMATIC);
        ServerConfig.SALE_CHANCE.set(10.0);
        ServerConfig.LEAST_SALE.set(20);
        ServerConfig.MOST_SALE.set(40);
        ServerConfig.SALE_GOODS.set(2);
        ServerConfig.SALE_LEVEL.set(3);
        ServerConfig.REGULAR_DAYS.set(5);
        ServerConfig.DEMAND_CHANCE.set(15.0);
        ServerConfig.DEMAND_BONUS.set(50);
        ServerConfig.BUY_FOUND_ITEMS.set(Extra.AUTOMATIC);
    }

    /** For the random sequences: a sale nearly always, in a village that was there before. */
    static void always(Scene scene, java.util.Random random) {
        if (!DayLedger.isOn() && !DayLedger.hasFunds()) {
            LimitTests.on(scene);
            for (var one : List.of(ServerConfig.DAILY_LIMIT, ServerConfig.STEADY_PRICES)) one.set(Extra.OFF);
        }
        for (var one : List.of(ServerConfig.SALES, ServerConfig.REGULAR_SALES, ServerConfig.DEMAND)) one.set(Extra.ON);
        ServerConfig.BUY_FOUND_ITEMS.set(Extra.ON);
        ServerConfig.DISCOUNT_LIMIT.set(Extra.ON);
        ServerConfig.SALE_CHANCE.set(80.0);
        ServerConfig.DEMAND_CHANCE.set(50.0);
        ServerConfig.SALE_LEVEL.set(1);
        ServerConfig.SALE_GOODS.set(1 + random.nextInt(4));
        ServerConfig.REGULAR_DAYS.set(1 + random.nextInt(2));
        SaleEvents.of(scene.level.getServer());
        oldVillage(scene, 1, 0);
        ready(scene);
    }

    /** The commands of an operator, while others trade. */
    static String event(Scene scene, Bot bot, java.util.Random random) {
        String command = switch (random.nextInt(4)) {
            case 0 -> "start all " + (10 + random.nextInt(41)) + " 2";
            case 1 -> "start minecraft:farmer";
            case 2 -> "stop";
            default -> "regular " + bot.player().getScoreboardName() + " " + random.nextInt(3) + " minecraft:farmer";
        };
        scene.level.getServer().getCommands().performPrefixedCommand(scene.level.getServer().createCommandSourceStack().withSuppressedOutput().withPosition(net.minecraft.world.phys.Vec3.atCenterOf(scene.origin)), "tradescope sale " + command);
        for (Bot one : scene.bots) if (one.online()) one.read();
        return command;
    }

    /** What happens at the end of a tick. */
    static void ready(Scene scene) {
        MinecraftServer server = scene.level.getServer();
        PriceRules.update();
        Resale.tick(server);
        Sales.tick(server);
    }

    /** @param x blocks from the place of the test */
    static void oldVillage(Scene scene, int id, int x) {
        MinecraftServer server = scene.level.getServer();
        villages(server).put(id, new Village(id, scene.level.dimension(), scene.origin.offset(x, 0, 0), 0));
        Mods.set(Villages.of(server), Villages.class, "last", Math.max(id, (int) Mods.get(Villages.of(server), "last")));
    }

    private static MerchantOffer costs(int emeralds, Item item, int count) {
        return offer(new ItemCost(Items.EMERALD, emeralds), null, new ItemStack(item, count), 12, 1);
    }

    /** Nobody buys these, whatever is made of them. */
    private static final Item[] THINGS = {Items.CAKE, Items.PAINTING, Items.LEAD, Items.SADDLE, Items.BELL, Items.NAME_TAG, Items.CLOCK, Items.ITEM_FRAME, Items.SPONGE, Items.TOTEM_OF_UNDYING, Items.ELYTRA, Items.DRAGON_HEAD};

    private static Villager expert(Scene scene, MerchantOffer... offers) {
        return scene.villager("minecraft:farmer", 4, of(offers));
    }

    private static Bot rich(Scene scene) {
        Bot bot = scene.bot();
        money(bot);
        return bot;
    }

    private static void money(Bot bot) {
        bot.player().getInventory().clearContent();
        for (int slot = 9; slot < 13; slot++) bot.set(slot, new ItemStack(Items.EMERALD, 64));
        bot.set(13, new ItemStack(Items.EMERALD_BLOCK, 64));
        bot.tick();
    }

    private static int emeralds(Bot bot) {
        return count(bot, Items.EMERALD) + 9 * count(bot, Items.EMERALD_BLOCK);
    }

    /** First prices as a client sees them. */
    private static List<Integer> shown(Bot bot) {
        bot.read();
        return bot.client.state.offers().stream().map(offer -> offer.getCostA().getCount()).toList();
    }

    private static Map<Integer, SaleInfo> infos(Bot bot) {
        bot.read();
        Map<Integer, SaleInfo> infos = new TreeMap<>();
        bot.client.state.infos().forEach((i, info) -> info.sale().ifPresent(sale -> infos.put(i, sale)));
        return infos;
    }

    private static SaleState.Regular regular(Bot bot) {
        bot.read();
        return bot.client.state.sales().orElseThrow().regular().orElseThrow();
    }

    /** The prices for this player, looked up by opening the window. */
    private static List<Integer> look(Bot bot, Merchant merchant) {
        open(bot, merchant);
        List<Integer> prices = shown(bot);
        bot.close();
        return prices;
    }

    private static MerchantOffers many() {
        MerchantOffers offers = new MerchantOffers();
        for (int i = 0; i < THINGS.length; i++) offers.add(costs(i + 1, THINGS[i], 1));
        return offers;
    }

    private static void buy(Scene scene, Bot bot, int offer, int times) {
        money(bot);
        scene.trade("buy offer " + offer, bot, TradeReason.OK, line(bot, offer, times));
    }

    // ---------------------------------------------------------------- A: the sale for everybody

    private static void prices(Scene scene) {
        ServerConfig.SALE_GOODS.set(100);
        Bot bot = scene.bot();
        MerchantOffers offers = many();
        offers.add(offer(Items.WHEAT, 20, new ItemStack(Items.EMERALD, 5))); // what it wants
        offers.add(offer(Items.COBBLESTONE, 10, new ItemStack(Items.FLOWER_POT))); // a swap
        offers.add(offer(new ItemCost(Items.EMERALD, 10), new ItemCost(Items.BOOK), new ItemStack(Items.WRITABLE_BOOK), 12, 1)); // money and something else
        offers.add(offer(new ItemCost(Items.EMERALD, 64), new ItemCost(Items.EMERALD, 16), new ItemStack(Items.NETHER_STAR), 12, 1)); // 80
        offers.add(offer(new ItemCost(Items.EMERALD_BLOCK, 5), null, new ItemStack(Items.BEACON), 12, 1));
        offers.add(offer(new ItemCost(Items.EMERALD, 9), null, new ItemStack(Items.EMERALD_BLOCK), 12, 1)); // money for money
        offers.add(offer(new ItemCost(Items.EMERALD, 10), null, new ItemStack(Items.DRAGON_EGG), 0, 1)); // no stock at all
        Map<Integer, Set<Integer>> seen = new TreeMap<>();
        Set<Integer> counts = new TreeSet<>();
        for (int day = 0; day < 60; day++) {
            Villager villager = scene.villager("minecraft:farmer", 5, offers);
            open(bot, villager);
            List<Integer> prices = shown(bot);
            Map<Integer, SaleInfo> infos = infos(bot);
            for (int i = 0; i < offers.size(); i++) {
                int usual = offers.get(i).getItemCostA().count();
                same(infos.containsKey(i), prices.get(i) < usual, "a sign at " + text(offers.get(i)));
                if (prices.get(i) == usual) continue;
                seen.computeIfAbsent(i, one -> new TreeSet<>()).add(prices.get(i));
                int all = usual + (i == 15 ? 16 : 0), percent = Math.round(100F * (usual - prices.get(i)) / all);
                same(infos.get(i), new SaleInfo(false, percent, usual), "what the window says about " + text(offers.get(i)));
                check((usual - prices.get(i)) * 100 >= 20 * all && (usual - prices.get(i)) * 100 <= 40 * all, usual + " became " + prices.get(i));
            }
            counts.add(infos.size());
            bot.close();
            scene.removeMerchants();
            sunrise(scene);
        }
        // 3 becomes 2, 5 becomes 4 or 3, and 1 and 2 are never on sale.
        same(seen.keySet().stream().filter(i -> i < 12).toList(), IntStream.range(2, 12).boxed().toList(), "which prices can be lower");
        same(seen.get(2) + " " + seen.get(3) + " " + seen.get(4) + " " + seen.get(9), "[2] [3] [3, 4] [6, 7, 8]", "3, 4, 5 and 10 emeralds");
        same(seen.get(14), Set.of(6, 7, 8), "with a book the emeralds get less, never the book");
        check(seen.get(15).stream().allMatch(price -> price >= 32 && price <= 48) && seen.get(15).size() > 5, "80 emeralds: " + seen.get(15));
        same(seen.get(16), Set.of(3, 4), "blocks");
        check(!seen.containsKey(12) && !seen.containsKey(13) && !seen.containsKey(17) && !seen.containsKey(18), "no sale of anything else: " + seen);
        // One or two of them, as it is usually set.
        ServerConfig.SALE_GOODS.set(2);
        ready(scene);
        counts.clear();
        for (int day = 0; day < 30; day++) {
            open(bot, scene.villager("minecraft:farmer", 5, offers));
            counts.add(infos(bot).size());
            bot.close();
            scene.removeMerchants();
            sunrise(scene);
        }
        same(counts, Set.of(1, 2), "goods on sale at the same time");
        // Only goods nothing can be taken off of: no sale at all.
        open(bot, expert(scene, costs(1, Items.CAKE, 1), costs(2, Items.LEAD, 1)));
        same(infos(bot).size() + " " + shown(bot), "0 [1, 2]", "too cheap for a sale");
    }

    /** Ten thousand days: about 10 and 15 percent, and nobody can tell from one village what happens in the next one. */
    private static void dice(Scene scene) {
        MinecraftServer server = scene.level.getServer();
        FoundTests.on(scene, "{'values': {'minecraft:mace': 10}, " + FoundTests.RARE + "}");
        for (var one : List.of(ServerConfig.DAILY_LIMIT, ServerConfig.FUNDS)) one.set(Extra.OFF);
        ServerConfig.SALE_CHANCE.set(10.0);
        ServerConfig.DEMAND.set(Extra.ON);
        ServerConfig.SALES.set(Extra.ON);
        ready(scene);
        Bot bot = scene.bot();
        Villager[] smiths = new Villager[3];
        for (int i = 0; i < 2; i++) {
            if (i > 0) oldVillage(scene, i + 1, 300 * i);
            smiths[i] = place(scene, scene.villager("minecraft:weaponsmith", 4, many()), 300 * i);
        }
        smiths[2] = scene.villager("minecraft:armorer", 4, many());
        int days = 10_000;
        int[] sales = new int[3], demands = new int[3];
        int together = 0, afterwards = 0, both = 0;
        boolean yesterday = false;
        TradeDay day = day(scene);
        int first = day.number();
        for (int n = 0; n < days; n++) {
            Mods.set(day, TradeDay.class, "number", first + n);
            boolean[] sale = new boolean[3];
            for (int i = 0; i < 3; i++) {
                sale[i] = (boolean) Mods.call(Sales.class, "hasAny", bot.player(), smiths[i]);
                boolean wanted = Sales.demand(smiths[i]) != null;
                if (sale[i]) sales[i]++;
                if (wanted) demands[i]++;
                if (i == 0 && wanted && sale[0]) both++;
            }
            if (sale[0] && sale[1]) together++;
            if (yesterday && sale[0]) afterwards++;
            yesterday = sale[0];
        }
        TestMod.LOG.info("[INFO] {} days: sales {}, demand {}, both neighbors at once {}, two days in a row {}, sale and demand {}", days, List.of(sales[0], sales[1], sales[2]), List.of(demands[0], demands[1], demands[2]), together, afterwards, both);
        // More than five times the usual scattering would be a mistake and no accident.
        for (int i = 0; i < 3; i++) check(Math.abs(sales[i] - 1000) < 150 && Math.abs(demands[i] - 1500) < 180, "how often: " + sales[i] + " and " + demands[i]);
        check(Math.abs(together - 100) < 50 && Math.abs(afterwards - 100) < 50 && Math.abs(both - 150) < 62, "independent: " + together + ", " + afterwards + ", " + both);
        Mods.set(day, TradeDay.class, "number", first);
    }

    private static void everybody(Scene scene) {
        Bot one = scene.bot(), other = scene.bot();
        Villager villager = scene.villager("minecraft:farmer", 4, many());
        List<Integer> prices = look(one, villager);
        check(!prices.equals(IntStream.rangeClosed(1, 12).boxed().toList()), "something is on sale");
        same(look(other, villager), prices, "for another player");
        for (int i = 0; i < 20; i++) same(look(one, scene.villager("minecraft:farmer", 3 + i % 3, many())), prices, "merchant " + i + " with the same goods");
        // In another order, and with another bundle of other goods in between.
        MerchantOffers turned = new MerchantOffers();
        for (MerchantOffer offer : many()) turned.addFirst(offer);
        same(look(one, scene.villager("minecraft:farmer", 4, turned)), prices.reversed(), "the same goods in another order");
        // Picked up, carried 300 blocks away and loaded again.
        oldVillage(scene, 2, 300);
        Villager carried = EntityType.VILLAGER.create(scene.level);
        carried.load(Files.throughBytes(villager.saveWithoutId(new CompoundTag())));
        place(scene, carried, 300);
        check(home(villager) == 0 && home(carried) == 0, "nobody has traded with it");
        trade(scene, one, villager);
        carried = EntityType.VILLAGER.create(scene.level);
        carried.load(Files.throughBytes(villager.saveWithoutId(new CompoundTag())));
        scene.merchants.add(place(scene, carried, 300));
        same(home(carried), 1, "it takes its village along");
        same(prices(scene, one, carried), prices, "and its sale");
        same(look(one, villager), prices, "after the trade");
        // Another world draws something else.
        SaleEvents events = SaleEvents.of(scene.level.getServer());
        long secret = (long) Mods.get(events, "secret");
        Set<List<Integer>> all = new java.util.HashSet<>();
        for (int i = 0; i < 20; i++) {
            Mods.set(events, SaleEvents.class, "secret", secret + i);
            Sales.changed();
            Mods.call(Mods.get(Sales.class, "KNOWN"), "clear");
            all.add(look(one, villager));
        }
        check(all.size() > 10, "worlds differ: " + all.size());
        Mods.set(events, SaleEvents.class, "secret", secret);
        SaleEvents loaded = (SaleEvents) Mods.call(SaleEvents.class, "load", Files.throughBytes(events.save(new CompoundTag(), scene.level.registryAccess())), scene.level.registryAccess());
        same(Mods.get(loaded, "secret"), secret, "the secret after a restart");
    }

    private static void trade(Scene scene, Bot bot, Villager villager) {
        open(bot, villager);
        buy(scene, bot, 0, 1);
        bot.close();
    }

    /** Without opening a window: the merchant is too far away. */
    private static List<Integer> prices(Scene scene, Bot bot, Villager villager) {
        villager.setTradingPlayer(bot.player());
        Sales.apply(bot.player(), villager);
        List<Integer> prices = villager.getOffers().stream().map(offer -> offer.getCostA().getCount()).toList();
        villager.setTradingPlayer(null);
        return prices;
    }

    private static void levels(Scene scene) {
        Bot bot = scene.bot();
        for (int level = 1; level <= 5; level++) {
            Villager villager = scene.villager("minecraft:farmer", level, many());
            open(bot, villager);
            same(!infos(bot).isEmpty(), level >= 3, "a sale at level " + level);
            if (level == 2) { // it learns while the window is open
                villager.setVillagerData(villager.getVillagerData().setLevel(3));
                Sales.changed();
                com.drehverschluss.tradescope.server.MerchantSession.tick(scene.level.getServer());
                check(!infos(bot).isEmpty(), "it has reached level 3");
            }
            bot.close();
        }
        ServerConfig.SALE_LEVEL.set(5);
        ready(scene);
        same(look(bot, scene.villager("minecraft:farmer", 4, many())), IntStream.rangeClosed(1, 12).boxed().toList(), "another level is set");
    }

    /** The price on the table is from yesterday. */
    private static void sunrises(Scene scene) {
        Bot bot = rich(scene);
        Villager villager = expert(scene, costs(10, Items.CAKE, 1));
        open(bot, villager);
        int refused = 0, before = 0;
        for (int day = 0; day < 12; day++) {
            int price = shown(bot).getFirst();
            check(price >= 6 && price <= 8, "today: " + price);
            money(bot);
            TradeRequest old = bot.request(List.of(line(bot, 0, 1)));
            int had = emeralds(bot);
            sunrise(scene);
            int now = shown(bot).getFirst();
            TradeReason reason = scene.trade("sent before sunrise", bot, old);
            same(reason, now == price ? TradeReason.OK : TradeReason.OFFERS_CHANGED, "from " + price + " to " + now);
            same(emeralds(bot), had - (reason.ok() ? now : 0), "what the player has paid");
            if (!reason.ok()) refused++;
            scene.trade("with the price of today", bot, TradeReason.OK, line(bot, 0, 1));
            before = now;
        }
        check(refused > 2, "the price has changed " + refused + " times");
        // No sale any more: the usual price in the open window.
        ServerConfig.SALE_CHANCE.set(0.0);
        ready(scene);
        com.drehverschluss.tradescope.server.MerchantSession.tick(scene.level.getServer());
        same(shown(bot).getFirst() + " " + infos(bot), "10 {}", "over");
        check(before > 0, "there were some");
    }

    private static void together(Scene scene) {
        Bot bot = rich(scene);
        MerchantOffer elytra = new MerchantOffer(new ItemCost(Items.EMERALD, 20), Optional.empty(), new ItemStack(Items.ELYTRA), 0, 12, 1, 0.05F);
        Villager villager = expert(scene, elytra);
        int sale = look(bot, villager).getFirst();
        check(sale >= 12 && sale <= 16, "only the sale: " + sale);
        bot.player().addEffect(new MobEffectInstance(MobEffects.HERO_OF_THE_VILLAGE, 1000, 0));
        open(bot, villager);
        same(shown(bot).getFirst(), Math.max(10, sale - 6), "with 30 percent for a hero");
        same(infos(bot).get(0), new SaleInfo(false, Math.round(5F * (20 - sale)), 14), "what the window says");
        buy(scene, bot, 0, 1);
        same(emeralds(bot), 832 - Math.max(10, sale - 6), "paid");
        bot.close();
        bot.player().addEffect(new MobEffectInstance(MobEffects.HERO_OF_THE_VILLAGE, 1000, 4));
        open(bot, villager);
        same(shown(bot).getFirst() + " " + bot.client.vanilla.getFirst().getCostA().getCount(), "10 10", "never more than 50 percent, in both windows");
        same(bot.client.state.infos().get(0).stopped(), 50, "and the window says why");
        bot.close();
        // Without that limit only a single emerald stays.
        ServerConfig.DISCOUNT_LIMIT.set(Extra.OFF);
        ServerConfig.STEADY_PRICES.set(Extra.OFF);
        ready(scene);
        elytra.setSpecialPriceDiff(-19);
        villager.setTradingPlayer(bot.player());
        Sales.apply(bot.player(), villager);
        same(elytra.getCostA().getCount(), 1, "never less than one");
        villager.setTradingPlayer(null);
        elytra.resetSpecialPriceDiff();
        // A bad reputation costs more, the sale is taken off of that.
        ServerConfig.DISCOUNT_LIMIT.set(Extra.ON);
        ready(scene);
        elytra.setSpecialPriceDiff(5);
        villager.setTradingPlayer(bot.player());
        Sales.apply(bot.player(), villager);
        same(elytra.getCostA().getCount(), look5(elytra), "with a surcharge");
        villager.setTradingPlayer(null);
        elytra.setSpecialPriceDiff(5); // the villager has taken it back
        same(elytra.getCostA().getCount(), 25, "and without a customer there is no sale");
        elytra.resetSpecialPriceDiff();
        // The amount of the limit is less than any sale.
        ServerConfig.MOST_DISCOUNT.set(10);
        ready(scene);
        bot.player().removeAllEffects();
        same(look(bot, villager).getFirst(), 20, "10 percent are too little for a sale");
    }

    private static int look5(MerchantOffer offer) {
        return 25 - (int) com.drehverschluss.tradescope.sale.OfferSale.of(offer).less().floor();
    }

    private static void neverSaved(Scene scene) {
        Bot bot = rich(scene);
        MerchantOffers offers = many();
        Villager villager = scene.villager("minecraft:farmer", 5, offers);
        CompoundTag before = villager.saveWithoutId(new CompoundTag());
        open(bot, villager);
        check(!infos(bot).isEmpty(), "there is a sale");
        CompoundTag during = villager.saveWithoutId(new CompoundTag());
        same(during.get("Offers"), before.get("Offers"), "saved while somebody trades");
        Villager loaded = EntityType.VILLAGER.create(scene.level);
        loaded.load(Files.throughBytes(during));
        same(loaded.getOffers().stream().map(offer -> offer.getCostA().getCount()).toList(), IntStream.rangeClosed(1, 12).boxed().toList(), "after a crash");
        for (MerchantOffer offer : offers) same(offer.copy().getCostA().getCount(), offer.getItemCostA().count(), "a copy knows nothing of it");
        // The player is gone without closing anything, or the merchant is.
        bot.disconnect();
        same(villager.getOffers().stream().map(offer -> offer.getCostA().getCount()).toList(), IntStream.rangeClosed(1, 12).boxed().toList(), "after the player has left");
        bot.join();
        open(bot, villager);
        ServerConfig.SALES.set(Extra.OFF);
        ready(scene);
        com.drehverschluss.tradescope.server.MerchantSession.tick(scene.level.getServer());
        same(shown(bot), IntStream.rangeClosed(1, 12).boxed().toList(), "turned off while the window is open");
        check(offers.stream().allMatch(offer -> Mods.call(offer, "tradescope$sale") == null), "nothing is left on the offers");
    }

    // ---------------------------------------------------------------- A6 and A7: never below what somebody else pays

    private static void floors(Scene scene) {
        // Fishermen pay an emerald for 3 clocks, 2 with every discount. A hay block is 9 wheat, farmers pay one for 3.
        var report = Files.use(scene, "one", "{'trader': 'minecraft:fisherman', 'levels': {'1': {'buys': [{'item': 'minecraft:clock', 'count': 3, 'price': 1}, {'item': 'minecraft:saddle', 'count': 1, 'price': 8},"
            + "{'match': 'minecraft:elytra', 'with': {'enchantments': {'unbreaking': '3+'}}, 'price': 30}]}}}", "two", "{'trader': 'minecraft:butcher', 'levels': {'1': {'buys': [{'item': 'minecraft:wheat', 'count': 3, 'price': 1}]}}}");
        same(report.problems().size(), 0, "problems: " + report.problems());
        Resale.clear();
        ready(scene);
        ItemStack fork = new ItemStack(Items.ELYTRA);
        fork.enchant(scene.level.registryAccess().registryOrThrow(net.minecraft.core.registries.Registries.ENCHANTMENT).getHolderOrThrow(net.minecraft.world.item.enchantment.Enchantments.UNBREAKING), 3);
        Object[][] expected = {
            {costs(10, Items.CLOCK, 10), 5}, // two for one
            {costs(8, Items.CLOCK, 10), 5}, {costs(6, Items.CLOCK, 10), 5}, {costs(5, Items.CLOCK, 10), 5},
            {costs(10, Items.SADDLE, 1), 8}, {costs(9, Items.SADDLE, 1), 8},
            {costs(10, Items.HAY_BLOCK, 1), 5}, {costs(20, Items.HAY_BLOCK, 4), 18}, // four and a half each, after a recipe
            {costs(10, Items.ELYTRA, 1), 1}, {offer(new ItemCost(Items.EMERALD, 40), null, fork, 12, 1), 30}, {offer(new ItemCost(Items.EMERALD, 30), null, fork, 12, 1), 30}};
        for (Object[] one : expected) {
            int floor = Resale.floor((MerchantOffer) one[0]);
            same(floor, one[1], "the lowest price of " + text((MerchantOffer) one[0]));
        }
        ServerConfig.SALE_GOODS.set(100);
        ServerConfig.LEAST_SALE.set(1);
        ServerConfig.MOST_SALE.set(90);
        ready(scene);
        Bot bot = scene.bot();
        Map<Integer, Integer> least = new TreeMap<>();
        MerchantOffer[] offers = java.util.Arrays.stream(expected).map(one -> (MerchantOffer) one[0]).toArray(MerchantOffer[]::new);
        for (int day = 0; day < 40; day++) {
            for (int i = 0; i < offers.length; i++) { // one merchant for each of them: the same goods count only once
                Villager villager = expert(scene, offers[i]);
                least.merge(i, look(bot, villager).getFirst(), Math::min);
                // Also with everything that comes on top.
                for (int less : new int[] {-1, -2, -4, -64}) {
                    offers[i].setSpecialPriceDiff(less);
                    int without = offers[i].getCostA().getCount(), with = prices(scene, bot, villager).getFirst(); // the villager takes the discount back afterwards
                    check(with >= Math.min(without, (int) expected[i][1]), text(offers[i]) + " on sale and " + less + ": " + with + ", without the sale " + without);
                    offers[i].resetSpecialPriceDiff();
                }
                scene.removeMerchants();
            }
            sunrise(scene);
        }
        for (int i = 0; i < offers.length; i++) check(least.get(i) >= Math.min(offers[i].getItemCostA().count(), (int) expected[i][1]), text(offers[i]) + " went down to " + least.get(i));
        same(least.get(4) + " " + least.get(5) + " " + least.get(3), "8 8 5", "as far as it may go");
        // Somebody saves a file in the editor, without /reload.
        same(Resale.floor(costs(12, Items.LODESTONE, 1)), 1, "nobody buys it");
        same(Files.use(scene, "three", "{'trader': 'minecraft:mason', 'levels': {'1': {'buys': [{'item': 'minecraft:lodestone', 'count': 1, 'price': 9}]}}}").problems().size(), 0, "problems of the third file");
        ready(scene);
        same(Resale.floor(costs(12, Items.LODESTONE, 1)), 9, "at once after saving a file");
        // Two traders in a circle that makes more out of less: one gives two pieces for one, the other one takes one for one. That must not go on forever.
        same(Files.use(scene, "four", "{'trader': 'minecraft:mason', 'levels': {'1': {'buys': [{'item': 'minecraft:heavy_core', 'count': 1, 'price': 9}], 'sells': [{'item': 'minecraft:dragon_egg', 'extra': {'item': 'minecraft:heavy_core', 'count': 1}}]},"
            + "'2': {'sells': [{'item': 'minecraft:heavy_core', 'count': 2, 'extra': {'item': 'minecraft:dragon_egg', 'count': 1}}]}}}").problems().size(), 0, "problems of the circle");
        Resale.clear();
        ready(scene);
        same(Resale.floor(costs(40, Items.HEAVY_CORE, 1)) + " " + Resale.floor(costs(40, Items.DRAGON_EGG, 1)), "9 18", "a circle only counts once");
        // Somebody pays 40 for a conduit, and gives one for an egg and an emerald. Eggs cost 3 elsewhere, so a sale on eggs brings nothing new above that. Without it they are worth 39.
        String conduit = "{'trader': 'minecraft:mason', 'levels': {'1': {'buys': [{'item': 'minecraft:conduit', 'count': 1, 'price': 40}], 'sells': [{'item': 'minecraft:conduit', 'price': 1, 'extra': 'minecraft:sniffer_egg'}%s]}}}";
        for (boolean elsewhere : new boolean[] {false, true}) {
            same(Files.use(scene, "five", String.format(conduit, elsewhere ? ", {'item': 'minecraft:sniffer_egg', 'price': 3}" : "")).problems().size(), 0, "problems with the eggs");
            Resale.clear();
            ready(scene);
            same(Resale.floor(costs(50, Items.SNIFFER_EGG, 1)) + " " + Resale.floor(costs(50, Items.CONDUIT, 1)), elsewhere ? "3 40" : "39 40", "eggs, elsewhere " + elsewhere);
        }
        // What a merchant wants whose offers nobody knows in advance.
        open(bot, expert(scene, offer(Items.SPONGE, 1, new ItemStack(Items.EMERALD, 7))));
        ready(scene);
        same(Resale.floor(costs(10, Items.SPONGE, 1)), 7, "seen in a window");
        forget();
    }

    /** Every offer of every merchant in this run at the lowest price a sale can have, all of them on the same day, checked the other way round with {@link PriceCheck}. */
    @SuppressWarnings("unchecked")
    static void everyOffer(Scene scene) {
        boolean coins = Currency.current().hasPurse();
        MinecraftServer server = scene.level.getServer();
        Resale.clear();
        ready(scene);
        long start = System.nanoTime();
        List<Known> offers = AllOffers.collect(server).stream().filter(known -> !known.replaced()).toList(), usual = new ArrayList<>(), onSale = new ArrayList<>();
        int possible = 0, kept = 0;
        Set<String> never = new TreeSet<>(), bought = new TreeSet<>();
        for (Known known : offers) {
            MerchantOffer offer = known.offer();
            int count = offer.getItemCostA().count();
            if (Ledger.worth(offer.getResult()) > 0) { // somebody who wants something, with the best discount for the player
                Known best = new Known(known.trader(), known.pool(), new MerchantOffer(new ItemCost(offer.getItemCostA().item(), (count * 100 + 149) / 150, offer.getItemCostA().components()), offer.getItemCostB(), offer.getResult(), 0, 12, 1, 0), false);
                usual.add(best);
                onSale.add(best);
                continue;
            }
            usual.add(known);
            if (coins && Ledger.worth(offer.getCostA()) > 0) { // every price in steps of a bronze
                possible++;
                Fraction least = Resale.least(offer);
                long all = count * 10L, now = LongStream.rangeClosed((all * 6 + 9) / 10, all * 8 / 10).filter(bronze -> new Fraction(bronze, 10).compareTo(least) >= 0).findFirst().orElse(all);
                if (now == all) never.add(BuiltInRegistries.ITEM.getKey(offer.getResult().getItem()).getPath() + " " + count);
                if (now != (all * 6 + 9) / 10) kept++;
                MerchantOffer sale = new MerchantOffer(new ItemCost(offer.getItemCostA().item().value(), (int) Math.ceilDiv(now, 10L)), offer.getItemCostB(), offer.getResult(), 0, 12, 1, 0);
                // The same way a price in a trader file is written down
                ((com.drehverschluss.tradescope.trader.OfferMark.Holder) sale).tradescope$mark(new com.drehverschluss.tradescope.trader.OfferMark("sale", false, "1", new Fraction(now, 10).plus(Fraction.of(Ledger.worth(offer.getCostB())))));
                onSale.add(new Known(known.trader(), known.pool(), sale, false));
                continue;
            }
            int floor = Resale.floor(offer), lowest = count;
            if (floor > 1 && Ledger.worth(offer.getCostA()) > 0) bought.add(offer.getResult().getCount() + "x " + BuiltInRegistries.ITEM.getKey(offer.getResult().getItem()).getPath() + " for " + count + ": not below " + floor);
            for (int price = count - 1; price >= 1; price--) if (Ledger.worth(offer.getCostA()) > 0 && 100 * (count - price) >= 20 * count && 100 * (count - price) <= 40 * count && price >= floor) lowest = price;
            if (Ledger.worth(offer.getCostA()) > 0 && count > 2) {
                possible++;
                if (floor > 1 && floor > (count * 6 + 9) / 10) kept++;
                if (lowest == count) never.add(BuiltInRegistries.ITEM.getKey(offer.getResult().getItem()).getPath() + " " + count);
            }
            onSale.add(new Known(known.trader(), known.pool(), new MerchantOffer(new ItemCost(offer.getItemCostA().item(), lowest, offer.getItemCostA().components()), offer.getItemCostB(), offer.getResult(), 0, 12, 1, 0), false));
        }
        List<?> recipes = (List<?>) Mods.call(Mods.type("com.drehverschluss.tradescope.value.Materials"), "recipes", server);
        Map<String, Fraction> before = findings(usual, recipes, false), after = findings(onSale, recipes, false), paid = findings(usual, recipes, true), paidAfter = findings(onSale, recipes, true);
        List<String> worse = after.entrySet().stream().filter(one -> !before.containsKey(one.getKey()) || before.get(one.getKey()).compareTo(one.getValue()) < 0).map(one -> one.getKey() + " +" + one.getValue()).toList();
        TestMod.LOG.info("[INFO] {} offers, {} of them for 3 emeralds or more, for {} the sale is limited because somebody buys it, never on sale {}, bought by somebody {}, {} ways to make money without a sale and {} with one, {} ms", offers.size(), possible, kept, never, bought, before.size(), after.size(), (System.nanoTime() - start) / 1_000_000);
        paidAfter.keySet().stream().filter(one -> !paid.containsKey(one)).forEach(one -> TestMod.LOG.info("[INFO] new with a sale: {}", HOW.get(one)));
        same(paidAfter.entrySet().stream().filter(one -> !paid.containsKey(one.getKey()) || paid.get(one.getKey()).compareTo(one.getValue()) < 0).map(one -> one.getKey() + " +" + one.getValue()).toList(), List.of(), "a sale makes money if everything is bought, " + paid.size() + " ways without a sale");
        List<Item> dear = offers.stream().filter(known -> Ledger.worth(known.offer().getCostA()) > 2 && Resale.floor(known.offer()) > 2 * known.offer().getItemCostA().count()).map(known -> known.offer().getResult().getItem()).distinct().limit(12).toList();
        for (Item item : dear) TestMod.LOG.info("[INFO] worth far more than it costs: {}", Mods.call(Resale.class, "how", item));
        same(worse, List.of(), "a sale makes money");
        PriceCheck.Result check = PriceCheck.run(server);
        check(check.written(), "the command works with sales");
    }

    private static final Map<String, String> HOW = new HashMap<>();

    /** @param onlyMoney every part has to be bought, otherwise found things count with their value */
    private static Map<String, Fraction> findings(List<Known> offers, List<?> recipes, boolean onlyMoney) {
        Class<?> file = Mods.type("com.drehverschluss.tradescope.value.ValueFile");
        java.util.function.Predicate<Item> nothing = item -> false;
        Object worth = Mods.call(Mods.call(Mods.type("com.drehverschluss.tradescope.value.ValueList"), "create", offers, recipes, Mods.create(file.getName(), "none"), Currency.current().hasPurse(), nothing), "materials");
        if (onlyMoney) worth = Mods.create("com.drehverschluss.tradescope.value.Materials");
        Object materials = Mods.call(PriceCheck.class, "materials", offers, recipes, worth, false);
        Map<String, Fraction> found = new HashMap<>();
        for (Object one : (List<?>) Mods.call(PriceCheck.class, "resold", offers, materials, false)) {
            PriceCheck.Finding finding = (PriceCheck.Finding) one;
            found.put(finding.item() + " to " + finding.buyer(), finding.pays().minus(finding.costs()));
            HOW.put(finding.item() + " to " + finding.buyer(), "" + finding);
        }
        return found;
    }

    // ---------------------------------------------------------------- merchants that leave again

    private static void visitors(Scene scene) {
        Bot bot = rich(scene);
        ServerConfig.SALE_CHANCE.set(50.0);
        ready(scene);
        int with = 0;
        for (int i = 0; i < 30; i++) {
            Mob trader = scene.mob("minecraft:wandering_trader");
            ((net.minecraft.world.entity.npc.AbstractVillager) trader).getOffers().clear();
            ((Merchant) trader).getOffers().addAll(many());
            List<Integer> prices = look(bot, (Merchant) trader);
            boolean sale = !prices.equals(IntStream.rangeClosed(1, 12).boxed().toList());
            if (sale) with++;
            if (i % 10 == 0) for (int day = 0; day < 3; day++) {
                sunrise(scene);
                same(look(bot, (Merchant) trader), prices, "the same for its whole stay");
            }
            open(bot, (Merchant) trader);
            same(bot.client.state.sales().orElseThrow().until().kind(), com.drehverschluss.tradescope.limit.Refill.Kind.NEVER, "as long as it is there");
            check(bot.client.state.sales().get().regular().isEmpty(), "nobody is a regular customer of a wandering trader");
            bot.close();
            same(((Merchant) trader).getOffers().stream().map(offer -> offer.getCostA().getCount()).toList(), IntStream.rangeClosed(1, 12).boxed().toList(), "nobody takes the prices back but Tradescope");
            scene.removeMerchants();
        }
        check(with > 5 && with < 25, "half of them: " + with);
    }

    private static void goblins(Scene scene) {
        Bot bot = rich(scene);
        int found = 0;
        for (int i = 0; i < 20; i++) {
            Mob goblin = scene.mob(i % 2 == 0 ? "goblintraders:goblin_trader" : "goblintraders:vein_goblin_trader");
            Merchant merchant = (Merchant) goblin;
            List<Integer> usual = merchant.getOffers().stream().map(offer -> offer.getItemCostA().count()).toList();
            open(bot, merchant);
            for (Map.Entry<Integer, SaleInfo> sale : infos(bot).entrySet()) {
                found++;
                money(bot);
                int before = emeralds(bot), price = shown(bot).get(sale.getKey());
                MerchantOffer offer = merchant.getOffers().get(sale.getKey());
                if (!offer.getCostB().isEmpty() || offer.getMaxUses() < 1) continue;
                scene.trade("a goblin on sale", bot, TradeReason.OK, line(bot, sale.getKey(), 1));
                same(before - emeralds(bot), price * (int) Ledger.worth(offer.getCostA().copyWithCount(1)), "paid");
            }
            CompoundTag saved = goblin.saveWithoutId(new CompoundTag());
            check(!saved.toString().contains("specialPrice:-"), "nothing of it is saved");
            bot.close();
            same(merchant.getOffers().stream().map(offer -> offer.getCostA().getCount()).toList(), usual, "the usual prices afterwards");
            scene.removeMerchants();
        }
        check(found > 0, "no goblin had anything on sale");
    }

    // ---------------------------------------------------------------- F: commands and files

    private static void commands(Scene scene) {
        MinecraftServer server = scene.level.getServer();
        ServerConfig.SALE_CHANCE.set(0.0);
        ready(scene);
        Bot bot = rich(scene);
        Villager villager = expert(scene, costs(10, Items.CAKE, 1), costs(3, Items.LEAD, 1), costs(2, Items.SADDLE, 1));
        open(bot, villager);
        same(shown(bot), List.of(10, 3, 2), "no sale");
        ServerConfig.SALE_GOODS.set(1);
        TradeRequest old = bot.request(List.of(line(bot, 0, 1)));
        for (int i = 0; i < 40 && shown(bot).getFirst() == 10; i++) same(run(scene, bot, "tradescope sale start minecraft:farmer 30"), 1, "started: " + bot.client.messages);
        same(shown(bot).getFirst(), 7, "30 percent, at once in the open window");
        scene.expect("in the middle of a trade", bot, old, TradeReason.OFFERS_CHANGED);
        same(run(scene, bot, "tradescope sale stop minecraft:butcher"), 0, "nothing like that");
        check(run(scene, bot, "tradescope sale show") >= 1, "merchants with a sale: " + bot.client.messages);
        check(bot.client.messages.toString().contains("tradescope.sales.event") && bot.client.messages.toString().contains("tradescope.sales.goods"), "what it says: " + bot.client.messages);
        // After a restart.
        SaleEvents events = SaleEvents.of(server), loaded = (SaleEvents) Mods.call(SaleEvents.class, "load", Files.throughBytes(events.save(new CompoundTag(), scene.level.registryAccess())), scene.level.registryAccess());
        same(Mods.get(loaded, "events"), Mods.get(events, "events"), "after a restart");
        server.overworld().getDataStorage().save();
        net.neoforged.neoforge.common.IOUtilities.waitUntilIOWorkerComplete();
        java.nio.file.Path file = server.getWorldPath(net.minecraft.world.level.storage.LevelResource.ROOT).resolve("data/tradescope_sales.dat");
        for (int i = 0; i < 100 && !java.nio.file.Files.exists(file); i++) java.util.concurrent.locks.LockSupport.parkNanos(50_000_000); // some mods write it later on a thread of their own
        check(java.nio.file.Files.exists(file), "written");
        same(run(scene, bot, "tradescope sale stop"), 1, "stopped");
        same(shown(bot), List.of(10, 3, 2), "over at once");
        // Limits: never more than all discounts together, and only prices that come out close to it.
        same(run(scene, bot, "tradescope sale start all 60"), 0, "more than 50 percent");
        ServerConfig.SALE_GOODS.set(100);
        ready(scene);
        // How many goods it is stays an accident, so it is started again until all of them are.
        for (int i = 0; i < 20 && infos(bot).size() < 2; i++) run(scene, bot, "tradescope sale start all 30 3");
        same(shown(bot), List.of(7, 2, 2), "every whole price close to 30 percent");
        run(scene, bot, "tradescope sale stop");
        for (int i = 0; i < 20 && infos(bot).size() < 2; i++) run(scene, bot, "tradescope sale start all 50 3");
        same(shown(bot), List.of(5, 3, 1), "50 percent"); // 3 could only become 2, and 33 is too far from 50
        for (int day = 0; day < 3; day++) {
            check(!infos(bot).isEmpty(), "day " + day);
            sunrise(scene);
        }
        same(shown(bot), List.of(10, 3, 2), "after three days");
        for (int i = 0; i < 20 && shown(bot).getFirst() == 10; i++) run(scene, bot, "tradescope sale start all");
        check(shown(bot).getFirst() >= 6 && shown(bot).getFirst() <= 8, "the usual discount");
        run(scene, bot, "tradescope sale stop all");
        // Only one village. And only one thing left that can be on sale, otherwise it is an accident which one it is.
        villager.getOffers().removeIf(offer -> !offer.getResult().is(Items.CAKE));
        oldVillage(scene, 2, 300);
        Villager away = scene.villager("minecraft:farmer", 4, of(costs(10, Items.CAKE, 1)));
        place(scene, away, 300);
        run(scene, bot, "tradescope sale start minecraft:farmer 30 here");
        same(prices(scene, bot, villager0(scene)).getFirst() + " " + prices(scene, bot, away).getFirst(), "7 10", "only here");
        run(scene, bot, "tradescope sale start all 20");
        same(prices(scene, bot, villager0(scene)).getFirst() + " " + prices(scene, bot, away).getFirst(), "7 8", "the one of the village counts first");
        run(scene, bot, "tradescope sale stop all here");
        same(prices(scene, bot, villager0(scene)).getFirst() + " " + prices(scene, bot, away).getFirst(), "8 8", "the other one goes on");
        run(scene, bot, "tradescope sale stop");
        same(run(scene, bot, "tradescope sale start minecraft:nobody"), -1, "a trader that does not exist");
        // The console, a village nobody has traded in, players without rights, and what is offered while typing.
        int[] result = {-1};
        server.getCommands().performPrefixedCommand(server.createCommandSourceStack().withSuppressedOutput().withCallback((ok, value) -> result[0] = ok ? value : -1), "tradescope sale start all 25 2");
        same(result[0], 1, "from the console");
        villages(server).clear();
        check(!prices(scene, bot, villager0(scene)).equals(List.of(10)), "also where nobody has traded yet");
        same(run(scene, bot, "tradescope sale start all here"), -1, "no village here");
        run(scene, bot, "tradescope sale stop");
        for (String command : new String[] {"sale start all", "sale stop", "sale show", "sale regular Bot1 3"}) {
            var player = server.getCommands().getDispatcher().parse("tradescope " + command, bot.player().createCommandSourceStack().withPermission(0));
            check(player.getReader().canRead(), "only for operators: " + command);
        }
        var parsed = server.getCommands().getDispatcher().parse("tradescope sale start ", bot.player().createCommandSourceStack().withPermission(4));
        String offered = server.getCommands().getDispatcher().getCompletionSuggestions(parsed).join().getList().toString();
        check(offered.contains("all") && offered.contains("minecraft:farmer") && offered.contains("minecraft:wandering_trader"), "suggestions: " + offered);
        ServerConfig.SALES.set(Extra.OFF);
        same(run(scene, bot, "tradescope sale start all"), -1, "without sales");
    }

    private static Villager villager0(Scene scene) {
        return (Villager) scene.merchants.getFirst();
    }

    private static void file(Scene scene) {
        ServerConfig.SALE_GOODS.set(100);
        Bot bot = scene.bot();
        String goods = "{'item': 'minecraft:cake', 'price': 10%s}, {'item': 'minecraft:saddle', 'price': 10}", file = "{'trader': 'minecraft:farmer'%s, 'levels': {'4': {'sells': [" + goods + "], 'buys': [{'item': 'minecraft:clock', 'price': 3%s}]}}}";
        record Case(String trader, String entry, String wanted, String sales, int problems) {}
        for (Case one : List.of(new Case("", "", "", "true true", 0), new Case("", ", 'sale': false", "", "false true", 0), new Case(", 'sale': false", "", "", "false false", 0), new Case(", 'sale': true", ", 'sale': true", "", "true true", 0),
            new Case(", 'sale': 'no'", "", "", "true true", 1), new Case("", ", 'sale': 3", "", "true true", 1), new Case("", "", ", 'sale': true", "true true", 1))) {
            same(Files.use(scene, "farmer", String.format(file, one.trader, one.entry, one.wanted)).problems().size(), one.problems, "problems with " + one);
            Resale.clear();
            ready(scene);
            Villager villager = scene.villager("minecraft:farmer", 4, null);
            villager.setOffers(new MerchantOffers());
            Mods.call(villager, "tradescope$updateTrades");
            Set<Item> seen = new java.util.HashSet<>();
            for (int day = 0; day < 6; day++) { // not all of them are on sale every day
                open(bot, villager);
                infos(bot).keySet().forEach(i -> seen.add(villager.getOffers().get(i).getResult().getItem()));
                bot.close();
                sunrise(scene);
            }
            same(seen.contains(Items.CAKE) + " " + seen.contains(Items.SADDLE), one.sales, "" + one);
            scene.removeMerchants();
        }
        // A file that says nothing else: all offers stay normal.
        same(Files.use(scene, "farmer", "{'trader': 'minecraft:farmer', 'sale': false}").problems().size(), 0, "only about sales");
        ready(scene);
        same(look(bot, scene.villager("minecraft:farmer", 4, many())), IntStream.rangeClosed(1, 12).boxed().toList(), "no sale for farmers");
        check(!look(bot, scene.villager("minecraft:butcher", 4, many())).equals(IntStream.rangeClosed(1, 12).boxed().toList()), "butchers have one");
        // Locked goods are never on sale: hardly anybody could buy them.
        Files.use(scene, "farmer", "{'trader': 'minecraft:farmer', 'levels': {'4': {'sells': [{'item': 'minecraft:cake', 'price': 10, 'requires': 'minecraft:nether/root'}]}}}");
        ready(scene);
        Villager villager = scene.villager("minecraft:farmer", 4, null);
        villager.setOffers(new MerchantOffers());
        Mods.call(villager, "tradescope$updateTrades");
        same(look(bot, villager), List.of(10), "locked goods");
        TraderFiles.clear();
    }

    // ---------------------------------------------------------------- the window of the game

    private static void vanillaWindow(Scene scene) {
        ServerConfig.REGULAR_SALES.set(Extra.ON);
        ready(scene);
        Bot bot = rich(scene);
        Villager villager = expert(scene, costs(10, Items.CAKE, 1));
        open(bot, villager);
        int price = shown(bot).getFirst();
        check(price < 10, "there is a sale");
        same(bot.client.vanilla.getFirst().getCostA().getCount() + " of " + bot.client.vanilla.getFirst().getBaseCostA().getCount(), price + " of 10", "what the game shows");
        same(regular(bot).days(), 0, "days");
        inGame(scene, bot, 0, 2);
        int cakes = count(bot, Items.CAKE);
        check(cakes > 0, "bought");
        same(emeralds(bot) + bot.player().containerMenu.getSlot(0).getItem().getCount(), 832 - price * cakes, "paid");
        com.drehverschluss.tradescope.server.MerchantSession.tick(scene.level.getServer());
        same(regular(bot).days() + " " + regular(bot).today(), "1 true", "it counts for a regular customer as well");
        sunrise(scene);
        same(bot.client.vanilla.getFirst().getCostA().getCount(), shown(bot).getFirst(), "a new day in the open window");
        bot.close();
        // A client that does not know Tradescope.
        bot.withoutTradescope();
        money(bot);
        open2(bot, villager);
        same(bot.client.vanilla.getFirst().getCostA().getCount(), villager.getOffers().getFirst().getCostA().getCount(), "without Tradescope");
        check(bot.client.vanilla.getFirst().getCostA().getCount() < 10, "on sale there, too");
    }

    private static void open2(Bot bot, Villager villager) {
        scene0(bot, villager);
        bot.tick();
    }

    private static void scene0(Bot bot, Villager villager) {
        check(bot.open(villager), "the merchant menu did not open");
    }

    private static void nothing(Scene scene) {
        ServerConfig.SALES.set(Extra.AUTOMATIC);
        ServerConfig.REGULAR_SALES.set(Extra.AUTOMATIC);
        ServerConfig.DEMAND.set(Extra.AUTOMATIC);
        for (var one : List.of(ServerConfig.DAILY_LIMIT, ServerConfig.STEADY_PRICES, ServerConfig.DISCOUNT_LIMIT, ServerConfig.FUNDS)) one.set(Extra.AUTOMATIC);
        villages(scene.level.getServer()).clear();
        ready(scene);
        check(!Resale.isReady() && !Sales.countsDays() && PriceRules.current() == null, "everything is off");
        Bot bot = rich(scene);
        Villager villager = expert(scene, costs(10, Items.CAKE, 1));
        SaleWatch.tick(scene.level.getServer());
        open(bot, villager);
        same(shown(bot) + " " + bot.client.state.infos() + " " + bot.client.state.sales(), "[10] {} Optional.empty", "the usual offers");
        buy(scene, bot, 0, 2);
        same(villager.getOffers().getFirst().getUses(), 2, "the stock counts");
        same(home(villager) + " " + villages(scene.level.getServer()).size(), "0 0", "no village");
        same(bought(bot).save(), new CompoundTag(), "nothing about the player");
        // The preset turns all three on.
        ServerConfig.PRESET.set(ServerConfig.Preset.RPG);
        check(com.drehverschluss.tradescope.platform.Services.CONFIG.hasSales() && com.drehverschluss.tradescope.platform.Services.CONFIG.hasRegularSales() && com.drehverschluss.tradescope.platform.Services.CONFIG.hasDemand(), "the preset");
    }

    /** Otherwise somebody could carry a villager from place to place until there is a sale. */
    private static void newVillage(Scene scene) {
        villages(scene.level.getServer()).clear();
        Bot bot = rich(scene);
        Villager villager = expert(scene, costs(10, Items.CAKE, 1));
        for (int x = 0; x < 3000; x += 300) {
            place(scene, villager, x);
            same(prices(scene, bot, villager), List.of(10), "a place nobody has traded at");
        }
        place(scene, villager, 0);
        open(bot, villager);
        buy(scene, bot, 0, 1);
        same(shown(bot).getFirst(), 10, "the village begins, and nothing changes in the open window");
        sunrise(scene);
        check(shown(bot).getFirst() < 10, "a sale on the next day");
        // As old as it was after a restart.
        Villages all = Villages.of(scene.level.getServer());
        Villages loaded = (Villages) Mods.call(Villages.class, "load", Files.throughBytes(all.save(new CompoundTag(), scene.level.registryAccess())), scene.level.registryAccess());
        same(List.copyOf(loaded.all()), List.copyOf(all.all()), "after a restart");
    }

    // ---------------------------------------------------------------- D: the signs in the world

    private static SaleSigns found(Scene scene, Bot bot) {
        SaleSigns all = (SaleSigns) Mods.call(SaleWatch.class, "find", bot.player());
        return new SaleSigns(all.merchants().stream().filter(id -> scene.merchants.stream().anyMatch(one -> one instanceof Entity entity && entity.getId() == id)).toList(), all.stalls(), all.blocks()); // the next test can be only some blocks away
    }

    private static void signs(Scene scene) {
        MinecraftServer server = scene.level.getServer();
        ServerConfig.REGULAR_SALES.set(Extra.ON);
        ready(scene);
        AwayTests.around(scene.level, scene.origin);
        Bot one = rich(scene), other = scene.bot();
        Villager expert = expert(scene, costs(10, Items.CAKE, 1)), novice = scene.villager("minecraft:farmer", 1, of(costs(10, Items.CAKE, 1))), poor = expert(scene, costs(1, Items.CAKE, 1));
        Villager without = scene.villager("minecraft:butcher", 4, null);
        BlockPos place = scene.origin.offset(0, 0, 6);
        try {
            same(found(scene, one).merchants(), List.of(expert.getId()), "only who really has a sale");
            check(((com.drehverschluss.tradescope.mixin.AbstractVillagerAccessor) without).tradescope$offers() == null, "looking at a villager makes no offers");
            StallEntity stall = Stalls.place(scene.level, place, Direction.NORTH, StallData.NEW.withOwner(one.player().getGameProfile()));
            Mods.call(stall, "employ", Mods.create("com.drehverschluss.tradescope.stall.StallWorker", stall, expert.saveWithoutId(new CompoundTag()), StallData.MARKET, false));
            same(found(scene, one).stalls(), List.of(stall.getBlockPos()), "behind the counter");
            // Only news are sent.
            for (int i = 0; i < 60; i++) {
                Mods.set(SaleWatch.class, SaleWatch.class, "version", (int) Mods.call(Sales.class, "version") - 1); // look now
                SaleWatch.tick(server);
                one.read();
            }
            same(one.client.signs.size(), 1, "packets");
            same(one.client.signs.getFirst().stalls(), List.of(stall.getBlockPos()), "what the client knows");
            // Without a sale for everybody only a regular customer sees it.
            ServerConfig.SALE_CHANCE.set(0.0);
            ready(scene);
            same(found(scene, one), new SaleSigns(List.of(), List.of(), List.of()), "no sale");
            run(scene, one, "tradescope sale regular " + one.player().getScoreboardName() + " 5 minecraft:farmer");
            same(found(scene, one).merchants(), List.of(), "not on the same day");
            sunrise(scene);
            same(found(scene, one).merchants() + " " + found(scene, one).stalls().size() + " " + found(scene, other).merchants(), List.of(expert.getId()) + " 1 []", "only this player");
            same(((RegularDays) Mods.call(bought(one), "regular", "1/minecraft:farmer", day(scene).number())).days(), 5, "seeing it does not begin it");
            sunrise(scene);
            same(found(scene, one).merchants(), List.of(expert.getId()), "it waits");
            check(novice.isAlive() && poor.isAlive(), "the others are there");
            // Away, and in the next world everything is told again.
            expert.moveTo(expert.getX() + 100, expert.getY(), expert.getZ());
            same(found(scene, one).merchants(), List.of(), "too far away");
        } finally {
            StallTests.sweep(scene.level, place);
            scene.level.getEntitiesOfClass(Villager.class, new net.minecraft.world.phys.AABB(place).inflate(8)).forEach(Entity::discard); // the one behind the counter has come out
        }
    }

    /** 50 merchants, 10 players. */
    private static void many(Scene scene) {
        ServerConfig.REGULAR_SALES.set(Extra.ON);
        ready(scene);
        AwayTests.around(scene.level, scene.origin);
        Bot bot = rich(scene);
        String[] jobs = {"farmer", "librarian", "fletcher", "mason", "cleric"};
        for (int i = 0; i < 50; i++) scene.villager("minecraft:" + jobs[i % 5], 3 + i % 3, many());
        long[] times = new long[3];
        for (int round = 0; round < 3; round++) {
            int looks = round == 0 ? 1 : 200;
            if (round == 2) ServerConfig.SALE_CHANCE.set(10.0);
            if (round == 2) ready(scene);
            if (round == 2) found(scene, bot);
            long start = System.nanoTime();
            for (int i = 0; i < looks; i++) found(scene, bot);
            times[round] = (System.nanoTime() - start) / looks / 1000;
        }
        same(found(scene, bot).merchants().size() <= 50, true, "all of them");
        TestMod.LOG.info("[INFO] 50 merchants for one player: first look {} us, then {} us once a second if all have a sale, {} us with the usual chance", times[0], times[1], times[2]);
        check(times[1] < 20_000, "too slow: " + times[1]);
    }

    // ---------------------------------------------------------------- goods that come and go

    private static void newGoods(Scene scene) {
        ServerConfig.SALE_GOODS.set(1);
        ready(scene);
        Bot bot = rich(scene);
        for (int day = 0; day < 25; day++) {
            MerchantOffers offers = of(costs(10, Items.CAKE, 1));
            Villager villager = scene.villager("minecraft:farmer", 4, offers);
            open(bot, villager);
            int price = shown(bot).getFirst();
            check(price < 10, "a sale");
            // It learns something new on the same day: what is on sale stays on sale.
            offers.add(costs(10, THINGS[2 + day % 9], 1));
            offers.add(costs(9, Items.DRAGON_EGG, 1));
            OfferLocks.refresh(bot.player(), (MerchantMenu) bot.player().containerMenu);
            same(shown(bot), List.of(price, 10, 9), "after new goods");
            // And the goods themselves are gone: others take their place.
            offers.removeFirst();
            OfferLocks.refresh(bot.player(), (MerchantMenu) bot.player().containerMenu);
            same(shown(bot).stream().filter(now -> now < 9).count(), 1L, "one of the others");
            bot.close();
            scene.removeMerchants();
            sunrise(scene);
        }
    }

    private static void inBlock(Scene scene) {
        Bot bot = rich(scene);
        AwayTests.around(scene.level, scene.origin);
        Villager villager = expert(scene, costs(10, Items.CAKE, 1));
        List<Integer> prices = look(bot, villager);
        var block = Mods.traderBlock(scene, scene.origin.offset(0, 0, 3), villager);
        try {
            same(found(scene, bot).blocks(), List.of(block.getBlockPos()), "a sign above the block");
            Mods.open(block, bot);
            bot.tick();
            same(shown(bot), prices, "the same sale inside of a block");
            buy(scene, bot, 0, 1);
            sunrise(scene);
            check(shown(bot).getFirst() < 10, "and a new one on the next day");
            bot.close();
        } finally {
            scene.merchants.clear();
            scene.level.setBlock(block.getBlockPos(), net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 2);
        }
    }

    /** The real Villager Hat with a sale: together never more than half. */
    private static void hat(Scene scene) {
        Bot bot = rich(scene);
        Villager villager = expert(scene, costs(20, Items.ELYTRA, 1));
        for (int percent : new int[] {0, 25, 75}) {
            villager.getOffers().getFirst().setSpecialPriceDiff(-20 * percent / 100);
            int price = prices(scene, bot, villager).getFirst();
            check(price >= 10, "a hat with " + percent + " percent: " + price);
            villager.getOffers().getFirst().resetSpecialPriceDiff();
        }
    }

    // ---------------------------------------------------------------- B: regular customers

    /** Only the own sale. */
    private static void regulars(Scene scene) {
        ServerConfig.SALE_CHANCE.set(0.0);
        ServerConfig.REGULAR_SALES.set(Extra.ON);
        ready(scene);
    }

    private static void days(Scene scene) {
        regulars(scene);
        Bot bot = rich(scene), other = rich(scene);
        Villager villager = expert(scene, costs(10, Items.CAKE, 1), offer(Items.WHEAT, 1, new ItemStack(Items.EMERALD)));
        open(bot, villager);
        same(regular(bot), new SaleState.Regular(0, 5, false, SaleState.Phase.COUNTING), "nobody has been here");
        for (int day = 1; day <= 5; day++) {
            scene.expect("not enough money", bot, broke(bot), TradeReason.NOT_ENOUGH_MONEY);
            same(regular(bot).today(), false, "a refused trade");
            if (day % 2 == 0) buy(scene, bot, 0, 1);
            else {
                bot.set(20, new ItemStack(Items.WHEAT, 8));
                bot.tick();
                scene.trade("sell wheat", bot, TradeReason.OK, line(bot, 1, 1, use(bot, 20, 1)));
            }
            same(regular(bot), new SaleState.Regular(day, 5, true, day == 5 ? SaleState.Phase.TOMORROW : SaleState.Phase.COUNTING), "day " + day);
            for (int i = 0; i < 3; i++) buy(scene, bot, 0, 1);
            same(regular(bot).days(), day, "more trades on the same day");
            // Two days without a trade in between do no harm.
            if (day < 5) for (int i = 0; i < 1 + day % 3; i++) sunrise(scene);
            if (day < 5) same(regular(bot), new SaleState.Regular(day, 5, false, SaleState.Phase.COUNTING), "the next day");
        }
        same(shown(bot).getFirst(), 10, "no sale on the same day");
        bot.close();
        open(other, villager);
        same(regular(other).days(), 0, "everybody has own days");
        other.close();
        sunrise(scene);
        open(bot, villager);
        same(regular(bot).phase() + " " + (shown(bot).getFirst() < 10), "SALE true", "the own sale");
        check(infos(bot).get(0).regular(), "and the window says whose it is");
        bot.close();
        same(look(other, villager).getFirst(), 10, "nobody else has it");
    }

    private static TradeRequest broke(Bot bot) {
        bot.player().getInventory().clearContent();
        bot.tick();
        return bot.request(List.of(line(bot, 0, 1)));
    }

    private static void ownSale(Scene scene) {
        regulars(scene);
        Bot bot = rich(scene);
        Villager villager = expert(scene, costs(10, Items.CAKE, 1), costs(8, Items.PAINTING, 1), costs(6, Items.LEAD, 1), costs(1, Items.SADDLE, 1));
        String place = "1/minecraft:farmer";
        // What was bought most often, if anything can be taken off of it. Of equal ones the last.
        Object[][] cases = {{new int[] {1, 3, 2, 9}, 1}, {new int[] {2, 1, 2, 0}, 2}, {new int[] {0, 0, 0, 5}, -1}, {new int[] {4, 0, 0, 0}, 0}};
        for (Object[] one : cases) {
            int[] times = (int[]) one[0];
            open(bot, villager);
            for (int day = 0; day < 5; day++) {
                if (day == 0) for (int i = 0; i < times.length; i++) if (times[i] > 0) buy(scene, bot, i, times[i]);
                if (day > 0) {
                    money(bot);
                    RegularDays regular = (RegularDays) Mods.call(bought(bot), "regular", place, day(scene).number());
                    Mods.call(regular, "count", day(scene).number()); // other days with trades that say nothing about the goods
                }
                if (day == 4) bot.close(); // whoever stands there at sunrise has it at once
                sunrise(scene);
            }
            // Not here for some days: it waits, and it is one whole day long from the first visit on.
            for (int i = 0; i < 3; i++) sunrise(scene);
            open(bot, villager);
            Map<Integer, SaleInfo> infos = infos(bot);
            same(infos.size(), 1, "one of the goods after " + java.util.Arrays.toString(times) + " " + regular(bot) + " " + bought(bot).save());
            int which = infos.keySet().iterator().next();
            if ((int) one[1] >= 0) same(which, one[1], "after " + java.util.Arrays.toString(times));
            else check(which < 3, "drawn from the others");
            check(infos.get(which).regular() && infos.get(which).percent() >= 20 && infos.get(which).percent() <= 40, "" + infos);
            List<Integer> prices = shown(bot);
            buy(scene, bot, which, 1);
            bot.close();
            same(look(bot, villager), prices, "all day long, also after a trade");
            sunrise(scene);
            open(bot, villager);
            same(infos(bot).size() + " " + regular(bot), "0 " + new SaleState.Regular(0, 5, false, SaleState.Phase.COUNTING), "everything begins again");
            bot.close();
        }
        // The best merchant of this kind has nothing for it, the sale waits for another one.
        run(scene, bot, "tradescope sale regular " + bot.player().getScoreboardName() + " 5 minecraft:farmer");
        sunrise(scene);
        Villager novice = scene.villager("minecraft:farmer", 1, of(costs(10, Items.CAKE, 1)));
        open(bot, novice);
        same(regular(bot) + " " + infos(bot), new SaleState.Regular(5, 5, false, SaleState.Phase.ELSEWHERE) + " {}", "a novice");
        bot.close();
        sunrise(scene);
        open(bot, villager);
        same(regular(bot).phase(), SaleState.Phase.SALE, "it was still there");
        bot.close();
    }

    /** Both on the same day: both count, and on the same goods the better one. */
    private static void both(Scene scene) {
        Bot bot = rich(scene), other = scene.bot();
        int same = 0, different = 0, better = 0;
        for (int day = 0; day < 40; day++) {
            regulars(scene);
            run(scene, bot, "tradescope sale regular " + bot.player().getScoreboardName() + " 5 minecraft:farmer");
            sunrise(scene);
            MerchantOffers offers = of(costs(20, Items.CAKE, 1), costs(20, Items.PAINTING, 1));
            Villager villager = scene.villager("minecraft:farmer", 4, offers);
            open(bot, villager);
            List<Integer> own = shown(bot);
            bot.close();
            ServerConfig.SALE_CHANCE.set(100.0);
            ServerConfig.SALE_GOODS.set(1);
            ready(scene);
            List<Integer> all = look(other, villager), now = look(bot, villager);
            for (int i = 0; i < 2; i++) same(now.get(i), Math.min(own.get(i), all.get(i)), "both sales on day " + day + ": " + own + " and " + all);
            if (own.getFirst() < 20 == all.getFirst() < 20) same++;
            else different++;
            if (now.equals(all) && !own.equals(all) && own.getFirst() < 20 == all.getFirst() < 20) better++;
            open(bot, villager);
            same(regular(bot).phase(), SaleState.Phase.SALE, "also if the other one is better");
            bot.close();
            scene.removeMerchants();
            sunrise(scene);
        }
        check(same > 5 && different > 5 && better > 0, "all of it has happened: " + same + ", " + different + ", " + better);
    }

    private static void places(Scene scene) {
        regulars(scene);
        oldVillage(scene, 2, 300);
        Bot bot = rich(scene);
        for (int day = 0; day < 3; day++) {
            open(bot, expert(scene, costs(10, Items.CAKE, 1)));
            buy(scene, bot, 0, 1);
            bot.close();
            if (day == 0) {
                open(bot, scene.villager("minecraft:butcher", 4, of(costs(10, Items.CAKE, 1))));
                same(regular(bot).days(), 0, "another profession");
                buy(scene, bot, 0, 1);
                bot.close();
            }
            sunrise(scene);
        }
        Villager away = scene.villager("minecraft:farmer", 4, of(costs(10, Items.CAKE, 1)));
        place(scene, away, 300);
        Sales.traded(bot.player(), away, Map.of(away.getOffers().getFirst(), 1));
        Map<String, Integer> days = new TreeMap<>();
        bought(bot).regulars().forEach((place, regular) -> days.put(place, regular.days()));
        same(days, new TreeMap<>(Map.of("1/minecraft:farmer", 3, "1/minecraft:butcher", 1, "2/minecraft:farmer", 1)), "each place for itself");
        // Dying and coming back changes nothing.
        CompoundTag before = bought(bot).save();
        bot.die();
        bot.respawn();
        same(bought(bot).save(), before, "after dying");
    }

    /** The file of the player and the one of the world can be from different moments. */
    private static void crash(Scene scene) {
        regulars(scene);
        Bot bot = rich(scene);
        Villager villager = expert(scene, costs(10, Items.CAKE, 1));
        TradeDay day = day(scene);
        run(scene, bot, "tradescope sale regular " + bot.player().getScoreboardName() + " 4 minecraft:farmer");
        sunrise(scene);
        CompoundTag four = Files.throughBytes(bought(bot).save());
        open(bot, villager);
        buy(scene, bot, 0, 1);
        same(regular(bot).phase(), SaleState.Phase.TOMORROW, "the fifth day");
        CompoundTag five = Files.throughBytes(bought(bot).save());
        bot.close();
        sunrise(scene);
        int sale = day.number();
        open(bot, villager);
        same(regular(bot).phase(), SaleState.Phase.SALE, "the day after");
        CompoundTag begun = Files.throughBytes(bought(bot).save());
        bot.close();
        // Every file with the day before, the day itself and the day after.
        Object[][] cases = {
            {four, sale - 1, "COUNTING 4"}, {four, sale, "COUNTING 4"},
            {five, sale - 2, "TOMORROW 5"}, {five, sale - 1, "TOMORROW 5"}, {five, sale, "SALE 5"}, {five, sale + 1, "SALE 5"},
            {begun, sale - 1, "SALE 5"}, {begun, sale, "SALE 5"}, {begun, sale + 1, "COUNTING 0"}};
        for (Object[] one : cases) {
            bought(bot).load(((CompoundTag) one[0]).copy());
            Mods.set(day, TradeDay.class, "number", one[1]);
            TradeDay.tick(scene.level.getServer());
            open(bot, villager);
            same(regular(bot).phase() + " " + regular(bot).days(), one[2], "on day " + ((int) one[1] - sale) + " with " + one[0]);
            // Whatever happens: the fifth day never counts twice, and after the sale there is no second one.
            if (one[0] == four && (int) one[1] == sale) {
                buy(scene, bot, 0, 1);
                same(regular(bot).phase(), SaleState.Phase.TOMORROW, "traded once more, the items of the first time are gone as well");
            }
            bot.close();
        }
        Mods.set(day, TradeDay.class, "number", sale + 1);
        // From the real file of the player.
        bought(bot).load(five.copy());
        TradeDay.tick(scene.level.getServer());
        CompoundTag saved = new CompoundTag();
        bought(bot).write(saved);
        same(saved.getCompound(com.drehverschluss.tradescope.limit.Bought.KEY).getList("regular", 10).size(), 1, "it waits in the file");
        bought(bot).load(begun.copy());
        saved = new CompoundTag();
        bought(bot).write(saved);
        same(saved.contains(com.drehverschluss.tradescope.limit.Bought.KEY), false, "what is over is not saved any more: " + saved);
    }

    private static void size(Scene scene) {
        regulars(scene);
        Bot bot = scene.bot();
        for (int village = 0; village < 150; village++) {
            RegularDays regular = (RegularDays) Mods.call(bought(bot), "regularFrom", village + "/minecraft:farmer", day(scene).number());
            Mods.call(regular, "count", day(scene).number());
            for (int goods = 0; goods < 100; goods++) Mods.call(regular, "buy", "b|minecraft:thing_" + goods, goods == 7 ? 50 : 1 + goods % 3);
        }
        same(bought(bot).regulars().size(), 100, "places");
        check(bought(bot).regulars().containsKey("149/minecraft:farmer") && !bought(bot).regulars().containsKey("0/minecraft:farmer"), "the oldest are forgotten");
        RegularDays last = bought(bot).regulars().get("149/minecraft:farmer");
        CompoundTag goods = last.save().getCompound("goods");
        same(goods.getAllKeys().size(), 40, "goods");
        check(goods.contains("b|minecraft:thing_7") && goods.contains("b|minecraft:thing_99"), "what counts is still there");
        try {
            var out = new java.io.ByteArrayOutputStream();
            net.minecraft.nbt.NbtIo.writeCompressed(bought(bot).save(), out);
            TestMod.LOG.info("[INFO] a regular customer at 100 places with 40 different goods each: {} bytes packed", out.size());
            check(out.size() < 60_000, "too large: " + out.size());
        } catch (java.io.IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private static void regularCommand(Scene scene) {
        regulars(scene);
        AwayTests.around(scene.level, scene.origin);
        Bot bot = rich(scene);
        String name = bot.player().getScoreboardName();
        Villager villager = expert(scene, costs(10, Items.CAKE, 1));
        scene.villager("minecraft:butcher", 2, of(costs(10, Items.CAKE, 1)));
        open(bot, villager);
        same(run(scene, bot, "tradescope sale regular " + name + " 3"), 2, "both professions here: " + bot.client.messages);
        same(regular(bot).days() + " " + regular(bot).phase(), "3 COUNTING", "at once in the open window");
        same(run(scene, bot, "tradescope sale regular " + name + " 0 minecraft:farmer"), 1, "only one of them");
        same(regular(bot).days() + " " + bought(bot).regulars().keySet(), "0 [1/minecraft:butcher]", "back to nothing");
        run(scene, bot, "tradescope sale regular " + name + " 99");
        same(regular(bot).days() + " " + regular(bot).phase(), "5 TOMORROW", "not more than there are");
        sunrise(scene);
        same(regular(bot).phase() + " " + (shown(bot).getFirst() < 10), "SALE true", "the next day");
        run(scene, bot, "tradescope sale regular " + name + " 0");
        same(shown(bot).getFirst() + " " + bought(bot).regulars().size(), "10 0", "taken away again");
        same(run(scene, bot, "tradescope sale regular " + name + " 2 minecraft:wandering_trader"), -1, "nobody is a regular there");
        villages(scene.level.getServer()).clear();
        same(run(scene, bot, "tradescope sale regular " + name + " 2"), -1, "no village");
    }

    /** The same check as for experience: a trade nobody has paid for is none. */
    private static void nothingFlowed(Scene scene) {
        regulars(scene);
        ServerConfig.FUNDS.set(Extra.ON);
        FundsTests.little(0);
        ready(scene);
        Bot bot = rich(scene);
        Villager villager = scene.villager("minecraft:farmer", 1, of(offer(Items.WHEAT, 1, new ItemStack(Items.EMERALD)), offer(Items.WHEAT, 1, new ItemStack(Items.CLAY_BALL))));
        bot.set(20, new ItemStack(Items.WHEAT, 32));
        open(bot, villager);
        scene.expect("no money", bot, bot.request(List.of(line(bot, 0, 1, use(bot, 20, 1)))), TradeReason.FUNDS_EMPTY);
        same(regular(bot).days(), 0, "nothing has happened");
        MerchantOffer wheat = villager.getOffers().getFirst();
        // The result lies there already, and then there is no money for it any more.
        FundsTests.little(1);
        bot.selectOffer(0);
        check(!bot.player().containerMenu.getSlot(2).getItem().isEmpty(), "there is a result for " + text(wheat));
        FundsTests.little(0);
        bot.player().containerMenu.getSlot(2).onTake(bot.player(), new ItemStack(Items.EMERALD));
        same(LimitTests.bought(bot).regulars().size(), 0, "a trade the merchant has not paid for");
        bot.player().containerMenu.getSlot(0).set(ItemStack.EMPTY);
        bot.set(20, new ItemStack(Items.WHEAT, 32));
        bot.tick();
        scene.trade("goods for goods", bot, TradeReason.OK, line(bot, 1, 1, use(bot, 20, 1)));
        same(regular(bot).days(), 1, "goods are enough");
    }

    // ---------------------------------------------------------------- C: in demand today

    private static final String KIND = "tradescope:demand/";

    private static String value(ItemStack stack, Demand demand) {
        Fraction value = FoundItems.value(ResourceLocation.withDefaultNamespace("weaponsmith"), stack, demand);
        return value == null ? "-" : new java.math.BigDecimal(value.numerator()).divide(new java.math.BigDecimal(value.denominator()), 3, java.math.RoundingMode.HALF_UP).stripTrailingZeros().toPlainString();
    }

    private static ItemStack rare(Item item, int level) {
        ItemStack stack = new ItemStack(item);
        if (level > 0) stack.set(DataComponents.REPAIR_COST, level);
        return stack;
    }

    private static void demand(Scene scene, String values) {
        FoundTests.on(scene, "{'values': {" + values + "}, " + FoundTests.RARE + "}");
        ServerConfig.SALES.set(Extra.OFF);
        for (var one : List.of(ServerConfig.DAILY_LIMIT, ServerConfig.FUNDS, ServerConfig.REGULAR_SALES)) one.set(Extra.OFF);
        ServerConfig.DEMAND.set(Extra.ON);
        ServerConfig.DEMAND_CHANCE.set(100.0);
        ready(scene);
    }

    /** {@link FoundTests#RARE}: 1, 2, 5, 10 and 20 on top of the material. */
    private static void rarity(Scene scene) {
        demand(scene, "'minecraft:mace': 1.5, 'minecraft:netherite_sword': 4");
        Demand swords = new Demand(ResourceLocation.parse(KIND + "swords"), 50);
        String[] usual = {"4", "5", "6", "9", "14", "24"}, more = {"4", "5.5", "7", "11.5", "19", "34"};
        for (int level = 0; level < usual.length; level++) {
            ItemStack stack = rare(Items.NETHERITE_SWORD, level);
            same(value(stack, null) + " " + value(stack, swords), usual[level] + " " + more[level], "a sword with rarity " + level);
            same(FoundItems.isInDemand(stack, swords), level > 0, "golden with rarity " + level);
            same(value(rare(Items.MACE, level), swords), value(rare(Items.MACE, level), null), "a mace is no sword");
        }
        ItemStack worn = rare(Items.NETHERITE_SWORD, 4);
        worn.setDamageValue(worn.getMaxDamage() / 2);
        same(value(worn, swords), "9.504", "half worn");
        // From a merchant: no rarity, and so nothing on top either.
        ItemStack bought = rare(Items.NETHERITE_SWORD, 5);
        bought.set(DataComponents.LORE, new net.minecraft.world.item.component.ItemLore(List.of(net.minecraft.network.chat.Component.literal("Bought"))));
        same(value(bought, swords), "0.9", "bought");
    }

    private static void kinds(Scene scene) {
        demand(scene, "'minecraft:mace': 1.5");
        Set<String> smith = kinds("weaponsmith"), armorer = kinds("armorer"), fletcher = kinds("fletcher"), tools = kinds("toolsmith");
        TestMod.LOG.info("[INFO] in demand: weaponsmith {}, armorer {}, fletcher {}, toolsmith {}, cleric {}", smith, armorer, fletcher, tools, kinds("cleric"));
        check(smith.contains("swords") && smith.contains("axes") && !smith.contains("helmets") && !smith.contains("bows"), "weaponsmith: " + smith);
        check(armorer.containsAll(List.of("helmets", "chestplates", "leggings", "boots")) && !armorer.contains("swords"), "armorer: " + armorer);
        check(fletcher.contains("bows") && Set.of("bows", "crossbows").containsAll(fletcher), "fletcher: " + fletcher); // a crossbow is only sold, so it has no value of its own
        check(tools.containsAll(List.of("pickaxes", "axes", "shovels", "hoes")) && !tools.contains("helmets") && !tools.contains("bows"), "toolsmith: " + tools);
        same(kinds("farmer"), Set.of(), "farmers buy no found items");
        // Every kind comes some day, and all smiths of a village look for the same.
        Set<String> seen = new TreeSet<>();
        Villager one = scene.villager("minecraft:weaponsmith", 1, Deals.all()), other = scene.villager("minecraft:weaponsmith", 5, Deals.all());
        for (int day = 0; day < 80; day++) {
            Demand demand = Sales.demand(one);
            same(Sales.demand(other), demand, "both smiths");
            seen.add(demand.kind().getPath().substring(7));
            sunrise(scene);
        }
        same(seen, smith, "all of them");
        // Without a mod that knows rarities there is nothing to pay more for.
        FoundTests.on(scene, "{'surcharges': {'minecraft:repair_cost': {'1': 0}}}");
        ready(scene);
        if (!Mods.loaded("apotheosis")) same(kinds("weaponsmith") + " " + (Sales.demand(one) == null), "[] true", "nothing has a rarity");
    }

    private static Set<String> kinds(String trader) {
        return DemandKinds.of(ResourceLocation.withDefaultNamespace(trader)).stream().map(id -> id.getPath().substring(7)).collect(Collectors.toCollection(TreeSet::new));
    }

    /** What lies on the table was worth more yesterday, or less. */
    private static void otherDay(Scene scene) {
        demand(scene, "'minecraft:netherite_sword': 4, 'minecraft:mace': 4");
        Bot bot = scene.bot();
        scene.villager("minecraft:weaponsmith", 5, of(costs(10, Items.CAKE, 1)));
        bot.set(9, rare(Items.NETHERITE_SWORD, 4));
        scene.open(bot);
        int changed = 0;
        for (int day = 0; day < 30; day++) {
            bot.set(9, rare(Items.NETHERITE_SWORD, 4));
            bot.tick();
            Demand demand = Sales.demand(scene.merchants.getFirst());
            boolean swords = demand.kind().getPath().endsWith("/swords");
            com.drehverschluss.tradescope.server.MerchantSession.tick(scene.level.getServer());
            bot.read();
            same(bot.client.found.getLast().items().getFirst().thousandths() + " " + bot.client.found.getLast().items().getFirst().more(), swords ? "19000 true" : "14000 false", "what the client knows");
            same(bot.client.found.getLast().wanted().orElseThrow().kind(), demand.kind(), "and what is in demand");
            SlotUse sword = use(bot, 9, 1);
            TradeRequest request = new TradeRequest(bot.containerId(), bot.revision(), List.of(), List.of(sword), 0, swords ? 19000 : 14000);
            sunrise(scene);
            boolean now = Sales.demand(scene.merchants.getFirst()).kind().getPath().endsWith("/swords");
            int before = count(bot, Items.EMERALD);
            TradeReason reason = bot.answer(request);
            same(reason, now == swords ? TradeReason.OK : TradeReason.OFFERS_CHANGED, "the value of yesterday");
            same(count(bot, Items.EMERALD) - before, now != swords ? 0 : now ? 19 : 14, "emeralds");
            if (now != swords) changed++;
            bot.player().getInventory().clearContent();
        }
        check(changed > 4, "how often it has changed: " + changed);
        for (long forged : new long[] {0, 1, 13999, Long.MAX_VALUE}) {
            bot.set(9, rare(Items.NETHERITE_SWORD, 4));
            bot.tick();
            same(bot.answer(new TradeRequest(bot.containerId(), bot.revision(), List.of(), List.of(use(bot, 9, 1)), 0, forged)), TradeReason.OFFERS_CHANGED, "forged " + forged);
        }
    }

    /** Somebody sells swords with a rarity on them, without a mark: on sale there, and in demand somewhere else. */
    private static void noLoop(Scene scene) {
        demand(scene, "'minecraft:netherite_sword': 4");
        Files.use(scene, "mason", "{'trader': 'minecraft:mason', 'levels': {'1': {'sells': [{'item': 'minecraft:netherite_sword', 'components': {'minecraft:repair_cost': 4}, 'price': 18}, {'item': 'minecraft:netherite_sword', 'price': 3}]}}}");
        Values.apply(scene.level.getServer(), true);
        ServerConfig.SALES.set(Extra.ON);
        Resale.clear();
        ready(scene);
        Demand swords = new Demand(ResourceLocation.parse(KIND + "swords"), 50);
        ItemStack sold = rare(Items.NETHERITE_SWORD, 4), found = rare(Items.NETHERITE_SWORD, 5);
        same(value(sold, swords), value(sold, null), "nothing on top of what can be bought like this");
        check(new java.math.BigDecimal(value(sold, swords)).compareTo(java.math.BigDecimal.ONE) < 0, "and less than it can ever cost: " + value(sold, swords));
        check(new java.math.BigDecimal(value(found, swords)).compareTo(new java.math.BigDecimal(value(found, null))) > 0, "another rarity is worth more: " + value(found, swords));
        same(value(rare(Items.NETHERITE_SWORD, 0), swords), value(rare(Items.NETHERITE_SWORD, 0), null), "without a rarity");
        same(PriceCheck.run(scene.level.getServer()).found(), List.of(), "found items that pay off");
    }

    /** Expensive enough to be worth 14 as usual, but not 19: with every discount it costs an emerald and two blocks, 19 altogether, and nine tenths of that is the most anybody pays. */
    private static void soldLikeThis(Scene scene) {
        demand(scene, "'minecraft:netherite_sword': 4");
        Demand swords = new Demand(ResourceLocation.parse(KIND + "swords"), 50);
        ItemStack sold = rare(Items.NETHERITE_SWORD, 4);
        String file = "{'trader': 'minecraft:wandering_trader', 'groups': {'common': {'sells': [{'item': 'minecraft:netherite_sword', 'components': {'minecraft:repair_cost': 4}, 'price': 64, 'extra': {'item': 'minecraft:emerald_block', 'count': 2}}]}}}";
        same(value(sold, null) + " " + value(sold, swords), "14 19", "nobody sells it with this rarity");
        same(Files.use(scene, "wanderer", file).problems().size(), 0, "problems");
        Values.apply(scene.level.getServer(), true);
        same(value(sold, null) + " " + value(sold, swords), "14 17.1", "sold with this rarity by a wandering trader");
    }
}

package com.drehverschluss.tradescope.test;

import com.drehverschluss.tradescope.trade.TradeLine;
import static com.drehverschluss.tradescope.test.CoinTests.coin;
import static com.drehverschluss.tradescope.test.CoinTests.coins;
import static com.drehverschluss.tradescope.test.CoinTests.owned;
import static com.drehverschluss.tradescope.test.CoinTests.pieces;
import static com.drehverschluss.tradescope.test.CoinTests.purse;
import static com.drehverschluss.tradescope.test.CoinTests.server;
import static com.drehverschluss.tradescope.test.CoinTests.trade;
import static com.drehverschluss.tradescope.test.Deals.of;
import static com.drehverschluss.tradescope.test.Deals.offer;
import static com.drehverschluss.tradescope.test.Scene.check;
import static com.drehverschluss.tradescope.test.Scene.same;

import com.drehverschluss.tradescope.client.editor.Draft;
import com.drehverschluss.tradescope.client.editor.DraftEntry;
import com.drehverschluss.tradescope.coin.Coins;
import com.drehverschluss.tradescope.coin.CurrencyFile;
import com.drehverschluss.tradescope.config.ServerConfig;
import com.drehverschluss.tradescope.config.ServerConfig.Extra;
import com.drehverschluss.tradescope.limit.MerchantFunds;
import com.drehverschluss.tradescope.network.EditorRequest;
import com.drehverschluss.tradescope.sale.OfferSale;
import com.drehverschluss.tradescope.sale.SaleInfo;
import com.drehverschluss.tradescope.trade.Currency;
import com.drehverschluss.tradescope.trade.ExactPrice;
import com.drehverschluss.tradescope.trade.Fraction;
import com.drehverschluss.tradescope.trade.OfferInfo;
import com.drehverschluss.tradescope.trade.OfferTerms;
import com.drehverschluss.tradescope.trade.Started;
import com.drehverschluss.tradescope.trade.TradeReason;
import com.drehverschluss.tradescope.trader.EditorFile;
import com.drehverschluss.tradescope.trader.OfferMark;
import com.drehverschluss.tradescope.trader.Report;
import com.drehverschluss.tradescope.value.Resale;
import com.drehverschluss.tradescope.wanted.WantedOffers;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.SplittableRandom;
import java.util.function.Consumer;
import java.util.stream.IntStream;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.trading.ItemCost;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.item.trading.MerchantOffers;

/** Coins together with everything else: trader files, the cleric, sales, limits, funds, found items, the window of the game and machines. */
final class CoinWorldTests {
    private static final String CLERIC = "tradescope:emeralds";

    private CoinWorldTests() {}

    static void register() {
        add("coin16_prices_in_files", CoinWorldTests::files);
        add("coin17_cleric", CoinWorldTests::cleric);
        add("coin18_cleric_and_own_files", CoinWorldTests::ownFiles);
        add("coin19_sales", CoinWorldTests::sales);
        add("coin20_no_sale_pays_off", CoinWorldTests::resale);
        add("coin21_limit_to_the_last_piece", CoinWorldTests::limit);
        add("coin22_funds_and_found_items", CoinWorldTests::funds);
        add("coin23_window_of_the_game", CoinWorldTests::window);
        add("coin24_another_mod_pays_on_top", CoinWorldTests::onTop);
        add("coin24_emeralds_for_a_block", CoinWorldTests::swapped);
        add("coin25_mystery_goods_give_back_coins", CoinWorldTests::mystery);
        add("coin26_editor", CoinWorldTests::editor);
        add("coin27_values", CoinWorldTests::values);
        add("coin30_every_offer_there_is", scene -> {
            SaleTests.on(scene);
            SaleTests.everyOffer(scene);
        });
        add("coin34_examples_of_the_docs", CoinWorldTests::docs);
        TestList.addWith("supplementaries", "coin33_red_merchant", with(CoinWorldTests::redMerchant));
        TestList.addWith("easy_villagers", "coin28_auto_trader", with(CoinWorldTests::autoTrader));
        TestList.addWith("reliquified_artifacts", "coin29_hat", with(CoinWorldTests::hat));
    }

    private static void add(String name, Consumer<Scene> test) {
        TestList.add(name, with(test));
    }

    private static Consumer<Scene> with(Consumer<Scene> test) {
        return scene -> {
            CoinTests.on(server(scene));
            try {
                test.accept(scene);
            } finally {
                Files.delete();
                FoundTests.off();
                LimitTests.off(scene);
                CoinTests.off(server(scene));
                com.drehverschluss.tradescope.trader.TraderFiles.apply(server(scene));
            }
        };
    }

    // ---------------------------------------------------------------- helpers

    private static Bot rich(Scene scene, long money) {
        Bot bot = scene.bot();
        bot.player().getInventory().clearContent();
        purse(bot.player(), money);
        bot.tick();
        return bot;
    }

    private static void open(Bot bot, Villager villager) {
        if (bot.player().containerMenu != bot.player().inventoryMenu) bot.close();
        check(bot.open(villager), "the window opens");
        bot.tick();
    }

    private static int count(Bot bot, Item item) {
        return bot.player().getInventory().countItem(item);
    }

    /** What one trade costs (below 0) or brings, in bronze as an exact number. */
    private static String bronze(MerchantOffer offer) {
        return OfferTerms.of(Currency.current(), offer).balance().times(10).toString();
    }

    /** The same as the client knows it. */
    private static String shown(Bot bot, int index) {
        bot.read();
        MerchantOffer offer = bot.client.state.offers().get(index).copy();
        OfferInfo info = bot.client.state.infos().getOrDefault(index, OfferInfo.NONE);
        ExactPrice.set(offer, info.exact());
        if (info.wanted().isPresent()) offer = new com.drehverschluss.tradescope.trade.WantedOffer(offer, info.wanted().get().left(), stack -> true, info.wanted().get().plain() ? info.wanted().get().icon().now() : ItemStack.EMPTY);
        return bronze(offer);
    }

    private static int index(Villager villager, String entry) {
        MerchantOffers offers = villager.getOffers();
        return IntStream.range(0, offers.size()).filter(i -> OfferMark.of(offers.get(i)) != null && OfferMark.of(offers.get(i)).entry().equals(entry)).findFirst().orElse(-1);
    }

    private static String emeraldRow(Villager villager) {
        villager.getOffers();
        return index(villager, CLERIC) < 0 ? "none" : "there";
    }

    /** Any item, however many slots it takes. */
    private static com.drehverschluss.tradescope.trade.SlotUse[] take(Bot bot, Item item, int count) {
        List<com.drehverschluss.tradescope.trade.SlotUse> uses = new ArrayList<>();
        for (int slot = 0; slot < 36 && count > 0; slot++) {
            int here = Math.min(count, bot.item(slot).is(item) ? bot.item(slot).getCount() : 0);
            if (here > 0) uses.add(Deals.use(bot, slot, here));
            count -= here;
        }
        return uses.toArray(com.drehverschluss.tradescope.trade.SlotUse[]::new);
    }

    private static TradeLine sell(Bot bot, int index, Item item, int count) {
        return pieces(bot, index, count, take(bot, item, count));
    }

    // ---------------------------------------------------------------- trader files

    private static final String PARTS = """
        {'trader': 'minecraft:farmer', 'levels': {'1': {'sells': [{'id': 'half', 'item': 'minecraft:cake', 'price': 0.5}, {'id': 'more', 'item': 'minecraft:saddle', 'price': 1.5, 'price_multiplier': 0}, {'id': 'dear', 'item': 'minecraft:bell', 'price': 70.5}],
            'buys': [{'id': 'little', 'item': 'minecraft:apple', 'count': 3, 'price': 0.7}, {'id': 'wheat', 'item': 'minecraft:wheat', 'count': 10, 'price': 2.5}, {'id': 'swords', 'match': 'minecraft:iron_sword', 'price': 1.2}]}}}""";

    private static void files(Scene scene) {
        MinecraftServerSwitch money = new MinecraftServerSwitch(scene);
        // Without coins everything is rounded in favor of the trader, and it is said.
        money.emeralds();
        Report report = Files.use(scene, "farmer", PARTS);
        same(report.problems().size(), 6, "all six are named: " + report.problems());
        Villager villager = scene.villager("minecraft:farmer", 1, null);
        villager.setOffers(new MerchantOffers());
        Mods.call(villager, "tradescope$updateTrades");
        same(villager.getOffers().stream().map(offer -> offer.getCostA().getCount() + "+" + offer.getCostB().getCount() + ">" + offer.getResult().getCount() + " " + offer.getResult().getItem()).toList().toString(),
            "[1+0>1 minecraft:cake, 2+0>1 minecraft:saddle, 64+7>1 minecraft:bell, 10+0>2 minecraft:emerald, 1+0>1 minecraft:emerald]", "whole emeralds, and nothing for less than one");
        // With coins the very same merchant has the exact prices at once.
        money.coins();
        same(index(villager, "half") + " " + bronze(villager.getOffers().get(0)) + " " + bronze(villager.getOffers().get(1)) + " " + bronze(villager.getOffers().get(2)) + " " + bronze(villager.getOffers().get(3)), "0 -5 -15 -705 25", "exact");
        villager.setOffers(new MerchantOffers());
        Mods.call(villager, "tradescope$updateTrades");
        same(villager.getOffers().size(), 6, "all of them");
        Bot bot = rich(scene, 10_000);
        open(bot, villager);
        for (int i = 0; i < 6; i++) same(shown(bot, i), i == 5 ? "12" : bronze(offerOf(villager, i)), "the client knows the price of " + i);
        trade("half", bot, TradeReason.OK, pieces(bot, 0, 1));
        same(purse(bot.player()), 9_995L, "5 bronze");
        trade("one and a half", bot, TradeReason.OK, pieces(bot, 1, 2));
        same(purse(bot.player()), 9_965L, "2 x 15");
        trade("70.5", bot, TradeReason.OK, pieces(bot, 2, 1));
        same(purse(bot.player()), 9_260L, "705");
        bot.set(9, new ItemStack(Items.WHEAT, 64)).set(10, new ItemStack(Items.APPLE, 64)).set(11, new ItemStack(Items.IRON_SWORD));
        bot.tick();
        trade("wheat", bot, TradeReason.OK, sell(bot, index(villager, "wheat"), Items.WHEAT, 10));
        same(purse(bot.player()), 9_285L, "25");
        int apples = index(villager, "little"), swords = index(villager, "swords");
        check(bot.client.state.infos().get(apples).wanted().orElseThrow().plain() && !bot.client.state.infos().get(swords).wanted().orElseThrow().plain(), "apples are nothing special, swords are");
        trade("apples", bot, TradeReason.OK, plain(bot, apples, Items.APPLE, 3));
        same(purse(bot.player()), 9_292L, "7 for 3");
        trade("one apple", bot, TradeReason.OK, plain(bot, apples, Items.APPLE, 1));
        same(purse(bot.player()), 9_294L, "2.33 for one");
        trade("a sword", bot, TradeReason.OK, plain(bot, swords, Items.IRON_SWORD, 1));
        same(purse(bot.player()), 9_306L, "12");
        // Discounts are whole emeralds like in the game, but never more than the limit allows and never down to nothing.
        villager.getOffers().get(1).setSpecialPriceDiff(-5);
        same(bronze(villager.getOffers().get(1)), "-5", "1.5 with 1 off");
        ServerConfig.DISCOUNT_LIMIT.set(Extra.ON);
        com.drehverschluss.tradescope.limit.PriceRules.update();
        same(bronze(villager.getOffers().get(1)), "-15/2", "but half of it at least");
        // Saved with the offer.
        var ops = scene.level.registryAccess().createSerializationContext(NbtOps.INSTANCE);
        CompoundTag saved = (CompoundTag) MerchantOffer.CODEC.encodeStart(ops, villager.getOffers().get(2)).getOrThrow();
        same(saved.getString("tradescope_price"), "141/2", "saved");
        same(bronze(MerchantOffer.CODEC.parse(ops, saved).getOrThrow()), "-705", "and read");
        for (String wrong : new String[] {"-1/2", "x", "1/0", ""}) {
            saved.putString("tradescope_price", wrong);
            same(bronze(MerchantOffer.CODEC.parse(ops, saved).getOrThrow()), "-710", "somebody wrote " + wrong);
        }
        // Another price reaches everybody at once, and back to emeralds nobody sells an apple.
        Files.use(scene, "farmer", PARTS.replace("0.7", "0.9").replace("70.5", "70.2"));
        same(bronze(offerOf(villager, 2)) + " " + bronze(offerOf(villager, apples)), "-702 9", "new prices");
        money.emeralds();
        bot.tick();
        same(WantedOffers.data(villager.getOffers().get(apples)).plain(), true, "the offer waits");
        same(bot.trade(plain(bot, apples, Items.APPLE, 3)), TradeReason.SOLD_OUT, "nobody uses it");
        // What cannot be is named.
        money.coins();
        for (String[] wrong : new String[][] {{"{'item': 'minecraft:emerald', 'price': 1}", "sells", "only bought"}, {"{'mystery': 'tradescope:tool', 'price': 1.5}", "sells", "whole emeralds"}, {"{'item': 'minecraft:bread', 'price': 0.0000001}", "sells", "whole number"},
            {"{'item': 'minecraft:bread', 'price': 128.5}", "sells", "whole number"}, {"{'item': 'minecraft:potion[potion_contents=\\'minecraft:water\\']', 'price': 0.5}", "buys", "without own data"}, {"{'item': 'minecraft:bread', 'price': 1, 'only_with': 'gold'}", "sells", "only_with"}}) {
            Report one = Files.use(scene, "farmer", ("{'trader': 'minecraft:farmer', 'levels': {'1': {'" + wrong[1] + "': [" + wrong[0] + "]}}}").replace("\\'", "\\\""));
            check(one.problems().stream().anyMatch(problem -> problem.toString().contains(wrong[2])), wrong[0] + ": " + one.problems());
        }
    }

    private static MerchantOffer offerOf(Villager villager, int index) {
        return WantedOffers.view(villager.getOffers()).get(index);
    }

    /** An offer the game cannot do: the client names the item it was told. */
    private static TradeLine plain(Bot bot, int index, Item item, int count) {
        MerchantOffer offer = WantedOffers.view(bot.offers()).get(index);
        return new TradeLine(index, count, offer.getCostA(), offer.getCostB().copy(), offer.getResult().copy(), List.of(take(bot, item, count)));
    }

    /** To and fro. */
    private record MinecraftServerSwitch(Scene scene) {
        void coins() {
            CoinTests.on(server(scene));
        }

        void emeralds() {
            CoinTests.off(server(scene));
        }
    }

    // ---------------------------------------------------------------- the cleric

    private static void cleric(Scene scene) {
        MinecraftServerSwitch money = new MinecraftServerSwitch(scene);
        LimitTests.on(scene);
        money.emeralds();
        Villager villager = scene.villager("minecraft:cleric", 1, null);
        villager.setOffers(of(offer(new ItemCost(Items.ROTTEN_FLESH, 32), null, new ItemStack(Items.EMERALD), 16, 2)));
        MerchantOffers before = villager.getOffers();
        same(emeraldRow(villager) + " " + (villager.getOffers() == before), "none true", "with emeralds nothing changes");
        money.coins();
        same(emeraldRow(villager) + " " + villager.getOffers().size(), "there 2", "one that has its offers already gets it as well");
        same(emeraldRow(scene.villager("minecraft:farmer", 1, null)), "none", "nobody else");
        Bot bot = rich(scene, 0);
        bot.set(9, new ItemStack(Items.EMERALD, 64)).set(10, new ItemStack(Items.EMERALD_BLOCK, 5));
        open(bot, villager);
        int row = index(villager, CLERIC);
        same(shown(bot, row) + " " + bot.client.state.infos().get(row).limit().orElseThrow().left(), "5 16", "5 bronze, 16 a day");
        trade("one", bot, TradeReason.OK, plain(bot, row, Items.EMERALD, 1));
        same(purse(bot.player()) + " " + count(bot, Items.EMERALD), "5 63", "5 bronze for one");
        trade("16 more", bot, TradeReason.NOT_ENOUGH_STOCK, plain(bot, row, Items.EMERALD, 16));
        trade("15 more", bot, TradeReason.OK, plain(bot, row, Items.EMERALD, 15));
        same(purse(bot.player()) + " " + count(bot, Items.EMERALD), "80 48", "80 for 16");
        trade("the 17th", bot, TradeReason.SOLD_OUT, plain(bot, row, Items.EMERALD, 1));
        LimitTests.bought(bot).load(new CompoundTag());
        bot.tick();
        var block = plain(bot, row, Items.EMERALD, 1);
        same(bot.trade(new TradeLine(row, 1, block.costA(), block.costB(), block.result(), List.of(Deals.use(bot, 10, 1)))), TradeReason.WRONG_ITEM, "no blocks");
        ItemStack coin = coins(Coins.SILVER, 1);
        bot.set(11, coin);
        same(bot.trade(new TradeLine(row, 1, block.costA(), block.costB(), block.result(), List.of(Deals.use(bot, 11, 1)))), TradeReason.WRONG_ITEM, "no coins");
        bot.set(11, ItemStack.EMPTY);
        // Out of the funds.
        ServerConfig.FUNDS.set(Extra.ON);
        ServerConfig.FUNDS_BY_LEVEL.set(List.of(1, 1, 1, 1, 1));
        bot.tick();
        trade("more than there is", bot, TradeReason.FUNDS_TOO_MUCH, plain(bot, row, Items.EMERALD, 3));
        trade("all there is", bot, TradeReason.OK, plain(bot, row, Items.EMERALD, 2));
        trade("nothing left", bot, TradeReason.FUNDS_EMPTY, plain(bot, row, Items.EMERALD, 1));
        ServerConfig.FUNDS.set(Extra.AUTOMATIC);
        // It stays over saving, learning and new offers, and there is only one.
        CompoundTag tag = new CompoundTag();
        villager.addAdditionalSaveData(tag);
        villager.readAdditionalSaveData(tag);
        villager.setVillagerData(villager.getVillagerData().setLevel(3));
        Mods.call(villager, "tradescope$updateTrades");
        same(villager.getOffers().stream().filter(offer -> WantedOffers.data(offer) != null).count(), 1L, "one row");
        villager.setOffers(new MerchantOffers());
        same(emeraldRow(villager), "none", "a list somebody has put in is looked at with the next change");
        Mods.set(villager, net.minecraft.world.entity.npc.AbstractVillager.class, "offers", null);
        villager.getOffers();
        same(emeraldRow(villager), "there", "new offers have it as well");
        // Without coins it is gone, the rest is the same.
        List<MerchantOffer> others = villager.getOffers().stream().filter(offer -> WantedOffers.data(offer) == null).toList();
        money.emeralds();
        same(emeraldRow(villager) + " " + List.copyOf(villager.getOffers()).equals(others), "none true", "gone without a trace");
        for (MerchantOffer offer : villager.getOffers()) check(!MerchantOffer.CODEC.encodeStart(scene.level.registryAccess().createSerializationContext(NbtOps.INSTANCE), offer).getOrThrow().toString().contains("tradescope"), "nothing at the offers");
    }

    private static void ownFiles(Scene scene) {
        String entry = "{'id': '" + CLERIC + "', 'item': 'minecraft:emerald', 'price': 1, 'limit': 32, 'standing': true, 'only_with': 'coins'}";
        Villager villager = scene.villager("minecraft:cleric", 2, null);
        villager.getOffers();
        same(emeraldRow(villager), "there", "without a file");
        for (String[] one : new String[][] {
            {"{'trader': 'minecraft:cleric', 'levels': {'2': {'sells': [{'item': 'minecraft:cake', 'price': 1}]}}}", "there 5", "a file about something else"},
            {"{'trader': 'minecraft:cleric', 'mode': 'add', 'levels': {'1': {'sells': [{'item': 'minecraft:cake', 'price': 1}]}}}", "there 5", "one that only adds something"},
            {"{'trader': 'minecraft:cleric', 'funds': 5}", "there 5", "one about the funds"},
            {"{'trader': 'minecraft:cleric', 'levels': {'1': {'sells': [{'item': 'minecraft:cake', 'price': 1}]}}}", "none", "a level that was written anew"},
            {"{'trader': 'minecraft:cleric', 'levels': {'1': {'buys': [" + entry + "]}}}", "there 10", "10 bronze for whoever has saved emeralds"},
            {"{'trader': 'minecraft:cleric', 'mode': 'add', 'levels': {'2': {'buys': [" + entry + "]}}}", "there 10", "the same id in a file that adds"},
            {"{'trader': 'minecraft:cleric', 'mode': 'add', 'levels': {'3': {'buys': [" + entry + "]}}}", "none", "too high for this one"}}) {
            Report report = Files.use(scene, "cleric", one[0]);
            same(report.problems().size(), 0, one[2] + ": " + report.problems());
            String row = emeraldRow(villager);
            same(row + (row.equals("none") ? "" : " " + bronze(offerOf(villager, index(villager, CLERIC)))), one[1], one[2]);
        }
        // The same whole price without coins: not there, and nobody has to hear about it.
        CoinTests.off(server(scene));
        same(Files.use(scene, "cleric", "{'trader': 'minecraft:cleric', 'levels': {'1': {'buys': [" + entry + "], 'sells': [{'item': 'minecraft:cake', 'price': 1}]}}}").problems(), List.of(), "nothing is wrong without coins");
        same(emeraldRow(villager), "none", "only with coins");
        CoinTests.on(server(scene));
        same(emeraldRow(villager), "there", "and at once with them");
        Files.delete();
        com.drehverschluss.tradescope.trader.TraderFiles.apply(server(scene));
        same(emeraldRow(villager) + " " + bronze(offerOf(villager, index(villager, CLERIC))), "there 5", "and back");
        // What was locked by a file that is gone stays locked, although there is something of Tradescope for him.
        MerchantOffer locked = offer(new ItemCost(Items.EMERALD, 1), null, new ItemStack(Items.CAKE), 16, 1);
        ((OfferMark.Holder) locked).tradescope$mark(new OfferMark("gone", true, "1"));
        Villager other = scene.villager("minecraft:cleric", 1, of(locked));
        Bot bot = rich(scene, 100);
        open(bot, other);
        same(bot.trade(pieces(bot, 0, 1)), TradeReason.LOCKED, "still locked");
    }

    // ---------------------------------------------------------------- sales

    private static MerchantOffer costs(int emeralds, Item item, int count) {
        return offer(new ItemCost(Items.EMERALD, emeralds), null, new ItemStack(item, count), 12, 1);
    }

    private static final Item[] THINGS = {Items.CAKE, Items.PAINTING, Items.LEAD, Items.SADDLE, Items.BELL, Items.NAME_TAG, Items.CLOCK, Items.SPONGE};

    private static void sales(Scene scene) {
        SaleTests.on(scene);
        ServerConfig.SALE_GOODS.set(100);
        Bot bot = rich(scene, 100_000);
        SplittableRandom random = new SplittableRandom(7);
        int cheap = 0, broken = 0;
        for (int day = 0; day < 40; day++) {
            List<MerchantOffer> offers = new ArrayList<>();
            for (int i = 0; i < THINGS.length; i++) offers.add(costs(i == 0 ? 1 : 1 + random.nextInt(64), THINGS[i], i == 0 ? 6 : 1));
            Villager villager = scene.villager("minecraft:farmer", 4, of(offers.toArray(MerchantOffer[]::new)));
            open(bot, villager);
            bot.player().getInventory().clearContent();
            int found = 0;
            for (int i = 0; i < THINGS.length; i++) {
                MerchantOffer offer = villager.getOffers().get(i);
                OfferSale sale = OfferSale.of(offer);
                bot.read();
                SaleInfo info = bot.client.state.infos().getOrDefault(i, OfferInfo.NONE).sale().orElse(null);
                same(sale != null, info != null, "the client knows about it");
                if (sale == null) continue;
                found++;
                int usual = offer.getItemCostA().count() * 10;
                Fraction now = OfferTerms.of(Currency.current(), offer).balance().negate().times(10);
                check(now.denominator() == 1 && now.numerator() * 10 >= usual * 6L && now.numerator() * 10 <= usual * 8L, usual + " became " + now);
                same(shown(bot, i), "-" + now, "and as the client sees it");
                same((long) info.percent(), new Fraction((usual - now.numerator()) * 100, usual).rounded(), "percent");
                check(offer.getCostA().getCount() * 10L >= now.numerator() && offer.getCostA().getCount() * 10L < now.numerator() + 10, "the window of the game rounds up");
                TradeLine stale = new TradeLine(i, 1, offer.getCostA(), offer.getCostB().copy(), offer.getResult().copy(), java.util.Optional.of(now.dividedBy(10).minus(new Fraction(1, 10))), List.of());
                trade("another price than the client has seen", bot, TradeReason.OFFERS_CHANGED, stale);
                if (usual == 10) cheap++;
                if (now.numerator() % 10 != 0) broken++;
                long before = purse(bot.player());
                int count = offer.getResult().getCount();
                trade("on sale", bot, TradeReason.OK, pieces(bot, i, count));
                same(before - purse(bot.player()), now.numerator(), "paid");
                if (count > 1) {
                    before = purse(bot.player());
                    trade("a single piece on sale", bot, TradeReason.OK, pieces(bot, i, 1));
                    same(before - purse(bot.player()), Math.ceilDiv(now.numerator(), count), "one of " + count);
                }
            }
            check(found > 0, "something is on sale every day");
            bot.close();
            LimitTests.bought(bot).load(new CompoundTag());
            scene.removeMerchants();
            LimitTests.sunrise(scene);
        }
        check(cheap > 15 && broken > 100, "goods for one emerald " + cheap + ", between whole emeralds " + broken);
        // Together with a discount never below half.
        Villager villager = scene.villager("minecraft:farmer", 4, of(costs(10, Items.CAKE, 1)));
        villager.getOffers().getFirst().setSpecialPriceDiff(-4);
        open(bot, villager);
        villager.getOffers().getFirst().setSpecialPriceDiff(-4);
        com.drehverschluss.tradescope.sale.Sales.apply(bot.player(), villager);
        same(bronze(villager.getOffers().getFirst()), "-50", "50 percent are the limit for both together");
        // A regular customer has an own one, also with single pieces.
        bot.close();
        ServerConfig.SALES.set(Extra.OFF);
        ServerConfig.REGULAR_SALES.set(Extra.ON);
        ServerConfig.REGULAR_DAYS.set(2);
        SaleTests.ready(scene);
        LimitTests.bought(bot).load(new CompoundTag());
        villager.setOffers(of(costs(1, Items.CAKE, 6)));
        for (int day = 0; day < 2; day++) {
            open(bot, villager);
            trade("one a day", bot, TradeReason.OK, pieces(bot, 0, 1));
            check(OfferSale.of(villager.getOffers().getFirst()) == null, "not yet");
            bot.close();
            LimitTests.sunrise(scene);
        }
        open(bot, villager);
        check(OfferSale.of(villager.getOffers().getFirst()) instanceof OfferSale own && own.regular(), "the own sale on something for one emerald");
    }

    /** Buying on sale and selling again never brings anything, whatever the numbers are. */
    private static void resale(Scene scene) {
        SaleTests.on(scene);
        ServerConfig.SALE_GOODS.set(100);
        SplittableRandom random = new SplittableRandom(11);
        Bot bot = rich(scene, 100_000);
        int onSale = 0, stopped = 0;
        for (int round = 0; round < 60; round++) {
            Item item = THINGS[random.nextInt(THINGS.length)];
            int price = 1 + random.nextInt(8), count = 1 + random.nextInt(12);
            double pays = (1 + random.nextInt(30)) / 10.0;
            int wants = 1 + random.nextInt(12);
            Files.use(scene, "butcher", "{'trader': 'minecraft:butcher', 'levels': {'1': {'buys': [{'item': '" + BuiltInRegistries.ITEM.getKey(item) + "', 'count': " + Math.min(wants, new ItemStack(item).getMaxStackSize()) + ", 'price': " + pays + "}]}}}");
            wants = Math.min(wants, new ItemStack(item).getMaxStackSize());
            count = Math.min(count, new ItemStack(item).getMaxStackSize());
            Resale.clear();
            SaleTests.ready(scene);
            Villager villager = scene.villager("minecraft:farmer", 4, of(costs(price, item, count)));
            open(bot, villager);
            MerchantOffer offer = villager.getOffers().getFirst();
            Fraction one = OfferTerms.of(Currency.current(), offer).balance().negate().dividedBy(count), brings = new Fraction(Math.round(pays * 10), 10L * wants);
            if (OfferSale.of(offer) != null) {
                onSale++;
                // The most a discount of the game can add is what the setting allows for payouts.
                check(one.compareTo(brings) >= 0, price + " for " + count + " " + item + " became " + one.times(count) + ", but somebody pays " + pays + " for " + wants);
            } else {
                stopped++;
                check(brings.times(3).compareTo(new Fraction(price, count)) > 0, "no sale of " + count + " " + item + " for " + price + ", although only " + pays + " is paid for " + wants);
            }
            bot.close();
            scene.removeMerchants();
            LimitTests.sunrise(scene);
        }
        check(onSale > 10 && stopped > 10, "both happen: " + onSale + " " + stopped);
    }

    // ---------------------------------------------------------------- limit and funds

    private static void limit(Scene scene) {
        LimitTests.on(scene);
        Bot bot = rich(scene, 100_000);
        // 20 wheat for an emerald, but only 18 for this one: still 16 trades a day, one by one or at once.
        for (int size : new int[] {288, 18, 6, 1}) {
            Villager villager = scene.villager("minecraft:farmer", 1, of(offer(new ItemCost(Items.WHEAT, 20), null, new ItemStack(Items.EMERALD), 16, 2), costs(1, Items.BREAD, 6)));
            villager.getOffers().getFirst().setSpecialPriceDiff(-2);
            open(bot, villager);
            villager.getOffers().getFirst().setSpecialPriceDiff(-2);
            bot.player().getInventory().clearContent();
            for (int slot = 9; slot < 15; slot++) bot.set(slot, new ItemStack(Items.WHEAT, 64));
            long before = purse(bot.player());
            int left = 288, trades = 0;
            while (left > 0) {
                int now = Math.min(left, size);
                trade(left + " left, " + now + " at once", bot, reason(now), sell(bot, 0, Items.WHEAT, now));
                if (reason(now) != TradeReason.OK) break;
                left -= now;
                trades++;
            }
            if (size == 1) { // one alone brings less than the smallest coin, so two
                while (left > 0) {
                    trade(left + " left, by twos", bot, TradeReason.OK, sell(bot, 0, Items.WHEAT, 2));
                    left -= 2;
                }
            }
            trade("one too many", bot, TradeReason.SOLD_OUT, sell(bot, 0, Items.WHEAT, 2));
            check(purse(bot.player()) - before <= 160 && (size != 288 || purse(bot.player()) - before == 160), "never more than 16 emeralds: " + (purse(bot.player()) - before));
            same(LimitTests.bought(bot).all(false).values().iterator().next().get("s|minecraft:wheat"), 320L, "counted in pieces of the usual price, " + size);
            // The rest survives saving.
            trade("a loaf", bot, TradeReason.OK, pieces(bot, 1, 1));
            CompoundTag tag = LimitTests.bought(bot).save();
            LimitTests.bought(bot).load(tag);
            same(LimitTests.bought(bot).save(), tag, "saved and read");
            LimitTests.bought(bot).load(new CompoundTag());
            bot.close();
            scene.removeMerchants();
        }
    }

    private static TradeReason reason(int wheat) {
        return wheat < 2 ? TradeReason.TOO_LITTLE : TradeReason.OK;
    }

    private static void funds(Scene scene) {
        LimitTests.on(scene);
        ServerConfig.FUNDS.set(Extra.ON);
        ServerConfig.FUNDS_BY_LEVEL.set(List.of(2, 2, 2, 2, 2));
        ServerConfig.BUY_FOUND_ITEMS.set(Extra.ON);
        same(FoundTests.on(scene, "{'values': {'minecraft:trident': 0.77, 'minecraft:mace': 0.04}, 'buyers': {'minecraft:farmer': ['#minecraft:enchantable/trident', '#minecraft:enchantable/mace']}}"), List.of(), "values");
        Villager villager = scene.villager("minecraft:farmer", 1, of(offer(new ItemCost(Items.WHEAT, 20), null, new ItemStack(Items.EMERALD), 16, 2)));
        Bot bot = rich(scene, 0);
        bot.set(9, new ItemStack(Items.TRIDENT)).set(12, new ItemStack(Items.MACE)).set(13, new ItemStack(Items.WHEAT, 64));
        open(bot, villager);
        same(bot.answer(found(bot, 9)), TradeReason.OK, "one trident");
        bot.tick();
        same(purse(bot.player()), 7L, "0.77 are 7 bronze");
        same(bot.answer(found(bot, 12)), TradeReason.TOO_LITTLE, "0.04 are nothing");
        same(MerchantFunds.of(bot.player(), villager).money(), new Fraction(13, 10), "13 of 20 are left");
        trade("too much wheat", bot, TradeReason.FUNDS_TOO_MUCH, sell(bot, 0, Items.WHEAT, 40));
        trade("wheat for the rest", bot, TradeReason.OK, sell(bot, 0, Items.WHEAT, 26));
        same(purse(bot.player()) + " " + MerchantFunds.of(bot.player(), villager).money(), "20 0", "all of it");
        trade("nothing left", bot, TradeReason.FUNDS_EMPTY, sell(bot, 0, Items.WHEAT, 2));
    }

    private static com.drehverschluss.tradescope.network.TradeRequest found(Bot bot, int slot) {
        return new com.drehverschluss.tradescope.network.TradeRequest(bot.containerId(), bot.revision(), List.of(), List.of(Deals.use(bot, slot, 1)));
    }

    // ---------------------------------------------------------------- the window of the game and other mods

    private static void window(Scene scene) {
        Bot bot = rich(scene, 5000);
        Villager villager = scene.villager("minecraft:farmer", 5, of(costs(2, Items.CAKE, 1), offer(new ItemCost(Items.WHEAT, 20), null, new ItemStack(Items.EMERALD, 3), 16, 2),
            offer(new ItemCost(Items.EMERALD, 64), new ItemCost(Items.EMERALD, 6), new ItemStack(Items.BELL), 16, 2), offer(new ItemCost(Items.EMERALD, 9), null, new ItemStack(Items.EMERALD_BLOCK), 16, 2)));
        open(bot, villager);
        // Emeralds are worth nothing there either.
        bot.set(9, new ItemStack(Items.EMERALD, 5));
        bot.selectOffer(0);
        check(bot.player().containerMenu.getSlot(2).getItem().isEmpty() && count(bot, Items.EMERALD) == 5, "no cake for emeralds");
        bot.click(slotOf(9), 0, ClickType.PICKUP);
        bot.click(0, 0, ClickType.PICKUP);
        check(bot.player().containerMenu.getSlot(2).getItem().isEmpty(), "not by hand either");
        bot.click(0, 0, ClickType.QUICK_MOVE);
        // Silver, one for one.
        bot.set(10, coins(Coins.SILVER, 5));
        bot.selectOffer(0);
        same(bot.player().containerMenu.getSlot(2).getItem().getItem(), Items.CAKE, "a cake for 2 silver");
        bot.click(2, 0, ClickType.QUICK_MOVE);
        same(count(bot, Items.CAKE) + " " + (count(bot, coin(Coins.SILVER)) + bot.player().containerMenu.getSlot(0).getItem().getCount()) + " " + villager.getOffers().getFirst().getUses(), "2 1 2", "as many as there is money for");
        // Renamed coins are keepsakes.
        bot.close();
        bot.player().getInventory().clearContent();
        ItemStack named = coins(Coins.SILVER, 20);
        named.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME, net.minecraft.network.chat.Component.literal("Lucky"));
        bot.set(10, named);
        open(bot, villager);
        bot.click(slotOf(10), 0, ClickType.PICKUP);
        bot.click(0, 0, ClickType.PICKUP);
        check(bot.player().containerMenu.getSlot(2).getItem().isEmpty(), "renamed");
        bot.close();
        // The merchant pays with silver.
        bot.player().getInventory().clearContent();
        bot.set(10, new ItemStack(Items.WHEAT, 20));
        open(bot, villager);
        bot.selectOffer(1);
        same(bot.player().containerMenu.getSlot(2).getItem().getItem(), coin(Coins.SILVER), "paid in silver");
        bot.click(2, 0, ClickType.QUICK_MOVE);
        same(count(bot, coin(Coins.SILVER)) + " " + count(bot, Items.EMERALD), "3 0", "3 silver and no emerald");
        // Two stacks.
        bot.close();
        bot.player().getInventory().clearContent();
        bot.set(10, coins(Coins.SILVER, 64)).set(11, coins(Coins.SILVER, 6));
        open(bot, villager);
        bot.selectOffer(2);
        bot.click(2, 0, ClickType.QUICK_MOVE);
        same(count(bot, Items.BELL) + " " + count(bot, coin(Coins.SILVER)), "1 0", "70 silver");
        // Emeralds for a block of them: here they are goods, in both windows.
        bot.close();
        bot.player().getInventory().clearContent();
        bot.set(10, new ItemStack(Items.EMERALD, 18));
        open(bot, villager);
        bot.selectOffer(3);
        bot.click(2, 0, ClickType.QUICK_MOVE);
        same(count(bot, Items.EMERALD_BLOCK) + " " + count(bot, Items.EMERALD), "2 0", "blocks");
        same(purse(bot.player()), 5000L, "the purse has no part in that window");
        // What a client shows there.
        MerchantOffers shown = com.drehverschluss.tradescope.trade.CoinOffer.all(villager.getOffers());
        same(shown.get(0).getCostA() + " " + shown.get(1).getResult() + " " + shown.get(2).getCostB() + " " + shown.get(3).getCostA(), "2 tradescope:silver_coin 3 tradescope:silver_coin 6 tradescope:silver_coin 9 minecraft:emerald", "coins instead of emeralds");
        // Other coins: 1 emerald is 50, the coins are worth 100 and 1.
        try {
            Mods.set(null, CurrencyFile.class, "content", null);
            same(CoinTests.read("{'emerald_value': 50, 'coins': [{'item': 'minecraft:gold_ingot', 'value': 100}, {'item': 'minecraft:gold_nugget', 'value': 1}]}"), List.of(), "own currency");
            CurrencyFile.tick(server(scene));
            MerchantOffers other = com.drehverschluss.tradescope.trade.CoinOffer.all(of(costs(4, Items.CAKE, 1), costs(3, Items.CAKE, 1), offer(new ItemCost(Items.EMERALD, 3), new ItemCost(Items.STICK, 1), new ItemStack(Items.CAKE), 1, 1)));
            same(other.get(0).getCostA() + ", " + other.get(1).getCostA() + " " + other.get(1).getCostB() + ", " + other.get(2).isOutOfStock(), "2 minecraft:gold_ingot, 1 minecraft:gold_ingot 50 minecraft:gold_nugget, true", "as few stacks as possible, or not at all");
        } finally {
            Mods.set(null, CurrencyFile.class, "content", null);
            CurrencyFile.tick(server(scene));
        }
    }

    /** The place of an inventory slot in the menu of the game. */
    private static int slotOf(int slot) {
        return slot < 9 ? 30 + slot : slot - 6;
    }

    /** Somebody hears of the trade and puts the result into the inventory once more, like the hat of Reliquified Artifacts. */
    private static void onTop(Scene scene) {
        for (boolean funds : new boolean[] {false, true}) for (boolean game : new boolean[] {false, true}) for (int full : new int[] {0, 1}) {
            LimitTests.on(scene);
            ServerConfig.FUNDS.set(funds ? Extra.ON : Extra.OFF);
            ServerConfig.FUNDS_BY_LEVEL.set(List.of(4, 4, 4, 4, 4));
            Bot bot = rich(scene, full == 1 ? 9_999_999 - 35 : 0);
            Villager villager = scene.villager("minecraft:farmer", 1, of(offer(new ItemCost(Items.WHEAT, 20), null, new ItemStack(Items.EMERALD, 3), 16, 2)));
            bot.set(9, new ItemStack(Items.WHEAT, 20));
            open(bot, villager);
            TestMod.onTrade = event -> event.getEntity().getInventory().add(event.getMerchantOffer().getResult().copy());
            long before = owned(bot.player());
            try {
                if (game) {
                    bot.selectOffer(0);
                    bot.click(2, 0, ClickType.QUICK_MOVE);
                } else same(bot.trade(sell(bot, 0, Items.WHEAT, 20)), TradeReason.OK, "wheat");
            } finally {
                TestMod.onTrade = null;
            }
            bot.tick();
            same(count(bot, Items.EMERALD) + " " + (owned(bot.player()) - before), "0 " + (funds ? 40 : 60), "never an emerald, " + (funds ? "only what is left" : "as much again") + (game ? " in the window of the game" : "") + (full == 1 ? ", the purse is nearly full" : ""));
            check(scene.ground().isEmpty(), "nothing on the ground");
            LimitTests.bought(bot).load(new CompoundTag());
            bot.close();
            scene.removeMerchants();
        }
    }

    /** Emeralds for a block of them: that is no money here, so whatever somebody adds stays an item as well. */
    private static void swapped(Scene scene) {
        LimitTests.on(scene);
        ServerConfig.FUNDS.set(Extra.ON);
        Bot bot = rich(scene, 0);
        bot.set(9, new ItemStack(Items.EMERALD, 9));
        open(bot, scene.villager("minecraft:farmer", 1, of(offer(new ItemCost(Items.EMERALD, 9), null, new ItemStack(Items.EMERALD_BLOCK), 16, 2))));
        TestMod.onTrade = event -> event.getEntity().getInventory().add(event.getMerchantOffer().getResult().copy());
        try {
            same(bot.trade(pieces(bot, 0, 1, take(bot, Items.EMERALD, 9))), TradeReason.OK, "9 emeralds for a block");
        } finally {
            TestMod.onTrade = null;
        }
        same(count(bot, Items.EMERALD_BLOCK) + " " + purse(bot.player()), "2 0", "a block and what came on top");
    }

    private static void mystery(Scene scene) {
        Bot bot = rich(scene, 100);
        ItemStack closed = new ItemStack(com.drehverschluss.tradescope.mystery.Mystery.item);
        closed.set(com.drehverschluss.tradescope.mystery.Mystery.DATA, new com.drehverschluss.tradescope.mystery.MysteryData("config:gone_for_good", net.minecraft.network.chat.Component.literal("Gone"), List.of(), List.of(),
            List.of(com.drehverschluss.tradescope.mystery.Thing.of(new ItemCost(Items.EMERALD, 7)), com.drehverschluss.tradescope.mystery.Thing.of(new ItemCost(Items.STICK, 2)))));
        for (boolean room : new boolean[] {true, false}) {
            purse(bot.player(), room ? 100 : 9_999_999);
            bot.set(15, closed.copy());
            for (int i = 0; i < 3; i++) com.drehverschluss.tradescope.mystery.Reveals.tick(bot.player());
            same(purse(bot.player()) + " " + count(bot, Items.EMERALD) + " " + count(bot, Items.STICK) + " " + bot.item(15).isEmpty(), room ? "170 0 2 true" : "9999999 0 2 false", room ? "7 silver come back" : "a full purse: it waits");
        }
    }

    // ---------------------------------------------------------------- the editor

    private static void editor(Scene scene) {
        Bot bot = rich(scene, 0);
        bot.player().setGameMode(net.minecraft.world.level.GameType.CREATIVE);
        Villager villager = scene.villager("minecraft:cleric", 1, null);
        villager.getOffers();
        open(bot, villager);
        EditorFile file = bot.editor(EditorRequest.Action.OPEN, "").file().orElseThrow();
        same(file.source(), "", "nobody has a file for him");
        check(file.normal().contains(CLERIC), "his row for emeralds stands with his normal offers");
        Draft draft = new Draft(file, scene.level.registryAccess());
        DraftEntry row = draft.pools().getFirst().entries(true).stream().filter(entry -> entry.stack().is(Items.EMERALD)).findFirst().orElseThrow();
        same(row.kind() + " " + row.money() + " " + row.limit(), "ITEM 1/2 16", "as it stands there");
        row.stepPrice(1);
        same(row.money(), new Fraction(3, 5), "one bronze more");
        row.stepPrice(-10);
        same(row.money(), new Fraction(1, 10), "never less than one bronze");
        row.setMoney(Currency.current().inEmeralds(10));
        same(row.money() + " " + row.priceText(), "1 1", "10 bronze");
        row.setMoney(new Fraction(7, 10));
        same("" + draft.pools().getFirst().entries(true).stream().filter(entry -> entry.stack().is(Items.EMERALD)).findFirst().orElseThrow().priceText(), "0.7", "0.7");
        DraftEntry cake = draft.pools().getFirst().add(false, new ItemStack(Items.CAKE));
        cake.stepPrice(3);
        same(cake.money(), new Fraction(3, 10), "3 bronze for a cake");
        cake.setPrice(200);
        same(cake.price(), 128, "the most there can be");
        cake.setMoney(new Fraction(13, 10));
        var result = bot.save(draft.base(), false, draft.write().toString());
        same(result.kind().name(), "SAVED", "" + result.message().map(net.minecraft.network.chat.Component::getString));
        String written = Files.all().toString();
        check(written.contains("\"price\": 0.7") && written.contains("\"price\": 1.3") && written.contains("\"only_with\": \"coins\""), written);
        same(bronze(offerOf(villager, index(villager, CLERIC))), "7", "at once");
        // Own coins that do not end in decimals.
        try {
            same(CoinTests.read("{'emerald_value': 3, 'coins': [{'item': 'minecraft:gold_nugget', 'value': 1}]}"), List.of(), "thirds");
            CurrencyFile.tick(server(scene));
            for (boolean buys : new boolean[] {false, true}) for (int units = 1; units < 40; units++) {
                DraftEntry one = draft.pools().getFirst().add(buys, new ItemStack(Items.CAKE));
                one.setMoney(new Fraction(units, 3));
                Currency currency = Currency.current();
                same(currency.units(buys ? currency.roundedDown(one.money()) : currency.roundedUp(one.money())), (long) units, "still " + units + " coins as " + one.priceText());
            }
        } finally {
            Mods.set(null, CurrencyFile.class, "content", null);
            CurrencyFile.tick(server(scene));
        }
    }

    // ---------------------------------------------------------------- values

    /** Emeralds are material: gear made of them does not bring more than they do, and nobody sells the emeralds of the cleric for more somewhere else. */
    private static void values(Scene scene) {
        same(FoundTests.on(scene, "{}"), List.of(), "values");
        String emerald = "" + value(Items.EMERALD), block = "" + value(Items.EMERALD_BLOCK);
        same(emerald + " " + block, "1/2 9/2", "an emerald is worth what the cleric pays");
        CoinTests.off(server(scene));
        same("" + value(Items.EMERALD), "1", "without coins it is money");
    }

    private static Object value(Item item) {
        return Mods.call(Mods.call(com.drehverschluss.tradescope.value.Values.class, "entry", item), "value");
    }

    /** Everything somebody copies out of docs/coins.md and the part about coins in docs/trader-files.md works as it stands there. The script runs in the whole pack. */
    private static void docs(Scene scene) {
        java.nio.file.Path docs = net.neoforged.fml.loading.FMLPaths.GAMEDIR.get().resolve("../../../docs");
        String coins, files;
        try {
            coins = java.nio.file.Files.readString(docs.resolve("coins.md"));
            files = java.nio.file.Files.readString(docs.resolve("trader-files.md"));
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
        List<com.google.gson.JsonObject> blocks = new ArrayList<>(blocks(coins));
        blocks.addAll(blocks(files.substring(files.indexOf("### Prices with coins"), files.indexOf("### Swaps without emeralds"))));
        int traders = 0, currencies = 0, tables = 0, modifiers = 0, lists = 0;
        var ops = scene.level.registryAccess().createSerializationContext(com.mojang.serialization.JsonOps.INSTANCE);
        for (com.google.gson.JsonObject block : blocks) {
            if (block.has("trader")) {
                traders++;
                String name = block.get("trader").getAsString().substring("minecraft:".length());
                same(Files.use(scene, name, block.toString()).problems(), List.of(), "problems in " + block);
                Villager villager = scene.villager("minecraft:" + name, 1, null);
                villager.setOffers(new MerchantOffers());
                Mods.call(villager, "tradescope$updateTrades");
                villager.getOffers();
                if (name.equals("cleric")) {
                    Mods.set(villager, net.minecraft.world.entity.npc.AbstractVillager.class, "offers", null);
                    villager.getOffers();
                    same(bronze(offerOf(villager, index(villager, CLERIC))), "10", "10 bronze for an emerald");
                } else same(villager.getOffers().stream().map(CoinWorldTests::bronze).filter(price -> price.equals("-7") || price.equals("3")).count() + "", "2", "7 bronze for steaks and 3 for an apple");
            } else if (block.has("emerald_value")) {
                currencies++;
                try {
                    same(CoinTests.read(block.toString()), List.of(), "problems in " + block);
                    CurrencyFile.tick(server(scene));
                    same(Coins.text(Currency.current(), Fraction.of(3)).getString(), "1 Crowns 50 Pennies", "3 emeralds");
                } finally {
                    Mods.set(null, CurrencyFile.class, "content", null);
                    CurrencyFile.tick(server(scene));
                }
            } else if (block.has("pools")) {
                tables++;
                var table = net.minecraft.world.level.storage.loot.LootTable.DIRECT_CODEC.parse(ops, block).getOrThrow();
                Bot bot = rich(scene, 0);
                var zombie = net.minecraft.world.entity.EntityType.ZOMBIE.create(scene.level);
                boolean chest = block.get("type").getAsString().equals("minecraft:chest");
                var builder = new net.minecraft.world.level.storage.loot.LootParams.Builder(scene.level).withParameter(net.minecraft.world.level.storage.loot.parameters.LootContextParams.ORIGIN, bot.player().position());
                if (!chest) builder.withParameter(net.minecraft.world.level.storage.loot.parameters.LootContextParams.THIS_ENTITY, zombie).withParameter(net.minecraft.world.level.storage.loot.parameters.LootContextParams.DAMAGE_SOURCE, scene.level.damageSources().playerAttack(bot.player()))
                    .withParameter(net.minecraft.world.level.storage.loot.parameters.LootContextParams.LAST_DAMAGE_PLAYER, bot.player());
                var params = builder.create(chest ? net.minecraft.world.level.storage.loot.parameters.LootContextParamSets.CHEST : net.minecraft.world.level.storage.loot.parameters.LootContextParamSets.ENTITY);
                int with = 0;
                for (int i = 0; i < 400; i++) {
                    List<ItemStack> found = new ArrayList<>();
                    table.getRandomItemsRaw(params, found::add);
                    if (!found.isEmpty()) with++;
                    for (ItemStack stack : found) check(CoinTests.worth(stack) > 0, "only coins: " + stack);
                }
                check(chest ? with > 140 && with < 260 : with > 60 && with < 140, (chest ? "half of the chests: " : "one of four zombies: ") + with);
            } else if (block.has("table")) {
                modifiers++;
                net.neoforged.neoforge.common.loot.IGlobalLootModifier.DIRECT_CODEC.parse(ops, block).getOrThrow();
                check(coins.contains("`data/mypack/loot_table/" + block.get("table").getAsString().substring("mypack:".length()) + ".json`"), "its table is on the page");
            } else {
                lists++;
                for (var entry : block.getAsJsonArray("entries")) check(coins.contains("`data/mypack/loot_modifiers/" + entry.getAsString().substring("mypack:".length()) + ".json`"), "the modifier is on the page: " + entry);
            }
        }
        same(traders + " " + currencies + " " + tables + " " + modifiers + " " + lists, "2 1 2 2 1", "all of them were tried out");
        // The command of a quest
        Bot bot = rich(scene, 0);
        server(scene).getCommands().performPrefixedCommand(bot.player().createCommandSourceStack().withPermission(2).withSuppressedOutput(), "/tradescope purse add @p 50".replace("@p", bot.player().getScoreboardName())); // the players of these tests are in no list @p looks at
        same(purse(bot.player()), 50L, "5 silver");
        bot.player().addItem(coins(Coins.SILVER, 3));
        same(owned(bot.player()), 80L, "and coins as items, like anything else");
    }

    private static List<com.google.gson.JsonObject> blocks(String text) {
        List<com.google.gson.JsonObject> blocks = new ArrayList<>();
        var found = java.util.regex.Pattern.compile("```json\\R(.*?)```", java.util.regex.Pattern.DOTALL).matcher(text);
        while (found.find()) blocks.add(com.google.gson.JsonParser.parseString(found.group(1)).getAsJsonObject());
        return blocks;
    }

    // ---------------------------------------------------------------- with other mods

    private static void autoTrader(Scene scene) {
        var pos = scene.origin.offset(0, 0, 2);
        Villager farmer = scene.villager("minecraft:farmer", 1, of(costs(2, Items.LEAD, 1), offer(new ItemCost(Items.WHEAT, 20), null, new ItemStack(Items.EMERALD, 3), 16, 2)));
        ItemStack inside = new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse("easy_villagers:villager")));
        Mods.call(Mods.type("de.maxhenkel.easyvillagers.datacomponents.VillagerData"), "applyToItem", inside, farmer);
        scene.removeMerchants();
        scene.level.setBlock(pos, BuiltInRegistries.BLOCK.get(ResourceLocation.parse("easy_villagers:auto_trader")).defaultBlockState(), 3);
        var auto = scene.level.getBlockEntity(pos);
        Mods.call(auto, "setVillager", inside);
        var in = (net.minecraft.world.Container) Mods.call(auto, "getInputInventory");
        var out = (net.minecraft.world.Container) Mods.call(auto, "getOutputInventory");
        try {
            Mods.call(auto, "setTradeIndex", 0);
            in.setItem(0, new ItemStack(Items.EMERALD, 64));
            for (int i = 0; i < 5; i++) work(scene, auto);
            same(in.getItem(0).getCount() + " " + out.isEmpty(), "64 true", "emeralds buy nothing");
            in.setItem(1, coins(Coins.SILVER, 5));
            for (int i = 0; i < 5; i++) work(scene, auto);
            same(in.getItem(1).getCount() + " " + out.getItem(0), "1 2 minecraft:lead", "2 silver each");
            same(((MerchantOffers) ((Villager) Mods.call(auto, "getVillagerEntity")).getOffers()).getFirst().getUses(), 2, "counted at the merchant");
            Mods.call(auto, "setTradeIndex", 1);
            in.setItem(2, new ItemStack(Items.WHEAT, 40));
            for (int i = 0; i < 5; i++) work(scene, auto);
            same(out.getItem(1).getItem() + " " + out.getItem(1).getCount(), "tradescope:silver_coin 6", "paid in silver");
        } finally {
            scene.level.setBlock(pos, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 3);
            scene.clearGround();
        }
    }

    /** A menu of his own, but the places for the payment are the ones of the game. */
    private static void redMerchant(Scene scene) {
        Bot bot = rich(scene, 0);
        net.minecraft.world.entity.Mob red = scene.mob("supplementaries:red_merchant");
        var merchant = (net.minecraft.world.item.trading.Merchant) red;
        merchant.getOffers().clear();
        merchant.getOffers().addAll(of(costs(3, Items.CAKE, 1), offer(new ItemCost(Items.WHEAT, 20), null, new ItemStack(Items.EMERALD, 3), 16, 2)));
        bot.set(9, new ItemStack(Items.EMERALD, 8)).set(10, coins(Coins.SILVER, 8)).set(11, new ItemStack(Items.WHEAT, 20));
        merchant.setTradingPlayer(bot.player());
        merchant.openTradingScreen(bot.player(), red.getDisplayName(), 1);
        var menu = bot.player().containerMenu;
        same(menu.getClass().getSimpleName(), "RedMerchantMenu", "his own menu");
        same(((MerchantOffers) Mods.call(menu, "getOffers")).getFirst().getCostA() + "", "3 tradescope:silver_coin", "what his menu asks for");
        Mods.call(menu, "setSelectionHint", 0);
        Mods.call(menu, "tryMoveItems", 0);
        check(menu.getSlot(0).getItem().is(coin(Coins.SILVER)) && menu.getSlot(2).getItem().is(Items.CAKE), "silver, not emeralds: " + menu.getSlot(0).getItem());
        menu.clicked(2, 0, ClickType.QUICK_MOVE, bot.player());
        same(count(bot, Items.CAKE) + " " + count(bot, Items.EMERALD) + " " + (count(bot, coin(Coins.SILVER)) + menu.getSlot(0).getItem().getCount()), "2 8 2", "2 cakes for 6 silver");
        Mods.call(menu, "setSelectionHint", 1);
        Mods.call(menu, "tryMoveItems", 1);
        menu.clicked(2, 0, ClickType.QUICK_MOVE, bot.player());
        same(count(bot, Items.WHEAT) + " " + count(bot, Items.EMERALD) + " " + (count(bot, coin(Coins.SILVER)) + menu.getSlot(0).getItem().getCount()), "0 8 5", "paid in silver");
        // By hand with emeralds
        for (int slot = 0; slot < 2; slot++) menu.getSlot(slot).set(ItemStack.EMPTY);
        menu.getSlot(0).set(new ItemStack(Items.EMERALD, 8));
        check(menu.getSlot(2).getItem().isEmpty(), "nothing for emeralds");
        menu.getSlot(0).set(ItemStack.EMPTY);
        bot.player().closeContainer();
    }

    private static void work(Scene scene, Object auto) {
        Mods.set(scene.level.getLevelData(), scene.level.getLevelData().getClass(), "gameTime", scene.level.getGameTime() / 1000 * 1000 + 1000);
        Mods.call(auto, "tick");
    }

    private static void hat(Scene scene) {
        Bot bot = rich(scene, 0);
        ItemStack hat = ModTests.hat(bot, 0);
        Object curios = ((java.util.Optional<?>) Mods.call(Mods.type("top.theillusivec4.curios.api.CuriosApi"), "getCuriosInventory", bot.player())).orElseThrow();
        Mods.call(curios, "setEquippedCurio", "head", 0, hat);
        try {
            long extra = 0;
            for (int round = 0; round < 60; round++) for (boolean game : new boolean[] {false, true}) {
                bot.player().getInventory().clearContent();
                purse(bot.player(), 0);
                bot.set(9, new ItemStack(Items.WHEAT, 64));
                Villager villager = scene.villager("minecraft:farmer", 1, of(offer(new ItemCost(Items.WHEAT, 16), null, new ItemStack(Items.EMERALD), 16, 2)));
                open(bot, villager);
                int asked = bot.offers().getFirst().getCostA().getCount();
                if (game) {
                    bot.selectOffer(0);
                    bot.click(2, 0, ClickType.QUICK_MOVE);
                } else same(bot.trade(sell(bot, 0, Items.WHEAT, asked)), TradeReason.OK, "wheat");
                same(count(bot, Items.EMERALD) + scene.ground().size(), 0, "never an emerald");
                extra += owned(bot.player());
                bot.close();
                scene.removeMerchants();
            }
            TestMod.LOG.info("[INFO] villager hat with coins: {} bronze in 120 rounds", extra);
            check(extra > 1200, "it still does something: " + extra);
        } finally {
            Mods.call(curios, "setEquippedCurio", "head", 0, ItemStack.EMPTY);
        }
    }
}

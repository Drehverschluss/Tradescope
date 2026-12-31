package com.drehverschluss.tradescope.test;

import static com.drehverschluss.tradescope.test.Scene.check;
import static com.drehverschluss.tradescope.test.Scene.fail;
import static com.drehverschluss.tradescope.test.Scene.same;

import com.drehverschluss.tradescope.api.TradescopeMoney;
import com.drehverschluss.tradescope.coin.Coins;
import com.drehverschluss.tradescope.coin.CurrencyFile;
import com.drehverschluss.tradescope.coin.Purse;
import com.drehverschluss.tradescope.coin.Purses;
import com.drehverschluss.tradescope.config.ServerConfig;
import com.drehverschluss.tradescope.network.CurrencyNews;
import com.drehverschluss.tradescope.network.PurseNews;
import com.drehverschluss.tradescope.network.PurseRequest;
import com.drehverschluss.tradescope.network.PurseRequest.Action;
import com.drehverschluss.tradescope.network.PurseRequest.Chosen;
import com.drehverschluss.tradescope.platform.Services;
import com.drehverschluss.tradescope.trade.Currency;
import com.drehverschluss.tradescope.trade.Fraction;
import com.drehverschluss.tradescope.trade.SlotUse;
import com.drehverschluss.tradescope.trade.Started;
import com.drehverschluss.tradescope.trade.TradeLine;
import com.drehverschluss.tradescope.trade.TradeReason;
import com.google.gson.JsonParser;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.SplittableRandom;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.level.GameRules;

/** Coins and the purse. What everything costs is worked out here once more, with whole numbers and without the calculation of Tradescope. */
final class CoinTests {
    private static final long SEED = Long.getLong("tradescope.seed", 1010);
    private static final int SEQUENCES = Integer.getInteger("tradescope.sequences", 1000);
    /** 99999 gold 9 silver 9 bronze. */
    private static final long MOST = 9_999_999;

    private CoinTests() {}

    static void register() {
        TestList.add("coin1_what_pieces_cost", CoinTests::prices);
        TestList.add("coin2_which_money_first", CoinTests::order);
        TestList.add("coin3_started_trades", CoinTests::started);
        TestList.add("coin4_many_small_trades_bring_nothing", CoinTests::splitting);
        TestList.add("coin5_full_purse", CoinTests::full);
        TestList.add("coin6_where_the_money_stays", CoinTests::kept);
        TestList.add("coin7_death", CoinTests::death);
        TestList.add("coin8_nobody_else_knows", CoinTests::secret);
        TestList.add("coin9_forged_requests", CoinTests::forged);
        TestList.add("coin10_in_and_out", CoinTests::inAndOut);
        TestList.add("coin11_commands_and_class", CoinTests::commands);
        TestList.add("coin12_own_currency", CoinTests::files);
        TestList.add("coin13_without_coins_nothing_is_new", CoinTests::withoutCoins);
        TestList.add("coin14_changing_the_setting", CoinTests::changing);
        TestList.add("coin15_random", CoinTests::random);
    }

    // ---------------------------------------------------------------- helpers

    /** The currency of a pack, null: the coins of Tradescope. */
    static Object pack;

    static void preset(ServerConfig.Preset preset) {
        ServerConfig.PRESET.set(preset);
        Services.CONFIG.worldStarts();
    }

    /**
     * What a start of the server makes of the settings, without one. Players who are there hear of it like after joining. Nobody has a window open when a server starts, so close
     * them before.
     */
    static void restart(MinecraftServer server) {
        Currency before = Currency.current();
        Services.CONFIG.worldStarts();
        Object content = pack == null ? Mods.call(CurrencyFile.class, "own") : pack;
        for (String field : new String[] {"content", "next"}) Mods.set(null, CurrencyFile.class, field, content);
        Mods.call(CurrencyFile.class, "use");
        if (before.equals(Currency.current())) return;
        Purses.stopped();
        if (!Currency.current().hasPurse()) for (ServerPlayer player : server.getPlayerList().getPlayers()) Services.NETWORK.sendToPlayer(player, CurrencyNews.of(Currency.EMERALDS));
        Purses.tick(server);
        com.drehverschluss.tradescope.trader.TraderFiles.apply(server);
        if (com.drehverschluss.tradescope.value.Values.isReady()) com.drehverschluss.tradescope.value.Values.reload(server);
        com.drehverschluss.tradescope.value.Resale.clear();
    }

    /** Changes the file with the settings like somebody with an editor would, for example "currency=COINS". */
    static void inFile(String... settings) {
        java.nio.file.Path file = net.neoforged.fml.loading.FMLPaths.CONFIGDIR.get().resolve("tradescope-server.toml");
        try {
            String text = java.nio.file.Files.readString(file);
            for (String setting : settings) {
                String next = text.replaceAll("(?m)^(\\s*" + setting.split("=")[0] + " = )\"\\w+\"", "$1\"" + setting.split("=")[1] + "\"");
                if (next.equals(text)) throw new IllegalStateException("nothing to change for " + setting);
                text = next;
            }
            java.nio.file.Files.writeString(file, text);
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }

    /**
     * For servers that die again and again: with -Ptradescope.flips the file decides about the money, and every start changes it for the next one while everybody trades. Returns
     * false if there are emeralds this time, then there is nothing to do but to look whether all the money waits.
     */
    static boolean flips(MinecraftServer server) {
        if (!TestMod.FLIPS) {
            on(server);
            return true;
        }
        boolean coins = Currency.current().hasPurse();
        inFile("currency=" + (coins ? "EMERALDS" : "COINS"));
        return coins;
    }

    static void on(MinecraftServer server) {
        ServerConfig.CURRENCY.set(ServerConfig.Money.COINS);
        restart(server);
    }

    /** All other tests are about emeralds, also those with the preset for packs. */
    static void off(MinecraftServer server) {
        ServerConfig.CURRENCY.set(ServerConfig.Money.EMERALDS);
        ServerConfig.PURSE_LIMIT.set(99_999);
        ServerConfig.PURSE_LOSS.set(0);
        if (server != null) restart(server);
        else Services.CONFIG.worldStarts();
    }

    static MinecraftServer server(Scene scene) {
        return scene.level.getServer();
    }

    static Item coin(ResourceLocation id) {
        return BuiltInRegistries.ITEM.get(id);
    }

    static ItemStack coins(ResourceLocation id, int count) {
        return new ItemStack(coin(id), count);
    }

    static long purse(ServerPlayer player) {
        return (long) Mods.call(((Purse.Holder) player).tradescope$purse(), "money");
    }

    static void purse(ServerPlayer player, long money) {
        Mods.call(((Purse.Holder) player).tradescope$purse(), "set", money);
    }

    /** Everything a player has, in bronze. */
    static long owned(ServerPlayer player) {
        long sum = purse(player);
        for (int i = 0; i < player.getInventory().getContainerSize(); i++) sum += worth(player.getInventory().getItem(i));
        return sum + worth(player.containerMenu.getCarried());
    }

    static long worth(ItemStack stack) {
        if (!stack.getComponentsPatch().isEmpty()) return 0;
        return stack.getCount() * (stack.is(coin(Coins.BRONZE)) ? 1L : stack.is(coin(Coins.SILVER)) ? 10L : stack.is(coin(Coins.GOLD)) ? 100L : 0);
    }

    /** A customer with coins and nothing else. */
    static Bot customer(Scene scene) {
        on(server(scene));
        Bot bot = scene.bot();
        bot.player().getInventory().clearContent();
        purse(bot.player(), 0);
        scene.villager();
        scene.open(bot);
        return bot;
    }

    static TradeLine pieces(Bot bot, int index, int pieces, SlotUse... slots) {
        MerchantOffer offer = bot.offers().get(index);
        return new TradeLine(index, pieces, offer.getCostA(), offer.getCostB().copy(), offer.getResult().copy(), List.of(slots));
    }

    static void trade(String what, Bot bot, TradeReason expected, TradeLine... lines) {
        long before = owned(bot.player());
        same(bot.trade(lines), expected, what);
        bot.tick();
        if (!expected.ok()) same(owned(bot.player()), before, what + ": refused, but the money is another");
        String ghost = bot.client.difference(bot.player());
        check(ghost == null, what + ": the client shows something else: " + ghost);
        same(bot.client.purse == null ? 0L : bot.client.purse.money(), purse(bot.player()), what + ": the client knows the purse");
    }

    static void request(Bot bot, PurseRequest request) {
        bot.packet(PurseRequest.STREAM_CODEC, request);
        bot.tick();
    }

    // ---------------------------------------------------------------- trading

    /** 6 bread for an emerald, 20 wheat for one. */
    private static void prices(Scene scene) {
        Bot bot = customer(scene);
        purse(bot.player(), 1000);
        long[] cost = {2, 4, 5, 7, 9, 10, 12, 14, 15, 17};
        for (int pieces = 1; pieces <= cost.length; pieces++) {
            long before = purse(bot.player());
            trade(pieces + " bread", bot, TradeReason.OK, pieces(bot, Deals.BUY_BREAD, pieces));
            same(before - purse(bot.player()), cost[pieces - 1], pieces + " bread cost");
        }
        same(bot.player().getInventory().countItem(Items.BREAD), 55, "all of it is there");
        bot.set(9, new ItemStack(Items.WHEAT, 64)).set(10, new ItemStack(Items.WHEAT, 64));
        trade("a single wheat", bot, TradeReason.TOO_LITTLE, pieces(bot, Deals.SELL_WHEAT, 1, Deals.use(bot, 9, 1)));
        for (int[] one : new int[][] {{2, 1}, {3, 1}, {19, 9}, {20, 10}, {57, 28}}) {
            long before = purse(bot.player());
            trade(one[0] + " wheat", bot, TradeReason.OK, one[0] <= 40 ? pieces(bot, Deals.SELL_WHEAT, one[0], Deals.use(bot, 9, one[0])) : pieces(bot, Deals.SELL_WHEAT, one[0], Deals.use(bot, 10, one[0])));
            same(purse(bot.player()) - before, (long) one[1], one[0] + " wheat bring");
        }
        // Rounded once for all of it: 1 wheat is half a bronze, 1 bread 1 2/3 of one.
        bot.set(9, new ItemStack(Items.WHEAT, 1));
        long before = purse(bot.player());
        trade("both together", bot, TradeReason.OK, pieces(bot, Deals.BUY_BREAD, 1), pieces(bot, Deals.SELL_WHEAT, 1, Deals.use(bot, 9, 1)));
        same(before - purse(bot.player()), 2L, "1 1/6 bronze are 2");
        // No single pieces of a swap, and none where a second item belongs to it.
        bot.set(9, new ItemStack(Items.COBBLESTONE, 64)).set(10, new ItemStack(Items.IRON_PICKAXE));
        trade("half a swap", bot, TradeReason.WHOLE_BUNDLES, pieces(bot, Deals.COBBLE_TO_CLAY, 3, Deals.use(bot, 9, 6)));
        trade("one diamond", bot, TradeReason.WHOLE_BUNDLES, pieces(bot, Deals.PICKAXE_TO_DIAMONDS, 1, Deals.use(bot, 10, 1)));
        before = purse(bot.player());
        trade("both diamonds", bot, TradeReason.OK, pieces(bot, Deals.PICKAXE_TO_DIAMONDS, 2, Deals.use(bot, 10, 1)));
        same(before - purse(bot.player()), 30L, "3 emeralds are 30 bronze");
        for (int wrong : new int[] {0, -1, Integer.MIN_VALUE}) trade("pieces: " + wrong, bot, TradeReason.BAD_AMOUNT, pieces(bot, Deals.BUY_BREAD, wrong));
        trade("far too many", bot, TradeReason.NOT_ENOUGH_STOCK, pieces(bot, Deals.BUY_BREAD, Integer.MAX_VALUE));
    }

    /** First the purse, then the coins in the inventory, and never emeralds. */
    private static void order(Scene scene) {
        Bot bot = customer(scene);
        bot.set(9, coins(Coins.SILVER, 1));
        trade("a loaf for a silver coin", bot, TradeReason.OK, pieces(bot, Deals.BUY_BREAD, 1));
        same(purse(bot.player()) + " " + bot.player().getInventory().countItem(coin(Coins.SILVER)), "8 0", "the change is in the purse");
        // 40 for a cake: 8 of the purse, 5 bronze, and 3 of 6 silver. No gold is changed as long as smaller coins are enough.
        bot.set(9, coins(Coins.GOLD, 2)).set(11, coins(Coins.SILVER, 6)).set(12, coins(Coins.BRONZE, 5));
        trade("a cake", bot, TradeReason.OK, pieces(bot, Deals.BUY_CAKE, 1));
        same(purse(bot.player()) + " " + bot.item(9).getCount() + " " + bot.item(11).getCount() + " " + bot.item(12).getCount(), "0 2 3 3", "8 + 30 + 2");
        trade("another cake", bot, TradeReason.OK, pieces(bot, Deals.BUY_CAKE, 1));
        same(purse(bot.player()) + " " + bot.item(9).getCount() + " " + bot.item(11).getCount() + " " + bot.item(12).getCount(), "60 1 3 3", "only a gold coin is enough");
        // Named coins are keepsakes.
        purse(bot.player(), 0);
        bot.player().getInventory().clearContent();
        ItemStack keepsake = coins(Coins.GOLD, 1);
        keepsake.set(DataComponents.CUSTOM_NAME, Component.literal("Lucky"));
        bot.set(9, keepsake);
        trade("with a keepsake", bot, TradeReason.NOT_ENOUGH_MONEY, pieces(bot, Deals.BUY_CAKE, 1));
        // Emeralds are goods, however many there are. Traders pay in coins.
        bot.set(9, new ItemStack(Items.EMERALD, 64)).set(10, new ItemStack(Items.WHEAT, 20)).set(11, new ItemStack(Items.EMERALD_BLOCK, 5));
        trade("emeralds are no money", bot, TradeReason.NOT_ENOUGH_MONEY, pieces(bot, Deals.BUY_CAKE, 1));
        trade("wheat", bot, TradeReason.OK, pieces(bot, Deals.SELL_WHEAT, 20, Deals.use(bot, 10, 20)));
        same(purse(bot.player()) + " " + bot.player().getInventory().countItem(Items.EMERALD) + " " + bot.player().getInventory().countItem(Items.EMERALD_BLOCK), "10 64 5", "coins for wheat");
        request(bot, PurseRequest.storeAll());
        same(purse(bot.player()) + " " + bot.player().getInventory().countItem(Items.EMERALD), "10 64", "and they never go into the purse");
    }

    /** Stock, experience and events of started trades, and that nobody loses them. */
    private static void started(Scene scene) {
        Bot bot = customer(scene);
        purse(bot.player(), 10_000);
        Villager villager = (Villager) scene.merchants.getLast();
        MerchantOffer bread = bot.offers().get(Deals.BUY_BREAD);
        int[] events = {0};
        TestMod.onTrade = event -> events[0]++;
        for (int i = 1; i <= 13; i++) {
            trade("loaf " + i, bot, TradeReason.OK, pieces(bot, Deals.BUY_BREAD, 1));
            same(bread.getUses() + " " + Started.of(bread) + " " + events[0] + " " + villager.getVillagerXp(), i / 6 + " " + new Fraction(i % 6, 6) + " " + i / 6 + " " + i / 6 * 2, "after " + i);
            same(bot.client.state.infos().containsKey(Deals.BUY_BREAD) ? bot.client.state.infos().get(Deals.BUY_BREAD).started() : Fraction.ZERO, new Fraction(i % 6, 6), "the client knows it");
        }
        // A larger trade ends the started one and begins another.
        trade("10 loaves", bot, TradeReason.OK, pieces(bot, Deals.BUY_BREAD, 10));
        same(bread.getUses() + " " + Started.of(bread), "3 5/6", "13 + 10");
        // Saved with the offer, and a copy has it as well.
        var ops = scene.level.registryAccess().createSerializationContext(NbtOps.INSTANCE);
        CompoundTag saved = (CompoundTag) MerchantOffer.CODEC.encodeStart(ops, bread).getOrThrow();
        same(saved.getString("tradescope_started"), "5/6", "saved");
        same(Started.of(MerchantOffer.CODEC.parse(ops, saved).getOrThrow()), new Fraction(5, 6), "and read");
        same(Started.of(bread.copy()), new Fraction(5, 6), "copied");
        for (String wrong : new String[] {"7/6", "-1/6", "1/0", "x", ""}) {
            saved.putString("tradescope_started", wrong);
            same(Started.of(MerchantOffer.CODEC.parse(ops, saved).getOrThrow()), Fraction.ZERO, "somebody wrote " + wrong);
        }
        // The last trade in stock: only what is left of it, and new stock does not forget what was started.
        while (bread.getUses() < 15) bread.increaseUses();
        trade("2 loaves of 1", bot, TradeReason.NOT_ENOUGH_STOCK, pieces(bot, Deals.BUY_BREAD, 2));
        trade("the last loaf", bot, TradeReason.OK, pieces(bot, Deals.BUY_BREAD, 1));
        trade("nothing left", bot, TradeReason.SOLD_OUT, pieces(bot, Deals.BUY_BREAD, 1));
        villager.restock();
        trade("4 new ones", bot, TradeReason.OK, pieces(bot, Deals.BUY_BREAD, 4));
        villager.restock();
        trade("everything", bot, TradeReason.NOT_ENOUGH_STOCK, pieces(bot, Deals.BUY_BREAD, 96));
        trade("without the 4", bot, TradeReason.OK, pieces(bot, Deals.BUY_BREAD, 92));
        same(bread.getUses() + " " + Started.of(bread), "16 0", "sold out");
    }

    /** The same number of pieces, once at a time and in many small trades. */
    private static void splitting(Scene scene) {
        on(server(scene));
        SplittableRandom random = new SplittableRandom(SEED);
        Bot bot = scene.bot();
        for (int round = 0; round < Math.max(60, SEQUENCES / 5); round++) {
            boolean sells = random.nextBoolean();
            int bundle = 1 + random.nextInt(sells ? 40 : 16), price = 1 + random.nextInt(sells ? 6 : 40), stock = 2 + random.nextInt(12), all = 1 + random.nextInt(Math.min(600, bundle * stock)), discount = random.nextInt(3) == 0 ? -random.nextInt(sells ? bundle : price) : 0;
            long[][] result = new long[2][];
            for (int way = 0; way < 2; way++) {
                scene.removeMerchants();
                if (bot.player().containerMenu != bot.player().inventoryMenu) bot.close();
                bot.player().getInventory().clearContent();
                for (int slot = 9; sells && slot < 20; slot++) bot.set(slot, new ItemStack(Items.WHEAT, 64));
                purse(bot.player(), 100_000);
                MerchantOffer offer = Deals.offer(sells ? new net.minecraft.world.item.trading.ItemCost(Items.WHEAT, bundle) : new net.minecraft.world.item.trading.ItemCost(Items.EMERALD, price), null, sells ? new ItemStack(Items.EMERALD, price) : new ItemStack(Items.BREAD, bundle), stock, 3);
                Villager villager = scene.villager("minecraft:farmer", 1, Deals.of(offer));
                scene.open(bot);
                offer.setSpecialPriceDiff(discount);
                int asked = sells ? offer.getCostA().getCount() : bundle, wanted = Math.min(all, asked * stock), open = wanted;
                while (open > 0) {
                    int now = way == 0 ? open : 1 + random.nextInt(Math.min(open, 1 + random.nextInt(bundle + 3)));
                    List<SlotUse> uses = new ArrayList<>();
                    for (int slot = 9, needed = now; sells && needed > 0; slot++) {
                        int count = Math.min(needed, bot.item(slot).getCount());
                        if (count > 0) uses.add(Deals.use(bot, slot, count));
                        needed -= count;
                    }
                    TradeReason reason = bot.trade(pieces(bot, 0, now, uses.toArray(SlotUse[]::new)));
                    if (reason == TradeReason.TOO_LITTLE) { // so few that nobody pays for them: they stay with the player
                        open -= now;
                        wanted -= now;
                        continue;
                    }
                    same(reason, TradeReason.OK, "round " + round + ": " + now + " of " + Deals.text(offer));
                    open -= now;
                }
                same(Fraction.of(offer.getUses()).plus(Started.of(offer)), new Fraction(wanted, asked), "round " + round + ": what is gone of the stock");
                result[way] = new long[] {purse(bot.player()) - 100_000, villager.getVillagerXp(), wanted};
                long exact = sells ? Math.floorDiv(10L * price * wanted, (long) asked) : -Math.ceilDiv(10L * offer.getCostA().getCount() * wanted, (long) bundle);
                check(way == 0 ? result[0][0] == exact : result[1][0] <= exact, "round " + round + " (" + Deals.text(offer) + ", " + wanted + " pieces, way " + way + "): " + result[way][0] + " instead of " + exact);
            }
            if (result[0][2] == result[1][2]) same(result[1][1], result[0][1], "round " + round + ": experience");
            else check(result[1][1] <= result[0][1], "round " + round + ": more experience");
        }
    }

    // ---------------------------------------------------------------- the purse

    private static void full(Scene scene) {
        Bot bot = customer(scene);
        bot.set(9, new ItemStack(Items.WHEAT, 64));
        purse(bot.player(), MOST - 9);
        trade("one bronze too many", bot, TradeReason.PURSE_FULL, pieces(bot, Deals.SELL_WHEAT, 20, Deals.use(bot, 9, 20)));
        purse(bot.player(), MOST - 10);
        trade("exactly full", bot, TradeReason.OK, pieces(bot, Deals.SELL_WHEAT, 20, Deals.use(bot, 9, 20)));
        same(purse(bot.player()), MOST, "99999 gold 9 silver 9 bronze");
        trade("nothing more", bot, TradeReason.PURSE_FULL, pieces(bot, Deals.SELL_WHEAT, 2, Deals.use(bot, 9, 2)));
        // With goods that cost at least as much it goes.
        trade("wheat for bread", bot, TradeReason.OK, pieces(bot, Deals.SELL_WHEAT, 20, Deals.use(bot, 9, 20)), pieces(bot, Deals.BUY_BREAD, 6));
        same(purse(bot.player()), MOST, "still full");
        same(TradescopeMoney.give(bot.player(), 5), 0L, "the class says how much went in");
        trade("paying always works", bot, TradeReason.OK, pieces(bot, Deals.BUY_BREAD, 1));
        same(TradescopeMoney.give(bot.player(), 5), 2L, "2 of 5");
        bot.close();
        purse(bot.player(), MOST - 25);
        bot.set(20, coins(Coins.SILVER, 7)).set(21, coins(Coins.BRONZE, 30)).set(22, coins(Coins.GOLD, 1));
        long before = owned(bot.player());
        request(bot, PurseRequest.storeAll());
        same(purse(bot.player()) + " " + bot.item(20).getCount() + " " + bot.item(21).getCount() + " " + bot.item(22).getCount(), MOST + " 5 25 1", "as much as fits, the rest stays");
        same(owned(bot.player()), before, "and nothing is lost");
        check(bot.client.purse.problem().isPresent(), "with a reason");
        // The setting is lower than what somebody has already.
        ServerConfig.PURSE_LIMIT.set(10);
        same(TradescopeMoney.give(bot.player(), 1), 0L, "no room");
        same(purse(bot.player()), MOST, "but nothing is gone");
        check(TradescopeMoney.take(bot.player(), MOST - 1098), "paying works");
        same(purse(bot.player()), 1098L, "1 below 10 gold 9 silver 9 bronze");
        same(TradescopeMoney.give(bot.player(), 100), 1L, "room for one");
        // The highest numbers anybody can set.
        ServerConfig.PURSE_LIMIT.set(1_000_000_000);
        same(TradescopeMoney.give(bot.player(), Long.MAX_VALUE), 100_000_000_099L - 1099, "no overflow");
        same(TradescopeMoney.give(bot.player(), Long.MIN_VALUE), 0L, "never less");
        check(!TradescopeMoney.take(bot.player(), Long.MAX_VALUE) && !TradescopeMoney.take(bot.player(), -1), "never below 0");
    }

    private static CompoundTag saved(ServerPlayer player) {
        return player.saveWithoutId(new CompoundTag());
    }

    private static void kept(Scene scene) {
        on(server(scene));
        Bot bot = scene.bot();
        purse(bot.player(), 0);
        check(!saved(bot.player()).contains(Purse.KEY), "nothing is written for an empty purse");
        purse(bot.player(), 4321);
        same(saved(bot.player()).getLong(Purse.KEY), 4321L, "in the file of the player");
        bot.disconnect();
        Bot again = new Bot(scene.level, "Bot1", net.minecraft.world.phys.Vec3.atBottomCenterOf(scene.origin), true);
        scene.bots.set(0, again);
        same(purse(again.player()), 4321L, "after coming back");
        Purses.tick(server(scene));
        again.tick();
        same(again.client.purse.money(), 4321L, "the client gets to know it");
        again.die();
        again.respawn();
        same(purse(again.player()), 4321L, "after dying");
        // Out of the End: a new player object that keeps everything.
        ServerPlayer before = again.player();
        before.connection.player = server(scene).getPlayerList().respawn(before, true, net.minecraft.world.entity.Entity.RemovalReason.CHANGED_DIMENSION);
        check(again.player() != before, "another object");
        again.goHome();
        same(purse(again.player()), 4321L, "out of the End");
        again.player().teleportTo(server(scene).getLevel(net.minecraft.world.level.Level.NETHER), 0, 100, 0, 0, 0);
        same(purse(again.player()), 4321L, "in the Nether");
        again.goHome();
        // The file never makes money, whatever somebody writes into it.
        CompoundTag file = saved(again.player());
        file.putLong(Purse.KEY, -5);
        ((Purse.Holder) again.player()).tradescope$purse().load(file);
        same(purse(again.player()), 0L, "never below 0");
    }

    private static void death(Scene scene) {
        GameRules.BooleanValue keep = scene.level.getGameRules().getRule(GameRules.RULE_KEEPINVENTORY);
        boolean kept = keep.get();
        try {
            for (int percent : new int[] {0, 10, 33, 100}) for (boolean keeps : new boolean[] {false, true}) {
                if (!keeps && (Mods.loaded("tombstone") || Mods.loaded("quark"))) continue; // a grave takes it
                on(server(scene));
                ServerConfig.PURSE_LOSS.set(percent);
                keep.set(keeps, server(scene));
                scene.clearGround();
                Bot bot = scene.bots.isEmpty() ? scene.bot() : scene.bots.getFirst();
                bot.player().getInventory().clearContent();
                Mods.set(bot.player(), ServerPlayer.class, "spawnInvulnerableTime", 0);
                purse(bot.player(), 12_345);
                bot.die();
                long lost = keeps ? 0 : 12_345L * percent / 100, ground = scene.ground().stream().map(ItemEntity::getItem).mapToLong(CoinTests::worth).sum();
                same(ground, lost, percent + " percent, keepInventory " + keeps + ": on the ground");
                bot.respawn();
                same(purse(bot.player()), 12_345 - lost, percent + " percent, keepInventory " + keeps + ": in the purse");
            }
        } finally {
            keep.set(kept, server(scene));
        }
    }

    /** What anybody else hears, whatever a player does with the money. */
    private static void secret(Scene scene) {
        Bot rich = customer(scene), other = scene.bot();
        other.player().getInventory().clearContent();
        purse(rich.player(), 77_777);
        purse(other.player(), 5);
        List<Object> heard = new ArrayList<>();
        other.wire = packet -> {
            if (packet instanceof ClientboundCustomPayloadPacket payload && payload.payload() instanceof PurseNews news) heard.add(news.money());
            else if (("" + packet).contains("77777") || ("" + packet).contains("777 Gold")) fail("another player hears of it: " + packet);
        };
        Purses.tick(server(scene));
        trade("bread", rich, TradeReason.OK, pieces(rich, Deals.BUY_BREAD, 3));
        request(rich, PurseRequest.take(List.of(new Chosen(coin(Coins.GOLD), 3))));
        request(rich, PurseRequest.storeAll());
        rich.close();
        rich.ask(other);
        server(scene).getCommands().performPrefixedCommand(server(scene).createCommandSourceStack(), "tradescope purse get " + rich.player().getScoreboardName());
        Purses.tick(server(scene));
        other.tick();
        check(heard.stream().allMatch(money -> money.equals(5L)) && !heard.isEmpty(), "only the own money: " + heard);
        same(new PurseNews(77_777, MOST, java.util.Optional.empty()).toString(), "PurseNews", "also not in a log");
        same(Purses.money(rich.player()), purse(rich.player()), "the server knows it");
    }

    private static void forged(Scene scene) {
        Bot bot = customer(scene);
        purse(bot.player(), 555);
        bot.set(9, coins(Coins.SILVER, 3)).set(10, new ItemStack(Items.EMERALD, 5));
        long before = owned(bot.player());
        Item gold = coin(Coins.GOLD), bronze = coin(Coins.BRONZE);
        for (List<Chosen> wrong : List.of(List.of(new Chosen(gold, -1)), List.of(new Chosen(gold, 6)), List.of(new Chosen(bronze, 1000)), List.of(new Chosen(gold, Integer.MAX_VALUE)), List.of(new Chosen(gold, 1), new Chosen(bronze, -100)),
            List.of(new Chosen(Items.EMERALD, 1)), List.of(new Chosen(Items.DIAMOND, 1)), List.of(new Chosen(gold, 5), new Chosen(gold, 5)), List.<Chosen>of())) {
            request(bot, PurseRequest.take(wrong));
            same(purse(bot.player()) + " " + bot.player().getInventory().countItem(gold), "555 0", "nothing for " + wrong);
        }
        for (int slot : new int[] {-1, 36, 40, Integer.MAX_VALUE, Integer.MIN_VALUE, 10, 20}) request(bot, PurseRequest.store(slot));
        same(purse(bot.player()) + " " + bot.item(10).getCount(), "555 5", "no slot, an empty one, emeralds");
        // A fast double click: both are honest, both are carried out as long as there is money.
        for (int i = 0; i < 4; i++) bot.packet(PurseRequest.STREAM_CODEC, PurseRequest.take(List.of(new Chosen(gold, 2))));
        bot.tick();
        same(purse(bot.player()) + " " + bot.player().getInventory().countItem(gold), "155 4", "twice, then there is too little");
        same(owned(bot.player()), before, "all together");
        // Dead or in the window of two players nothing moves.
        bot.close();
        bot.die();
        request(bot, new PurseRequest(Action.TAKE, -1, List.of(new Chosen(gold, 1))));
        same(purse(bot.player()), 155L, "dead");
        bot.respawn();
        Bot other = scene.bot();
        bot.ask(other);
        other.run(other.command(true));
        check(bot.swapId() >= 0, "both trade");
        request(bot, new PurseRequest(Action.TAKE, -1, List.of(new Chosen(gold, 1))));
        same(purse(bot.player()), 155L, "in the window of two players");
    }

    private static void inAndOut(Scene scene) {
        on(server(scene));
        Bot bot = scene.bot();
        bot.player().getInventory().clearContent();
        purse(bot.player(), 1234);
        request(bot, PurseRequest.take(List.of(new Chosen(coin(Coins.SILVER), 15), new Chosen(coin(Coins.BRONZE), 3))));
        same(purse(bot.player()) + " " + bot.player().getInventory().countItem(coin(Coins.SILVER)) + " " + bot.player().getInventory().countItem(coin(Coins.BRONZE)), "1081 15 3", "15 silver stay 15 silver");
        // Only 4 places on a stack are left.
        bot.fill(new ItemStack(Items.COBBLESTONE));
        for (int i = 0; i < 36; i++) if (bot.item(i).is(coin(Coins.SILVER))) bot.set(i, coins(Coins.SILVER, 60));
        long before = owned(bot.player());
        request(bot, PurseRequest.take(List.of(new Chosen(coin(Coins.SILVER), 10))));
        same(purse(bot.player()) + " " + bot.player().getInventory().countItem(coin(Coins.SILVER)), "1041 64", "the rest stays in the purse");
        check(bot.client.purse.problem().isPresent() && scene.ground().isEmpty() && owned(bot.player()) == before, "with a reason, and nothing fell to the ground");
        // A right click with the coins, and one while sneaking.
        bot.player().getInventory().clearContent();
        purse(bot.player(), 0);
        bot.player().getInventory().selected = 0;
        bot.set(0, coins(Coins.SILVER, 5)).set(1, coins(Coins.GOLD, 2)).set(20, coins(Coins.BRONZE, 7)).set(40, coins(Coins.BRONZE, 1)).set(21, new ItemStack(Items.EMERALD, 3));
        bot.player().gameMode.useItem(bot.player(), scene.level, bot.item(0), InteractionHand.MAIN_HAND);
        same(purse(bot.player()) + " " + bot.item(0).getCount() + " " + bot.item(1).getCount(), "50 0 2", "only this stack");
        bot.set(0, coins(Coins.SILVER, 1));
        bot.player().setShiftKeyDown(true);
        bot.player().gameMode.useItem(bot.player(), scene.level, bot.item(0), InteractionHand.MAIN_HAND);
        bot.player().setShiftKeyDown(false);
        same(purse(bot.player()) + " " + bot.item(1).getCount() + " " + bot.item(20).getCount() + " " + bot.item(40).getCount() + " " + bot.item(21).getCount(), "268 0 0 0 3", "all coins, no emeralds");
        ItemStack named = coins(Coins.GOLD, 1);
        named.set(DataComponents.CUSTOM_NAME, Component.literal("Lucky"));
        bot.set(0, named);
        bot.player().gameMode.useItem(bot.player(), scene.level, bot.item(0), InteractionHand.MAIN_HAND);
        request(bot, PurseRequest.storeAll());
        same(purse(bot.player()) + " " + bot.item(0).getCount(), "268 1", "a keepsake");
    }

    private static void commands(Scene scene) {
        on(server(scene));
        Bot bot = scene.bot();
        purse(bot.player(), 0);
        String name = bot.player().getScoreboardName();
        List<String> heard = new ArrayList<>();
        var source = server(scene).createCommandSourceStack().withSource(new net.minecraft.commands.CommandSource() {
            @Override public void sendSystemMessage(Component text) { heard.add(text.getString()); }
            @Override public boolean acceptsSuccess() { return true; }
            @Override public boolean acceptsFailure() { return true; }
            @Override public boolean shouldInformAdmins() { return true; }
        });
        for (String[] one : new String[][] {{"add " + name + " 324", bot.player().getDisplayName().getString() + " gets 3 Gold 2 Silver 4 Bronze.", "324"}, {"get " + name, name + " has 3 Gold 2 Silver 4 Bronze.", "324"}, {"take " + name + " 325", name + " has less than 3 Gold 2 Silver 5 Bronze. Nothing was taken.", "324"},
            {"take " + name + " 24", name + " loses 2 Silver 4 Bronze.", "300"}, {"get " + name, name + " has 3 Gold.", "300"}, {"set " + name + " 9999990", name + " has now", "9999990"}, {"add " + name + " 100", "is full: only 9 Bronze of 1 Gold went in.", "9999999"}, {"take " + name + " 9999999", "loses", "0"}, {"get " + name, name + " has 0 Bronze.", "0"}}) {
            heard.clear();
            server(scene).getCommands().performPrefixedCommand(source, "tradescope purse " + one[0]);
            same(purse(bot.player()) + "", one[2], one[0]);
            check(heard.size() == 1 && (heard.getFirst().contains(one[1]) || one[1].endsWith("has now") && heard.getFirst().contains("99999 Gold 9 Silver")), one[0] + ": " + heard);
        }
        purse(bot.player(), 50);
        check(TradescopeMoney.isAvailable() && TradescopeMoney.has(bot.player(), 50) && !TradescopeMoney.has(bot.player(), 51) && TradescopeMoney.balance(bot.player()) == 50, "the class");
        same(TradescopeMoney.coins().stream().map(TradescopeMoney.CoinValue::value).toList() + " " + TradescopeMoney.emeraldValue(), "[100, 10, 1] 10", "its coins");
        off(server(scene));
        check(!TradescopeMoney.isAvailable() && TradescopeMoney.balance(bot.player()) == 0 && !TradescopeMoney.take(bot.player(), 1) && TradescopeMoney.give(bot.player(), 1) == 0 && TradescopeMoney.coins().isEmpty(), "without coins");
        same(purse(bot.player()), 50L, "and it is still there");
        heard.clear();
        server(scene).getCommands().performPrefixedCommand(source, "tradescope purse get " + name);
        check(heard.size() == 1 && heard.getFirst().contains("turned off"), "the command says so: " + heard);
    }

    // ---------------------------------------------------------------- the currency

    @SuppressWarnings("unchecked")
    static List<String> read(String json) {
        List<String> problems = new ArrayList<>();
        Object content = Mods.call(CurrencyFile.class, "read", JsonParser.parseString(json.replace('\'', '"')), problems);
        pack = problems.isEmpty() ? content : null;
        return problems;
    }

    private static void files(Scene scene) {
        Bot bot = customer(scene);
        try {
            // One coin for 2 emeralds: everything is rounded to it.
            same(read("{'emerald_value': 1, 'coins': [{'item': 'minecraft:gold_nugget', 'value': 2}]}"), List.of(), "one coin");
            restart(server(scene));
            bot.tick();
            purse(bot.player(), 100);
            trade("a loaf for a whole coin", bot, TradeReason.OK, pieces(bot, Deals.BUY_BREAD, 1));
            same(purse(bot.player()), 98L, "rounded up");
            bot.set(9, new ItemStack(Items.WHEAT, 64));
            trade("wheat for 3 emeralds", bot, TradeReason.OK, pieces(bot, Deals.SELL_WHEAT, 60, Deals.use(bot, 9, 60)));
            same(purse(bot.player()), 100L, "rounded down");
            // Two coins, 100 to 1.
            same(read("{'emerald_value': 100, 'coins': [{'item': 'minecraft:gold_ingot', 'value': 100, 'name': 'Crowns'}, {'item': 'minecraft:gold_nugget', 'value': 1, 'name': 'Pennies'}]}"), List.of(), "two coins");
            restart(server(scene));
            bot.tick();
            purse(bot.player(), 0);
            bot.set(9, new ItemStack(Items.GOLD_INGOT, 1)).set(10, new ItemStack(Items.GOLD_NUGGET, 5));
            trade("a loaf", bot, TradeReason.OK, pieces(bot, Deals.BUY_BREAD, 1));
            same(purse(bot.player()) + " " + bot.player().getInventory().countItem(Items.GOLD_INGOT) + " " + bot.item(10).getCount(), "83 0 5", "17 of 100");
            same(Coins.text(Currency.current(), 12_345).getString(), "123 Crowns 45 Pennies", "in words");
            check(Coins.shown().isEmpty(), "the coins of Tradescope are not in the lists then");
            // Every mistake is named, and nobody ever pays with half a currency.
            for (String[] wrong : new String[][] {{"[]", "expected {"}, {"{'emerald_value': 10}", "coins: expected a list"}, {"{'emerald_value': 10, 'coins': []}", "coins: expected a list"},
                {"{'emerald_value': 0, 'coins': [{'item': 'minecraft:gold_nugget', 'value': 1}]}", "emerald_value: expected a whole number"}, {"{'emerald_value': 1.5, 'coins': [{'item': 'minecraft:gold_nugget', 'value': 1}]}", "emerald_value"},
                {"{'emerald_value': 1, 'coins': [{'item': 'nomod:coin', 'value': 1}]}", "there's no item nomod:coin"}, {"{'emerald_value': 1, 'coins': [{'item': 'minecraft:gold_nugget', 'value': -1}]}", "coin 1, value"},
                {"{'emerald_value': 1, 'coins': [{'item': 'minecraft:gold_nugget', 'value': 2}, {'item': 'minecraft:gold_ingot', 'value': 5}]}", "5 is no multiple of 2"},
                {"{'emerald_value': 1, 'coins': [{'item': 'minecraft:gold_nugget', 'value': 2}, {'item': 'minecraft:gold_ingot', 'value': 2}]}", "two of them are worth 2"},
                {"{'emerald_value': 1, 'coins': [{'item': 'minecraft:gold_nugget', 'value': 2}, {'item': 'minecraft:gold_nugget', 'value': 4}]}", "is there twice"}, {"{'emerald_value': 1, 'coin': 3, 'coins': [{'item': 'minecraft:gold_nugget', 'value': 2}]}", "coin: unknown setting"},
                {"{'emerald_value': 1, 'coins': [{}, {}, {}, {}]}", "one to 3 coins"}}) {
                List<String> problems = read(wrong[0]);
                check(problems.stream().anyMatch(problem -> problem.contains(wrong[1])), wrong[0] + ": " + problems);
                restart(server(scene));
                same(Currency.current().coins().size() + " " + Currency.current().emeraldValue(), "3 10", "the coins of Tradescope instead");
            }
        } finally {
            pack = null;
        }
    }

    private static void withoutCoins(Scene scene) {
        off(server(scene));
        Bot bot = scene.bot();
        List<Object> heard = new ArrayList<>();
        bot.wire = packet -> { if (packet instanceof ClientboundCustomPayloadPacket payload && (payload.payload() instanceof PurseNews || payload.payload() instanceof CurrencyNews)) heard.add(payload.payload()); };
        Scene.stock(bot);
        scene.villager();
        scene.open(bot);
        scene.trade("bread", bot, TradeReason.OK, Deals.line(bot, Deals.BUY_BREAD, 2));
        scene.trade("half a bundle", bot, TradeReason.WHOLE_BUNDLES, pieces(bot, Deals.BUY_BREAD, 3));
        request(bot, PurseRequest.take(List.of(new Chosen(coin(Coins.GOLD), 1))));
        request(bot, PurseRequest.storeAll());
        Purses.tick(server(scene));
        bot.tick();
        check(heard.isEmpty(), "no packets: " + heard);
        check(!saved(bot.player()).contains(Purse.KEY), "nothing in the file of the player");
        for (MerchantOffer offer : bot.offers()) check(!MerchantOffer.CODEC.encodeStart(scene.level.registryAccess().createSerializationContext(NbtOps.INSTANCE), offer).getOrThrow().toString().contains("tradescope"), "nothing at the offers");
        check(Coins.shown().isEmpty(), "no coins in the lists");
        // Coins somebody still has are only items.
        bot.set(20, coins(Coins.GOLD, 5));
        for (int slot = 0; slot < 36; slot++) if (Ledger.worth(bot.item(slot)) > 0) bot.set(slot, ItemStack.EMPTY);
        scene.trade("with coins", bot, TradeReason.NOT_ENOUGH_MONEY, Deals.line(bot, Deals.BUY_BREAD, 1));
        bot.close();
        bot.player().getInventory().selected = 0;
        bot.set(0, coins(Coins.GOLD, 5));
        bot.player().gameMode.useItem(bot.player(), scene.level, bot.item(0), InteractionHand.MAIN_HAND);
        same(bot.item(0).getCount(), 5, "a right click does nothing");
    }

    /** To and fro over several starts, with trades that are only started. */
    private static void changing(Scene scene) {
        Bot bot = customer(scene);
        purse(bot.player(), 500);
        trade("a loaf", bot, TradeReason.OK, pieces(bot, Deals.BUY_BREAD, 1));
        bot.set(9, new ItemStack(Items.EMERALD, 5));
        check(bot.client.state.infos().get(Deals.BUY_BREAD).started().signum() > 0, "started");
        bot.close();
        off(server(scene));
        scene.open(bot);
        check(bot.client.currency.coins().isEmpty(), "the client hears of it");
        same(bot.trade(pieces(bot, Deals.BUY_BREAD, 1)), TradeReason.WHOLE_BUNDLES, "only whole ones with emeralds");
        same(bot.trade(pieces(bot, Deals.BUY_BREAD, 6)), TradeReason.OK, "6 for an emerald");
        same(bot.player().getInventory().countItem(Items.EMERALD) + " " + purse(bot.player()) + " " + Started.of(bot.offers().get(Deals.BUY_BREAD)), "4 498 1/6", "the purse and the started trade wait");
        bot.close();
        on(server(scene));
        scene.open(bot);
        bot.tick();
        same(bot.client.purse.money() + " " + bot.client.currency.coins().size() + " " + bot.client.state.infos().get(Deals.BUY_BREAD).started(), "498 3 1/6", "and are back");
        trade("5 loaves", bot, TradeReason.OK, pieces(bot, Deals.BUY_BREAD, 5));
        same(bot.offers().get(Deals.BUY_BREAD).getUses() + " " + Started.of(bot.offers().get(Deals.BUY_BREAD)), "2 0", "finished");
        // The preset decides as long as nobody else does.
        ServerConfig.CURRENCY.set(ServerConfig.Money.AUTOMATIC);
        restart(server(scene));
        check(!Currency.current().hasPurse(), "vanilla: emeralds");
        preset(ServerConfig.Preset.RPG);
        restart(server(scene));
        check(Currency.current().hasPurse(), "rpg: coins");
        preset(ServerConfig.Preset.VANILLA);
        ServerConfig.CURRENCY.set(ServerConfig.Money.COINS);
        restart(server(scene));
        check(Currency.current().hasPurse() && !Currency.current().pays(new ItemStack(Items.EMERALD)), "coins alone: the same");
    }

    // ---------------------------------------------------------------- everything at once

    /** An exact amount in bronze. */
    private record Exact(BigInteger number, BigInteger of) {
        private static final Exact ZERO = new Exact(BigInteger.ZERO, BigInteger.ONE);

        private Exact plus(long more, long parts) {
            BigInteger b = BigInteger.valueOf(parts);
            return new Exact(number.multiply(b).add(BigInteger.valueOf(more).multiply(of)), of.multiply(b));
        }

        /** Rounded down: less to get, more to pay. */
        private long floor() {
            BigInteger[] parts = number.divideAndRemainder(of);
            return parts[0].longValueExact() - (parts[1].signum() < 0 ? 1 : 0);
        }
    }

    private static void random(Scene scene) {
        SplittableRandom random = new SplittableRandom(SEED);
        int done = 0, refused = 0;
        int[] sold = {Deals.SELL_WHEAT, Deals.SELL_BREAD}, goods = {Deals.BUY_BREAD, Deals.BUY_CAKE, Deals.BUY_SWORDS, Deals.FREE_OF_EXPERIENCE, Deals.COBBLE_TO_CLAY, Deals.BUY_NAMED};
        Bot bot = null;
        for (int sequence = 0; sequence < SEQUENCES; sequence++) {
            if (bot != null && bot.player().containerMenu != bot.player().inventoryMenu) bot.close();
            scene.removeMerchants();
            scene.clearGround();
            on(server(scene));
            if (bot == null) bot = scene.bot();
            ServerPlayer player = bot.player();
            player.getInventory().clearContent();
            purse(player, random.nextInt(4) == 0 ? MOST - random.nextInt(200) : random.nextInt(3) == 0 ? 0 : random.nextInt(3000));
            for (int slot = 0; slot < 36; slot++) bot.set(slot, switch (random.nextInt(random.nextInt(4) == 0 ? 9 : 16)) {
                case 0, 1 -> new ItemStack(Items.WHEAT, 1 + random.nextInt(64));
                case 2 -> new ItemStack(Items.BREAD, 1 + random.nextInt(64));
                case 3 -> new ItemStack(Items.EMERALD, 1 + random.nextInt(64));
                case 4 -> new ItemStack(Items.EMERALD_BLOCK, 1 + random.nextInt(4));
                case 5 -> coins(List.of(Coins.BRONZE, Coins.SILVER, Coins.GOLD).get(random.nextInt(3)), 1 + random.nextInt(64));
                case 6, 7 -> new ItemStack(Items.COBBLESTONE, 1 + random.nextInt(64));
                case 8 -> new ItemStack(Items.STONE_SWORD);
                default -> ItemStack.EMPTY;
            });
            Villager villager = scene.villager();
            scene.open(bot);
            if (random.nextInt(3) == 0) for (int index : sold) bot.offers().get(index).setSpecialPriceDiff(-random.nextInt(8));
            for (int step = 0; step < 8; step++) {
                String what = "seed " + SEED + ", sequence " + sequence + ", step " + step;
                Map<MerchantOffer, Fraction> gone = new IdentityHashMap<>();
                for (MerchantOffer offer : bot.offers()) gone.put(offer, Fraction.of(offer.getUses()).plus(Started.of(offer)));
                int experience = villager.getVillagerXp();
                long before = owned(player), wheat = player.getInventory().countItem(Items.WHEAT), bread = player.getInventory().countItem(Items.BREAD), cobble = player.getInventory().countItem(Items.COBBLESTONE), emeralds = player.getInventory().countItem(Items.EMERALD) + 9L * player.getInventory().countItem(Items.EMERALD_BLOCK);
                if (random.nextInt(4) == 0) {
                    PurseRequest request = switch (random.nextInt(4)) {
                        case 0 -> PurseRequest.storeAll();
                        case 1 -> PurseRequest.store(random.nextInt(-2, 40));
                        default -> PurseRequest.take(List.of(new Chosen(coin(Coins.GOLD), random.nextInt(-1, 8)), new Chosen(coin(Coins.SILVER), random.nextInt(80)), new Chosen(coin(Coins.BRONZE), random.nextInt(200))));
                    };
                    request(bot, request);
                    same(owned(player), before, what + " " + request);
                    check(scene.ground().isEmpty(), what + ": coins on the ground");
                    continue;
                }
                List<TradeLine> lines = new ArrayList<>();
                int[] used = new int[36];
                Exact sum = Exact.ZERO;
                long moreBread = 0, lessWheat = 0, lessBread = 0, lessCobble = 0;
                int learned = 0;
                Map<MerchantOffer, Fraction> expected = new IdentityHashMap<>();
                for (int index : random.ints(1 + random.nextInt(3), 0, sold.length + goods.length).distinct().toArray()) {
                    int at = index < sold.length ? sold[index] : goods[index - sold.length];
                    MerchantOffer offer = bot.offers().get(at);
                    int bundle = Deals.bundle(offer), pieces = 1 + random.nextInt(random.nextBoolean() ? bundle * 3 : 70);
                    if (at == Deals.COBBLE_TO_CLAY) pieces = pieces / 5 * 5 + 5;
                    List<SlotUse> uses = new ArrayList<>();
                    if (index < sold.length || at == Deals.COBBLE_TO_CLAY) {
                        Item item = offer.getCostA().getItem();
                        int needed = at == Deals.COBBLE_TO_CLAY ? pieces * 2 : pieces;
                        for (int slot = 0; slot < 36 && needed > 0; slot++) {
                            int count = Math.min(needed, bot.item(slot).is(item) ? bot.item(slot).getCount() - used[slot] : 0);
                            if (count <= 0) continue;
                            uses.add(Deals.use(bot, slot, count));
                            used[slot] += count;
                            needed -= count;
                        }
                        if (at == Deals.SELL_WHEAT) lessWheat += pieces;
                        else if (at == Deals.SELL_BREAD) lessBread += pieces;
                        else lessCobble += 2L * pieces;
                    }
                    if (at == Deals.BUY_BREAD) moreBread += pieces;
                    if (index < sold.length) sum = sum.plus(10L * offer.getResult().getCount() * pieces, bundle);
                    else if (at != Deals.COBBLE_TO_CLAY) sum = sum.plus(-10L * offer.getCostA().getCount() * pieces, bundle);
                    Fraction then = gone.get(offer).plus(new Fraction(pieces, bundle));
                    expected.put(offer, then);
                    learned += (int) (then.floor() - gone.get(offer).floor()) * offer.getXp();
                    lines.add(pieces(bot, at, pieces, uses.toArray(SlotUse[]::new)));
                }
                TradeReason reason = bot.trade(lines.toArray(TradeLine[]::new));
                bot.tick();
                if (!reason.ok()) {
                    refused++;
                    expected.clear();
                    learned = 0;
                    same(owned(player), before, what + " " + reason + ": the money");
                    check(reason != TradeReason.INVALID_REQUEST && reason != TradeReason.OFFERS_CHANGED, what + ": " + reason);
                } else {
                    done++;
                    same(owned(player) - before, sum.floor(), what + ": the money of " + lines);
                    same(player.getInventory().countItem(Items.WHEAT) - wheat, -lessWheat, what + ": wheat");
                    same(player.getInventory().countItem(Items.BREAD) - bread, moreBread - lessBread, what + ": bread");
                    same(player.getInventory().countItem(Items.COBBLESTONE) - cobble, -lessCobble, what + ": cobblestone");
                }
                same(player.getInventory().countItem(Items.EMERALD) + 9L * player.getInventory().countItem(Items.EMERALD_BLOCK), emeralds, what + ": no emerald comes or goes");
                for (MerchantOffer offer : bot.offers()) same(Fraction.of(offer.getUses()).plus(Started.of(offer)), expected.getOrDefault(offer, gone.get(offer)), what + " " + reason + ": stock of " + Deals.text(offer));
                same(villager.getVillagerXp() - experience, learned, what + " " + reason + ": experience");
                check(purse(player) >= 0 && scene.ground().isEmpty(), what);
                String ghost = bot.client.difference(player);
                check(ghost == null, what + ": the client shows something else: " + ghost);
                same(bot.client.purse.money(), purse(player), what + ": the client knows the purse");
            }
        }
        TestMod.LOG.info("[INFO] coins: {} trades, {} refused", done, refused);
        check(done > SEQUENCES && refused > SEQUENCES / 10, "both happen: " + done + ", " + refused);
    }
}

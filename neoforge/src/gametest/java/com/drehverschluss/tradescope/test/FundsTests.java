package com.drehverschluss.tradescope.test;

import static com.drehverschluss.tradescope.test.Deals.*;
import static com.drehverschluss.tradescope.test.LimitTests.*;
import static com.drehverschluss.tradescope.test.Scene.check;
import static com.drehverschluss.tradescope.test.Scene.same;

import com.drehverschluss.tradescope.client.editor.Draft;
import com.drehverschluss.tradescope.client.editor.DraftPool;
import com.drehverschluss.tradescope.config.ServerConfig;
import com.drehverschluss.tradescope.config.ServerConfig.Extra;
import com.drehverschluss.tradescope.config.ServerConfig.Preset;
import com.drehverschluss.tradescope.limit.Bought;
import com.drehverschluss.tradescope.limit.Funds;
import com.drehverschluss.tradescope.limit.Funds.Town;
import com.drehverschluss.tradescope.limit.Limits;
import com.drehverschluss.tradescope.limit.MerchantFunds;
import com.drehverschluss.tradescope.limit.PriceRules;
import com.drehverschluss.tradescope.limit.Refill;
import com.drehverschluss.tradescope.limit.Settled;
import com.drehverschluss.tradescope.limit.TradeDay;
import com.drehverschluss.tradescope.limit.Villages;
import com.drehverschluss.tradescope.network.EditorRequest;
import com.drehverschluss.tradescope.network.TradeRequest;
import com.drehverschluss.tradescope.server.MerchantSession;
import com.drehverschluss.tradescope.stall.StallData;
import com.drehverschluss.tradescope.stall.StallEntity;
import com.drehverschluss.tradescope.stall.Stalls;
import com.drehverschluss.tradescope.trade.Currency;
import com.drehverschluss.tradescope.trade.Fraction;
import com.drehverschluss.tradescope.trade.SlotUse;
import com.drehverschluss.tradescope.trade.TradeLine;
import com.drehverschluss.tradescope.trade.TradePlan;
import com.drehverschluss.tradescope.trade.TradeReason;
import com.drehverschluss.tradescope.trader.EditorFiles;
import com.google.gson.JsonParser;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.trading.ItemCost;
import net.minecraft.world.item.trading.Merchant;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.item.trading.MerchantOffers;
import net.minecraft.world.level.GameType;

/** The money merchants have for each player and day, how many villages pay, and money other mods add. */
final class FundsTests {
    private static final String[] USUAL = {"16", "24", "32", "48", "64"};

    private FundsTests() {}

    static void register() {
        add("funds1_levels", FundsTests::levels);
        add("funds2_only_money_counts", FundsTests::onlyMoney);
        add("funds3_two_farmers", FundsTests::farmers);
        add("funds4_sunrise", FundsTests::refilled);
        add("funds5_agreed", FundsTests::agreed);
        add("funds5_agreed_to_another_amount", FundsTests::otherAmounts);
        add("funds6_nothing_given_away", FundsTests::spare);
        add("funds7_empty", FundsTests::empty);
        add("funds8_changed_between_the_clicks", FundsTests::between);
        add("funds9_found_items", FundsTests::found);
        add("funds9_many_small_trades", FundsTests::small);
        add("funds10_no_experience_for_nothing", FundsTests::experience);
        add("funds11_villages", FundsTests::towns);
        add("funds12_carried_away", FundsTests::carried);
        add("funds13_file", FundsTests::file);
        add("funds13_file_only_about_the_funds", FundsTests::onlyFunds);
        add("funds14_window_of_the_game", FundsTests::inGame);
        add("funds14_client_without_tradescope", FundsTests::otherClient);
        add("funds15_gone_and_back", FundsTests::reconnect);
        add("funds15_crash", FundsTests::crash);
        add("funds16_commands", FundsTests::commands);
        add("funds17_settings", FundsTests::settings);
        add("funds17_nothing_without_it", FundsTests::nothing);
        add("funds18_money_of_other_mods", FundsTests::extra);
        add("funds18_in_the_window_of_the_game", FundsTests::extraInGame);
        add("funds18_only_goods", FundsTests::extraGoods);
        TestList.addWith("reliquified_artifacts", "funds19_hat", with(FundsTests::hat));
        add("funds20_stalls_and_players", FundsTests::stalls);
        TestList.addWith("easy_villagers", "funds20_villager_in_a_block", with(FundsTests::inBlock));
        add("funds21_editor", FundsTests::editor);
    }

    private static Consumer<Scene> with(Consumer<Scene> test) {
        return scene -> {
            on(scene, false);
            try {
                test.accept(scene);
            } finally {
                off(scene);
            }
        };
    }

    private static void add(String name, Consumer<Scene> test) {
        TestList.add(name, with(test));
    }

    /** @param limits everything else that belongs to the preset for a lot of loot as well */
    static void on(Scene scene, boolean limits) {
        LimitTests.on(scene);
        if (!limits) for (var one : List.of(ServerConfig.DAILY_LIMIT, ServerConfig.STEADY_PRICES, ServerConfig.DISCOUNT_LIMIT)) one.set(Extra.OFF);
        PriceRules.update();
        ServerConfig.FUNDS.set(Extra.ON);
        Mods.set(day(scene), TradeDay.class, "awake", 6000.0); // everybody was up since sunrise
    }

    /** Hardly any money. */
    static void little(int emeralds) {
        ServerConfig.FUNDS_BY_LEVEL.set(List.of(emeralds, emeralds + 1, emeralds + 2, emeralds + 3, emeralds + 4));
        ServerConfig.FUNDS_WITHOUT_LEVEL.set(emeralds);
    }

    private static void full(int emeralds) {
        ServerConfig.FUNDS_BY_LEVEL.set(List.of(emeralds, emeralds, emeralds, emeralds, emeralds));
    }

    // ---------------------------------------------------------------- helpers

    private static MerchantOffer pays(Item item, int count, int emeralds) {
        return offer(new ItemCost(item, count), null, new ItemStack(Items.EMERALD, emeralds), 1000, 2);
    }

    /** Wheat for 1, a diamond for 61, bread for 1, a cake for 20, and wheat for clay. */
    static MerchantOffers goods() {
        return of(pays(Items.WHEAT, 1, 1), pays(Items.DIAMOND, 1, 61), bread(6, 1000), offer(new ItemCost(Items.EMERALD, 20), null, new ItemStack(Items.CAKE), 1000, 2), offer(new ItemCost(Items.WHEAT, 1), null, new ItemStack(Items.CLAY_BALL), 1000, 2));
    }

    static final int WHEAT = 0, DIAMOND = 1, BREAD = 2, CAKE = 3, CLAY = 4;

    private static Villager farmer(Scene scene, int level) {
        return scene.villager("minecraft:farmer", level, goods());
    }

    private static Bot seller(Scene scene) {
        Bot bot = scene.bot();
        things(bot);
        return bot;
    }

    private static void things(Bot bot) {
        bot.player().getInventory().clearContent();
        for (int slot = 9; slot < 14; slot++) bot.set(slot, new ItemStack(Items.WHEAT, 64));
        bot.set(14, new ItemStack(Items.DIAMOND, 10));
        bot.tick();
    }

    /** What the window shows as left. */
    private static long left(Bot bot) {
        bot.read();
        Funds funds = bot.client.state.funds().orElseThrow();
        same(funds.money().denominator(), 1L, "whole emeralds");
        return funds.money().numerator();
    }

    private static Funds funds(Bot bot) {
        bot.read();
        return bot.client.state.funds().orElseThrow();
    }

    private static TradeRequest agreeing(Bot bot, double emeralds, TradeLine... lines) {
        return new TradeRequest(bot.containerId(), bot.revision(), List.of(lines), List.of(), Math.round(emeralds * Funds.UNITS));
    }

    private static TradeLine wheat(Bot bot, int count) {
        int[] used = new int[36];
        return picked(bot, WHEAT, count, used);
    }

    private static TradeLine diamond(Bot bot, int count) {
        return line(bot, DIAMOND, count, use(bot, 14, count));
    }

    /** What the window works out for the same table. */
    private static TradePlan plan(Bot bot, List<TradePlan.Found> found, TradeLine... lines) {
        return TradePlan.create(Currency.current(), bot.client.state.offers(), Set.of(), Map.of(), funds(bot).money(), bot.player().getInventory().items, List.of(lines), found);
    }

    private static void sell(Scene scene, Bot bot, int emeralds) {
        while (emeralds > 0) {
            things(bot);
            int now = Math.min(emeralds, 64);
            scene.trade("sell wheat for " + now, bot, TradeReason.OK, wheat(bot, now));
            emeralds -= now;
        }
        things(bot);
    }

    /** The end of a server tick for everybody with a window. */
    private static void tick(Scene scene) {
        MerchantSession.tick(scene.level.getServer());
        for (Bot bot : scene.bots) if (bot.online()) bot.read();
    }

    // ---------------------------------------------------------------- A: the funds

    private static void levels(Scene scene) {
        Bot bot = seller(scene);
        for (int level = 1; level <= 5; level++) {
            Villager villager = farmer(scene, level);
            open(bot, villager);
            same(left(bot) + "", USUAL[level - 1], "level " + level);
            same(funds(bot).grows(), level < 5, "more with more experience, level " + level);
            same(funds(bot).refill().kind(), Refill.Kind.SUNRISE, "full again");
            bot.close();
        }
        for (String type : new String[] {"minecraft:wandering_trader", "goblintraders:goblin_trader"}) {
            Mob mob = scene.mob(type);
            if (mob == null) continue;
            ((Merchant) mob).getOffers().clear();
            ((Merchant) mob).getOffers().addAll(goods());
            open(bot, (Merchant) mob);
            same(left(bot) + " " + funds(bot).refill() + " " + funds(bot).town() + " " + funds(bot).grows(), "32 " + Refill.NEVER + " FINE false", type);
            sell(scene, bot, 30);
            sunrise(scene);
            sunrise(scene);
            tick(scene);
            same(left(bot), 2L, type + ": the same funds for the whole stay");
            bot.close();
            // Another player, and another merchant of the same kind.
            Bot other = seller(scene);
            open(other, (Merchant) mob);
            same(left(other), 32L, type + ": everybody has an own one");
            other.close();
        }
    }

    private static void onlyMoney(Scene scene) {
        Bot bot = seller(scene);
        open(bot, farmer(scene, 5));
        scene.trade("20 wheat and a cake", bot, TradeReason.OK, line(bot, WHEAT, 20, use(bot, 9, 20)), line(bot, CAKE, 1));
        same(left(bot), 64L, "settled with goods");
        scene.trade("wheat for clay", bot, TradeReason.OK, line(bot, CLAY, 5, use(bot, 9, 5)));
        same(left(bot), 64L, "swapped");
        scene.trade("30 wheat and a cake", bot, TradeReason.OK, line(bot, WHEAT, 30, use(bot, 10, 30)), line(bot, CAKE, 1));
        same(left(bot), 54L, "only the 10 that went out");
        bot.set(20, new ItemStack(Items.EMERALD, 64));
        scene.trade("three cakes", bot, TradeReason.OK, line(bot, CAKE, 3));
        same(left(bot), 54L, "money of the player does not fill it");
        // More than the funds, but goods for it.
        scene.trade("two diamonds and four cakes", bot, TradeReason.OK, diamond(bot, 2), line(bot, CAKE, 4));
        same(left(bot), 12L, "122 - 80");
    }

    private static void farmers(Scene scene) {
        Bot bot = seller(scene);
        Villager master = farmer(scene, 5), novice = farmer(scene, 1), third = farmer(scene, 3);
        open(bot, novice);
        sell(scene, bot, 10);
        same(left(bot), 6L, "the novice");
        open(bot, master);
        same(left(bot), 54L, "the master of the same village: 64 - 10");
        sell(scene, bot, 20);
        open(bot, third);
        same(left(bot), 2L, "32 - 30");
        open(bot, novice);
        same(left(bot), 0L, "16 - 30");
        things(bot);
        scene.trade("nothing left", bot, TradeReason.FUNDS_EMPTY, wheat(bot, 1));
        bot.close();
        Bot other = seller(scene);
        open(other, novice);
        same(left(other), 16L, "another player");
        Villager butcher = scene.villager("minecraft:butcher", 1, goods());
        open(bot, butcher);
        same(left(bot), 16L, "another profession");
    }

    private static void refilled(Scene scene) {
        Bot bot = seller(scene);
        open(bot, farmer(scene, 1));
        sell(scene, bot, 16);
        var request = bot.request(List.of(wheat(bot, 5)));
        scene.expect("in the last moment", bot, request, TradeReason.FUNDS_EMPTY);
        sunrise(scene);
        same(left(bot), 16L, "in the open window");
        scene.expect("sent before sunrise, arrived after it", bot, request, TradeReason.OK);
        scene.expect("and once more", bot, request, TradeReason.OUTDATED);
        same(left(bot), 11L, "left");
        // An operator changes the settings while the window is open.
        ServerConfig.FUNDS_BY_LEVEL.set(List.of(7, 7, 7, 7, 7));
        tick(scene);
        same(left(bot) + " " + funds(bot).grows(), "2 false", "other settings");
        ServerConfig.FUNDS.set(Extra.OFF);
        tick(scene);
        check(bot.client.state.funds().isEmpty(), "turned off");
        ServerConfig.FUNDS.set(Extra.ON);
        tick(scene);
        same(left(bot), 2L, "and on again");
        // Nothing is sent as long as nothing changes.
        int updates = bot.client.updates;
        for (int i = 0; i < 5; i++) tick(scene);
        same(bot.client.updates, updates, "messages when nothing has changed");
    }

    private static void agreed(Scene scene) {
        Bot bot = seller(scene);
        open(bot, farmer(scene, 5));
        sell(scene, bot, 4);
        same(left(bot), 60L, "the example");
        TradePlan plan = plan(bot, List.of(), diamond(bot, 1));
        same(plan.reason() + " " + plan.balance() + " " + plan.worth() + " " + plan.sold() + " " + plan.isShort(), "OK 60 61 61 true", "the window shows both");
        scene.trade("without asking", bot, TradeReason.FUNDS_CHANGED, diamond(bot, 1));
        same(count(bot, Items.DIAMOND) + " " + left(bot), "10 60", "nothing has happened");
        TradeRequest request = agreeing(bot, 60, diamond(bot, 1));
        int before = count(bot, Items.EMERALD);
        scene.expect("for 60", bot, request, TradeReason.OK);
        same(count(bot, Items.EMERALD) - before + " " + left(bot) + " " + count(bot, Items.DIAMOND), "60 0 9", "60 emeralds for one diamond");
        scene.expect("sent twice", bot, request, TradeReason.OUTDATED);
        // It counts for the limit like every other one.
        sunrise(scene);
        ServerConfig.DAILY_LIMIT.set(Extra.ON);
        ServerConfig.STEADY_PRICES.set(Extra.ON);
        scene.merchants.getLast().getOffers().set(DIAMOND, offer(new ItemCost(Items.DIAMOND), null, new ItemStack(Items.EMERALD, 61), 2, 2));
        sell(scene, bot, 4);
        scene.expect("for 60 again", bot, agreeing(bot, 60, diamond(bot, 1)), TradeReason.OK);
        same(bot.client.state.infos().get(DIAMOND).limit().orElseThrow().left(), 1, "one of two");
    }

    private static void otherAmounts(Scene scene) {
        Bot bot = seller(scene);
        open(bot, farmer(scene, 5));
        sell(scene, bot, 4);
        for (double amount : new double[] {1, 59, 61, 64, 59.999, 60.001, -60, 0, 1e15, Long.MAX_VALUE / 1000.0}) scene.expect("agreed to " + amount, bot, agreeing(bot, amount, diamond(bot, 1)), TradeReason.FUNDS_CHANGED);
        for (long amount : new long[] {Long.MIN_VALUE, Long.MAX_VALUE, -1, 60}) scene.expect("forged " + amount, bot, new TradeRequest(bot.containerId(), bot.revision(), List.of(diamond(bot, 1)), List.of(), amount), TradeReason.FUNDS_CHANGED);
        // Agreeing without a reason is no reason to pay less.
        scene.expect("there is enough", bot, agreeing(bot, 5, wheat(bot, 10)), TradeReason.FUNDS_CHANGED);
        scene.expect("the full amount as well", bot, agreeing(bot, 10, wheat(bot, 10)), TradeReason.FUNDS_CHANGED);
        same(left(bot) + " " + count(bot, Items.DIAMOND), "60 10", "nothing has happened");
    }

    private static void spare(Scene scene) {
        Bot bot = seller(scene);
        open(bot, farmer(scene, 5));
        sell(scene, bot, 46);
        same(left(bot), 18L, "the example");
        TradePlan plan = plan(bot, List.of(), wheat(bot, 22));
        same(plan.reason() + " " + plan.culprit() + " " + plan.spare() + " " + plan.balance() + " " + plan.worth(), "FUNDS_TOO_MUCH 0 4 18 22", "take 4 back and still get 18");
        scene.trade("22", bot, TradeReason.FUNDS_TOO_MUCH, wheat(bot, 22));
        scene.expect("22, agreed", bot, agreeing(bot, 18, wheat(bot, 22)), TradeReason.FUNDS_TOO_MUCH);
        plan = plan(bot, List.of(), wheat(bot, 22), diamond(bot, 1));
        same(plan.reason() + " " + plan.culprit() + " " + plan.spare(), "FUNDS_TOO_MUCH 1 1", "of a diamond and wheat the diamond saves the most");
        // Goods count as money.
        scene.trade("22 and bread for 4", bot, TradeReason.OK, wheat(bot, 22), line(bot, BREAD, 4));
        same(left(bot), 0L, "exactly");
        sunrise(scene);
        sell(scene, bot, 46);
        same(plan(bot, List.of(), wheat(bot, 22), line(bot, BREAD, 1)).spare(), 3L, "with one loaf");
        scene.trade("exactly 18", bot, TradeReason.OK, wheat(bot, 18));
        same(left(bot), 0L, "empty");
    }

    private static void empty(Scene scene) {
        Bot bot = seller(scene);
        open(bot, farmer(scene, 1));
        sell(scene, bot, 16);
        check(funds(bot).isEmpty(), "empty");
        scene.trade("for money", bot, TradeReason.FUNDS_EMPTY, wheat(bot, 1));
        scene.expect("agreed to nothing", bot, agreeing(bot, 0, diamond(bot, 1)), TradeReason.FUNDS_EMPTY);
        scene.expect("agreed to something", bot, agreeing(bot, 1, diamond(bot, 1)), TradeReason.FUNDS_EMPTY);
        scene.trade("a little is left over", bot, TradeReason.FUNDS_EMPTY, line(bot, WHEAT, 21, use(bot, 9, 21)), line(bot, CAKE, 1));
        scene.trade("for goods", bot, TradeReason.OK, line(bot, WHEAT, 20, use(bot, 9, 20)), line(bot, CAKE, 1));
        scene.trade("for two kinds of goods", bot, TradeReason.OK, line(bot, WHEAT, 20, use(bot, 9, 20)), line(bot, CAKE, 1), line(bot, CLAY, 1, use(bot, 10, 1)));
        same(plan(bot, List.of(), wheat(bot, 5)).balance(), Fraction.ZERO, "the window shows 0");
        same(plan(bot, List.of(), wheat(bot, 5)).worth(), Fraction.of(5), "and what it is worth");
        // One that never pays.
        full(0);
        tick(scene);
        check(funds(bot).isNone(), "never any money");
        scene.trade("never", bot, TradeReason.FUNDS_EMPTY, wheat(bot, 1));
    }

    private static void between(Scene scene) {
        Bot bot = seller(scene);
        Villager master = farmer(scene, 5);
        open(bot, master);
        sell(scene, bot, 4);
        TradeRequest sixty = agreeing(bot, 60, diamond(bot, 1));
        // The same player gets money somewhere else in between: only possible with another window, so the old one is gone.
        Villager other = farmer(scene, 5);
        open(bot, other);
        scene.expect("the window from before", bot, sixty, TradeReason.MENU_CLOSED);
        sell(scene, bot, 3);
        open(bot, master);
        same(left(bot), 57L, "less than before");
        scene.expect("the old amount", bot, agreeing(bot, 60, diamond(bot, 1)), TradeReason.FUNDS_CHANGED);
        TradeRequest now = agreeing(bot, 57, diamond(bot, 1));
        sunrise(scene);
        scene.expect("a new day: now it would be 61", bot, now, TradeReason.FUNDS_CHANGED);
        scene.trade("and there they are", bot, TradeReason.OK, diamond(bot, 1));
        same(left(bot), 3L, "64 - 61");
        // The settings.
        TradeRequest three = agreeing(bot, 3, diamond(bot, 1));
        full(66);
        scene.expect("two more than the player has seen", bot, three, TradeReason.FUNDS_CHANGED);
        tick(scene);
        scene.expect("seen", bot, agreeing(bot, 5, diamond(bot, 1)), TradeReason.OK);
    }

    // ---------------------------------------------------------------- B: found items

    private static TradeRequest found(Bot bot, long agreed, List<TradeLine> lines, SlotUse... found) {
        return new TradeRequest(bot.containerId(), bot.revision(), lines, List.of(found), agreed * Funds.UNITS);
    }

    private static ItemStack rare(Item item) {
        ItemStack stack = new ItemStack(item);
        stack.set(DataComponents.REPAIR_COST, 3);
        return stack;
    }

    /** A mace is worth 10, a rare sword 2.799, see {@link FoundTests#thousandths}. */
    private static Bot smith(Scene scene, int emeralds) {
        FoundTests.on(scene, FoundTests.RULES.replace("'minecraft:diamond_sword'", "'minecraft:mace': 10, 'minecraft:diamond_sword'"));
        full(emeralds);
        Bot bot = scene.bot();
        for (int slot = 9; slot < 14; slot++) bot.set(slot, new ItemStack(Items.MACE));
        for (int slot = 14; slot < 20; slot++) bot.set(slot, rare(Items.DIAMOND_SWORD));
        MerchantOffers offers = goods();
        offers.add(offer(Items.EMERALD, 30, new ItemStack(Items.DIAMOND_SWORD, 3))); // this is why a sword is worth so little
        scene.villager("minecraft:weaponsmith", 3, offers);
        scene.open(bot);
        return bot;
    }

    private static void found(Scene scene) {
        try {
            Bot bot = smith(scene, 10);
            scene.expect("exactly what is left", bot, found(bot, 0, List.of(), use(bot, 9, 1)), TradeReason.OK);
            same(left(bot), 0L, "empty");
            scene.expect("nothing left", bot, found(bot, 0, List.of(), use(bot, 10, 1)), TradeReason.FUNDS_EMPTY);
            scene.removeMerchants();
            bot = smith(scene, 19);
            same(left(bot), 19L, "another player");
            scene.expect("one emerald too much", bot, found(bot, 0, List.of(), use(bot, 9, 1), use(bot, 10, 1)), TradeReason.FUNDS_CHANGED);
            scene.expect("agreed", bot, found(bot, 19, List.of(), use(bot, 9, 1), use(bot, 10, 1)), TradeReason.OK);
            scene.removeMerchants();
            bot = smith(scene, 1);
            scene.expect("funds of 1", bot, found(bot, 0, List.of(), use(bot, 9, 1)), TradeReason.FUNDS_CHANGED);
            scene.expect("agreed to 1", bot, found(bot, 1, List.of(), use(bot, 9, 1)), TradeReason.OK);
            scene.expect("funds of 0", bot, found(bot, 0, List.of(), use(bot, 10, 1)), TradeReason.FUNDS_EMPTY);
            scene.expect("goods instead", bot, found(bot, 0, List.of(line(bot, BREAD, 10)), use(bot, 10, 1)), TradeReason.OK);
            same(((Villager) scene.merchants.getLast()).getVillagerXp(), 10, "experience only for the bread");
            scene.removeMerchants();
            // Something that is not needed.
            bot = smith(scene, 9);
            scene.expect("two maces", bot, found(bot, 9, List.of(), use(bot, 9, 1), use(bot, 10, 1)), TradeReason.FUNDS_TOO_MUCH);
            scene.expect("a mace and a sword", bot, found(bot, 9, List.of(), use(bot, 9, 1), use(bot, 14, 1)), TradeReason.FUNDS_TOO_MUCH);
            // Fractions: 5 swords are 13.995, so 13.
            scene.removeMerchants();
            bot = smith(scene, 13);
            scene.expect("rounded once", bot, found(bot, 0, List.of(), use(bot, 14, 1), use(bot, 15, 1), use(bot, 16, 1), use(bot, 17, 1), use(bot, 18, 1)), TradeReason.OK);
            same(left(bot), 0L, "exactly 13");
            scene.removeMerchants();
            bot = smith(scene, 11);
            // 13.995 is 2.995 too much, a sword is only 2.799: one of them can go back.
            scene.expect("one of five", bot, found(bot, 11, List.of(), use(bot, 14, 1), use(bot, 15, 1), use(bot, 16, 1), use(bot, 17, 1), use(bot, 18, 1)), TradeReason.FUNDS_TOO_MUCH);
            scene.expect("four", bot, found(bot, 0, List.of(), use(bot, 14, 1), use(bot, 15, 1), use(bot, 16, 1), use(bot, 17, 1)), TradeReason.OK);
        } finally {
            FoundTests.off();
        }
    }

    /** However small the pieces are: the sum never gets over the funds, and nothing gets lost by rounding between them. */
    private static void small(Scene scene) {
        try {
            Bot bot = smith(scene, 20);
            bot.set(30, new ItemStack(Items.EMERALD)); // the others come here, and not where the next sword goes
            bot.tick();
            int before = count(bot, Items.EMERALD), trades = 0;
            while (left(bot) > 0) {
                bot.set(14, rare(Items.DIAMOND_SWORD));
                bot.tick();
                long left = left(bot);
                scene.expect("sword " + ++trades, bot, found(bot, left < 2 ? left : 0, List.of(), use(bot, 14, 1)), TradeReason.OK);
            }
            same(count(bot, Items.EMERALD) - before + " " + trades, "20 10", "2 for each sword");
            scene.expect("one more", bot, found(bot, 0, List.of(), use(bot, 15, 1)), TradeReason.FUNDS_EMPTY);
        } finally {
            FoundTests.off();
        }
    }

    // ---------------------------------------------------------------- A7: experience

    private static void experience(Scene scene) {
        Bot bot = seller(scene);
        for (int emeralds : new int[] {1, 0}) {
            full(emeralds);
            Villager villager = farmer(scene, 1);
            bought(bot).load(new CompoundTag());
            scene.day.clear();
            open(bot, villager);
            for (int bundles : new int[] {64, 20, 2}) for (long agreed : new long[] {0, 1, bundles}) scene.expect(bundles + " wheat, agreed to " + agreed, bot, agreeing(bot, agreed, wheat(bot, bundles)), emeralds == 0 ? TradeReason.FUNDS_EMPTY : TradeReason.FUNDS_TOO_MUCH);
            same(villager.getVillagerXp(), 0, "learned nothing");
            if (emeralds == 1) scene.trade("the last emerald", bot, TradeReason.OK, wheat(bot, 1));
            same(villager.getVillagerXp(), 2 * emeralds, "from one trade that was paid");
            for (int i = 0; i < 10; i++) scene.trade("again", bot, TradeReason.FUNDS_EMPTY, wheat(bot, 1));
            // The window of the game.
            scene.vanillaStep("choose", () -> bot.selectOffer(WHEAT));
            for (int i = 0; i < 5; i++) scene.vanillaStep("take", () -> bot.click(2, 0, ClickType.QUICK_MOVE));
            same(villager.getVillagerXp(), 2 * emeralds, "nor in the window of the game");
            bot.close();
            things(bot);
        }
        // The last line of defense: should such a trade ever be booked, nobody learns anything from the part that was not paid.
        full(64);
        Villager villager = farmer(scene, 1);
        open(bot, villager);
        int[] events = new int[1];
        TestMod.onTrade = event -> events[0]++;
        int statistic = traded(bot);
        MerchantOffer wheat = villager.getOffers().get(WHEAT);
        Mods.call(Mods.type("com.drehverschluss.tradescope.server.TradeBooking"), "book", bot.player(), villager, List.of(new TradePlan.Booking(wheat, 5, new ItemStack(Items.WHEAT), ItemStack.EMPTY, 3)));
        same(villager.getVillagerXp() + " " + events[0] + " " + (traded(bot) - statistic) + " " + wheat.getUses(), "4 2 2 5", "experience, events, statistics and stock for 2 of 5");
        List<TradePlan.Booking> bookings = new java.util.ArrayList<>(List.of(new TradePlan.Booking(wheat, 5, ItemStack.EMPTY, ItemStack.EMPTY, 0), new TradePlan.Booking(villager.getOffers().get(BREAD), 2, ItemStack.EMPTY, ItemStack.EMPTY, 0)));
        Mods.call(TradePlan.class, "withoutPay", bookings, List.of(com.drehverschluss.tradescope.trade.OfferTerms.of(Currency.current(), wheat), com.drehverschluss.tradescope.trade.OfferTerms.of(Currency.current(), villager.getOffers().get(BREAD))), new Fraction(7, 2));
        same(bookings.get(0).unpaid() + " " + bookings.get(1).unpaid(), "3 0", "3.5 emeralds are missing");
        // Another mod has put the result into the window of the game although the funds are empty.
        full(0);
        int before = villager.getVillagerXp();
        MerchantFunds.inGame(bot.player(), villager, wheat, () -> villager.notifyTrade(wheat));
        same(villager.getVillagerXp() + " " + events[0], before + " 2", "nobody hears of it");
    }

    private static int traded(Bot bot) {
        return bot.player().getStats().getValue(net.minecraft.stats.Stats.CUSTOM.get(net.minecraft.stats.Stats.TRADED_WITH_VILLAGER));
    }

    // ---------------------------------------------------------------- C: villages

    /** Trades without the count of the scene, which only knows one village. */
    private static TradeReason wheatAt(Scene scene, Bot bot, Villager villager, int emeralds) {
        things(bot);
        if (bot.player().containerMenu != bot.player().inventoryMenu) bot.close();
        place(scene, villager, 0);
        check(bot.open(villager), "the merchant did not open");
        int before = count(bot, Items.EMERALD);
        TradeReason reason = bot.trade(wheat(bot, emeralds));
        same(count(bot, Items.EMERALD) - before, reason.ok() ? emeralds : 0, "emeralds");
        return reason;
    }

    /** One that belongs to a village of its own, far away from all others. */
    private static Villager stranger(Scene scene, String profession, int number) {
        Villager villager = scene.villager(profession, 5, goods());
        place(scene, villager, 300 * number);
        Mods.call(Villages.class, "of", villager, true);
        return villager;
    }

    private static void towns(Scene scene) {
        Bot bot = seller(scene);
        for (var one : List.of(ServerConfig.DAILY_LIMIT, ServerConfig.STEADY_PRICES)) one.set(Extra.ON); // then goods are written down for a village as well
        Villager[] farmers = new Villager[4];
        for (int i = 0; i < 4; i++) farmers[i] = stranger(scene, "minecraft:farmer", i);
        same(java.util.Arrays.stream(farmers).map(LimitTests::home).distinct().count(), 4L, "villages");
        // A village where the player only got goods is not one of the three.
        Villager goodsOnly = stranger(scene, "minecraft:farmer", 14);
        place(scene, goodsOnly, 0);
        open(bot, goodsOnly);
        things(bot);
        same(bot.trade(line(bot, WHEAT, 20, use(bot, 9, 20)), line(bot, CAKE, 1)), TradeReason.OK, "only goods");
        Town[] before = {Town.FINE, Town.FINE, Town.LAST_UNUSED, Town.CLOSED}, after = {Town.FINE, Town.FINE, Town.LAST};
        for (int i = 0; i < 3; i++) {
            place(scene, farmers[i], 0);
            open(bot, farmers[i]);
            same(funds(bot).town() + " " + left(bot), before[i] + " 64", "before the first money in village " + (i + 1));
            // Goods for goods is no money.
            things(bot);
            same(bot.trade(line(bot, WHEAT, 20, use(bot, 9, 20)), line(bot, CAKE, 1)), TradeReason.OK, "goods");
            same(funds(bot).town(), before[i], "goods do not count");
            same(wheatAt(scene, bot, farmers[i], 10), TradeReason.OK, "village " + (i + 1));
            same(funds(bot).town() + " " + left(bot), after[i] + " 54", "after it");
        }
        same(wheatAt(scene, bot, farmers[3], 1), TradeReason.FUNDS_EMPTY, "the fourth one");
        same(funds(bot).town() + " " + left(bot) + " " + funds(bot).towns() + " " + funds(bot).refill().kind(), "CLOSED 0 3 SUNRISE", "and why");
        same(bot.trade(line(bot, WHEAT, 20, use(bot, 9, 20)), line(bot, CAKE, 1)), TradeReason.OK, "goods are possible everywhere");
        check(bot.client.vanilla.get(WHEAT).isOutOfStock() && !bot.client.vanilla.get(BREAD).isOutOfStock(), "in the window of the game as well");
        check(("" + bot.client.vanilla.get(WHEAT).getResult().get(DataComponents.LORE)).contains("tradescope.funds.game.closed"), "with the reason");
        int experience = farmers[3].getVillagerXp();
        bot.selectOffer(WHEAT);
        bot.click(2, 0, ClickType.QUICK_MOVE);
        same(farmers[3].getVillagerXp(), experience, "no experience there");
        same(wheatAt(scene, bot, farmers[0], 10), TradeReason.OK, "the ones from before still pay");
        // Others are not touched by it.
        same(wheatAt(scene, bot, stranger(scene, "minecraft:butcher", 5), 1), TradeReason.OK, "another profession");
        Bot other = seller(scene);
        bot.close();
        same(wheatAt(scene, other, farmers[3], 1), TradeReason.OK, "another player");
        other.close();
        Mob trader = scene.mob("minecraft:wandering_trader");
        ((Merchant) trader).getOffers().clear();
        ((Merchant) trader).getOffers().addAll(goods());
        open(bot, (Merchant) trader);
        same(funds(bot).town() + " " + left(bot), "FINE 32", "wandering traders do not count");
        // Another number, and none at all.
        ServerConfig.FUNDS_VILLAGES.set(4);
        same(wheatAt(scene, bot, farmers[3], 1), TradeReason.OK, "four villages");
        same(funds(bot).town(), Town.LAST, "the last one");
        ServerConfig.FUNDS_VILLAGES.set(1);
        same(wheatAt(scene, bot, farmers[3], 1), TradeReason.OK, "paid already");
        ServerConfig.FUNDS_VILLAGES.set(0);
        for (int i = 6; i < 12; i++) same(wheatAt(scene, bot, stranger(scene, "minecraft:farmer", i), 1), TradeReason.OK, "no limit " + i);
        same(funds(bot).town(), Town.FINE, "no hint either");
        ServerConfig.FUNDS_VILLAGES.set(3);
        Villager last = stranger(scene, "minecraft:farmer", 13);
        same(wheatAt(scene, bot, last, 1), TradeReason.FUNDS_EMPTY, "far too many");
        sunrise(scene);
        same(wheatAt(scene, bot, last, 1), TradeReason.OK, "a new day");
    }

    private static void carried(Scene scene) {
        Bot bot = seller(scene);
        Villager villager = farmer(scene, 1);
        open(bot, villager);
        sell(scene, bot, 16);
        bot.close();
        CompoundTag data = villager.saveWithoutId(new CompoundTag());
        scene.removeMerchants();
        Villager carried = EntityType.VILLAGER.create(scene.level);
        carried.load(Files.throughBytes(data));
        same(Mods.call(Villages.class, "of", LimitTests.place(scene, carried, 400), true), Mods.call(Villages.class, "of", carried, false), "it knows its village");
        same(MerchantFunds.of(bot.player(), carried).money(), Fraction.ZERO, "400 blocks away on the same day");
        LimitTests.place(scene, carried, 0);
        scene.level.addFreshEntity(carried);
        scene.merchants.add(carried);
        open(bot, carried);
        things(bot);
        scene.trade("still empty", bot, TradeReason.FUNDS_EMPTY, wheat(bot, 1));
    }

    // ---------------------------------------------------------------- G: files, settings, commands

    private static final String FILE = "{ 'trader': 'minecraft:farmer', %s 'levels': { '1': { 'buys': [ { 'item': 'minecraft:wheat', 'price': 1 } ] } } }";

    private static void file(Scene scene) {
        Bot bot = seller(scene);
        Files.use(scene, "farmer", FILE.formatted("'funds': 10,"));
        scene.day.fileFunds = 10;
        Villager villager = farmer(scene, 3);
        open(bot, villager);
        same(left(bot) + " " + funds(bot).grows(), "10 false", "one number for all levels");
        sell(scene, bot, 4);
        TradeRequest request = bot.request(List.of(wheat(bot, 6)));
        Files.use(scene, "farmer", FILE.formatted("'funds': [1, null, 7, 0],"));
        scene.day.fileFunds = 7;
        same(left(bot) + " " + funds(bot).grows(), "3 true", "another number at once, and the paid money still counts");
        scene.expect("sent before that", bot, request, TradeReason.FUNDS_TOO_MUCH);
        String all = "";
        for (int level = 1; level <= 5; level++) all += com.drehverschluss.tradescope.trader.TraderFiles.funds(villager, level) + " ";
        same(all, "1 null 7 0 null ", "by level, null and what is missing are the usual ones");
        Files.use(scene, "farmer", FILE.formatted("'funds': 0,"));
        scene.day.fileFunds = 0;
        check(funds(bot).isNone(), "0: never any money");
        scene.trade("never", bot, TradeReason.FUNDS_EMPTY, wheat(bot, 1));
        for (String wrong : new String[] {"-1", "1.5", "'many'", "[1, -2]", "[1, 2, 3, 4, 5, 6]", "{}", "true"}) check(!Files.use(scene, "farmer", FILE.formatted("'funds': " + wrong + ",")).problems().isEmpty(), "funds " + wrong + " is reported");
        check(com.drehverschluss.tradescope.trader.TraderFiles.funds(villager, 3) == null, "nothing usable: the usual one");
        String visitor = "{ 'trader': 'minecraft:wandering_trader', 'funds': %s, 'sells': [ { 'item': 'minecraft:bread', 'price': 1 } ] }";
        check(!Files.use(scene, "trader", visitor.formatted("[1, 2]")).problems().isEmpty(), "no list without levels");
        same(Files.use(scene, "trader", visitor.formatted("50")).problems().size(), 0, "problems");
        same(MerchantFunds.of(bot.player(), (Merchant) scene.mob("minecraft:wandering_trader")).full(), Fraction.of(50), "a wandering trader");
        Files.use(scene);
        scene.day.fileFunds = -1;
    }

    /** All offers stay as they are without a file. */
    private static void onlyFunds(Scene scene) {
        for (String text : new String[] {"{ 'trader': 'minecraft:farmer', 'funds': 40 }", "{ 'trader': 'minecraft:farmer', 'funds': [40, 40], 'levels': {} }"}) {
            same(Files.use(scene, "farmer", text).problems().size(), 0, "problems of " + text);
            Villager villager = scene.villager("minecraft:farmer", 1, null);
            same(villager.getOffers().size(), 2, "the usual offers");
            check(villager.getOffers().stream().allMatch(offer -> com.drehverschluss.tradescope.trader.OfferMark.of(offer) == null), "nobody's entries");
            same(com.drehverschluss.tradescope.trader.TraderFiles.funds(villager, 1), 40, "the funds");
        }
        same(Files.use(scene, "trader", "{ 'trader': 'minecraft:wandering_trader', 'funds': 5 }").problems().size(), 0, "problems");
        check(((Merchant) scene.mob("minecraft:wandering_trader")).getOffers().size() >= 5, "a wandering trader has all of them");
        check(!Files.use(scene, "farmer", "{ 'trader': 'minecraft:farmer' }").problems().isEmpty(), "a file about nothing");
        Files.use(scene);
    }

    private static void settings(Scene scene) {
        ServerConfig.FUNDS.set(Extra.AUTOMATIC);
        check(!com.drehverschluss.tradescope.platform.Services.CONFIG.hasFunds(), "off in the usual preset");
        ServerConfig.PRESET.set(Preset.RPG);
        check(com.drehverschluss.tradescope.platform.Services.CONFIG.hasFunds(), "on in the other one");
        ServerConfig.FUNDS.set(Extra.OFF);
        ServerConfig.DAILY_LIMIT.set(Extra.AUTOMATIC);
        check(!com.drehverschluss.tradescope.platform.Services.CONFIG.hasFunds() && Limits.countsDays(), "a single setting wins");
        ServerConfig.PRESET.set(Preset.VANILLA);
        ServerConfig.FUNDS.set(Extra.ON);
        ServerConfig.DAILY_LIMIT.set(Extra.OFF);
        // Only the funds: the stock of the merchant counts like in the game.
        Bot bot = seller(scene);
        MerchantOffer bread = bread(6, 2), wheat = offer(new ItemCost(Items.WHEAT), null, new ItemStack(Items.EMERALD), 3, 1);
        Villager villager = scene.villager("minecraft:farmer", 1, of(wheat, bread));
        open(bot, villager);
        check(bot.client.state.refill().isEmpty() && bot.client.state.funds().isPresent(), "nothing is limited but the money");
        scene.trade("3 wheat", bot, TradeReason.OK, line(bot, 0, 3, use(bot, 9, 3)));
        same(wheat.getUses(), 3, "used up like in the game");
        scene.trade("one more", bot, TradeReason.SOLD_OUT, line(bot, 0, 1, use(bot, 9, 1)));
        same(left(bot), 13L, "16 - 3");
        ServerConfig.FUNDS_BY_LEVEL.set(List.of(5));
        tick(scene);
        same(left(bot), 2L, "a short list");
    }

    private static void nothing(Scene scene) {
        off(scene);
        Bot bot = seller(scene);
        open(bot, farmer(scene, 1));
        scene.trade("three diamonds", bot, TradeReason.OK, diamond(bot, 3));
        check(bot.client.state.funds().isEmpty(), "the client hears nothing about it");
        CompoundTag villager = new CompoundTag(), player = new CompoundTag();
        ((Villager) scene.merchants.getFirst()).addAdditionalSaveData(villager);
        bot.player().addAdditionalSaveData(player);
        check(!villager.contains(Settled.KEY) && !player.contains(Bought.KEY), "nothing is saved");
        same(TradeDay.current() + " " + villages(scene.level.getServer()).size(), "0 0", "no days and no villages");
        scene.expect("nothing to agree to", bot, agreeing(bot, 1, diamond(bot, 1)), TradeReason.FUNDS_CHANGED);
        for (int i = 0; i < 3; i++) tick(scene);
    }

    private static void reconnect(Scene scene) {
        Bot bot = seller(scene);
        Villager villager = farmer(scene, 1);
        open(bot, villager);
        sell(scene, bot, 5);
        CompoundTag file = Files.throughBytes(bot.player().saveWithoutId(new CompoundTag()));
        same(file.getCompound(Bought.KEY).getCompound("today").getCompound(home(villager) + "/minecraft:farmer").getLong("money"), 5000L, "in the same file as the items, in thousandths");
        bot.disconnect();
        bot.join();
        open(bot, villager);
        same(left(bot), 11L, "after joining again");
        bot.die();
        bot.respawn();
        bot.tick();
        open(bot, villager);
        same(left(bot), 11L, "after dying");
        sunrise(scene);
        same(left(bot), 16L, "a new day");
        sell(scene, bot, 2);
        TradeDay day = day(scene);
        Mods.set(day, TradeDay.class, "number", day.number() - 1);
        open(bot, villager);
        same(left(bot), 14L, "after a crash the world is a day behind");
    }

    private static void crash(Scene scene) {
        Bot bot = seller(scene);
        Villager villager = farmer(scene, 1);
        open(bot, villager);
        scene.trade("6", bot, TradeReason.OK, wheat(bot, 6));
        bot.close();
        CompoundTag saved = Files.throughBytes(bot.player().saveWithoutId(new CompoundTag()));
        open(bot, villager);
        scene.trade("7 more", bot, TradeReason.OK, wheat(bot, 7));
        bot.close();
        // The server dies: the player is as it was saved, the villager knows nothing about any of it.
        bot.player().load(saved);
        ((Settled) villager).tradescope$home(null);
        same(count(bot, Items.EMERALD), 6, "emeralds of the first trade");
        same(MerchantFunds.of(bot.player(), villager).money(), Fraction.of(10), "and exactly those are counted");
    }

    private static void commands(Scene scene) {
        net.minecraft.server.MinecraftServer server = scene.level.getServer();
        Bot bot = seller(scene);
        net.minecraft.server.Services before = (net.minecraft.server.Services) Mods.get(server, "services");
        var names = new net.minecraft.server.players.GameProfileCache((wanted, answer) -> {}, new java.io.File("usercache_test.json"));
        names.add(bot.player().getGameProfile());
        Mods.set(server, net.minecraft.server.MinecraftServer.class, "services", new net.minecraft.server.Services(before.sessionService(), before.servicesKeySet(), before.profileRepository(), names));
        try {
            String name = bot.player().getScoreboardName();
            open(bot, farmer(scene, 1));
            sell(scene, bot, 7);
            // Without a limit for goods nothing else is written down.
            same(run(scene, bot, "tradescope limits show " + name), 0, "no goods");
            String said = bot.client.messages.toString();
            check(said.contains("limits.money") && said.contains("7") && said.contains("limits.villages") && !said.contains("limits.nothing"), "the money and the villages: " + said);
            run(scene, bot, "tradescope limits reset " + name);
            same(left(bot), 16L, "full again, in the open window");
            sell(scene, bot, 7);
            run(scene, bot, "tradescope limits reset all");
            same(left(bot), 16L, "for everybody");
            run(scene, bot, "tradescope limits show " + name);
            check(bot.client.messages.toString().contains("limits.nothing"), "nothing any more: " + bot.client.messages);
        } finally {
            Mods.set(server, net.minecraft.server.MinecraftServer.class, "services", before);
        }
    }

    // ---------------------------------------------------------------- E: the window of the game

    private static void inGame(Scene scene) {
        Bot bot = seller(scene);
        Villager villager = scene.villager("minecraft:farmer", 1, of(pays(Items.WHEAT, 4, 3), pays(Items.DIAMOND, 1, 5), bread(6, 1000)));
        open(bot, villager);
        same(bot.client.vanilla.get(0).getMaxUses() + " " + bot.client.vanilla.get(1).getMaxUses() + " " + bot.client.vanilla.get(2).getMaxUses(), "5 3 1000", "the client of the game knows how often");
        LimitTests.inGame(scene, bot, 0, 6); // everything in one go, and then again
        same(count(bot, Items.EMERALD), 15, "5 times 3 of 16");
        tick(scene);
        same(left(bot), 1L, "one is left");
        check(bot.client.vanilla.get(0).isOutOfStock() && bot.client.vanilla.get(1).isOutOfStock() && !bot.client.vanilla.get(2).isOutOfStock(), "too little for both");
        check(("" + bot.client.vanilla.get(0).getResult().get(DataComponents.LORE)).contains("tradescope.funds.game.short"), "with the reason");
        check(villager.getOffers().get(0).getResult().getComponentsPatch().isEmpty(), "the merchant itself has the usual goods");
        things(bot);
        scene.trade("our window can ask", bot, TradeReason.FUNDS_CHANGED, line(bot, 1, 1, use(bot, 14, 1)));
        scene.expect("agreed", bot, agreeing(bot, 1, line(bot, 1, 1, use(bot, 14, 1))), TradeReason.OK);
        check(("" + bot.client.vanilla.get(0).getResult().get(DataComponents.LORE)).contains("funds.game") , "still a reason");
        LimitTests.inGame(scene, bot, 2, 1);
        check(count(bot, Items.BREAD) > 0, "buying still works");
        // Clicks in the same tick, and a new day in between.
        sunrise(scene);
        things(bot);
        scene.vanillaStep("everything at once", () -> {
            bot.selectOffer(0);
            for (int i = 0; i < 20; i++) bot.click(2, 0, ClickType.PICKUP);
            bot.click(2, 0, ClickType.QUICK_MOVE);
        });
        same(count(bot, Items.EMERALD) + bot.player().containerMenu.getCarried().getCount(), 15, "never more than the funds");
        scene.vanillaStep("put it away", () -> bot.click(-999, 0, ClickType.PICKUP));
        // The result lies there already when the funds get smaller.
        sunrise(scene);
        things(bot);
        scene.vanillaStep("choose", () -> bot.selectOffer(0));
        full(2);
        tick(scene);
        scene.vanillaStep("take", () -> bot.click(2, 0, ClickType.QUICK_MOVE));
        same(count(bot, Items.EMERALD), 0, "nothing for funds that are too small now");
    }

    private static void otherClient(Scene scene) {
        Bot bot = seller(scene);
        bot.withoutTradescope();
        Villager villager = farmer(scene, 1);
        check(bot.open(villager), "opened");
        same(bot.client.vanilla.get(WHEAT).getMaxUses() + " " + bot.client.vanilla.get(DIAMOND).isOutOfStock(), "16 true", "16 times, and no diamond for 61");
        bot.selectOffer(WHEAT);
        for (int i = 0; i < 3; i++) bot.click(2, 0, ClickType.QUICK_MOVE);
        same(count(bot, Items.EMERALD), 16, "the whole funds");
        MerchantSession.tick(scene.level.getServer());
        bot.read();
        check(bot.client.vanilla.get(WHEAT).isOutOfStock(), "used up");
        var why = bot.client.vanilla.get(WHEAT).getResult().get(DataComponents.LORE).lines().getFirst().getContents();
        check(why instanceof net.minecraft.network.chat.contents.TranslatableContents text && text.getFallback().startsWith("No money left"), "a reason everybody can read: " + why);
    }

    // ---------------------------------------------------------------- F: money of other mods

    private static void give(Bot bot, ItemStack stack) {
        if (!bot.player().addItem(stack)) bot.player().drop(stack, false);
    }

    /** All emeralds of a player and on the ground. */
    private static long emeralds(Scene scene) {
        return scene.count(false).money();
    }

    private static void extra(Scene scene) {
        Bot bot = seller(scene), other = seller(scene);
        // What another mod gives after every single trade, the money in the funds, trades, and what arrives in the end.
        record Case(ItemStack gift, int times, int funds, int trades, int paid, boolean fullInventory) {}
        ItemStack one = new ItemStack(Items.EMERALD), ten = new ItemStack(Items.EMERALD, 10), block = new ItemStack(Items.EMERALD_BLOCK);
        for (Case now : List.of(new Case(one, 3, 64, 4, 16, false), new Case(one, 3, 10, 4, 10, false), new Case(one, 3, 4, 4, 4, false), new Case(one, 3, 5, 4, 5, false), new Case(one, 1, 1, 1, 1, false),
            new Case(ten, 2, 25, 2, 25, false), new Case(block, 1, 21, 2, 20, false), new Case(block, 1, 10, 2, 2, false), new Case(one, 3, 10, 4, 10, true), new Case(one, 3, 4, 4, 4, true), new Case(ten, 2, 25, 2, 25, true), new Case(one, 1, 1, 1, 1, true))) {
            full(now.funds);
            bought(bot).load(new CompoundTag());
            scene.day.clear();
            Villager villager = farmer(scene, 1);
            things(bot);
            if (now.fullInventory) {
                bot.set(20, new ItemStack(Items.EMERALD, 64 - now.trades)); // room for the money of the trade and nothing else
                bot.fill(new ItemStack(Items.DIRT));
                bot.set(9, new ItemStack(Items.WHEAT, 64));
            }
            bot.tick();
            check(bot.open(villager), "opened");
            long before = emeralds(scene);
            TestMod.onTrade = event -> { for (int i = 0; i < now.times; i++) give(bot, now.gift.copy()); };
            same(bot.trade(line(bot, WHEAT, now.trades, use(bot, 9, now.trades))), TradeReason.OK, "" + now);
            TestMod.onTrade = event -> {};
            same(emeralds(scene) - before, (long) now.paid, "" + now);
            same(left(bot), 0L + now.funds - now.paid, "left after " + now);
            same(villager.getVillagerXp(), 2 * now.trades, "every trade was a real one");
            bot.close();
            scene.removeMerchants();
            scene.clearGround();
        }
        // The funds are short already and the player has agreed: nothing on top.
        full(60);
        bought(bot).load(new CompoundTag());
        things(bot);
        open(bot, farmer(scene, 1));
        long before = emeralds(scene);
        TestMod.onTrade = event -> { give(bot, new ItemStack(Items.EMERALD, 7)); give(other, new ItemStack(Items.EMERALD, 7)); };
        same(bot.answer(agreeing(bot, 60, diamond(bot, 1))), TradeReason.OK, "short funds");
        same(emeralds(scene) - before, 67L, "60, and 7 for somebody who has nothing to do with it");
        TestMod.onTrade = event -> {};
        // At any other moment nobody looks at it.
        give(bot, new ItemStack(Items.EMERALD, 5));
        same(emeralds(scene) - before, 72L, "not during a trade");
        scene.clearGround();
    }

    private static void extraInGame(Scene scene) {
        Bot bot = seller(scene);
        for (int[] now : new int[][] {{64, 4}, {10, 3}, {5, 2}, {4, 1}, {3, 1}, {1, 1}, {0, 0}}) { // funds, trades that happen
            full(now[0]);
            bought(bot).load(new CompoundTag());
            Villager villager = farmer(scene, 1);
            bot.player().getInventory().clearContent();
            bot.set(9, new ItemStack(Items.WHEAT, 4));
            bot.tick();
            check(bot.open(villager), "opened");
            TestMod.onTrade = event -> { for (int i = 0; i < 3; i++) give(bot, new ItemStack(Items.EMERALD)); };
            long before = emeralds(scene);
            bot.selectOffer(WHEAT);
            bot.click(2, 0, ClickType.QUICK_MOVE);
            TestMod.onTrade = event -> {};
            bot.close();
            same(emeralds(scene) - before, (long) Math.min(now[0], 16), "with " + now[0] + " in the funds");
            same(4 - count(bot, Items.WHEAT), now[1], "wheat that was given, the rest stays with the player");
            same(villager.getVillagerXp(), 2 * now[1], "experience");
            scene.removeMerchants();
        }
    }

    private static void extraGoods(Scene scene) {
        Bot bot = seller(scene);
        full(0);
        open(bot, farmer(scene, 1));
        bot.set(20, new ItemStack(Items.EMERALD, 64));
        TestMod.onTrade = event -> give(bot, event.getMerchantOffer().getResult().copy());
        same(bot.trade(line(bot, BREAD, 3)), TradeReason.OK, "bread");
        same(count(bot, Items.BREAD), 36, "goods can come twice, whatever the funds says");
        // Money that comes with goods the player buys has nothing to do with a sale.
        TestMod.onTrade = event -> give(bot, new ItemStack(Items.EMERALD, 3));
        long money = emeralds(scene);
        same(bot.trade(line(bot, BREAD, 1)), TradeReason.OK, "bread and a gift");
        same(emeralds(scene) - money, 2L, "3 emeralds for 1, whatever the merchant has");
        full(9);
        tick(scene);
        same(bot.trade(line(bot, BREAD, 1)), TradeReason.OK, "bread and a gift");
        same(left(bot), 9L, "and nothing is taken off for it");
        full(0);
        tick(scene);
        TestMod.onTrade = event -> give(bot, event.getMerchantOffer().getResult().copy());
        long before = emeralds(scene);
        same(bot.trade(line(bot, WHEAT, 20, use(bot, 9, 20)), line(bot, CAKE, 1)), TradeReason.OK, "wheat for a cake");
        same(emeralds(scene) - before + " " + count(bot, Items.CAKE), "0 2", "a trade that only brought goods: no money on top, but another cake");
        full(5);
        before = emeralds(scene);
        same(bot.trade(line(bot, WHEAT, 20, use(bot, 10, 20)), line(bot, CAKE, 1)), TradeReason.OK, "the same with 5 in the funds");
        same(emeralds(scene) - before, 5L, "20 emeralds more, but only 5 are there");
    }

    /** The real one, with three casts. */
    private static void hat(Scene scene) {
        Bot bot = scene.bot();
        ItemStack hat = ModTests.hat(bot, 0);
        Object curios = ((java.util.Optional<?>) Mods.call(Mods.type("top.theillusivec4.curios.api.CuriosApi"), "getCuriosInventory", bot.player())).orElseThrow();
        Mods.call(curios, "setEquippedCurio", "head", 0, hat);
        try {
            long[] extra = new long[4];
            int[] funds = {64, 5, 4, 0};
            for (int round = 0; round < 60; round++) for (int i = 0; i < funds.length; i++) for (boolean fullInventory : new boolean[] {false, true}) {
                full(funds[i]);
                bought(bot).load(new CompoundTag());
                Villager villager = farmer(scene, 1);
                things(bot);
                bot.set(20, new ItemStack(Items.EMERALD, 60));
                if (fullInventory) bot.fill(new ItemStack(Items.DIRT));
                bot.tick();
                check(bot.open(villager), "opened");
                int asked = line(bot, WHEAT, 1).costA().getCount();
                long before = emeralds(scene);
                TradeReason reason = bot.trade(line(bot, WHEAT, 4, use(bot, 9, 4 * asked)));
                same(reason, funds[i] == 0 ? TradeReason.FUNDS_EMPTY : TradeReason.OK, "funds of " + funds[i]);
                long got = emeralds(scene) - before;
                check(got <= funds[i] && (funds[i] == 0 || got >= 4), got + " emeralds of " + funds[i]);
                extra[i] += got;
                bot.close();
                scene.removeMerchants();
                scene.clearGround();
            }
            TestMod.LOG.info("[INFO] villager hat, rank 5 with 3 casts: 480 paid emeralds with funds of 64 became {}, with 5 {}, with 4 {}, with 0 {}", extra[0], extra[1], extra[2], extra[3]);
            check(extra[0] > 480 && extra[1] > 480 && extra[1] <= 600 && extra[2] == 480 && extra[3] == 0, "it still does something as long as there is money");
            // Goods from one merchant, sold to another one: more goods, but not more money than the other one has.
            full(64);
            long bought = 0, spent = 0, earned = 0;
            for (int round = 0; round < 40; round++) {
                LimitTests.bought(bot).load(new CompoundTag());
                bot.player().getInventory().clearContent();
                bot.set(20, new ItemStack(Items.EMERALD, 64)).set(21, new ItemStack(Items.EMERALD, 64));
                bot.tick();
                Villager baker = scene.villager("minecraft:butcher", 5, of(offer(new ItemCost(Items.EMERALD, 2), null, new ItemStack(Items.POTATO), 1000, 1))), buyer = scene.villager("minecraft:farmer", 5, of(pays(Items.POTATO, 1, 1)));
                check(bot.open(baker), "opened");
                same(bot.trade(line(bot, 0, 40)), TradeReason.OK, "40 potatoes");
                spent += 80;
                bot.close();
                bought += count(bot, Items.POTATO);
                check(bot.open(buyer), "opened");
                long before = emeralds(scene);
                for (boolean more = true; more; ) {
                    int slot = java.util.stream.IntStream.range(9, 36).filter(s -> bot.item(s).is(Items.POTATO)).findFirst().orElse(-1);
                    more = slot >= 0 && bot.trade(line(bot, 0, 1, use(bot, slot, 1))).ok();
                }
                check(emeralds(scene) - before <= 64, "more than the funds");
                earned += emeralds(scene) - before;
                bot.close();
                scene.removeMerchants();
                scene.clearGround();
            }
            TestMod.LOG.info("[INFO] villager hat, goods to another merchant: 1600 potatoes bought for {} became {}, sold for {} in 40 days, the funds had {}", spent, bought, earned, 40 * 64);
        } finally {
            Mods.call(curios, "setEquippedCurio", "head", 0, ItemStack.EMPTY);
        }
    }

    // ---------------------------------------------------------------- A8: stalls

    private static void stalls(Scene scene) {
        BlockPos place = scene.origin.offset(0, 0, 6);
        try {
            Bot bot = seller(scene);
            StallEntity stall = Stalls.place(scene.level, place, Direction.NORTH, StallData.NEW.withOwner(bot.player().getGameProfile()));
            // The own stall of a player.
            Bot customer = seller(scene);
            customer.openStall(stall);
            if (customer.player().containerMenu instanceof com.drehverschluss.tradescope.stall.StallMenu menu) check(!MerchantFunds.applies(menu.trader), "a stall has no funds");
            customer.close();
            bot.openStall(stall);
            bot.close();
            // A villager at it has one, the same as outside.
            Villager outside = farmer(scene, 1), inside = farmer(scene, 1);
            open(bot, outside);
            sell(scene, bot, 6);
            bot.close();
            CompoundTag data = inside.saveWithoutId(new CompoundTag());
            Mods.call(stall, "employ", Mods.create("com.drehverschluss.tradescope.stall.StallWorker", stall, data, StallData.MARKET, false));
            scene.merchants.remove(inside);
            inside.discard();
            scene.merchants.add(stall.worker().villager());
            bot.openStall(stall);
            same(left(bot), 10L, "left at the stall");
            things(bot);
            scene.trade("all of it", bot, TradeReason.OK, wheat(bot, 10));
            scene.trade("more", bot, TradeReason.FUNDS_EMPTY, wheat(bot, 1));
            bot.close();
            scene.merchants.removeLast();
        } finally {
            StallTests.sweep(scene.level, place);
        }
    }

    private static void inBlock(Scene scene) {
        Bot bot = seller(scene);
        Villager villager = farmer(scene, 1);
        open(bot, villager);
        sell(scene, bot, 16);
        bot.close();
        var block = Mods.traderBlock(scene, scene.origin.offset(0, 0, 3), villager);
        try {
            Mods.open(block, bot);
            bot.tick();
            same(left(bot), 0L, "nothing is left there either");
            scene.trade("more", bot, TradeReason.FUNDS_EMPTY, wheat(bot, 1));
            sunrise(scene);
            tick(scene);
            same(left(bot), 16L, "a new day");
            scene.trade("one", bot, TradeReason.OK, wheat(bot, 1));
            bot.close();
        } finally {
            scene.merchants.clear();
            scene.level.setBlock(block.getBlockPos(), net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 2);
        }
    }

    // ---------------------------------------------------------------- G3: the editor

    private static Draft draft(Scene scene, Bot bot) {
        EditorFiles.Result result = bot.editor(EditorRequest.Action.OPEN, "");
        same(result.kind(), EditorFiles.Kind.OPENED, "opened");
        return new Draft(result.file().orElseThrow(), scene.level.registryAccess());
    }

    private static String saved(Bot bot, Draft draft) {
        EditorFiles.Result result = bot.save(draft.base(), false, draft.write().toString());
        same(result.kind() + " " + result.rollNeeded(), "SAVED false", "nobody needs new offers for it: " + result.message());
        return Files.all().toString().replace(" ", "").replace("\n", "");
    }

    private static void editor(Scene scene) {
        Files.use(scene);
        Bot bot = scene.bot();
        bot.player().setGameMode(GameType.CREATIVE);
        scene.villager("minecraft:farmer", 1, null);
        scene.open(bot);
        Draft draft = draft(scene, bot);
        List<DraftPool> levels = draft.pools();
        same(levels.stream().map(pool -> draft.funds(pool) + "" + draft.isUsualFunds(pool)).toList(), List.of("16true", "24true", "32true", "48true", "64true"), "the usual ones");
        draft.setFunds(levels.get(2), 40);
        check(draft.isChanged() && draft.isChanged(levels.get(2)) && !draft.isChanged(levels.get(1)) && draft.funds(levels.get(3)) == 48, "only this level");
        same(draft.write(), JsonParser.parseString("{\"trader\":\"minecraft:farmer\",\"mode\":\"replace\",\"funds\":[null,null,40]}"), "nothing about the offers");
        draft.setFunds(levels.get(2), null);
        check(!draft.isChanged(), "and back");
        for (DraftPool level : levels) draft.setFunds(level, 7);
        check(saved(bot, draft).contains("\"funds\":7"), "the same for all is one number: " + Files.all());
        same(MerchantFunds.of(bot.player(), scene.merchants.getLast()).full(), Fraction.of(7), "at once");
        // The offers are still the usual ones, also in the editor.
        Draft again = draft(scene, bot);
        check(!again.isChanged() && again.pools().stream().noneMatch(DraftPool::isInFile) && again.pools().getFirst().hasGoods(), "the file is only about the funds");
        again.setFunds(again.pools().getFirst(), 5_000_000);
        same(again.funds(again.pools().getFirst()), 1_000_000, "not more than the file can have");
        again.setFunds(again.pools().getFirst(), -4);
        check(saved(bot, again).contains("\"funds\":[0,7,7,7,7]"), "a list: " + Files.all());
        Draft third = draft(scene, bot);
        for (DraftPool level : third.pools()) third.setFunds(level, null);
        third.pools().getFirst().entries(false).getFirst().setLimit(3);
        String text = third.write().toString();
        check(!text.contains("funds") && text.contains("\"levels\""), "without the funds, with a level: " + text);
        bot.close();
        // One without levels has a single number.
        Files.use(scene);
        scene.removeMerchants();
        Mob trader = scene.mob("minecraft:wandering_trader");
        open(bot, (Merchant) trader);
        Draft visitor = draft(scene, bot);
        same(visitor.funds(visitor.pools().getFirst()), 32, "the usual one");
        visitor.setFunds(visitor.pools().getLast(), 33);
        same(visitor.funds(visitor.pools().getFirst()), 33, "the same for all pools");
        check(saved(bot, visitor).endsWith("\"funds\":33}}") || Files.all().toString().contains("\"funds\": 33"), "saved: " + Files.all());
        check(!Files.all().toString().contains("groups"), "its offers stay as they are");
        check(draft(scene, bot).pools().getFirst().hasGoods(), "and the editor still shows them");
        ServerConfig.FUNDS.set(Extra.OFF);
        check(!draft(scene, bot).hasFunds(), "no number without funds");
        Files.use(scene);
    }
}

package com.drehverschluss.tradescope.test;

import static com.drehverschluss.tradescope.test.Deals.*;
import static com.drehverschluss.tradescope.test.Scene.check;
import static com.drehverschluss.tradescope.test.Scene.same;

import com.drehverschluss.tradescope.config.ServerConfig;
import com.drehverschluss.tradescope.config.ServerConfig.Extra;
import com.drehverschluss.tradescope.config.ServerConfig.Preset;
import com.drehverschluss.tradescope.limit.Bought;
import com.drehverschluss.tradescope.limit.Limit;
import com.drehverschluss.tradescope.limit.PriceRules;
import com.drehverschluss.tradescope.limit.Refill;
import com.drehverschluss.tradescope.limit.Settled;
import com.drehverschluss.tradescope.limit.TradeDay;
import com.drehverschluss.tradescope.limit.Village;
import com.drehverschluss.tradescope.limit.Villages;
import com.drehverschluss.tradescope.network.stall.StallRequest.Action;
import com.drehverschluss.tradescope.stall.StallData;
import com.drehverschluss.tradescope.stall.StallEntity;
import com.drehverschluss.tradescope.stall.Stalls;
import com.drehverschluss.tradescope.trade.TradeReason;
import com.drehverschluss.tradescope.trader.TraderFiles;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.gossip.GossipType;
import net.minecraft.world.entity.monster.ZombieVillager;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.MerchantMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.trading.ItemCost;
import net.minecraft.world.item.trading.Merchant;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.item.trading.MerchantOffers;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.event.EventHooks;

/** Limits for each player and day, villages, and the end of all discounts. */
final class LimitTests {
    private LimitTests() {}

    static void register() {
        add("day1_sunrise", LimitTests::sunrises);
        add("day2_other_lengths", LimitTests::otherLengths);
        add("day3_skipping", LimitTests::skipping);
        add("day4_the_sun_stands_still", LimitTests::still);
        add("day5_saved", LimitTests::savedDay);
        add("day6_when_there_is_more", LimitTests::when);
        add("day7_nothing_without_limits", LimitTests::nothing);
        add("village1_found_and_shared", LimitTests::villages);
        add("village2_moved", LimitTests::moved);
        add("village3_zombie", LimitTests::zombie);
        add("village4_saved", LimitTests::savedVillages);
        add("village5_stall", LimitTests::stall);
        TestList.addWith("easy_villagers", "village6_carried_in_an_item", with(LimitTests::carried));
        add("limit1_buying_and_selling", LimitTests::amounts);
        add("limit2_everybody_has_an_own_one", LimitTests::players);
        add("limit3_two_farmers", LimitTests::farmers);
        add("limit4_same_goods_twice", LimitTests::twice);
        add("limit5_different_goods", LimitTests::different);
        add("limit6_file", LimitTests::file);
        add("limit7_visitors", LimitTests::visitors);
        add("limit8_conditions", LimitTests::conditions);
        add("limit9_window_of_the_game", LimitTests::vanillaWindow);
        add("limit10_stock_and_demand", LimitTests::stock);
        add("limit11_gone_and_back", LimitTests::reconnect);
        add("limit12_around_sunrise", LimitTests::around);
        add("limit13_profession", LimitTests::profession);
        add("limit14_back_to_the_game", LimitTests::back);
        add("limit15_commands", LimitTests::commands);
        add("limit16_size", LimitTests::size);
        add("limit17_roll", LimitTests::roll);
        add("limit18_crash", LimitTests::crash);
        add("discount1_numbers", LimitTests::numbers);
        add("discount2_everything_together", LimitTests::together);
        add("discount3_surcharge", LimitTests::surcharge);
        add("discount4_demand", LimitTests::demand);
        TestList.addWith("reliquified_artifacts", "discount5_hat", with(LimitTests::hat));
    }

    static java.util.function.Consumer<Scene> with(java.util.function.Consumer<Scene> test) {
        return scene -> {
            on(scene);
            try {
                test.accept(scene);
            } finally {
                off(scene);
            }
        };
    }

    private static void add(String name, java.util.function.Consumer<Scene> test) {
        TestList.add(name, with(test));
    }

    // ---------------------------------------------------------------- turning it on

    static void on(Scene scene) {
        for (var one : List.of(ServerConfig.DAILY_LIMIT, ServerConfig.STEADY_PRICES, ServerConfig.DISCOUNT_LIMIT)) one.set(Extra.ON);
        PriceRules.update();
        ServerLevel level = scene.level.getServer().overworld();
        level.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(true, null);
        // No new offers for everybody that are left from an older run in the same folder.
        ((java.util.Map<?, ?>) Mods.get(Mods.call(com.drehverschluss.tradescope.trader.RollOrders.class, "of", level.getServer()), "orders")).clear();
        com.drehverschluss.tradescope.trader.RollOrders.ready(level.getServer());
        // Nobody has traded anywhere, and it is noon of a day nobody has seen before.
        villages(scene.level.getServer()).clear();
        TradeDay day = TradeDay.of(level.getServer());
        Mods.set(day, TradeDay.class, "number", day.number() + 10);
        Mods.set(day, TradeDay.class, "awake", 0.0);
        Mods.set(day, TradeDay.class, "still", 0);
        level.setDayTime(24_000L * 50 + 6000);
        TradeDay.tick(level.getServer());
        scene.day.clear();
        for (Bot bot : scene.bots) if (bot.online()) bought(bot).load(new CompoundTag());
    }

    /** @param scene null if there is no test any more */
    static void off(Scene scene) {
        for (var one : List.of(ServerConfig.DAILY_LIMIT, ServerConfig.STEADY_PRICES, ServerConfig.DISCOUNT_LIMIT)) one.set(Extra.AUTOMATIC);
        ServerConfig.PRESET.set(Preset.VANILLA);
        SaleTests.off();
        ServerConfig.FUNDS.set(Extra.AUTOMATIC);
        ServerConfig.FUNDS_BY_LEVEL.set(List.of(16, 24, 32, 48, 64));
        ServerConfig.FUNDS_WITHOUT_LEVEL.set(32);
        ServerConfig.FUNDS_VILLAGES.set(3);
        ServerConfig.BUY_PER_DAY.set(4.0);
        ServerConfig.SELL_PER_DAY.set(1.0);
        ServerConfig.MOST_DISCOUNT.set(50);
        ServerConfig.MOST_BONUS.set(50);
        PriceRules.update();
        TradeDay.stopped();
        if (scene != null) scene.day.clear();
    }

    /** Two or three trades of everything. */
    static void little() {
        ServerConfig.BUY_PER_DAY.set(0.15);
        ServerConfig.SELL_PER_DAY.set(0.2);
    }

    @SuppressWarnings("unchecked")
    static Map<Integer, Village> villages(MinecraftServer server) {
        return (Map<Integer, Village>) Mods.get(Villages.of(server), "all");
    }

    static Bought bought(Bot bot) {
        return ((Bought.Holder) bot.player()).tradescope$bought();
    }

    static Bought boughtBy(net.minecraft.server.level.ServerPlayer player) {
        return ((Bought.Holder) player).tradescope$bought();
    }

    static TradeDay day(Scene scene) {
        return TradeDay.of(scene.level.getServer());
    }

    /** One tick later, the sun has moved by this. */
    static void sun(Scene scene, long by) {
        ServerLevel level = scene.level.getServer().overworld();
        TradeDay day = day(scene);
        Mods.set(day, TradeDay.class, "lastTime", level.getDayTime());
        Mods.set(day, TradeDay.class, "lastTick", level.getServer().getTickCount() - 1);
        level.setDayTime(level.getDayTime() + by);
        TradeDay.tick(level.getServer());
    }

    private static void suns(Scene scene, int ticks, long by) {
        for (int i = 0; i < ticks; i++) sun(scene, by);
    }

    /** Everybody was awake long enough, and it is morning. */
    static void sunrise(Scene scene) {
        TradeDay day = day(scene);
        int before = day.number();
        Mods.set(day, TradeDay.class, "awake", 12_000.0);
        sun(scene, 24_000 - Math.floorMod(scene.level.getServer().overworld().getDayTime(), 24_000L));
        same(day.number(), before + 1, "a new day");
        scene.day.sunrise();
        for (Merchant merchant : scene.merchants) if (merchant instanceof Villager villager) Villages.look(villager);
        for (Bot bot : scene.bots) if (bot.online()) bot.read();
    }

    // ---------------------------------------------------------------- A: the day

    private static void sunrises(Scene scene) {
        int first = day(scene).number();
        suns(scene, 9999, 1); // from 6000 to 15999
        same(day(scene).awake() > 9998, true, "awake");
        suns(scene, 8000, 1);
        same(day(scene).number(), first, "before sunrise");
        sun(scene, 1);
        same(day(scene).number(), first + 1, "at sunrise");
        same(day(scene).awake(), 0.0, "awake after it");
        suns(scene, 23_999, 1);
        same(day(scene).number(), first + 1, "just before the next one");
        sun(scene, 1);
        same(day(scene).number(), first + 2, "every sunrise");
        // Exactly as much as it takes, and a little less.
        for (double awake : new double[] {9998.5, 9999.0}) {
            int before = day(scene).number();
            scene.level.getServer().overworld().setDayTime(24_000L * 80 + 23_999);
            Mods.set(day(scene), TradeDay.class, "awake", awake);
            sun(scene, 1);
            same(day(scene).number() - before, awake < 9999 ? 0 : 1, "sunrise after " + (awake + 1));
        }
    }

    /** Better Days: a fifth of the speed by day, so the sun moves in every fifth tick. */
    private static void otherLengths(Scene scene) {
        ServerLevel level = scene.level.getServer().overworld();
        float before = level.getDayTimePerTick();
        try {
            level.setDayTimePerTick(0.2F);
            for (int i = 0; i < 5000; i++) sun(scene, i % 5 == 0 ? 1 : 0);
            check(Math.abs(day(scene).awake() - 1000) < 2, "slow days count completely: " + day(scene).awake());
            level.setDayTimePerTick(3);
            Mods.set(day(scene), TradeDay.class, "awake", 0.0);
            suns(scene, 1000, 3);
            check(Math.abs(day(scene).awake() - 3000) < 4, "fast days as well: " + day(scene).awake());
        } finally {
            level.setDayTimePerTick(before < 0 ? 1 : before);
        }
    }

    /** What was measured in the pack: 100 ticks in bed move the sun by 11000, the hammock 210 ticks by 23000. */
    private static void skipping(Scene scene) {
        int first = day(scene).number();
        for (int night = 0; night < 5; night++) {
            suns(scene, 210, 110);
            suns(scene, 100, 110);
        }
        sun(scene, 24_000);
        sun(scene, 240_000);
        sun(scene, -100_000);
        same(day(scene).number(), first, "sleeping, jumping and /time bring nothing");
        check(day(scene).awake() < 1600, "awake: " + day(scene).awake());
        // Playing through the day and sleeping at night is what everybody does.
        ServerLevel level = scene.level.getServer().overworld();
        level.setDayTime(24_000L * 90);
        Mods.set(day(scene), TradeDay.class, "awake", 0.0);
        for (int i = 1; i <= 3; i++) {
            suns(scene, 12_600, 1);
            suns(scene, 103, 110);
            sun(scene, 24_000 - Math.floorMod(level.getDayTime(), 24_000L));
            same(day(scene).number(), first + i, "after a day and a night in bed");
        }
    }

    private static void still(Scene scene) {
        ServerLevel level = scene.level.getServer().overworld();
        int first = day(scene).number();
        level.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false, null);
        try {
            suns(scene, 23_999, 0);
            same(day(scene).number(), first, "not yet");
            same(day(scene).next(level.getServer()), new Refill(Refill.Kind.MINUTES, 1), "soon");
            sun(scene, 0);
            same(day(scene).number(), first + 1, "after 24000 ticks");
            same(day(scene).next(level.getServer()), new Refill(Refill.Kind.MINUTES, 20), "the next one");
            suns(scene, 600, 0);
            same(day(scene).next(level.getServer()).minutes(), 20, "19.5 minutes");
        } finally {
            level.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(true, null);
        }
    }

    private static void savedDay(Scene scene) {
        TradeDay day = day(scene);
        suns(scene, 1234, 1);
        java.util.UUID somebody = new java.util.UUID(1, 2);
        day.reset(somebody);
        CompoundTag saved = Files.throughBytes(day.save(new CompoundTag(), scene.level.registryAccess()));
        TradeDay loaded = (TradeDay) Mods.call(TradeDay.class, "load", saved, scene.level.registryAccess());
        same(loaded.number() + " " + loaded.awake() + " " + Mods.call(loaded, "resets", somebody), day.number() + " " + day.awake() + " " + Mods.call(day, "resets", somebody), "the same day after a restart");
        // The first tick of a server has no tick before it: nothing is counted, whatever the time is.
        Mods.set(day, TradeDay.class, "lastTick", -50);
        double awake = day.awake();
        scene.level.getServer().overworld().setDayTime(24_000L * 200);
        TradeDay.tick(scene.level.getServer());
        same(day.awake(), awake, "awake after the start");
        same(day.number(), loaded.number(), "the day after the start");
    }

    private static void when(Scene scene) {
        ServerLevel level = scene.level.getServer().overworld();
        long start = 24_000L * 120;
        record Case(long time, double awake, Refill.Kind next) {}
        for (Case one : List.of(new Case(100, 100, Refill.Kind.SUNRISE), new Case(6000, 6000, Refill.Kind.SUNRISE), new Case(6000, 0, Refill.Kind.SECOND_SUNRISE), new Case(3000, 0, Refill.Kind.SECOND_SUNRISE), new Case(2000, 0, Refill.Kind.SUNRISE),
            new Case(18_000, 9000, Refill.Kind.SECOND_SUNRISE), new Case(18_000, 10_000, Refill.Kind.SUNRISE))) {
            level.setDayTime(start + one.time);
            Mods.set(day(scene), TradeDay.class, "awake", one.awake);
            same(day(scene).next(level.getServer()).kind(), one.next, "at " + one.time + " after " + one.awake);
        }
    }

    private static void nothing(Scene scene) {
        off(scene);
        Bot bot = scene.customer();
        for (int i = 0; i < 3; i++) scene.trade("trade", bot, TradeReason.OK, line(bot, BUY_BREAD, 1));
        same(bot.offers().get(BUY_BREAD).getUses(), 3, "the stock counts");
        same(villages(scene.level.getServer()).size(), 0, "villages");
        same(TradeDay.current(), 0, "days");
        CompoundTag villager = new CompoundTag(), player = new CompoundTag();
        ((Villager) scene.merchants.getFirst()).addAdditionalSaveData(villager);
        bot.player().addAdditionalSaveData(player);
        check(!villager.contains(Settled.KEY) && !player.contains(Bought.KEY), "nothing is saved without limits");
        TradeDay.tick(scene.level.getServer());
        same(TradeDay.current(), 0, "days");
        check(bot.client.state.refill().isEmpty() && bot.client.state.infos().isEmpty(), "the client hears nothing about limits");
        // The preset turns everything on, single settings win.
        ServerConfig.PRESET.set(Preset.RPG);
        check(com.drehverschluss.tradescope.platform.Services.CONFIG.limitsTrades() && com.drehverschluss.tradescope.platform.Services.CONFIG.steadyPrices() && com.drehverschluss.tradescope.platform.Services.CONFIG.limitsDiscounts(), "rpg");
        ServerConfig.DAILY_LIMIT.set(Extra.OFF);
        check(!com.drehverschluss.tradescope.platform.Services.CONFIG.limitsTrades() && com.drehverschluss.tradescope.platform.Services.CONFIG.steadyPrices(), "only the limit is off");
    }

    // ---------------------------------------------------------------- helpers

    static MerchantOffer bread(int count, int stock) {
        return offer(new ItemCost(Items.EMERALD, 1), null, new ItemStack(Items.BREAD, count), stock, 1);
    }

    static MerchantOffer wheat(int count, int stock) {
        return offer(new ItemCost(Items.WHEAT, count), null, new ItemStack(Items.EMERALD), stock, 1);
    }

    private static Bot rich(Scene scene) {
        Bot bot = scene.bot();
        money(bot);
        return bot;
    }

    private static void money(Bot bot) {
        bot.player().getInventory().clearContent();
        bot.set(9, new ItemStack(Items.EMERALD, 64)).set(10, new ItemStack(Items.EMERALD, 64)).set(11, new ItemStack(Items.EMERALD, 64)).set(12, new ItemStack(Items.WHEAT, 64)).set(13, new ItemStack(Items.WHEAT, 64)).set(14, new ItemStack(Items.WHEAT, 64))
            .set(15, new ItemStack(Items.WHEAT, 64)).set(16, new ItemStack(Items.WHEAT, 64));
        bot.tick();
    }

    static Villager farmer(Scene scene, MerchantOffer... offers) {
        return scene.villager("minecraft:farmer", 1, of(offers));
    }

    static void open(Bot bot, Merchant merchant) {
        if (bot.player().containerMenu != bot.player().inventoryMenu) bot.close();
        check(bot.open((Entity) merchant), "the merchant did not open");
        bot.tick();
    }

    /** What the client shows as left. */
    private static int left(Bot bot, int offer) {
        bot.read();
        MerchantOffer shown = bot.client.state.offers().get(offer);
        int left = shown.getMaxUses() - shown.getUses();
        Limit limit = bot.client.state.infos().get(offer).limit().orElseThrow();
        if (Deals.matching(shown) < 0) same(left, limit.left(), "stock and limit in the window");
        return limit.left();
    }

    private static void buy(Scene scene, Bot bot, int offer, int bundles) {
        while (bundles > 0) {
            money(bot);
            int now = Math.min(bundles, 8);
            scene.trade("buy " + now, bot, TradeReason.OK, line(bot, offer, now));
            bundles -= now;
        }
    }

    static int home(Villager villager) {
        Settled.Home home = ((Settled) villager).tradescope$home();
        return home == null ? 0 : home.village();
    }

    static Villager place(Scene scene, Villager villager, int x) {
        villager.setPos(scene.origin.getX() + x + 0.5, scene.origin.getY(), scene.origin.getZ() + 2.5);
        return villager;
    }

    /** The villager comes to the player: only the place where it is looked at matters. */
    private static int village(Villager villager, boolean trading) {
        return (int) Mods.call(Villages.class, "of", villager, trading);
    }

    // ---------------------------------------------------------------- B: villages

    private static void villages(Scene scene) {
        Map<Integer, Village> all = villages(scene.level.getServer());
        Bot bot = rich(scene);
        Villager first = farmer(scene, bread(6, 16)), second = farmer(scene, bread(6, 16));
        open(bot, first);
        same(all.size() + " " + home(first), "0 0", "looking founds no village");
        buy(scene, bot, 0, 1);
        same(all.size(), 1, "villages after the first trade");
        Village village = all.values().iterator().next();
        same(village.middle(), first.blockPosition(), "its middle");
        same(home(first), village.id(), "the first villager knows it");
        open(bot, second);
        same(left(bot, 0), 63, "the second one counts for the same village");
        same(home(second), 0, "but it only remembers that once somebody trades with it");
        buy(scene, bot, 0, 1);
        same(home(second), village.id(), "now it does");
        // The edge, and two villages that overlap.
        Villager far = farmer(scene, bread(6, 16));
        same(village(place(scene, far, 128), false), village.id(), "128 blocks away");
        same(village(place(scene, far, 129), false), 0, "129 blocks away");
        int other = village(place(scene, far, 200), true);
        check(other != village.id() && all.size() == 2, "a second village");
        Villager between = farmer(scene, bread(6, 16));
        same(village(place(scene, between, 90), false), village.id(), "the nearest one at 90");
        same(village(place(scene, between, 110), false), other, "the nearest one at 110");
        between.setPos(between.getX(), between.getY() + 250, between.getZ());
        same(village(between, false), other, "building higher is no other village");
        // Another dimension.
        ServerLevel nether = scene.level.getServer().getLevel(Level.NETHER);
        if (nether != null) check(Villages.of(scene.level.getServer()).at(nether, first.blockPosition()) == null, "every dimension has its own");
        ServerConfig.VILLAGE_RADIUS.set(64);
        try {
            check(Villages.of(scene.level.getServer()).at(scene.level, first.blockPosition().offset(65, 0, 0)) == null, "the setting counts");
        } finally {
            ServerConfig.VILLAGE_RADIUS.set(128);
        }
        far.discard();
        between.discard();
    }

    private static void moved(Scene scene) {
        Bot bot = rich(scene);
        Villager villager = farmer(scene, bread(6, 2));
        open(bot, villager);
        buy(scene, bot, 0, 8);
        same(left(bot, 0), 0, "all of it");
        bot.close();
        int home = home(villager);
        // Carried away and brought back: the game saves and loads it like this.
        CompoundTag data = villager.saveWithoutId(new CompoundTag());
        Villager carried = EntityType.VILLAGER.create(scene.level);
        carried.load(Files.throughBytes(data));
        same(home(carried), home, "saved with the villager");
        same(village(place(scene, carried, 200), true), home, "the same day it stays with its village, 200 blocks away");
        same(villages(scene.level.getServer()).size(), 1, "no new village");
        sunrise(scene);
        Villages.look(carried);
        same(home(carried), 0, "the next day it belongs to nobody there");
        int other = village(carried, true);
        check(other != home && other > 0, "and founds a new village with the first trade");
        same(village(place(scene, carried, 0), true), other, "back again on the same day: still the new one");
        sunrise(scene);
        Villages.look(carried);
        same(home(carried), home, "the day after it is at home again");
        // One that has never moved is only written down again.
        Villages.look(villager);
        same(home(villager), home, "never moved");
        carried.discard();
    }

    private static void zombie(Scene scene) {
        Bot bot = rich(scene);
        Villager villager = farmer(scene, bread(6, 2));
        open(bot, villager);
        buy(scene, bot, 0, 8);
        bot.close();
        int home = home(villager);
        ZombieVillager zombie = EntityType.ZOMBIE_VILLAGER.create(scene.level);
        zombie.setVillagerData(villager.getVillagerData());
        zombie.setTradeOffers(villager.getOffers().copy());
        zombie.setPos(villager.position());
        EventHooks.onLivingConvert(villager, zombie);
        scene.removeMerchants();
        CompoundTag saved = Files.throughBytes(zombie.saveWithoutId(new CompoundTag()));
        ZombieVillager loaded = EntityType.ZOMBIE_VILLAGER.create(scene.level);
        loaded.load(saved);
        Mods.call(loaded, "finishConversion", scene.level);
        Villager cured = scene.level.getEntitiesOfClass(Villager.class, loaded.getBoundingBox().inflate(2)).getFirst();
        scene.merchants.add(cured);
        same(home(cured), home, "the village after it was healed");
        open(bot, cured);
        same(left(bot, 0), 0, "and nothing is left there");
        scene.trade("more", bot, TradeReason.SOLD_OUT, line(bot, 0, 1));
    }

    private static void savedVillages(Scene scene) {
        Bot bot = rich(scene);
        open(bot, farmer(scene, bread(6, 2)));
        buy(scene, bot, 0, 1);
        Villages all = Villages.of(scene.level.getServer());
        CompoundTag saved = Files.throughBytes(all.save(new CompoundTag(), scene.level.registryAccess()));
        Villages loaded = (Villages) Mods.call(Villages.class, "load", saved, scene.level.registryAccess());
        same(List.copyOf(loaded.all()), List.copyOf(all.all()), "villages after a restart");
        same(Mods.get(loaded, "last"), Mods.get(all, "last"), "the next number");
    }

    /** A villager at a stall is one like every other one. */
    private static void stall(Scene scene) {
        BlockPos place = scene.origin.offset(0, 0, 6);
        try {
            Bot bot = rich(scene);
            Villager outside = farmer(scene, bread(6, 2)), inside = farmer(scene, bread(6, 2));
            open(bot, outside);
            buy(scene, bot, 0, 5);
            bot.close();
            StallEntity stall = Stalls.place(scene.level, place, Direction.NORTH, StallData.NEW.withOwner(bot.player().getGameProfile()));
            CompoundTag data = inside.saveWithoutId(new CompoundTag());
            Mods.call(stall, "employ", Mods.create("com.drehverschluss.tradescope.stall.StallWorker", stall, data, StallData.MARKET, false));
            scene.merchants.remove(inside);
            inside.discard();
            scene.merchants.add(stall.worker().villager());
            bot.openStall(stall);
            same(left(bot, 0), 3, "left at the stall");
            buy(scene, bot, 0, 3);
            scene.trade("more", bot, TradeReason.SOLD_OUT, line(bot, 0, 1));
            int home = home(outside);
            same(home(stall.worker().villager()), home, "the village of the one at the stall");
            bot.close();
            // It leaves, and what it knows comes along.
            Mods.set(stall, StallEntity.class, "movedAt", Long.MIN_VALUE / 2);
            bot.openStall(stall);
            Villager out = stall.worker().villager();
            bot.stall(Action.KEEP, 0, -1, 0);
            var answer = bot.stall(Action.DISMISS, 0, -1, 0);
            // Not looked for in the world: beside the stall another chunk can begin that is only just loaded, and the game shows who stands there some ticks later.
            check(answer == null && stall.worker() == null && !out.isRemoved(), "dismissed: " + answer);
            same(home(out), home, "after it was dismissed");
            out.discard();
            scene.merchants.removeLast();
        } finally {
            StallTests.sweep(scene.level, place);
        }
    }

    private static void carried(Scene scene) {
        Bot bot = rich(scene);
        Villager villager = farmer(scene, bread(6, 2));
        open(bot, villager);
        buy(scene, bot, 0, 8);
        bot.close();
        int home = home(villager);
        var block = Mods.traderBlock(scene, scene.origin.offset(0, 0, 3), villager);
        try {
            Villager inside = Mods.inside(block);
            same(home(inside), home, "in the item and in the block");
            Mods.open(block, bot);
            bot.tick();
            same(left(bot, 0), 0, "nothing is left there either");
            scene.trade("more", bot, TradeReason.SOLD_OUT, line(bot, 0, 1));
            sunrise(scene);
            same(left(bot, 0), 8, "a new day");
            scene.trade("one", bot, TradeReason.OK, line(bot, 0, 1));
            bot.close();
        } finally {
            scene.merchants.clear();
            scene.level.setBlock(block.getBlockPos(), net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 2);
        }
    }

    // ---------------------------------------------------------------- C: the limit

    private static void amounts(Scene scene) {
        Bot bot = rich(scene);
        open(bot, farmer(scene, bread(6, 12), wheat(20, 2), offer(Items.COBBLESTONE, 10, new ItemStack(Items.CLAY_BALL, 5)), offer(Items.EMERALD, 9, new ItemStack(Items.EMERALD_BLOCK))));
        same(left(bot, 0) + " " + left(bot, 1) + " " + left(bot, 2) + " " + left(bot, 3), "48 2 64 64", "buying and swapping 4 times the stock, selling once");
        buy(scene, bot, 0, 40);
        money(bot);
        scene.trade("too many", bot, TradeReason.NOT_ENOUGH_STOCK, line(bot, 0, 9));
        buy(scene, bot, 0, 8);
        same(left(bot, 0), 0, "nothing left");
        money(bot);
        scene.trade("one more", bot, TradeReason.SOLD_OUT, line(bot, 0, 1));
        scene.trade("selling still works", bot, TradeReason.OK, line(bot, 1, 2, use(bot, 12, 40)));
        scene.trade("now it does not", bot, TradeReason.SOLD_OUT, line(bot, 1, 1, use(bot, 13, 20)));
        sunrise(scene);
        same(left(bot, 0) + " " + left(bot, 1), "48 2", "a new day in the open window");
        buy(scene, bot, 0, 1);
        ServerConfig.BUY_PER_DAY.set(0.5);
        ServerConfig.SELL_PER_DAY.set(0.1);
        bot.close();
        open(bot, scene.merchants.getFirst());
        same(left(bot, 0) + " " + left(bot, 1), "5 1", "other factors, never less than one");
    }

    private static void players(Scene scene) {
        Bot one = rich(scene), two = rich(scene);
        Villager villager = farmer(scene, bread(6, 2));
        open(one, villager);
        buy(scene, one, 0, 8);
        one.close();
        open(two, villager);
        same(left(two, 0), 8, "the second player has everything");
        buy(scene, two, 0, 8);
        scene.trade("more", two, TradeReason.SOLD_OUT, line(two, 0, 1));
    }

    private static void farmers(Scene scene) {
        Bot bot = rich(scene);
        Villager large = farmer(scene, bread(6, 2)), small = farmer(scene, bread(4, 5)); // 48 and 80 pieces a day
        open(bot, large);
        buy(scene, bot, 0, 3); // 18 pieces
        same(left(bot, 0), 5, "large bundles");
        open(bot, small);
        same(left(bot, 0), 15, "80 - 18 = 62 pieces in bundles of 4");
        buy(scene, bot, 0, 8); // 50 pieces
        open(bot, large);
        same(left(bot, 0), 0, "50 are more than 48");
        open(bot, small);
        same(left(bot, 0), 7, "30 pieces are left here");
        Villager butcher = scene.villager("minecraft:butcher", 1, of(bread(6, 2)));
        open(bot, butcher);
        same(left(bot, 0), 8, "another profession has its own");
    }

    /** Two offers about the same goods share what is left, also within one trade. */
    private static void twice(Scene scene) {
        Bot bot = rich(scene);
        open(bot, farmer(scene, bread(6, 2), offer(new ItemCost(Items.EMERALD, 3), new ItemCost(Items.WHEAT), new ItemStack(Items.BREAD, 6), 2, 1), wheat(20, 16)));
        same(bot.client.state.infos().get(0).limit().orElseThrow().pool() == bot.client.state.infos().get(1).limit().orElseThrow().pool(), true, "one pool");
        scene.trade("5 and 4 of 8", bot, TradeReason.NOT_ENOUGH_STOCK, line(bot, 0, 5), line(bot, 1, 4, use(bot, 12, 4)));
        scene.trade("5 and 3 of 8", bot, TradeReason.OK, line(bot, 0, 5), line(bot, 1, 3, use(bot, 12, 3)));
        same(left(bot, 0) + " " + left(bot, 1), "0 0", "both are used up");
        same(left(bot, 2), 16, "the wheat is not");
    }

    private static ItemStack book(Scene scene, String enchantment, int level) {
        var all = scene.level.registryAccess().lookupOrThrow(net.minecraft.core.registries.Registries.ENCHANTMENT);
        return net.minecraft.world.item.EnchantedBookItem.createForEnchantment(new net.minecraft.world.item.enchantment.EnchantmentInstance(all.getOrThrow(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ENCHANTMENT, ResourceLocation.parse(enchantment))), level));
    }

    private static void different(Scene scene) {
        Bot bot = rich(scene);
        MerchantOffer mending = offer(new ItemCost(Items.EMERALD, 1), new ItemCost(Items.WHEAT), book(scene, "mending", 1), 1, 1), again = offer(new ItemCost(Items.EMERALD, 5), null, book(scene, "mending", 1), 1, 1),
            sharp = offer(new ItemCost(Items.EMERALD, 1), null, book(scene, "sharpness", 3), 1, 1), sharper = offer(new ItemCost(Items.EMERALD, 1), null, book(scene, "sharpness", 4), 1, 1);
        open(bot, farmer(scene, mending, again, sharp, sharper, bread(6, 1), offer(Items.BREAD, 6, new ItemStack(Items.EMERALD))));
        scene.trade("a book", bot, TradeReason.OK, line(bot, 0, 1, use(bot, 12, 1)));
        same(left(bot, 0) + " " + left(bot, 1) + " " + left(bot, 2) + " " + left(bot, 3), "3 3 4 4", "the price does not matter, the enchantment does");
        scene.trade("bread", bot, TradeReason.OK, line(bot, 4, 1));
        same(left(bot, 4) + " " + left(bot, 5), "3 16", "buying and selling are different things");
        // The same key for the same goods, whatever order their data was put together in.
        ItemStack a = new ItemStack(Items.STICK), b = new ItemStack(Items.STICK);
        a.set(net.minecraft.core.component.DataComponents.REPAIR_COST, 3);
        a.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME, net.minecraft.network.chat.Component.literal("x"));
        b.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME, net.minecraft.network.chat.Component.literal("x"));
        b.set(net.minecraft.core.component.DataComponents.REPAIR_COST, 3);
        Class<?> goods = Mods.type("com.drehverschluss.tradescope.limit.Goods");
        same(Mods.call(goods, "of", offer(Items.EMERALD, 1, a), scene.level.registryAccess()), Mods.call(goods, "of", offer(Items.EMERALD, 2, b), scene.level.registryAccess()), "the same goods");
    }

    private static final String FILE = """
        { "trader": "minecraft:farmer", "levels": { "1": { "sells": [ { "id": "bread", "item": "minecraft:bread", "count": 6, "price": %s, "limit": 2 %s } ], "buys": [ { "id": "wheat", "item": "minecraft:wheat", "count": 20, "price": 1, "limit": 3 } ] } } }""";

    private static void file(Scene scene) {
        Bot bot = rich(scene);
        Files.use(scene, "farmer", FILE.formatted(1, ", \"per_day\": 5"));
        same(TraderFiles.apply(scene.level.getServer()).problems().size(), 0, "problems of the file");
        Villager villager = scene.villager("minecraft:farmer", 1, null);
        open(bot, villager);
        same(left(bot, 0) + " " + left(bot, 1), "5 3", "per_day has no factor");
        buy(scene, bot, 0, 3);
        var request = bot.request(List.of(line(bot, 0, 1)));
        Files.use(scene, "farmer", FILE.formatted(4, ", \"per_day\": 7")); // while the window is open
        same(left(bot, 0), 4, "another number at once, and the new price does not start again");
        money(bot);
        scene.expect("with the old price", bot, request, TradeReason.OFFERS_CHANGED);
        scene.trade("with the new one", bot, TradeReason.OK, line(bot, 0, 1));
        Files.use(scene, "farmer", FILE.formatted(4, ""));
        same(left(bot, 0), 4, "without it 4 times the stock, 4 were traded");
        for (String wrong : new String[] {"0", "-3", "1.5", "\"many\""}) {
            check(!Files.use(scene, "farmer", FILE.formatted(4, ", \"per_day\": " + wrong)).problems().isEmpty(), "per_day " + wrong + " is reported");
        }
        Files.use(scene);
    }

    private static void visitors(Scene scene) {
        Bot one = rich(scene), two = rich(scene);
        for (String type : new String[] {"minecraft:wandering_trader", "goblintraders:goblin_trader"}) {
            Mob mob = scene.mob(type);
            if (mob == null) continue;
            Merchant merchant = (Merchant) mob;
            merchant.getOffers().clear();
            merchant.getOffers().add(bread(6, 3));
            merchant.getOffers().add(wheat(20, 2));
            open(one, merchant);
            same(left(one, 0) + " " + left(one, 1), "3 2", type + ": the stock, without a factor");
            same(one.client.state.refill().orElseThrow(), Refill.NEVER, "it never restocks");
            buy(scene, one, 0, 3);
            sunrise(scene);
            sunrise(scene);
            same(left(one, 0), 0, type + ": also two days later");
            money(one);
            scene.trade("more", one, TradeReason.SOLD_OUT, line(one, 0, 1));
            one.close();
            open(two, merchant);
            same(left(two, 0), 3, type + ": the other player has an own amount");
            two.close();
            // Another one of the same kind is somebody else.
            scene.removeMerchants();
        }
        same(villages(scene.level.getServer()).size(), 0, "they have no village");
        // Only so many of them are remembered.
        for (int i = 0; i < 200; i++) Mods.call(bought(one), "add", true, "visitor" + i, "b|minecraft:bread", 5L);
        same(bought(one).all(true).size(), 50, "visitors");
        check(bought(one).all(true).containsKey("visitor199") && !bought(one).all(true).containsKey("visitor149"), "the oldest are forgotten");
    }

    private static void conditions(Scene scene) {
        Bot bot = rich(scene);
        String file = """
            { "trader": "minecraft:farmer", "levels": { "1": { "buys": [ { "match": "#minecraft:swords", "with": { "enchantments": "none" }, "price": %s, "limit": 3 } ] } } }""";
        Files.use(scene, "farmer", file.formatted(5));
        open(bot, scene.villager("minecraft:farmer", 1, null));
        same(left(bot, 0), 3, "selling once the stock");
        for (int slot = 20; slot < 24; slot++) bot.set(slot, new ItemStack(slot % 2 == 0 ? Items.IRON_SWORD : Items.GOLDEN_SWORD));
        bot.tick();
        scene.trade("two swords", bot, TradeReason.OK, line(bot, 0, 2, use(bot, 20, 1), use(bot, 21, 1)));
        same(left(bot, 0) + " " + bot.client.state.infos().get(0).wanted().orElseThrow().left(), "1 1", "one is left");
        Files.use(scene, "farmer", file.formatted(6));
        same(left(bot, 0), 1, "another price does not start again");
        scene.trade("two more", bot, TradeReason.NOT_ENOUGH_STOCK, line(bot, 0, 2, use(bot, 22, 1), use(bot, 23, 1)));
        scene.trade("one", bot, TradeReason.OK, line(bot, 0, 1, use(bot, 22, 1)));
        scene.trade("no more", bot, TradeReason.SOLD_OUT, line(bot, 0, 1, use(bot, 23, 1)));
        // In the eyes of the game it stays used up, whatever is limited.
        check(bot.client.vanilla.getFirst().isOutOfStock(), "the window of the game");
        Files.use(scene);
    }

    // ---------------------------------------------------------------- D: the stock of the merchant, and the window of the game

    static int count(Bot bot, net.minecraft.world.item.Item item) {
        return bot.player().getInventory().countItem(item);
    }

    /** Clicks like a player with the window of the game: choose the offer, then take the result with Shift again and again. */
    static void inGame(Scene scene, Bot bot, int offer, int times) {
        scene.vanillaStep("choose", () -> bot.selectOffer(offer));
        for (int i = 0; i < times; i++) scene.vanillaStep("take", () -> bot.click(2, 0, ClickType.QUICK_MOVE));
    }

    private static void vanillaWindow(Scene scene) {
        Bot bot = rich(scene);
        Villager villager = farmer(scene, bread(6, 2), wheat(20, 2), offer(new ItemCost(Items.EMERALD, 2), null, new ItemStack(Items.BREAD, 3), 4, 1));
        open(bot, villager);
        money(bot);
        inGame(scene, bot, 0, 5); // everything in one go, and then again
        same(count(bot, Items.BREAD), 48, "8 times 6 pieces and nothing more");
        inGame(scene, bot, 2, 3);
        same(count(bot, Items.BREAD), 48, "the other offer about bread is used up as well");
        same(villager.getOffers().get(0).getUses(), 0, "the stock of the merchant is full");
        inGame(scene, bot, 1, 4);
        same(count(bot, Items.WHEAT) + bot.player().containerMenu.getSlot(0).getItem().getCount(), 5 * 64 - 40, "2 times 20 pieces of wheat");
        scene.vanillaStep("close", bot::close);
        open(bot, villager);
        same(bot.client.vanilla.stream().map(MerchantOffer::isOutOfStock).toList(), List.of(true, true, true), "used up in the window of the game");
        check(bot.client.vanilla.get(0).getResult().get(net.minecraft.core.component.DataComponents.LORE).lines().getFirst().toString().contains("tradescope.limit."), "with the reason");
        check(villager.getOffers().get(0).getResult().getComponentsPatch().isEmpty(), "the merchant itself has the usual goods");
        // Our window knows about it, and the other way round.
        same(left(bot, 0) + " " + left(bot, 1) + " " + left(bot, 2), "0 0 0", "in our window");
        sunrise(scene);
        same(bot.client.vanilla.stream().map(MerchantOffer::isOutOfStock).toList(), List.of(false, false, false), "a new day in the open window of the game");
        money(bot);
        scene.trade("7 in our window", bot, TradeReason.OK, line(bot, 0, 7));
        same(bot.client.vanilla.get(0).getMaxUses(), 8, "what the game was told before");
        money(bot);
        inGame(scene, bot, 0, 3);
        same(count(bot, Items.BREAD), 6, "one was left");
        // Clicks in the same tick, and the result that lies there already when the last one is gone.
        sunrise(scene);
        money(bot);
        scene.trade("7 of 8", bot, TradeReason.OK, line(bot, 0, 7));
        money(bot);
        scene.vanillaStep("everything at once", () -> {
            bot.selectOffer(0);
            for (int i = 0; i < 10; i++) bot.click(2, 0, ClickType.PICKUP);
            bot.click(2, 0, ClickType.QUICK_MOVE);
        });
        same(count(bot, Items.BREAD) + bot.player().containerMenu.getCarried().getCount(), 6, "one bundle");
        scene.vanillaStep("our window after the clicks", () -> bot.click(-999, 0, ClickType.PICKUP));
    }

    private static void stock(Scene scene) {
        Bot bot = rich(scene);
        MerchantOffer bread = bread(6, 3);
        Villager villager = farmer(scene, bread);
        while (bread.getUses() < 3) bread.increaseUses(); // sold out before there were limits
        for (int i = 0; i < 5; i++) bread.updateDemand();
        check(bread.getDemand() > 0, "there is a demand");
        open(bot, villager);
        same(left(bot, 0), 12, "the stock does not matter");
        int[] events = new int[1];
        TestMod.onTrade = event -> { events[0]++; check(event.getMerchantOffer() == bread, "the event is about the offer of the merchant"); };
        int statistic = bot.player().getStats().getValue(net.minecraft.stats.Stats.CUSTOM.get(net.minecraft.stats.Stats.TRADED_WITH_VILLAGER)), experience = villager.getVillagerXp();
        buy(scene, bot, 0, 12);
        same(events[0], 12, "events for 12 trades");
        same(bot.player().getStats().getValue(net.minecraft.stats.Stats.CUSTOM.get(net.minecraft.stats.Stats.TRADED_WITH_VILLAGER)) - statistic, 12, "in the statistics");
        same(villager.getVillagerXp() - experience, 12, "experience");
        same(bread.getUses(), 0, "the stock is full");
        // A trade of another mod that fails still counts.
        sunrise(scene);
        TestMod.onTrade = event -> { throw new IllegalStateException("another mod"); };
        money(bot);
        scene.trade("another mod fails", bot, TradeReason.OK, line(bot, 0, 3));
        same(left(bot, 0) + " " + bread.getUses(), "9 0", "counted all the same");
    }

    private static void reconnect(Scene scene) {
        Bot bot = rich(scene);
        Villager villager = farmer(scene, bread(6, 2));
        open(bot, villager);
        buy(scene, bot, 0, 5);
        CompoundTag file = Files.throughBytes(bot.player().saveWithoutId(new CompoundTag()));
        same(file.getCompound(Bought.KEY).getCompound("today").getCompound(home(villager) + "/minecraft:farmer").getLong("b|minecraft:bread"), 30L, "in the same file as the items");
        bot.disconnect();
        bot.join();
        open(bot, villager);
        same(left(bot, 0), 3, "after joining again");
        bot.die();
        bot.respawn();
        bot.tick();
        open(bot, villager);
        same(left(bot, 0), 3, "after dying");
        // Whatever belongs to an older day is gone from the file.
        sunrise(scene);
        CompoundTag later = new CompoundTag();
        bot.player().addAdditionalSaveData(later);
        check(!later.contains(Bought.KEY), "nothing from yesterday is saved");
        // After a crash the world can be a day behind the player: then the player has nothing twice.
        same(left(bot, 0), 8, "a new day");
        buy(scene, bot, 0, 2);
        TradeDay day = day(scene);
        Mods.set(day, TradeDay.class, "number", day.number() - 1);
        TradeDay.tick(scene.level.getServer());
        open(bot, villager);
        same(left(bot, 0), 6, "the day before");
        Mods.set(day, TradeDay.class, "number", day.number() - 5);
        TradeDay.tick(scene.level.getServer());
        open(bot, villager);
        same(left(bot, 0), 8, "a world that knows nothing about it");
    }

    /** The server dies some time after the player was saved: what was traded since then is gone, and the limit knows the same as the inventory. */
    private static boolean isNewer(java.nio.file.Path file, byte[] than) {
        try {
            return !java.util.Arrays.equals(java.nio.file.Files.readAllBytes(file), than);
        } catch (IOException e) { // it is being replaced at this very moment
            return false;
        }
    }

    private static void crash(Scene scene) {
        Bot bot = rich(scene);
        Villager villager = farmer(scene, bread(6, 2));
        open(bot, villager);
        scene.trade("3 trades", bot, TradeReason.OK, line(bot, 0, 3));
        bot.close();
        java.nio.file.Path file = scene.level.getServer().getWorldPath(net.minecraft.world.level.storage.LevelResource.PLAYER_DATA_DIR).resolve(bot.player().getUUID() + ".dat");
        try {
            Mods.call(Mods.type("com.drehverschluss.tradescope.stall.PlayerFile"), "save", bot.player()); // waits for mods that write later
            byte[] saved = java.nio.file.Files.readAllBytes(file);
            open(bot, villager);
            scene.trade("2 more", bot, TradeReason.OK, line(bot, 0, 2));
            bot.close();
            bot.disconnect();
            for (int i = 0; i < 1000 && !isNewer(file, saved); i++) Thread.sleep(2);
            java.nio.file.Files.write(file, saved);
        } catch (IOException | InterruptedException e) {
            throw new IllegalStateException(e);
        }
        // The villager is older than that as well: it was saved before anybody traded.
        ((Settled) villager).tradescope$home(null);
        bot.join();
        same(count(bot, Items.BREAD), 18, "bread of 3 trades");
        open(bot, villager);
        same(left(bot, 0), 5, "and 3 trades of 8 are used");
    }

    private static void around(Scene scene) {
        Bot bot = rich(scene);
        open(bot, farmer(scene, bread(6, 2)));
        buy(scene, bot, 0, 8);
        ServerLevel level = scene.level.getServer().overworld();
        level.setDayTime(24_000L * 60 + 23_998);
        Mods.set(day(scene), TradeDay.class, "awake", 12_000.0);
        sun(scene, 1);
        money(bot);
        scene.trade("in the last tick", bot, TradeReason.SOLD_OUT, line(bot, 0, 1));
        var request = bot.request(List.of(line(bot, 0, 3)));
        sun(scene, 1);
        scene.day.sunrise();
        scene.expect("sent before sunrise, arrived after it", bot, request, TradeReason.OK);
        same(left(bot, 0), 5, "left of the new day");
        scene.expect("the same request again", bot, request, TradeReason.OUTDATED);
    }

    private static void profession(Scene scene) {
        Bot bot = rich(scene);
        Villager villager = farmer(scene, bread(6, 2));
        open(bot, villager);
        buy(scene, bot, 0, 8);
        bot.close();
        for (String job : new String[] {"butcher", "farmer"}) {
            villager.setVillagerData(villager.getVillagerData().setProfession(BuiltInRegistries.VILLAGER_PROFESSION.get(ResourceLocation.withDefaultNamespace(job))));
            villager.setOffers(of(bread(6, 2)));
            open(bot, villager);
            same(left(bot, 0), job.equals("farmer") ? 0 : 8, "as a " + job);
            bot.close();
        }
    }

    /** Back to the way of the game: like freshly restocked, and what was written down does no harm. */
    private static void back(Scene scene) {
        Bot bot = rich(scene);
        MerchantOffer bread = bread(6, 3);
        Villager villager = farmer(scene, bread);
        open(bot, villager);
        buy(scene, bot, 0, 12);
        bot.close();
        CompoundTag saved = Files.throughBytes(villager.saveWithoutId(new CompoundTag()));
        off(scene);
        Villager loaded = EntityType.VILLAGER.create(scene.level);
        loaded.load(saved);
        same(loaded.getOffers().getFirst().getUses() + "/" + loaded.getOffers().getFirst().getMaxUses(), "0/3", "full stock");
        open(bot, villager);
        money(bot);
        scene.trade("all three", bot, TradeReason.OK, line(bot, 0, 3));
        scene.trade("sold out like in the game", bot, TradeReason.SOLD_OUT, line(bot, 0, 1));
        villager.restock();
        check(bread.getDemand() >= 0 && bread.getUses() == 0, "it restocks again");
    }

    // ---------------------------------------------------------------- G: commands

    static int run(Scene scene, Bot bot, String command) {
        bot.client.chat.clear();
        bot.client.messages.clear();
        if (command.contains(" reset ")) scene.day.clear();
        int[] result = {-1};
        scene.level.getServer().getCommands().performPrefixedCommand(bot.player().createCommandSourceStack().withPermission(4).withCallback((ok, value) -> result[0] = ok ? value : -1), command);
        bot.read();
        return result[0];
    }

    private static void commands(Scene scene) {
        MinecraftServer server = scene.level.getServer();
        Bot bot = rich(scene);
        // The server for tests knows no names, a real one remembers everybody who was there.
        net.minecraft.server.Services before = (net.minecraft.server.Services) Mods.get(server, "services");
        var names = new net.minecraft.server.players.GameProfileCache((wanted, answer) -> {}, new java.io.File("usercache_test.json"));
        names.add(bot.player().getGameProfile());
        Mods.set(server, MinecraftServer.class, "services", new net.minecraft.server.Services(before.sessionService(), before.servicesKeySet(), before.profileRepository(), names));
        try {
            commands(scene, bot);
        } finally {
            Mods.set(server, MinecraftServer.class, "services", before);
        }
    }

    private static void commands(Scene scene, Bot bot) {
        same(run(scene, bot, "tradescope village"), 0, "no village yet");
        Villager villager = farmer(scene, bread(6, 2), wheat(20, 1));
        scene.villager("minecraft:butcher", 1, of(bread(1, 1)));
        open(bot, villager);
        buy(scene, bot, 0, 8);
        AwayTests.around(scene.level, villager.blockPosition()); // the command looks for them in the world
        same(run(scene, bot, "tradescope village"), 2, "merchants of the village");
        check(bot.client.messages.stream().anyMatch(line -> line.toString().contains("villager.butcher")), "the professions: " + bot.client.messages);
        same(run(scene, bot, "tradescope limits show " + bot.player().getScoreboardName()), 1, "one kind of goods " + bot.client.messages);
        check(bot.client.messages.stream().anyMatch(line -> line.toString().contains("48") && line.toString().contains("bread")), "48 pieces of bread: " + bot.client.messages);
        same(run(scene, bot, "tradescope limits reset " + bot.player().getScoreboardName()), 1, "one player");
        same(left(bot, 0), 8, "everything is back, in the open window");
        buy(scene, bot, 0, 2);
        same(run(scene, bot, "tradescope limits reset all"), 1, "everybody");
        same(left(bot, 0), 8, "everything is back again");
        buy(scene, bot, 0, 3);
        same(left(bot, 0), 5, "and counts from there");
        var parsed = scene.level.getServer().getCommands().getDispatcher().parse("tradescope limits reset ", bot.player().createCommandSourceStack().withPermission(4));
        String offered = scene.level.getServer().getCommands().getDispatcher().getCompletionSuggestions(parsed).join().getList().toString();
        check(offered.contains("all") && offered.contains(bot.player().getScoreboardName()), "suggestions: " + offered);
        for (String command : new String[] {"limits show Bot1", "limits reset all", "village"}) {
            var player = scene.level.getServer().getCommands().getDispatcher().parse("tradescope " + command, bot.player().createCommandSourceStack().withPermission(0));
            check(player.getReader().canRead(), "only for operators: " + command);
        }
        // Somebody who is not here any more: from the file, and everything back at the next visit.
        String name = bot.player().getScoreboardName();
        bot.disconnect();
        Bot admin = scene.bot();
        same(run(scene, admin, "tradescope limits show " + name), 1, "a player who is offline");
        same(run(scene, admin, "tradescope limits reset " + name) + " " + run(scene, admin, "tradescope limits show " + name), "1 0", "reset while offline");
        bot.join();
        open(bot, villager);
        same(left(bot, 0), 8, "at the next visit");
        off(scene);
        same(run(scene, bot, "tradescope limits show " + bot.player().getScoreboardName()) + " " + run(scene, bot, "tradescope village"), "-1 -1", "without limits");
    }

    private static void size(Scene scene) {
        Bought bought = new Bought();
        Mods.set(bought, Bought.class, "day", TradeDay.current());
        var items = BuiltInRegistries.ITEM.stream().toList();
        for (int i = 0; i < 50; i++) Mods.call(bought, "add", false, 1 + i / 10 + "/minecraft:" + List.of("farmer", "librarian", "cleric", "mason", "armorer").get(i / 10), "b|" + BuiltInRegistries.ITEM.getKey(items.get(100 + i * 7)) + (i % 5 == 0 ? "|0123456789abcdef" : ""), 48L + i);
        CompoundTag tag = bought.save();
        try {
            ByteArrayOutputStream plain = new ByteArrayOutputStream(), packed = new ByteArrayOutputStream();
            NbtIo.write(tag, new java.io.DataOutputStream(plain));
            NbtIo.writeCompressed(tag, packed);
            TestMod.LOG.info("[INFO] one player with 50 goods: {} bytes, {} in the file; 100 players: {} KB, {} KB", plain.size(), packed.size(), plain.size() * 100 / 1024, packed.size() * 100 / 1024);
            check(plain.size() < 4000, "too large: " + plain.size());
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        Bought loaded = new Bought();
        loaded.load(Files.throughBytes(tag));
        same(loaded.all(false), bought.all(false), "the same after loading");
    }

    private static void roll(Scene scene) {
        Bot bot = rich(scene);
        MerchantOffer free = offer(new ItemCost(Items.EMERALD, 1), null, new ItemStack(Items.BREAD, 6), 2, 0); // gives no experience
        Villager villager = farmer(scene, free);
        open(bot, villager);
        same(bot.client.state.reroll(), TradeReason.OK, "before the first trade");
        buy(scene, bot, 0, 1);
        same(bot.client.state.reroll(), TradeReason.REROLL_OFFER_USED, "after it, although the stock is full");
        same(bot.reroll(), TradeReason.REROLL_OFFER_USED, "and the server says the same");
    }

    // ---------------------------------------------------------------- E: discounts

    private static int price(MerchantOffer offer, int special) {
        offer.setSpecialPriceDiff(special);
        int price = offer.getCostA().getCount();
        check(offer.satisfiedBy(offer.getBaseCostA().copyWithCount(price), offer.getCostB()), "the price is enough");
        check(price == 1 || !offer.satisfiedBy(offer.getBaseCostA().copyWithCount(price - 1), offer.getCostB()), "one less is not");
        offer.setSpecialPriceDiff(0);
        return price;
    }

    private static void numbers(Scene scene) {
        for (int base = 1; base <= 64; base++) for (int special = -70; special <= 10; special++) {
            int free = Math.clamp(base + special, 1, 64);
            same(price(offer(Items.EMERALD, base, new ItemStack(Items.CAKE)), special), Math.max(free, (base + 1) / 2), "buying for " + base + " " + special);
            same(price(offer(Items.WHEAT, base, new ItemStack(Items.EMERALD)), special), Math.max(free, (int) Math.ceil(base / 1.5)), "selling " + base + " " + special);
            same(price(offer(Items.WHEAT, base, new ItemStack(Items.CLAY_BALL)), special), Math.max(free, (base + 1) / 2), "swapping " + base + " " + special);
        }
        same(price(wheat(20, 1), -19), 14, "the example: 20 pieces");
        same(price(offer(Items.EMERALD, 9, new ItemStack(Items.EMERALD_BLOCK)), -8), 5, "money for money is a purchase");
        ServerConfig.MOST_DISCOUNT.set(100);
        ServerConfig.MOST_BONUS.set(0);
        PriceRules.update();
        same(price(bread(1, 1), 0) + " " + price(offer(Items.EMERALD, 30, new ItemStack(Items.CAKE)), -40) + " " + price(wheat(20, 1), -5), "1 1 20", "no limit for one, no bonus at all for the other");
        ServerConfig.DISCOUNT_LIMIT.set(Extra.OFF);
        PriceRules.update();
        same(price(wheat(20, 1), -19), 1, "turned off");
        ServerConfig.STEADY_PRICES.set(Extra.OFF);
        PriceRules.update();
        check(PriceRules.current() == null, "nothing is different from the game");
    }

    private static void together(Scene scene) {
        Bot bot = rich(scene);
        MerchantOffer cake = new MerchantOffer(new ItemCost(Items.EMERALD, 20), java.util.Optional.empty(), new ItemStack(Items.CAKE), 0, 12, 1, 0.2F), wheat = new MerchantOffer(new ItemCost(Items.WHEAT, 20), java.util.Optional.empty(), new ItemStack(Items.EMERALD), 0, 16, 1, 0.2F), cheap = bread(6, 12);
        Villager villager = farmer(scene, cake, wheat, cheap);
        villager.getGossips().add(bot.player().getUUID(), GossipType.MAJOR_POSITIVE, 20); // like after healing it: 100 points
        bot.player().addEffect(new MobEffectInstance(MobEffects.HERO_OF_THE_VILLAGE, 1000, 4));
        open(bot, villager);
        check(cake.getSpecialPriceDiff() < -20, "everything together: " + cake.getSpecialPriceDiff());
        var shown = bot.client.state.offers();
        same(shown.get(0).getCostA().getCount() + " " + shown.get(1).getCostA().getCount() + " " + shown.get(2).getCostA().getCount(), "10 14 1", "in our window");
        same(bot.client.vanilla.get(0).getCostA().getCount() + " " + bot.client.vanilla.get(1).getCostA().getCount(), "10 14", "in the window of the game");
        same(shown.get(0).getSpecialPriceDiff() + " " + shown.get(1).getSpecialPriceDiff(), "-10 -6", "a client without any rules works out the same");
        same(bot.client.state.infos().get(0).stopped() + " " + bot.client.state.infos().get(1).stopped(), "50 50", "the reason");
        scene.trade("one cake", bot, TradeReason.OK, line(bot, 0, 1));
        same(count(bot, Items.EMERALD), 3 * 64 - 10, "10 emeralds");
        money(bot);
        inGame(scene, bot, 0, 1);
        int cakes = count(bot, Items.CAKE);
        same(count(bot, Items.EMERALD) + bot.player().containerMenu.getSlot(0).getItem().getCount(), 3 * 64 - 10 * cakes, "the same price in the window of the game");
        // A small discount stays as it is.
        bot.close();
        bot.player().removeEffect(MobEffects.HERO_OF_THE_VILLAGE);
        villager.getGossips().remove(bot.player().getUUID(), GossipType.MAJOR_POSITIVE);
        villager.getGossips().add(bot.player().getUUID(), GossipType.TRADING, 15);
        open(bot, villager);
        same(bot.client.state.offers().get(0).getCostA().getCount() + " " + bot.client.state.infos().get(0).stopped(), 20 - (int) Math.floor(villager.getPlayerReputation(bot.player()) * 0.2F) + " 0", "a small discount");
    }

    private static void surcharge(Scene scene) {
        for (int special = 0; special < 60; special++) {
            same(price(offer(Items.EMERALD, 10, new ItemStack(Items.CAKE)), special), Math.min(64, 10 + special), "a bad reputation");
            same(price(wheat(20, 1), special), Math.min(64, 20 + special), "selling with a bad reputation");
        }
        // Another mod that makes everything cost the same at the end of the method would still be heard, see PriceRules.free.
        same(new PriceRules(true, 50, 50).count(bread(1, 1), new ItemCost(Items.EMERALD, 10), 7), 7, "another mod");
    }

    private static void demand(Scene scene) {
        Bot bot = rich(scene);
        MerchantOffer cake = new MerchantOffer(new ItemCost(Items.EMERALD, 10), java.util.Optional.empty(), new ItemStack(Items.CAKE), 0, 12, 1, 0.05F, 24);
        Villager villager = farmer(scene, cake);
        same(price(cake, 0) + " " + price(cake, -3) + " " + price(cake, -9), "10 7 5", "as if nobody had ever bought it");
        open(bot, villager);
        same(bot.client.state.offers().getFirst().getCostA().getCount() + " " + bot.client.state.offers().getFirst().getDemand() + " " + cake.getDemand(), "10 0 24", "the client does not hear about it, the merchant keeps it");
        for (int i = 0; i < 6; i++) {
            buy(scene, bot, 0, 8);
            sunrise(scene);
            villager.restock();
        }
        same(cake.getCostA().getCount(), 10, "after buying a lot");
        bot.close();
        ServerConfig.STEADY_PRICES.set(Extra.OFF);
        PriceRules.update();
        MerchantOffer other = new MerchantOffer(new ItemCost(Items.EMERALD, 10), java.util.Optional.empty(), new ItemStack(Items.COOKIE), 0, 12, 1, 0.05F, 24);
        same(price(other, 0) + " " + price(other, -21), "22 11", "with demand it goes up, and the discount counts from there");
        villager.setOffers(of(other));
        open(bot, villager);
        same(bot.client.state.offers().getFirst().getCostA().getCount() + " " + bot.client.state.offers().getFirst().getDemand(), "22 24", "the client can name the reason");
        money(bot);
        Mods.set(scene, Scene.class, "vanilla", false);
        bot.answer(bot.request(List.of(line(bot, 0, 4))));
        same(other.getUses(), 4, "the demand has to know about it");
        scene.merchants.clear();
        villager.discard();
    }

    /** Rank 5 gives results again after a trade. The limit counts what was traded, see the report for what it means for money. */
    private static void hat(Scene scene) {
        Bot bot = scene.bot();
        ItemStack hat = ModTests.hat(bot, 0.9);
        Object curios = ((java.util.Optional<?>) Mods.call(Mods.type("top.theillusivec4.curios.api.CuriosApi"), "getCuriosInventory", bot.player())).orElseThrow();
        Mods.call(curios, "setEquippedCurio", "head", 0, hat);
        try {
            long extra = 0;
            int trades = 0;
            for (int round = 0; round < 40; round++) {
                Villager villager = scene.villager("minecraft:farmer", 1, of(wheat(20, 16), offer(Items.EMERALD, 20, new ItemStack(Items.CAKE))));
                money(bot);
                open(bot, villager);
                same(bot.client.state.offers().get(0).getCostA().getCount() + " " + bot.client.state.offers().get(1).getCostA().getCount(), "14 10", "a hat with 90 percent");
                int before = count(bot, Items.EMERALD);
                same(bot.trade(line(bot, 0, 4, use(bot, 12, 56))), TradeReason.OK, "wheat");
                extra += count(bot, Items.EMERALD) - before - 4;
                trades += 4;
                same(left(bot, 0), 12, "the hat does not save anything of the limit");
                bot.close();
                scene.removeMerchants();
                bought(bot).load(new CompoundTag());
            }
            TestMod.LOG.info("[INFO] villager hat, rank 5 with 3 casts: {} emeralds on top of {} paid ones", extra, trades);
        } finally {
            Mods.call(curios, "setEquippedCurio", "head", 0, ItemStack.EMPTY);
        }
    }
}

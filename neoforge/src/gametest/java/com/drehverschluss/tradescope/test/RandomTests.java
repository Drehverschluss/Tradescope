package com.drehverschluss.tradescope.test;

import com.drehverschluss.tradescope.network.RerollRequest;
import com.drehverschluss.tradescope.network.stall.StallRequest.Action;
import com.drehverschluss.tradescope.stall.StallData;
import com.drehverschluss.tradescope.stall.StallEntity;
import com.drehverschluss.tradescope.stall.Stalls;
import com.drehverschluss.tradescope.network.TradeRequest;
import com.drehverschluss.tradescope.trade.SlotUse;
import com.drehverschluss.tradescope.trade.TradeLine;
import com.drehverschluss.tradescope.trade.TradeReason;
import com.drehverschluss.tradescope.trader.OfferLocks;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.MerchantMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.trading.Merchant;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;

/**
 * I: random sequences of everything the other tests do, with two players and several merchants, checked after every step.
 * Every sequence has its own seed (first seed + number), so a failure can be repeated alone:
 * -Ptradescope.seed=... -Ptradescope.sequences=1
 */
final class RandomTests {
    private static final int STEPS = 12;
    private static final long SEED = Long.getLong("tradescope.seed", 20261223);
    private static final int SEQUENCES = Integer.getInteger("tradescope.sequences", 100_000);

    private final Scene scene;
    private final Bot[] bots;
    private final List<String> log = new ArrayList<>();
    private final Map<TradeReason, Integer> answers = new EnumMap<>(TradeReason.class);
    private Random random;
    private BlockEntity block;
    /** One of the merchants stands at this stall, null: without a stall. */
    private net.minecraft.core.BlockPos stall;
    private int steps, orders, ordered;
    /** What happened in the sequence before: the first step can still suffer from it. */
    private List<String> before = List.of();

    private RandomTests(Scene scene) {
        this.scene = scene;
        bots = new Bot[] {scene.bot(), scene.bot()};
    }

    static void register() {
        TestList.add("i_random_sequences", scene -> {
            try {
                new RandomTests(scene).run();
            } finally {
                FoundTests.off();
                LimitTests.off(scene);
                TestList.usualPickup();
            }
        });
        TestList.add("i_random_merchants_at_a_stall", scene -> {
            RandomTests tests = new RandomTests(scene);
            tests.stall = scene.origin.offset(0, 0, 6);
            try {
                tests.run();
            } finally {
                FoundTests.off();
                LimitTests.off(scene);
                TestList.usualPickup();
                StallTests.sweep(scene.level, tests.stall);
            }
        });
    }

    // ---------------------------------------------------------------- a villager at a stall

    private StallEntity stall() {
        return (StallEntity) scene.level.getBlockEntity(stall);
    }

    private boolean isAtStall(Merchant merchant) {
        return stall != null && stall().worker() != null && stall().worker().villager() == merchant;
    }

    private void build() {
        Stalls.place(scene.level, stall, net.minecraft.core.Direction.NORTH, StallData.NEW.withOwner(bots[0].player().getGameProfile()));
    }

    /** The first villager goes behind the counter. */
    private void staff() {
        if (stall() == null) build();
        else if (stall().worker() != null) Mods.call(stall(), "workerLeft");
        Villager villager = (Villager) scene.merchants.removeFirst();
        villager.setNoAi(false);
        Mods.call(stall(), "employ", Mods.create("com.drehverschluss.tradescope.stall.StallWorker", stall(), villager.saveWithoutId(new CompoundTag()), StallData.MARKET, false));
        villager.discard();
        scene.merchants.addFirst(stall().worker().villager());
    }

    /** Goes out or comes in, or some time passes: nothing about it changes that it has not learned there. */
    private void atStall(Bot bot) {
        int what = random.nextInt(4);
        Villager before = stall().worker() == null ? null : stall().worker().villager();
        if (before == null && !(scene.merchants.getFirst() instanceof Villager outside && outside.isAlive())) return; // the test has taken it away before
        if (what == 0 && before != null) {
            log.add("time passes at the stall");
            if (!before.isTrading()) Mods.call(stall().worker(), "finish", scene.level); // it may learn something, that is no trade
            for (Bot one : bots) one.tick();
            return;
        }
        log.add(name(bot) + " works on the stall");
        scene.step("close for the stall", () -> { if (bot.player().containerMenu != bot.player().inventoryMenu) bot.close(); });
        Mods.set(stall(), StallEntity.class, "movedAt", Long.MIN_VALUE / 2);
        scene.step("open the stall", () -> bot.openStall(stall()));
        scene.step("the page", () -> bot.stall(Action.KEEP, 0, -1, 0));
        if (before != null && !before.isTrading()) Mods.call(stall().worker(), "finish", scene.level); // what it would learn just before it goes
        CompoundTag data = before == null ? null : StallStaffTests.data(before);
        var problem = what == 1 ? bot.stall(Action.TAKE_DOWN, 0, -1, 0) : before != null ? bot.stall(Action.DISMISS, 0, -1, 0)
            : scene.merchants.getFirst() instanceof Villager outside ? bot.stall(Action.TAKE_IN, outside.getId(), -1, 0) : null;
        log.add("  " + (problem == null ? "done" : problem.getString()));
        if (stall() == null) build(); // taken down: the item is no part of the count
        for (Bot one : bots) for (int i = 0; i < 36; i++) if (one.item(i).is(Stalls.item)) one.set(i, ItemStack.EMPTY);
        if (stall().worker() != null && stall().worker().villager() != scene.merchants.getFirst()) scene.merchants.set(0, stall().worker().villager());
        Villager now = (Villager) scene.merchants.getFirst();
        Scene.check(stall().worker() != null || scene.level.getEntity(now.getId()) == now && now.isAlive(), "the villager is gone");
        if (data != null) {
            CompoundTag after = StallStaffTests.data(now);
            for (CompoundTag tag : new CompoundTag[] {data, after}) tag.remove("tradescope_keeps_profession");
            StallStaffTests.sameData(after, data, "at the stall");
        }
        for (Bot one : bots) one.tick();
        scene.step("leave the stall", () -> { if (bot.player().containerMenu != bot.player().inventoryMenu) bot.close(); });
    }

    /** EXTRA=SALES in the environment: only this one is on, EXTRA=ALL: all of them. */
    static void only(@javax.annotation.Nullable String extra) {
        if (extra == null) return;
        int found = 0;
        for (var field : com.drehverschluss.tradescope.config.ServerConfig.class.getFields()) try {
            if (!(field.get(null) instanceof net.neoforged.neoforge.common.ModConfigSpec.EnumValue<?> value) || !(value.get() instanceof com.drehverschluss.tradescope.config.ServerConfig.Extra)) continue;
            boolean on = extra.equals("ALL") || extra.equals(field.getName());
            if (on) found++;
            Mods.call(value, "set", on ? com.drehverschluss.tradescope.config.ServerConfig.Extra.ON : com.drehverschluss.tradescope.config.ServerConfig.Extra.OFF);
        } catch (IllegalAccessException e) {
            throw new IllegalStateException(e);
        }
        Scene.check(found > 0, "there is no extra " + extra);
        com.drehverschluss.tradescope.limit.PriceRules.update();
    }

    private void run() {
        scene.level.getGameRules().getRule(GameRules.RULE_KEEPINVENTORY).set(true, null);
        FoundTests.on(scene, FoundTests.RULES);
        com.drehverschluss.tradescope.value.Values.noticed(scene.villager());
        long start = System.nanoTime();
        for (int i = 0; i < SEQUENCES; i++) {
            before = List.copyOf(log);
            log.clear();
            random = new Random(SEED + i);
            TestList.pickup(i);
            // Two of four sequences with limits: every step is checked for them as well then.
            // In half of those hardly anything is allowed, so the limit is reached all the time.
            LimitTests.off(scene);
            if ((i & 2) != 0) LimitTests.on(scene);
            if ((i & 4) != 0) LimitTests.little();
            // The same for the money of the merchants, in every combination with the limits.
            if ((i & 8) != 0) FundsTests.on(scene, (i & 2) != 0);
            if ((i & 16) != 0) FundsTests.little(random.nextInt(4));
            // And for sales, far more often than on any server, with own ones and things in demand.
            if ((i & 32) != 0) SaleTests.always(scene, random);
            only(System.getenv("EXTRA"));
            if (System.getenv("EXTRA") != null) { // the same players go on, and they remember what they have got today
                for (Bot bot : bots) LimitTests.bought(bot).load(new CompoundTag());
                scene.day.clear();
            }
            try {
                prepare();
                for (int n = 0; n < STEPS; n++) step();
                log.add("both close");
                for (Bot bot : bots) if (bot.player().containerMenu != bot.player().inventoryMenu) scene.step("close at the end", bot::close);
            } catch (GameTestAssertException e) {
                throw new GameTestAssertException("sequence with seed " + (SEED + i) + ": " + e.getMessage() + "\n  " + String.join("\n  ", log) + (log.size() > 2 ? "" : "\n  before that: " + String.join("; ", before)));
            } catch (RuntimeException e) {
                throw new IllegalStateException("sequence with seed " + (SEED + i) + "\n  " + String.join("\n  ", log), e);
            }
            if ((i + 1) % 10_000 == 0) TestMod.LOG.info("[INFO] {} random sequences, {} s", i + 1, (System.nanoTime() - start) / 1_000_000_000);
        }
        if (block != null) scene.level.setBlock(block.getBlockPos(), Blocks.AIR.defaultBlockState(), 2);
        TestMod.LOG.info("[INFO] {} random sequences with {} steps, first seed {}, {} trades for properties, {} with too little money in the funds, {} orders for everybody with {} merchants, {} trades on sale, {} for mystery goods, {} for more because of the demand, answers {}", SEQUENCES, steps, SEED, TestMod.matched, TestMod.shortOnes, orders, ordered, TestMod.onSale, TestMod.mysteries, TestMod.inDemand, answers);
    }

    // ---------------------------------------------------------------- setting up

    private ItemStack item() {
        ItemStack stack = switch (random.nextInt(16)) {
            case 0, 1 -> new ItemStack(Items.WHEAT, 1 + random.nextInt(64));
            case 2, 3 -> new ItemStack(Items.EMERALD, 1 + random.nextInt(64));
            case 4 -> new ItemStack(Items.EMERALD_BLOCK, 1 + random.nextInt(12));
            case 5, 6 -> new ItemStack(Items.COBBLESTONE, 1 + random.nextInt(64));
            case 7 -> new ItemStack(Items.BREAD, 1 + random.nextInt(64));
            case 8 -> Deals.box(new ItemStack(Items.DIAMOND, 1 + random.nextInt(3)));
            case 9 -> InventoryTests.named("N" + random.nextInt(3));
            case 10 -> new ItemStack(Items.DIAMOND_SWORD);
            case 11 -> new ItemStack(Items.IRON_PICKAXE);
            case 12 -> new ItemStack(Items.BOOK, 1 + random.nextInt(20));
            case 13 -> new ItemStack(Items.STICK, 64);
            default -> new ItemStack(random.nextBoolean() ? Items.POTATO : Items.COAL, 1 + random.nextInt(64));
        };
        if (stack.isDamageableItem() && random.nextInt(3) == 0) stack.setDamageValue(random.nextInt(200));
        if (stack.isDamageableItem() && random.nextInt(4) == 0) stack.set(net.minecraft.core.component.DataComponents.REPAIR_COST, 3); // rare, see FoundTests.RULES
        boolean money = stack.is(Items.EMERALD) || stack.is(Items.EMERALD_BLOCK); // with data it is none, and the ledger counts all of it as money
        return money || random.nextInt(8) > 0 ? stack : UsualDataTests.level(stack, 1 + random.nextInt(2)); // data of another mod
    }

    private void prepare() {
        for (Bot bot : bots) {
            // The game gives payment back on a way of its own when a window closes, and only the next tick notes that the client has it. Without that tick, clearing the slot would never reach the client.
            bot.tick();
            bot.player().containerMenu.setCarried(ItemStack.EMPTY);
            bot.player().getInventory().clearContent();
            int filled = random.nextInt(4) == 0 ? 95 : 40;
            for (int slot = 0; slot < 36; slot++) if (random.nextInt(100) < filled) bot.set(slot, item());
            if (random.nextInt(8) == 0) bot.set(40, item());
            bot.tick();
        }
        scene.removeMerchants();
        scene.clearGround();
        if (random.nextInt(stall == null ? 50 : 20) == 0) Files.random(scene, random);
        for (Bot bot : bots) Files.unlock(bot, random.nextBoolean());
        scene.villager();
        String[] jobs = {"farmer", "fletcher", "mason", "librarian", "toolsmith", "shepherd", "weaponsmith", "weaponsmith", "toolsmith", "farmer", "farmer", "farmer", "fletcher", "fletcher", "fletcher", "fletcher"};
        scene.villager("minecraft:" + jobs[random.nextInt(jobs.length)], 1, null);
        if (random.nextInt(4) == 0) scene.mob(random.nextBoolean() ? "goblintraders:goblin_trader" : "minecraft:wandering_trader");
        if (stall != null && random.nextBoolean()) java.util.Collections.swap(scene.merchants, 0, 1); // the other one has the usual offers of the game
        if (stall != null) staff();
        else if (Mods.loaded("easy_villagers") && random.nextInt(4) == 0) block = Mods.traderBlock(scene, scene.origin.offset(0, 0, 3), scene.villager());
        for (Merchant merchant : scene.merchants) if (merchant instanceof Entity entity) entity.getRandom().setSeed(random.nextLong()); // their offers
        for (Merchant merchant : scene.merchants) for (MerchantOffer offer : merchant.getOffers()) if (random.nextInt(4) == 0) while (offer.getUses() < offer.getMaxUses() - 1) offer.increaseUses();
        open(bots[random.nextInt(2)]);
    }

    private void open(Bot bot) {
        int index = stall != null && random.nextInt(4) > 0 ? 0 : random.nextInt(scene.merchants.size());
        Merchant merchant = scene.merchants.get(index);
        log.add(name(bot) + " opens merchant " + index);
        scene.step("open", () -> {
            if (bot.player().containerMenu != bot.player().inventoryMenu) bot.close(); // a client closes one window before it can open another
            if (isAtStall(merchant)) bot.openStall(stall());
            else if (block != null && !block.isRemoved() && merchant == Mods.inside(block)) Mods.open(block, bot);
            else if (merchant instanceof Entity entity && entity.isAlive() && merchant.getTradingPlayer() == null) bot.open(entity);
        });
    }

    private String name(Bot bot) {
        return bot == bots[0] ? "A" : "B";
    }

    // ---------------------------------------------------------------- steps

    private void step() {
        steps++;
        Bot bot = bots[random.nextInt(2)];
        boolean trading = bot.player().containerMenu instanceof MerchantMenu;
        if (!trading && random.nextInt(3) > 0) {
            open(bot);
            return;
        }
        if (stall != null && random.nextInt(12) == 0) {
            atStall(bots[0]);
            return;
        }
        if (random.nextInt(60) == 0) {
            everybody(bot);
            return;
        }
        if (DayLedger.hasSales() && random.nextInt(40) == 0) {
            log.add("an operator changes the sales");
            log.add("  " + SaleTests.event(scene, bot, random));
            return;
        }
        if ((DayLedger.isOn() || DayLedger.hasFunds() || DayLedger.hasSales()) && random.nextInt(25) == 0) {
            TradeRequest request = request(bot);
            log.add("a new day");
            LimitTests.sunrise(scene);
            scene.trade("trade right after sunrise", bot, request);
            return;
        }
        int choice = random.nextInt(1000);
        if (choice < 420) trade(bot);
        else if (choice < 620) click(bot);
        else if (choice < 690) scene.step("select", () -> { int offer = random.nextInt(18) - 1; log.add(name(bot) + " selects vanilla offer " + offer); bot.selectOffer(offer); });
        else if (choice < 740) reroll(bot);
        else if (choice < 830) move(bot);
        else if (choice < 860) drop(bot);
        else if (choice < 890) pickUp(bot);
        else if (choice < 920) restock();
        else if (choice < 945) sort(bot);
        else if (choice < 960) scene.step("close", () -> { log.add(name(bot) + " closes"); bot.close(); });
        else if (choice < 975) merchantGone(bot);
        else if (choice < 982) price(bot);
        else if (choice < 986) files(bot);
        else if (choice < 990) away(bot);
        else if (choice < 995) spectator(bot);
        else if (random.nextInt(5) > 0) trade(bot); // the next two are slow
        else if (choice < 998) die(bot);
        else reconnect(bot);
    }

    private TradeRequest request(Bot bot) {
        List<TradeLine> lines = new ArrayList<>();
        if (!(bot.player().containerMenu instanceof MerchantMenu) || bot.offers().isEmpty()) return new TradeRequest(bot.containerId(), bot.revision(), lines);
        int[] used = new int[36];
        for (int n = 1 + random.nextInt(4); n > 0; n--) {
            int offer = random.nextInt(bot.offers().size());
            if (lines.stream().anyMatch(line -> line.offer() == offer)) continue;
            TradeLine line = Deals.matching(bot.offers().get(offer)) >= 0 ? matching(bot, offer, 1 + random.nextInt(2), used) : random.nextInt(3) == 0 ? anySlots(bot, offer, 1 + random.nextInt(3), used) : Deals.picked(bot, offer, 1 + random.nextInt(random.nextInt(5) == 0 ? 20 : 3), used);
            if (line != null) lines.add(line);
        }
        if (random.nextInt(3) == 0) lines.clear(); // only found items, if there are any
        TradeRequest request = new TradeRequest(bot.containerId(), bot.revision(), lines, found(bot));
        long agreed = scene.agreement(bot, request);
        if (random.nextInt(12) == 0) agreed = switch (random.nextInt(5)) { case 0 -> 0; case 1 -> agreed - 1000; case 2 -> agreed + 1000; case 3 -> agreed + 1; default -> random.nextLong(); };
        // Half of the clients say what the player has seen, and now and then that is wrong.
        long worth = request.found().isEmpty() || random.nextBoolean() ? -1 : request.found().stream().mapToLong(use -> (long) FoundTests.thousandths(bot.player().containerMenu, use.item()) * use.count()).sum() + (random.nextInt(12) == 0 ? 1 + random.nextInt(2000) : 0);
        return agreed == 0 && worth < 0 ? request : new TradeRequest(request.containerId(), request.revision(), request.lines(), request.found(), agreed, worth);
    }

    /** Like a player who clicks every single piece for an offer that asks for properties, now and then a wrong one. */
    private TradeLine matching(Bot bot, int offer, int bundles, int[] used) {
        MerchantOffer wanted = bot.offers().get(offer);
        List<SlotUse> uses = new ArrayList<>();
        int needed = bundles * Deals.bundle(wanted);
        for (int i = 0; i < 120 && needed > 0; i++) {
            int slot = random.nextInt(36);
            if (bot.item(slot).isEmpty() || used[slot] >= bot.item(slot).getCount() || !Files.fitsRandom(wanted, bot.item(slot)) && random.nextInt(150) > 0) continue;
            uses.add(Deals.use(bot, slot, 1));
            used[slot]++;
            needed--;
        }
        if (needed > 0) return null;
        needed = wanted.getCostB().getCount() * bundles;
        for (int slot = 9; slot < 36 && needed > 0; slot++) {
            int count = Math.min(needed, bot.item(slot).getCount() - used[slot]);
            if (count <= 0 || !wanted.getItemCostB().orElseThrow().test(bot.item(slot))) continue;
            uses.add(Deals.use(bot, slot, count));
            used[slot] += count;
            needed -= count;
        }
        return needed > 0 && random.nextInt(10) > 0 ? null : Deals.line(bot, offer, bundles, uses.toArray(SlotUse[]::new));
    }

    /** Gear from any slot, and sometimes something no merchant buys that way. */
    private List<SlotUse> found(Bot bot) {
        List<SlotUse> found = new ArrayList<>();
        if (random.nextInt(3) == 0) return found;
        for (int slot = 0; slot < 36 && found.size() < 8; slot++) {
            boolean bought = FoundTests.thousandths(bot.player().containerMenu, bot.item(slot)) > 0;
            // Something this merchant has sold itself, like an axe: it buys it back, but the test does not know for how much.
            if (!bought && bot.player().containerMenu instanceof MerchantMenu menu && com.drehverschluss.tradescope.value.FoundItems.value(com.drehverschluss.tradescope.trader.Traders.idOf(menu.trader), bot.item(slot)) != null) continue;
            if (bot.item(slot).isEmpty() || random.nextInt(bought ? 2 : 400) > 0) continue;
            found.add(Deals.use(bot, slot, 1));
        }
        return found;
    }

    /** One wrong thing about the found items. */
    private List<SlotUse> forged(List<SlotUse> uses) {
        List<SlotUse> found = new ArrayList<>(uses);
        if (found.isEmpty()) found.add(new SlotUse(random.nextInt(45) - 4, odd(), item()));
        int i = random.nextInt(found.size());
        SlotUse use = found.get(i);
        switch (random.nextInt(4)) {
            case 0 -> found.set(i, new SlotUse(random.nextBoolean() ? odd() : random.nextInt(41), use.count(), use.item()));
            case 1 -> found.set(i, new SlotUse(use.slot(), odd(), use.item()));
            case 2 -> found.set(i, new SlotUse(use.slot(), use.count(), item()));
            default -> found.add(use);
        }
        return found;
    }

    /** Like a player who clicks special items: from any slot that has the item, not from the first one. */
    private TradeLine anySlots(Bot bot, int offer, int bundles, int[] used) {
        TradeLine line = Deals.picked(bot, offer, bundles, used.clone());
        if (line == null || line.slots().isEmpty()) return line;
        SlotUse first = line.slots().getFirst();
        for (int i = 0; i < 10; i++) {
            int slot = random.nextInt(36);
            if (!bot.item(slot).is(first.item().getItem()) || bot.item(slot).getCount() - used[slot] < first.count() || line.slots().stream().skip(1).anyMatch(use -> use.slot() == slot)) continue;
            List<SlotUse> uses = new ArrayList<>(line.slots());
            uses.set(0, Deals.use(bot, slot, first.count()));
            line = new TradeLine(line.offer(), line.pieces(), line.costA(), line.costB(), line.result(), uses);
            break;
        }
        for (SlotUse use : line.slots()) used[use.slot()] += use.count();
        return line;
    }

    private int odd() {
        return switch (random.nextInt(8)) {
            case 0 -> 0;
            case 1 -> -1;
            case 2 -> Integer.MAX_VALUE;
            case 3 -> Integer.MIN_VALUE;
            case 4 -> 64;
            default -> random.nextInt(60) - 10;
        };
    }

    private TradeRequest forge(TradeRequest request) {
        List<TradeLine> lines = new ArrayList<>(request.lines());
        if (random.nextInt(6) == 0) return new TradeRequest(random.nextBoolean() ? request.containerId() : odd(), random.nextBoolean() ? request.revision() : odd(), lines, request.found(), request.agreed());
        if (lines.isEmpty() || random.nextInt(4) == 0) return new TradeRequest(request.containerId(), request.revision(), lines, forged(request.found()), request.agreed());
        int at = random.nextInt(lines.size());
        TradeLine line = lines.get(at);
        List<SlotUse> uses = new ArrayList<>(line.slots());
        int offer = line.offer(), pieces = line.pieces();
        ItemStack costA = line.costA(), result = line.result();
        switch (random.nextInt(7)) {
            case 0 -> pieces = random.nextBoolean() ? odd() : pieces + 1;
            case 1 -> offer = random.nextBoolean() ? odd() : random.nextInt(16);
            case 2 -> costA = item();
            case 3 -> result = item();
            case 4 -> lines.add(line);
            default -> {
                if (uses.isEmpty()) uses.add(new SlotUse(random.nextInt(45) - 4, odd(), item()));
                int i = random.nextInt(uses.size());
                SlotUse use = uses.get(i);
                switch (random.nextInt(5)) {
                    case 0 -> uses.set(i, new SlotUse(random.nextBoolean() ? odd() : random.nextInt(41), use.count(), use.item()));
                    case 1 -> uses.set(i, new SlotUse(use.slot(), odd(), use.item()));
                    case 2 -> uses.set(i, new SlotUse(use.slot(), use.count(), item()));
                    case 3 -> uses.add(use);
                    default -> uses.remove(i);
                }
            }
        }
        lines.set(at, new TradeLine(offer, pieces, costA, line.costB(), result, uses));
        return new TradeRequest(request.containerId(), request.revision(), lines, request.found(), request.agreed());
    }

    private String text(TradeRequest request) {
        return "menu " + request.containerId() + " number " + request.revision() + " " + request.lines().stream().map(line -> "offer " + line.offer() + " x" + line.pieces() + " " + line.slots()).toList() + " found " + request.found() + (request.agreed() == 0 ? "" : " agreed to " + request.agreed());
    }

    /** Most players put down what they have in the hand before they trade: into a slot of the inventory, or they throw it away. */
    private void putDown(Bot bot) {
        if (bot.player().containerMenu.getCarried().isEmpty() || random.nextInt(4) == 0 || quarkFillsThePreview(bot)) return;
        int size = bot.player().containerMenu.slots.size(), slot = random.nextInt(8) == 0 ? -999 : size - 1 - random.nextInt(36);
        log.add(name(bot) + " puts down what is at the mouse at slot " + slot);
        scene.vanillaStep("put down", () -> bot.click(slot, 0, ClickType.PICKUP));
    }

    private void trade(Bot bot) {
        for (int i = 0; i < 3; i++) putDown(bot);
        TradeRequest request = request(bot);
        if (random.nextInt(4) == 0) request = forge(request);
        TradeRequest sent = request;
        // Sometimes something happens between the click and the arrival.
        if (random.nextInt(6) == 0) move(bot);
        if (random.nextInt(10) == 0) click(bot);
        if (random.nextInt(20) == 0) sort(bot);
        log.add(name(bot) + " trades: " + text(sent));
        TradeReason reason = scene.trade("trade", bot, sent);
        answers.merge(reason, 1, Integer::sum);
        log.add("  " + reason);
        if (random.nextInt(4) == 0) {
            log.add("  sent again");
            scene.step("sent again", () -> { for (int i = 1 + random.nextInt(4); i > 0; i--) scene.send(bot, sent); });
        }
        if (random.nextInt(20) == 0) {
            Bot other = bot == bots[0] ? bots[1] : bots[0];
            log.add("  the other player sends it too");
            scene.trade("sent by the other player", other, sent);
        }
    }

    private void click(Bot bot) {
        ClickType type = ClickType.values()[random.nextInt(ClickType.values().length)];
        // Outside of the window; not while dragging: vanilla would build a slow crash report, k2_invalid_slots tests that.
        int slot = random.nextInt(10) == 0 && type != ClickType.QUICK_CRAFT ? -999 : random.nextInt(3) == 0 ? random.nextInt(3) : random.nextInt(bot.player().containerMenu.slots.size());
        int button = type == ClickType.SWAP ? random.nextInt(10) == 0 ? 40 : random.nextInt(9) : type == ClickType.QUICK_CRAFT ? random.nextInt(11) : random.nextInt(2);
        if (type == ClickType.QUICK_MOVE && slot == 2 && MerchantTests.vanillaLosesGoods(bot)) return;
        if (craftsSomething(bot)) return;
        if (type == ClickType.PICKUP && button == 1 && slot == 2 && quarkFillsThePreview(bot)) return;
        log.add(name(bot) + " clicks " + type + " " + button + " on slot " + slot);
        scene.vanillaStep("click", () -> bot.click(slot, button, type));
    }

    /** Quark 4.1-490 puts the content of a box at the cursor into a box in the result slot of the vanilla window, which is only a preview. Our window never sends such a click. */
    private static boolean quarkFillsThePreview(Bot bot) {
        return Mods.loaded("quark") && bot.player().containerMenu instanceof MerchantMenu menu && menu.getCarried().is(Items.SHULKER_BOX) && menu.getSlot(2).getItem().is(Items.SHULKER_BOX);
    }

    /** Wheat in the crafting field is a noodle with MineColonies, and two swords of an earlier sequence are repaired to one. Taking it is no trade and nothing is lost, but the sum of all items changes. */
    private static boolean craftsSomething(Bot bot) {
        return !bot.player().inventoryMenu.getSlot(0).getItem().isEmpty(); // a stick and cobblestone are a lever
    }

    private void reroll(Bot bot) {
        int number = random.nextInt(5) == 0 ? odd() : bot.revision(), times = 1 + random.nextInt(3);
        log.add(name(bot) + " rolls new offers " + times + " times, number " + number);
        scene.step("reroll", () -> { for (int i = 0; i < times; i++) bot.send(new RerollRequest(bot.containerId(), number)); });
    }

    /** What other mods do on the server: stacks change their places. */
    private void move(Bot bot) {
        int a = random.nextInt(36), b = random.nextInt(36);
        boolean split = random.nextInt(3) == 0 && bot.item(b).isEmpty() && bot.item(a).getCount() > 1;
        log.add(name(bot) + (split ? " splits slot " : " swaps slots ") + a + " and " + b);
        scene.step("move", () -> {
            ItemStack stack = bot.item(a);
            if (split) bot.set(b, stack.split(1 + random.nextInt(stack.getCount() - 1)));
            else if (a != b) { bot.set(a, bot.item(b)); bot.set(b, stack); }
        });
    }

    private void drop(Bot bot) {
        bot.player().getInventory().selected = random.nextInt(9);
        boolean all = random.nextBoolean();
        log.add(name(bot) + " drops from slot " + bot.player().getInventory().selected);
        scene.step("drop", () -> bot.drop(all));
    }

    private void pickUp(Bot bot) {
        log.add(name(bot) + " picks up everything");
        scene.step("pick up", () -> {
            for (ItemEntity entity : scene.ground()) {
                entity.setNoPickUpDelay();
                entity.playerTouch(bot.player());
            }
        });
    }

    private void restock() {
        log.add("all villagers restock");
        for (Merchant merchant : scene.merchants) if (merchant instanceof Villager villager) villager.restock();
        refreshResults();
    }

    /** Vanilla forgets this when a price goes up, and then hands out the old result for free, see e6_vanilla_gives_the_result_for_free. */
    private void refreshResults() {
        for (Bot bot : bots) if (bot.player().containerMenu instanceof MerchantMenu menu) menu.slotsChanged(bot.player().getInventory());
    }

    private void sort(Bot bot) {
        if (!Mods.loaded("inventorysorter")) return;
        int slot = random.nextInt(bot.player().containerMenu.slots.size());
        log.add(name(bot) + " sorts at slot " + slot);
        scene.step("sort", () -> Mods.sort(bot, slot));
    }

    private void price(Bot bot) {
        if (!(bot.player().containerMenu instanceof MerchantMenu) || bot.offers().isEmpty()) return;
        int offer = random.nextInt(bot.offers().size()), difference = random.nextInt(7) - 3;
        log.add("price of offer " + offer + " changes by " + difference);
        TradeRequest request = request(bot);
        bot.offers().get(offer).addToSpecialPriceDiff(difference);
        refreshResults();
        // The client does not know yet.
        scene.trade("trade with the old price", bot, request);
    }

    /** Other trader files apply while the window is open, or a player gets or loses the advancement that opens the locked offers. */
    /** An operator changes a file and orders new offers for all merchants of a kind, whoever trades with them right now. */
    private void everybody(Bot bot) {
        TradeRequest request = request(bot);
        Merchant merchant = scene.merchants.get(random.nextInt(4) > 0 ? random.nextInt(2) : random.nextInt(scene.merchants.size())); // the first two are usually farmers and fletchers, for them there are files
        net.minecraft.resources.ResourceLocation trader = com.drehverschluss.tradescope.trader.Traders.idOf(merchant);
        int what = random.nextInt(3);
        if (what == 0) Files.random(scene, random);
        if (what == 1) Files.use(scene);
        scene.step("everybody", () -> {
            var done = com.drehverschluss.tradescope.trader.RollOrders.give(bots[random.nextInt(2)].player(), trader);
            log.add("new offers for all " + trader.getPath() + " after " + new String[] {"other files", "no files", "nothing"}[what] + ": " + done);
            orders++;
            ordered += done.rolled();
        });
        scene.trade("trade with the offers from before", bot, request);
    }

    private void files(Bot bot) {
        TradeRequest request = request(bot);
        if (random.nextBoolean()) {
            log.add("other trader files");
            Files.random(scene, random);
        } else {
            boolean open = random.nextBoolean();
            log.add(name(bot) + (open ? " gets" : " loses") + " the advancement");
            Files.unlock(bot, open);
            if (random.nextBoolean()) OfferLocks.tick(scene.level.getServer());
        }
        // The client does not know yet.
        scene.trade("trade after a change", bot, request);
    }

    /** The merchant dies, is unloaded, or the block with the villager is broken, all while somebody trades. */
    private void merchantGone(Bot bot) {
        TradeRequest request = request(bot);
        int index = random.nextInt(scene.merchants.size());
        Merchant merchant = scene.merchants.get(index);
        boolean mine = merchant.getTradingPlayer() == bot.player();
        log.add("merchant " + index + " disappears" + (mine ? " while " + name(bot) + " trades" : ""));
        if (isAtStall(merchant)) { // the stall is gone, and its villager stands in the world
            scene.level.removeBlock(stall.above(2), false);
            build();
        } else if (block != null && !block.isRemoved() && merchant == Mods.inside(block)) scene.level.setBlock(block.getBlockPos(), Blocks.AIR.defaultBlockState(), 2);
        else if (merchant instanceof Entity entity) entity.remove(random.nextBoolean() ? Entity.RemovalReason.DISCARDED : Entity.RemovalReason.UNLOADED_TO_CHUNK);
        scene.clearGround();
        TradeReason reason = scene.trade("trade with a merchant that may be gone", bot, request);
        if (mine) Scene.check(!reason.ok(), "a merchant that is gone still trades");
        for (Bot each : bots) if (each.player().containerMenu instanceof MerchantMenu menu && menu.trader == merchant) scene.step("close", each::close);
    }

    private void away(Bot bot) {
        TradeRequest request = request(bot);
        log.add(name(bot) + " is far away");
        bot.player().teleportTo(scene.level, bot.player().getX(), bot.player().getY(), bot.player().getZ() - 20, 0, 0);
        TradeReason reason = scene.trade("trade from far away", bot, request);
        Scene.check(!reason.ok(), "traded from far away");
        bot.goHome();
    }

    private void die(Bot bot) {
        TradeRequest request = request(bot);
        log.add(name(bot) + " dies");
        scene.step("die", bot::die);
        Scene.check(!scene.trade("trade while dead", bot, request).ok(), "traded while dead");
        bot.respawn();
        bot.tick();
    }

    private void spectator(Bot bot) {
        TradeRequest request = request(bot);
        log.add(name(bot) + " is a spectator for a moment");
        bot.player().setGameMode(GameType.SPECTATOR);
        Scene.check(!scene.trade("trade as a spectator", bot, request).ok(), "traded as a spectator");
        bot.player().setGameMode(GameType.SURVIVAL);
    }

    private void reconnect(Bot bot) {
        TradeRequest request = request(bot);
        log.add(name(bot) + " trades, loses the connection and comes back: " + text(request));
        scene.step("reconnect", () -> { scene.send(bot, request); bot.disconnect(); bot.send(request); bot.join(); });
    }
}

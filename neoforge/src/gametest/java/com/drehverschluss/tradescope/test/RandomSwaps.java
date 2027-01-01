package com.drehverschluss.tradescope.test;

import com.drehverschluss.tradescope.coin.Coins;
import com.drehverschluss.tradescope.config.ServerConfig;
import com.drehverschluss.tradescope.network.PurseRequest.Chosen;
import com.drehverschluss.tradescope.network.swap.SwapTalk.Kind;
import com.drehverschluss.tradescope.network.swap.SwapView;
import com.drehverschluss.tradescope.swap.Places;
import com.drehverschluss.tradescope.trade.Currency;
import com.drehverschluss.tradescope.trade.SlotUse;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;

/**
 * I and J: random sequences of two players who trade with each other. After every step the sum of both is the same, and after every
 * finished trade each of them has exactly what both screens have shown. Seeds as in {@link RandomTests}.
 */
final class RandomSwaps {
    private static final int STEPS = 30;
    private static final long SEED = Long.getLong("tradescope.seed", 20261224);
    private static final int SEQUENCES = Math.max(1, Integer.getInteger("tradescope.sequences", 100_000) / 5);

    private final Scene scene;
    private final Bot[] bots;
    private final List<String> log = new ArrayList<>();
    private Random random;
    private int trades, steps;

    /** With money, coins on the table, and coins that are turned off and on again. */
    private final boolean coins;
    private int paid;

    private RandomSwaps(Scene scene, boolean coins) {
        this.scene = scene;
        this.coins = coins;
        bots = new Bot[] {scene.bot(), scene.bot()};
    }

    static void register() {
        register("i_random_swaps", false);
        register("i_random_swaps_for_money", true);
    }

    private static void register(String name, boolean coins) {
        TestList.add(name, scene -> {
            if (coins) CoinTests.on(scene.level.getServer());
            if (coins && "rpg".equals(System.getenv("PRESET"))) CoinTests.preset(ServerConfig.Preset.RPG); // PRESET=rpg in the environment: with everything else a pack has
            ServerConfig.LOG_TRADES.set(false); // thousands of lines would be the slowest part
            try {
                new RandomSwaps(scene, coins).run();
            } finally {
                ServerConfig.LOG_TRADES.set(true);
                if (coins) CoinTests.off(scene.level.getServer());
                TestList.usualPickup();
            }
        });
    }

    private void run() {
        scene.level.getGameRules().getRule(GameRules.RULE_KEEPINVENTORY).set(true, null);
        for (int i = 0; i < SEQUENCES; i++) {
            log.clear();
            random = new Random(SEED + i);
            TestList.pickup(i);
            ServerConfig.TRADE_FULL_BOXES.set(i % 4 == 3);
            try {
                prepare();
                for (int n = 0; n < STEPS; n++) step();
                step("the end", () -> { bots[0].leave(); bots[1].leave(); });
            } catch (GameTestAssertException e) {
                throw new GameTestAssertException("sequence with seed " + (SEED + i) + ": " + e.getMessage() + "\n  " + String.join("\n  ", log));
            } catch (RuntimeException e) {
                throw new IllegalStateException("sequence with seed " + (SEED + i) + "\n  " + String.join("\n  ", log), e);
            }
        }
        TestMod.LOG.info("[INFO] {} random sequences of trades between players with {} steps and {} finished trades, first seed {}", SEQUENCES, steps, trades, SEED);
        if (coins) TestMod.LOG.info("[INFO] {} of them with money", paid);
        Scene.check(!coins || paid >= SEQUENCES / 4, "too little money to prove anything: " + paid);
        Scene.check(trades >= SEQUENCES / 3, "too few finished trades to prove anything: " + trades);
    }

    /** Nothing changes hands without a click on the button. */
    private void step(String what, Runnable action) {
        long[] before = {done(bots[0]), done(bots[1])};
        settled(what, action);
        for (int i = 0; i < 2; i++) {
            Scene.check(CONFIRMS.contains(what) || done(bots[i]) <= before[i], what + ": traded without a click on the button");
            Scene.check(!hasAgreed(bots[i]) || bots[i].player().inventoryMenu.getCarried().isEmpty(), what + ": has agreed with something at the mouse");
        }
    }

    private static boolean hasAgreed(Bot bot) {
        Object swap = ((Map<?, ?>) Mods.get(com.drehverschluss.tradescope.swap.Swaps.class, "RUNNING")).get(bot.player().getUUID());
        return swap != null && (boolean) Mods.get(Mods.call(swap, "side", bot.player()), "ready");
    }

    /** Only in these somebody presses the button. */
    private static final java.util.Set<String> CONFIRMS = java.util.Set.of("confirm", "forged", "die");

    /** With coins the sum is counted in money, wherever it is: in a purse or as items. */
    private void settled(String what, Runnable action) {
        if (!coins) {
            scene.step(what, action);
            return;
        }
        Map<Ledger.Kind, Long> before = all();
        action.run();
        Map<Ledger.Kind, Long> after = all();
        // With Quark a right click puts the item at the mouse into a box. Then the sum with everything in the boxes is still the same.
        if (what.equals("click") && Mods.loaded("quark") && !after.equals(before)) Market.compare(Market.unpacked(after), Market.unpacked(before), what + " (content of boxes counted)");
        else Market.compare(after, before, what);
        for (Bot bot : bots) if (bot.online()) Market.mirror(bot, what);
    }

    private Map<Ledger.Kind, Long> all() {
        Map<Ledger.Kind, Long> count = new HashMap<>();
        for (Bot bot : bots) Market.of(bot).forEach((kind, number) -> count.merge(kind, number, Long::sum));
        for (ItemEntity entity : scene.ground()) Market.add(count, entity.getItem(), entity.getItem().getCount());
        return count;
    }

    private static Map<Ledger.Kind, Long> expectedAll(Bot bot, SwapView view) {
        Map<Ledger.Kind, Long> count = Market.of(bot);
        for (SlotUse use : view.own()) Market.add(count, use.item().copyWithCount(1), -use.count());
        for (SlotUse use : view.theirs()) Market.add(count, use.item().copyWithCount(1), use.count());
        Market.money(count, view.theirMoney() - view.money());
        return count;
    }

    /** What nobody has asked for: another purse, or a start of the server with the other money, which ends every trade. */
    private void surprise() {
        Bot bot = bots[random.nextInt(2)];
        if (random.nextInt(3) > 0) {
            CoinTests.purse(bot.player(), random.nextInt(3) == 0 ? 0 : random.nextInt(2100));
            log.add(name(bot) + " has " + CoinTests.purse(bot.player()) + " bronze now");
        } else {
            for (Bot one : bots) if (one.swapId() >= 0) one.leave();
            boolean now = !Currency.current().hasPurse();
            ServerConfig.CURRENCY.set(now ? ServerConfig.Money.COINS : ServerConfig.Money.EMERALDS);
            CoinTests.restart(scene.level.getServer());
            log.add(now ? "coins are turned on" : "coins are turned off");
            // The item at the mouse went back past the menu: without this the server would not notice if somebody took it away again within the same tick. A chest is the same.
            for (Bot one : bots) { one.player().containerMenu.broadcastChanges(); one.read(); }
        }
        if (random.nextBoolean()) step("a tick", () -> scene.pass(1));
    }

    private ItemStack item() {
        if (coins && random.nextInt(4) == 0) return CoinTests.coins(List.of(Coins.BRONZE, Coins.SILVER, Coins.GOLD).get(random.nextInt(3)), 1 + random.nextInt(20));
        ItemStack stack = switch (random.nextInt(9)) {
            case 0, 1 -> new ItemStack(Items.WHEAT, 1 + random.nextInt(64));
            case 2, 3 -> new ItemStack(Items.EMERALD, 1 + random.nextInt(64));
            case 4 -> switch (random.nextInt(3)) {
                case 0 -> Deals.box(new ItemStack(Items.DIAMOND, 1 + random.nextInt(3)));
                case 1 -> BoxTests.emptyBox();
                default -> BoxTests.elsewhere("Pack " + random.nextInt(3));
            };
            case 5 -> InventoryTests.named("N" + random.nextInt(3));
            case 6 -> new ItemStack(Items.IRON_PICKAXE);
            case 7 -> new ItemStack(Items.ENDER_PEARL, 1 + random.nextInt(16));
            default -> new ItemStack(Items.COBBLESTONE, 64);
        };
        if (stack.isDamageableItem()) stack.setDamageValue(random.nextInt(3));
        return stack;
    }

    private final boolean[] wasHidden = new boolean[2];
    private final int[] packets = new int[2];

    private void prepare() {
        wasHidden[0] = wasHidden[1] = false;
        scene.clearGround();
        com.drehverschluss.tradescope.swap.Swaps.clear();
        if (coins) {
            ServerConfig.PURSE_LIMIT.set(random.nextInt(3) == 0 ? 20 : 99_999);
            CoinTests.on(scene.level.getServer());
            for (Bot bot : bots) CoinTests.purse(bot.player(), random.nextInt(2100));
        }
        for (Bot bot : bots) {
            bot.player().getInventory().clearContent();
            bot.settings(true, random.nextInt(4) > 0);
            int filled = random.nextInt(3) == 0 ? 97 : 40;
            for (int slot = 0; slot < 36; slot++) if (random.nextInt(100) < filled) bot.set(slot, item());
            bot.tick();
        }
        open();
    }

    private void open() {
        log.add("a trade begins");
        for (Bot bot : bots) bot.goHome();
        SwapTests.open(scene, bots[0], bots[1]);
    }

    private String name(Bot bot) {
        return bot == bots[0] ? "A" : "B";
    }

    private void step() {
        steps++;
        if (bots[0].swapId() < 0 || bots[1].swapId() < 0) {
            open();
            secret(); // whoever has the ticks from the beginning has seen something by now
            return;
        }
        if (random.nextInt(12) == 0) fillOrEmpty();
        if (coins && random.nextInt(9) == 0) surprise();
        Bot bot = bots[random.nextInt(2)];
        if (random.nextInt(8) == 0) click(bot);
        int choice = random.nextInt(100);
        if (coins && choice >= 82 && choice < 86) choice = 0; // a worn tool is counted by the other sum only
        if (choice < 24) offer(bot);
        else if (choice < 40) pass(SwapTests.QUIET);
        else if (choice < 46) pass(random.nextInt(SwapTests.QUIET));
        else if (choice < 74) confirm(bot, random.nextInt(4) > 0);
        else if (choice < 82) move(bot);
        else if (choice < 86) wear(bot);
        else if (choice < 90) drop(bot);
        else if (choice < 93) pickUp(bot);
        else if (choice < 95) forged(bot);
        else if (choice < 97) step("leave", () -> { log.add(name(bot) + " leaves"); bot.leave(); });
        else if (choice < 98) die(bot);
        else if (choice < 99) step("tick", () -> { boolean agreed = random.nextInt(3) > 0; log.add(name(bot) + (agreed ? " wants to show" : " hides")); bot.agree(agreed); });
        else step("showing", () -> { log.add(name(bot) + " shows something"); bot.show(random.nextInt(40) - 2); });
        secret();
    }

    /** As long as not both have ticked it, nothing of the other inventory arrives. */
    private void secret() {
        for (int i = 0; i < 2; i++) {
            bots[i].read();
            var client = bots[i].client;
            boolean hidden = client.view == null || !client.view.shown();
            if (hidden && client.view != null) Scene.check(client.view.theirs().stream().allMatch(use -> use.slot() == -1), "slots of an inventory that is hidden: " + client.view.theirs());
            if (hidden && wasHidden[i]) Scene.same(client.inventoryPackets, packets[i], "packets with an inventory that is hidden");
            wasHidden[i] = hidden;
            packets[i] = client.inventoryPackets;
        }
    }

    /** Somebody fills a backpack or empties it: the item stays the same. */
    private void fillOrEmpty() {
        String name = "Pack " + random.nextInt(3);
        boolean full = random.nextBoolean();
        log.add(name + (full ? " is full now" : " is empty now"));
        BoxTests.fill(name, full);
    }

    private void pass(int ticks) {
        log.add(ticks + " ticks");
        step("time", () -> scene.pass(ticks));
    }

    private void offer(Bot bot) {
        List<SlotUse> uses = new ArrayList<>();
        for (int n = random.nextInt(5); n > 0; n--) {
            int slot = random.nextInt(36);
            ItemStack stack = bot.item(slot);
            if (!stack.isEmpty()) uses.add(new SlotUse(slot, 1 + random.nextInt(stack.getCount()), stack.copyWithCount(1)));
        }
        log.add(name(bot) + " offers " + uses);
        if (random.nextInt(5) == 0) move(bot); // before it arrives
        long money = !coins || random.nextInt(4) == 0 ? 0 : random.nextInt(4) == 0 ? CoinTests.owned(bot.player()) + random.nextInt(3) - 1 : 1 + random.nextInt(900);
        List<Chosen> amount = money <= 0 ? List.of() : Currency.current().hasPurse() ? Bot.amount(money) : List.of(new Chosen(CoinTests.coin(Coins.BRONZE), 5));
        if (coins) log.add("  and " + amount);
        step("offer", () -> bot.offerMoney(uses, amount));
    }

    private void forged(Bot bot) {
        int odd = random.nextInt(60) - 12, count = random.nextBoolean() ? random.nextInt(200) - 50 : Integer.MAX_VALUE;
        log.add(name(bot) + " forges slot " + odd + " count " + count);
        step("forged", () -> {
            bot.offer(List.of(new SlotUse(odd, count, item()), new SlotUse(odd, count, item())));
            bot.confirm(random.nextInt(50) - 5, random.nextBoolean());
            bot.point(odd);
        });
    }

    /** What a player owns after a trade that both have agreed to, by adding and subtracting what the screens show. */
    private void confirm(Bot bot, boolean both) {
        Bot other = bot == bots[0] ? bots[1] : bots[0];
        for (Bot each : bots) putDown(each);
        for (Bot each : bots) if (each.swapId() < 0) return;
        for (Bot each : bots) each.read();
        SwapView view = bot.client.view, theirs = other.client.view;
        long finished = done(bot);
        List<Map<Ledger.Kind, Long>> all = coins ? List.of(expectedAll(bot, view), expectedAll(other, theirs)) : List.of();
        Ledger[] expected = {expected(bot, view), expected(other, theirs)};
        boolean change = random.nextInt(8) == 0;
        log.add(name(bot) + (both ? " and the other one confirm" : " confirms") + (change ? ", something changes in between" : "") + ": " + Places.of(view.own()) + " for " + Places.of(view.theirs()));
        step("confirm", () -> {
            bot.confirm(view.state(), true);
            if (change && !bot.item(12).isEmpty()) bot.player().drop(bot.player().getInventory().removeItem(12, 1), false);
            if (both) other.confirm(theirs.state(), true);
        });
        if (done(bot) == finished) return;
        trades++;
        log.add("  traded");
        for (Bot each : bots) Scene.check(each.player().inventoryMenu.getCarried().isEmpty(), "traded with something at the mouse");
        Scene.same(done(bot), finished + 1, "one trade");
        for (List<SlotUse> offer : List.of(view.own(), view.theirs())) Scene.check(offer.stream().noneMatch(use -> BoxTests.isFull(use.item())), "a full box went to the other player: " + offer);
        if (view.money() + view.theirMoney() > 0) paid++;
        if (change) return; // the dropped item makes the simple sum wrong, the step has counted everything
        if (coins) {
            Market.compare(Market.of(bot), all.get(0), "the first one after a trade");
            Market.compare(Market.of(other), all.get(1), "the other one after a trade");
            return;
        }
        String wrong = Ledger.compare(expected[0], Ledger.of(bot.player()), List.of(), null), wrongToo = Ledger.compare(expected[1], Ledger.of(other.player()), List.of(), null);
        Scene.check(wrong == null && wrongToo == null, "not what the screens have shown: " + wrong + " / " + wrongToo);
    }

    private static Ledger expected(Bot bot, SwapView view) {
        Ledger ledger = Ledger.of(bot.player());
        for (SlotUse use : view.own()) ledger.add(use.item().copyWithCount(1), -use.count());
        for (SlotUse use : view.theirs()) ledger.add(use.item().copyWithCount(1), use.count());
        return ledger;
    }

    private static long done(Bot bot) {
        bot.read();
        return bot.client.talk.stream().filter(line -> line.kind() == Kind.DONE).count();
    }

    private void move(Bot bot) {
        int a = random.nextInt(36), b = random.nextInt(36);
        log.add(name(bot) + " swaps slots " + a + " and " + b);
        step("move", () -> { ItemStack stack = bot.item(a); bot.set(a, bot.item(b)); bot.set(b, stack); if (random.nextBoolean()) scene.pass(1); });
    }

    /** An item changes itself. */
    private void wear(Bot bot) {
        for (int slot = random.nextInt(36), n = 0; n < 36; slot = (slot + 1) % 36, n++) {
            ItemStack stack = bot.item(slot);
            if (!stack.isDamageableItem()) continue;
            log.add(name(bot) + " uses the tool in slot " + slot);
            scene.foreign(stack.copy(), -1);
            stack.setDamageValue(stack.getDamageValue() + 1);
            scene.foreign(stack.copy(), 1);
            // the change itself is no step: the items before and after are booked for the next one
            ItemStack worn = stack.copy();
            stack.setDamageValue(stack.getDamageValue() - 1);
            step("wear", () -> { stack.setDamageValue(worn.getDamageValue()); if (random.nextBoolean()) scene.pass(1 + random.nextInt(3)); });
            return;
        }
    }

    /** A click of the game on the own inventory, or a key. Now and then something stays at the mouse. */
    private void click(Bot bot) {
        ClickType type = List.of(ClickType.PICKUP, ClickType.PICKUP, ClickType.PICKUP, ClickType.SWAP, ClickType.THROW, ClickType.PICKUP_ALL).get(random.nextInt(6));
        int slot = random.nextInt(12) == 0 && type == ClickType.PICKUP ? -999 : 9 + random.nextInt(36), button = type == ClickType.SWAP ? random.nextInt(10) == 0 ? 40 : random.nextInt(9) : random.nextInt(2);
        log.add(name(bot) + " clicks " + type + " " + button + " on slot " + slot);
        step("click", () -> { bot.click(slot, button, type); if (random.nextInt(3) == 0) scene.pass(1); });
    }

    /** Most players put it down before they agree. */
    private void putDown(Bot bot) {
        if (bot.player().inventoryMenu.getCarried().isEmpty() || random.nextInt(4) == 0) return;
        for (int slot = 9; slot < 45; slot++) if (!bot.player().inventoryMenu.getSlot(slot).hasItem()) {
            int at = slot;
            log.add(name(bot) + " puts down what is at the mouse at slot " + slot);
            step("put down", () -> bot.click(at, 0, ClickType.PICKUP));
            return;
        }
    }

    private void drop(Bot bot) {
        bot.player().getInventory().selected = random.nextInt(9);
        log.add(name(bot) + " drops from slot " + bot.player().getInventory().selected);
        step("drop", () -> bot.drop(random.nextBoolean()));
    }

    private void pickUp(Bot bot) {
        log.add(name(bot) + " picks up everything");
        step("pick up", () -> { for (ItemEntity entity : scene.ground()) { entity.setNoPickUpDelay(); entity.playerTouch(bot.player()); } });
    }

    private void die(Bot bot) {
        log.add(name(bot) + " dies");
        step("die", () -> { bot.confirm(); bot.die(); bot.confirm(); });
        bot.respawn();
        bot.tick();
        scene.pass(1);
        for (Bot each : bots) Scene.check(each.swapId() < 0, "the trade goes on after a death");
        bot.settings(true, true);
    }
}

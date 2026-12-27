package com.drehverschluss.tradescope.test;

import com.drehverschluss.tradescope.config.ServerConfig;
import com.drehverschluss.tradescope.network.swap.SwapTalk.Kind;
import com.drehverschluss.tradescope.network.swap.SwapView;
import com.drehverschluss.tradescope.swap.Places;
import com.drehverschluss.tradescope.trade.SlotUse;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.world.entity.item.ItemEntity;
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

    private RandomSwaps(Scene scene) {
        this.scene = scene;
        bots = new Bot[] {scene.bot(), scene.bot()};
    }

    static void register() {
        TestList.add("i_random_swaps", scene -> {
            ServerConfig.LOG_TRADES.set(false); // thousands of lines would be the slowest part
            try {
                new RandomSwaps(scene).run();
            } finally {
                ServerConfig.LOG_TRADES.set(true);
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
                scene.step("the end", () -> { bots[0].leave(); bots[1].leave(); });
            } catch (GameTestAssertException e) {
                throw new GameTestAssertException("sequence with seed " + (SEED + i) + ": " + e.getMessage() + "\n  " + String.join("\n  ", log));
            } catch (RuntimeException e) {
                throw new IllegalStateException("sequence with seed " + (SEED + i) + "\n  " + String.join("\n  ", log), e);
            }
        }
        TestMod.LOG.info("[INFO] {} random sequences of trades between players with {} steps and {} finished trades, first seed {}", SEQUENCES, steps, trades, SEED);
        Scene.check(trades >= SEQUENCES / 3, "too few finished trades to prove anything: " + trades);
    }

    private ItemStack item() {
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
        Bot bot = bots[random.nextInt(2)];
        int choice = random.nextInt(100);
        if (choice < 24) offer(bot);
        else if (choice < 40) pass(SwapTests.QUIET);
        else if (choice < 46) pass(random.nextInt(SwapTests.QUIET));
        else if (choice < 74) confirm(bot, random.nextInt(4) > 0);
        else if (choice < 82) move(bot);
        else if (choice < 86) wear(bot);
        else if (choice < 90) drop(bot);
        else if (choice < 93) pickUp(bot);
        else if (choice < 95) forged(bot);
        else if (choice < 97) scene.step("leave", () -> { log.add(name(bot) + " leaves"); bot.leave(); });
        else if (choice < 98) die(bot);
        else if (choice < 99) scene.step("tick", () -> { boolean agreed = random.nextInt(3) > 0; log.add(name(bot) + (agreed ? " wants to show" : " hides")); bot.agree(agreed); });
        else scene.step("showing", () -> { log.add(name(bot) + " shows something"); bot.show(random.nextInt(40) - 2); });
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
        scene.step("time", () -> scene.pass(ticks));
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
        scene.step("offer", () -> bot.offer(uses));
    }

    private void forged(Bot bot) {
        int odd = random.nextInt(60) - 12, count = random.nextBoolean() ? random.nextInt(200) - 50 : Integer.MAX_VALUE;
        log.add(name(bot) + " forges slot " + odd + " count " + count);
        scene.step("forged", () -> {
            bot.offer(List.of(new SlotUse(odd, count, item()), new SlotUse(odd, count, item())));
            bot.confirm(random.nextInt(50) - 5, random.nextBoolean());
            bot.point(odd);
        });
    }

    /** What a player owns after a trade that both have agreed to, by adding and subtracting what the screens show. */
    private void confirm(Bot bot, boolean both) {
        Bot other = bot == bots[0] ? bots[1] : bots[0];
        for (Bot each : bots) each.read();
        SwapView view = bot.client.view, theirs = other.client.view;
        long finished = done(bot);
        Ledger[] expected = {expected(bot, view), expected(other, theirs)};
        boolean change = random.nextInt(8) == 0;
        log.add(name(bot) + (both ? " and the other one confirm" : " confirms") + (change ? ", something changes in between" : "") + ": " + Places.of(view.own()) + " for " + Places.of(view.theirs()));
        scene.step("confirm", () -> {
            bot.confirm(view.state(), true);
            if (change && !bot.item(12).isEmpty()) bot.player().drop(bot.player().getInventory().removeItem(12, 1), false);
            if (both) other.confirm(theirs.state(), true);
        });
        if (done(bot) == finished) return;
        trades++;
        log.add("  traded");
        Scene.same(done(bot), finished + 1, "one trade");
        for (List<SlotUse> offer : List.of(view.own(), view.theirs())) Scene.check(offer.stream().noneMatch(use -> BoxTests.isFull(use.item())), "a full box went to the other player: " + offer);
        if (change) return; // the dropped item makes the simple sum wrong, the step has counted everything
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
        scene.step("move", () -> { ItemStack stack = bot.item(a); bot.set(a, bot.item(b)); bot.set(b, stack); if (random.nextBoolean()) scene.pass(1); });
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
            scene.step("wear", () -> { stack.setDamageValue(worn.getDamageValue()); if (random.nextBoolean()) scene.pass(1 + random.nextInt(3)); });
            return;
        }
    }

    private void drop(Bot bot) {
        bot.player().getInventory().selected = random.nextInt(9);
        log.add(name(bot) + " drops from slot " + bot.player().getInventory().selected);
        scene.step("drop", () -> bot.drop(random.nextBoolean()));
    }

    private void pickUp(Bot bot) {
        log.add(name(bot) + " picks up everything");
        scene.step("pick up", () -> { for (ItemEntity entity : scene.ground()) { entity.setNoPickUpDelay(); entity.playerTouch(bot.player()); } });
    }

    private void die(Bot bot) {
        log.add(name(bot) + " dies");
        scene.step("die", () -> { bot.confirm(); bot.die(); bot.confirm(); });
        bot.respawn();
        bot.tick();
        scene.pass(1);
        for (Bot each : bots) Scene.check(each.swapId() < 0, "the trade goes on after a death");
        bot.settings(true, true);
    }
}

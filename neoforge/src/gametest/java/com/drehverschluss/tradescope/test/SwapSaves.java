package com.drehverschluss.tradescope.test;

import com.drehverschluss.tradescope.swap.Swaps;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.concurrent.ThreadLocalRandom;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * Two players swap a diamond for an emerald again and again, in one or the other direction, sometimes with something at the mouse, without any money, on a server that dies in the middle of it: testSaves with
 * -Ptradescope.only=swaps. Nothing else ever saves here, so whatever is left after a crash was saved by the trade itself.
 */
final class SwapSaves {
    private static final int EACH = 300;
    private static final Path LAST = Path.of("last.txt");
    private static int tick, checks, failures, trades;

    private SwapSaves() {}

    private static int count(Bot bot, Item item) {
        return bot.player().getInventory().countItem(item);
    }

    private static void check(String what, boolean fine) {
        checks++;
        if (fine) return;
        failures++;
        TestMod.LOG.error("[FAIL] {}", what);
    }

    /** What the last finished trade has left. In one step, the server can die here as well. */
    private static void note(int diamonds) {
        try {
            Path next = Path.of("next.txt");
            Files.writeString(next, "" + diamonds);
            Files.move(next, LAST, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    static void tick(MinecraftServer server) {
        if (++tick != 40) return;
        boolean first = !Files.exists(LAST);
        BlockPos place = new BlockPos(8, -60, 8);
        Bot a = new Bot(server.overworld(), "Diamonds", place.getBottomCenter(), true), b = new Bot(server.overworld(), "Emeralds", place.east(2).getBottomCenter(), true);
        if (first) {
            for (Bot bot : new Bot[] {a, b}) {
                bot.player().getInventory().clearContent();
                for (int slot = 0, left = EACH; left > 0; slot++, left -= 64) bot.set(slot, new ItemStack(bot == a ? Items.DIAMOND : Items.EMERALD, Math.min(64, left)));
            }
            server.saveEverything(true, true, true);
            note(EACH);
        }
        for (Bot bot : new Bot[] {a, b}) check(bot.player().getScoreboardName() + " has something for everything: " + count(bot, Items.DIAMOND) + " and " + count(bot, Items.EMERALD), count(bot, Items.DIAMOND) + count(bot, Items.EMERALD) == EACH);
        int diamonds = count(a, Items.DIAMOND) + count(b, Items.DIAMOND), last;
        try {
            last = Integer.parseInt(Files.readString(LAST));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        check("the trades were saved at once: " + count(a, Items.DIAMOND) + " diamonds, " + last + " after the last trade", Math.abs(count(a, Items.DIAMOND) - last) <= 1);
        if (diamonds != EACH) TestMod.LOG.info("[INFO] the server has died between the two files: {} diamonds instead of {}", diamonds, EACH);
        int wait = ThreadLocalRandom.current().nextInt(500, 2500);
        Thread killer = new Thread(() -> {
            try {
                Thread.sleep(wait);
            } catch (InterruptedException e) {
                // then at once
            }
            TestMod.LOG.info("[RESULT] swaps: {} checks, {} failures; {} trades, {} diamonds in both files at the start", checks, failures, trades, diamonds);
            Runtime.getRuntime().halt(0);
        });
        killer.start();
        for (; ; ) {
            boolean there = ThreadLocalRandom.current().nextInt(3) > 0;
            if (trades == 1) measure(a, b);
            swap(a, there ? Items.DIAMOND : Items.EMERALD, b, there ? Items.EMERALD : Items.DIAMOND);
            note(count(a, Items.DIAMOND));
        }
    }

    /** How long the server saves the second one, that is the time in which only the first one has traded. */
    private static void measure(Bot a, Bot b) {
        long[] times = new long[20];
        for (int i = 0; i < times.length; i++) {
            a.set(35, new ItemStack(Items.STICK, i + 1)); // or the file is the same as before
            com.drehverschluss.tradescope.stall.PlayerFile.save(a.player());
            long from = System.nanoTime();
            com.drehverschluss.tradescope.stall.PlayerFile.save(b.player());
            times[i] = (System.nanoTime() - from) / 10_000;
        }
        java.util.Arrays.sort(times);
        TestMod.LOG.info("[INFO] between the two files: {} ms usually, {} ms at most", times[times.length / 2] / 100.0, times[times.length - 1] / 100.0);
        trades++;
    }

    private static int slot(Bot bot, Item item) {
        for (int slot = 0; slot < 36; slot++) if (bot.item(slot).is(item)) return slot;
        return -1;
    }

    private static void swap(Bot a, Item gives, Bot b, Item gets) {
        int one = slot(a, gives), other = slot(b, gets);
        if (one < 0 || other < 0) return;
        Swaps.clear();
        a.settings(true, true);
        b.settings(true, true);
        a.ask(b);
        b.ask(a);
        a.offer(one, 1);
        b.offer(other, 1);
        for (int i = 0; i < SwapTests.QUIET; i++) Swaps.tick();
        // One of three times something hangs at the mouse, and nothing is exchanged before it is put down and the player agrees. The files are never written in between.
        boolean holds = ThreadLocalRandom.current().nextInt(3) == 0;
        int held = other == 0 ? 1 : 0;
        a.confirm();
        ItemStack had = b.item(held).copy();
        if (holds) b.click(held < 9 ? 36 + held : held, 0, net.minecraft.world.inventory.ClickType.PICKUP);
        ItemStack seen = b.player().containerMenu.getCarried().copy(); // an empty slot has nothing for the mouse, then they can trade
        b.confirm();
        if (holds) {
            for (int i = 0; i < 3; i++) Swaps.tick();
            if (SwapTests.traded(a)) { boolean empty = seen.isEmpty(); TestMod.LOG.info("[INFO] traded, at the mouse was {}, slot {} had {}", seen, held, had); check("exchanged with something at the mouse: " + seen, empty); }
            b.click(held < 9 ? 36 + held : held, 0, net.minecraft.world.inventory.ClickType.PICKUP);
            b.confirm();
            Swaps.tick();
        }
        if (SwapTests.traded(a)) trades++;
        a.leave();
    }
}

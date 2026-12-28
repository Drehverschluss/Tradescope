package com.drehverschluss.tradescope.test;

import com.drehverschluss.tradescope.stall.StallData;
import com.drehverschluss.tradescope.stall.StallEntity;
import com.drehverschluss.tradescope.stall.StallStatistics;
import com.drehverschluss.tradescope.stall.StallTotals;
import com.drehverschluss.tradescope.stall.Stalls;
import com.mojang.authlib.GameProfile;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.stats.Stats;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;

/**
 * Sales while nobody is there, on a server that dies in the middle of saving again and again, see testSaves in neoforge/build.gradle, -Ptradescope.only=statistics. Beside every stall
 * stands a chest with the number of its sales, changed in the same tick. After every start chest, stall and totals say the same, and the owner has exactly as many sales as all of them.
 */
final class StatisticSaves {
    private static final int STALLS = 20;
    private static final String NAME = "Seller";
    private static final UUID OWNER = UUIDUtil.createOfflinePlayerUUID(NAME);
    private static final Path BUILT = Path.of("built.txt");
    private static int tick, checks, failures, behind;
    private static Map<Object, Long> atStart = new HashMap<>();

    private StatisticSaves() {}

    private static ChunkPos chunk(int index) {
        return new ChunkPos(40 + index % 5 * 3, 40 + index / 5 * 3);
    }

    private static BlockPos middle(int index) {
        return chunk(index).getBlockAt(7, -60, 7);
    }

    private static Map<?, ?> totals(MinecraftServer server) {
        return (Map<?, ?>) Mods.get(Mods.call(StallTotals.class, "of", server), "tallies");
    }

    private static long sales(Object tally) {
        return tally == null ? 0 : (long) Mods.get(tally, "sales");
    }

    static void tick(MinecraftServer server) {
        ServerLevel level = server.overworld();
        ThreadLocalRandom random = ThreadLocalRandom.current();
        tick++;
        if (tick == 1) {
            totals(server).forEach((id, tally) -> atStart.put(id, sales(tally))); // before any stall is loaded
            for (int i = 0; i < STALLS; i++) force(level, i, true);
        } else if (tick == 20 && !Files.exists(BUILT)) {
            for (int i = 0; i < STALLS; i++) {
                level.setBlock(middle(i).east(5), Blocks.CHEST.defaultBlockState(), 2);
                Stalls.place(level, middle(i), Direction.NORTH, StallData.NEW.withOwner(new GameProfile(OWNER, NAME)).withKeeper(StallData.Keeper.OWNER));
                sell(server, level, i, 1);
            }
            try {
                Files.writeString(BUILT, "");
            } catch (IOException e) {
                throw new IllegalStateException(e);
            }
            server.saveAllChunks(true, true, true);
        } else if (tick == 130) {
            check(server, level); // by now every stall has said what it knows, that happens every 100 ticks
        } else if (tick > 130 && tick < 180) {
            for (int i = 0; i < 6; i++) sell(server, level, random.nextInt(STALLS), random.nextInt(1, 4));
            if (tick == 150) for (int i = 0; i < STALLS / 2; i++) force(level, i, false); // unloaded, so only their chunks are saved
        } else if (tick == 180) {
            TestMod.LOG.info("[RESULT] statistics: {} checks, {} failures, {} stalls were ahead of the totals at the start", checks, failures, behind);
            int wait = random.nextInt(150);
            Thread killer = new Thread(() -> {
                try {
                    Thread.sleep(wait);
                } catch (InterruptedException e) {
                    // then at once
                }
                Runtime.getRuntime().halt(0);
            });
            killer.start();
            for (int round = 0; round < 1000; round++) {
                for (int i = STALLS / 2; i < STALLS; i++) sell(server, level, i, 1);
                server.saveAllChunks(true, round % 2 == 0, true);
                StallTotals.tick(server); // the end of the tick
            }
        }
    }

    private static void force(ServerLevel level, int index, boolean on) {
        level.setChunkForced(chunk(index).x, chunk(index).z, on);
        if (on) level.getChunk(chunk(index).x, chunk(index).z);
    }

    private static StallEntity stall(ServerLevel level, int index) {
        return level.isLoaded(middle(index)) && level.getBlockEntity(middle(index)) instanceof StallEntity stall ? stall : null;
    }

    private static void sell(MinecraftServer server, ServerLevel level, int index, int bundles) {
        StallEntity stall = stall(level, index);
        if (stall == null) return;
        Mods.call(stall, "countSale", OWNER, bundles, 2L * bundles);
        ItemStack paper = new ItemStack(Items.PAPER);
        paper.set(DataComponents.CUSTOM_NAME, Component.literal("" + sales(Mods.call(stall, "tally"))));
        ((ChestBlockEntity) level.getBlockEntity(middle(index).east(5))).setItem(0, paper);
        Mods.call(Mods.call(StallTotals.class, "of", server), "note", server, stall);
    }

    private static void same(String what, long actual, long expected) {
        checks++;
        if (actual == expected) return;
        failures++;
        TestMod.LOG.error("[FAIL] {}: {}, expected {}", what, actual, expected);
    }

    private static void check(MinecraftServer server, ServerLevel level) {
        long all = 0;
        for (int i = 0; i < STALLS; i++) {
            StallEntity stall = stall(level, i);
            if (stall == null) {
                same("the stall is there", 0, 1);
                continue;
            }
            Object tally = Mods.call(stall, "tally");
            long sold = sales(tally), chest = Long.parseLong(((ChestBlockEntity) level.getBlockEntity(middle(i).east(5))).getItem(0).getHoverName().getString());
            same("stall and chest", sold, chest);
            same("stall and totals", sales(totals(server).get(Mods.get(tally, "id"))), sold);
            if (atStart.getOrDefault(Mods.get(tally, "id"), 0L) < sold) behind++;
            all += sold;
        }
        // The owner comes three times. What the statistics said the last time never gets less.
        for (int i = 0; i < 3; i++) {
            Bot owner = new Bot(level, NAME, middle(0).getBottomCenter(), true);
            int now = owner.player().getStats().getValue(Stats.CUSTOM.get(StallStatistics.SALES)), emeralds = owner.player().getStats().getValue(Stats.CUSTOM.get(StallStatistics.EMERALDS));
            same("the owner, time " + i, Math.max(now, all), now);
            same("emeralds, time " + i, emeralds, 2L * now);
            if (now > all) TestMod.LOG.info("[INFO] {} sales were taken back by the crash after the owner had them: {} in the statistics, {} in the stalls", now - all, now, all);
            owner.disconnect();
        }
    }
}

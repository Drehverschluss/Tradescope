package com.drehverschluss.tradescope.test;

import com.drehverschluss.tradescope.stall.StallData;
import com.drehverschluss.tradescope.stall.StallEntity;
import com.drehverschluss.tradescope.stall.StallProgress;
import com.drehverschluss.tradescope.stall.Stalls;
import com.mojang.authlib.GameProfile;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.stream.Collectors;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;

/**
 * 100 full stalls on a dedicated server that starts again and again, see saves in neoforge/build.gradle. Each has a chest in the same chunk with a number, and what lies in the
 * stall belongs to this number. Both change in the same tick, so they have to fit together after every start, also if the server died in the middle of saving: a stall is
 * as safe as a chest. After a normal stop the numbers are the last ones as well.
 */
final class StallSaves {
    private static final int STALLS = 100;
    private static final Path NOTE = Path.of("saved_numbers.txt"), BUILT = Path.of("built.txt");
    private static final UUID OWNER = UUID.fromString("7f5cd0c5-6d5c-4c53-9c6f-0b8c1f0a7a11");
    private static final int[] NUMBERS = new int[STALLS];
    private static int tick, unloaded;
    /** The start that has built everything. It ends normally: what was never written once is gone after a crash, chests as well, and proves nothing. */
    private static boolean first;

    private StallSaves() {}

    private static ChunkPos chunk(int index) {
        return new ChunkPos(40 + index % 10 * 3, 40 + index / 10 * 3);
    }

    private static BlockPos middle(int index) {
        return chunk(index).getBlockAt(7, -60, 7);
    }

    static void tick(MinecraftServer server) {
        ServerLevel level = server.overworld();
        ThreadLocalRandom random = ThreadLocalRandom.current();
        tick++;
        if (tick == 1) {
            for (int i = 0; i < STALLS; i++) force(level, i, true);
        } else if (tick == 20) { // C2ME hands over block entities some ticks after the chunk, chests as well
            if (Files.exists(BUILT)) check(level, "start", true);
            else {
                first = true;
                for (int i = 0; i < STALLS; i++) build(level, i);
                write(BUILT, "");
            }
        } else if (tick > 20 && tick < 100) {
            for (int i = 0; i < 12; i++) change(level, random.nextInt(tick >= 40 ? STALLS / 2 : 0, STALLS), random.nextInt(100_000));
            if (tick % 3 == 0) turn(level, random.nextInt(tick >= 40 ? STALLS / 2 : 0, STALLS));
            if (tick == 40) for (int i = 0; i < STALLS / 2; i++) force(level, i, false);
            if (tick % 25 == 0) server.saveAllChunks(true, false, true);
        } else if (tick == 100) {
            for (int i = 0; i < STALLS / 2; i++) if (!level.getChunkSource().hasChunk(chunk(i).x, chunk(i).z)) unloaded++;
            for (int i = 0; i < STALLS / 2; i++) force(level, i, true);
        } else if (tick == 120) {
            check(level, "unloaded and loaded again", false);
        } else if (tick == 130) {
            for (int i = 0; i < STALLS; i++) change(level, i, random.nextInt(100_000));
            if (first || random.nextInt(5) < 2) {
                write(NOTE, Arrays.stream(NUMBERS).mapToObj(String::valueOf).collect(Collectors.joining(",")));
                result("normal stop");
                server.halt(false);
            } else {
                result("dies while saving");
                int wait = random.nextInt(120);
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
                    for (int i = 0; i < STALLS; i++) change(level, i, random.nextInt(100_000));
                    server.saveAllChunks(true, round % 2 == 0, true);
                }
            }
        }
    }

    private static void force(ServerLevel level, int index, boolean on) {
        level.setChunkForced(chunk(index).x, chunk(index).z, on);
        if (on) level.getChunk(chunk(index).x, chunk(index).z);
    }

    private static void build(ServerLevel level, int index) {
        level.setBlock(middle(index).east(5), Blocks.CHEST.defaultBlockState(), 2);
        StallEntity stall = Stalls.place(level, middle(index), Direction.NORTH, StallData.NEW.withTier(1 + index % 5).withOwner(new GameProfile(OWNER, "Saver")).withKeeper(StallData.Keeper.OWNER));
        ItemStack goods = goods(0), sword = new ItemStack(Items.DIAMOND_SWORD);
        sword.set(DataComponents.CUSTOM_NAME, Component.literal("Sword " + index));
        Mods.call(stall.shop(), "add", false, goods, 1, List.of(new ItemStack(Items.EMERALD, 2)), List.of(goods));
        Mods.call(stall.shop(), "add", false, sword, 1, List.of(), List.of(sword));
        change(level, index, index);
    }

    private static ItemStack goods(int number) {
        return new ItemStack(Items.DIAMOND, 1 + number % 64);
    }

    private static StallEntity stall(ServerLevel level, int index) {
        List<StallEntity> found = new ArrayList<>();
        for (BlockPos pos : BlockPos.betweenClosed(middle(index).offset(-3, 0, -3), middle(index).offset(3, 0, 3))) if (level.getBlockEntity(pos) instanceof StallEntity stall) found.add(stall);
        return found.size() == 1 ? found.getFirst() : null;
    }

    private static void change(ServerLevel level, int index, int number) {
        StallEntity stall = stall(level, index);
        if (stall == null) return; // reported by the check
        ItemStack paper = new ItemStack(Items.PAPER);
        paper.set(DataComponents.CUSTOM_NAME, Component.literal("" + number));
        ((ChestBlockEntity) level.getBlockEntity(middle(index).east(5))).setItem(0, paper);
        Mods.call(stall.shop(), "hold", stall.shop().rows().getFirst(), List.of(goods(number)));
        Mods.call(stall.shop(), "setEarnings", List.of(new ItemStack(Items.EMERALD, 1 + number / 64 % 64)));
        Mods.call(stall, "setProgress", new StallProgress(stall.progress().tier(), number));
        NUMBERS[index] = number;
    }

    private static void turn(ServerLevel level, int index) {
        StallEntity stall = stall(level, index);
        if (stall != null) Stalls.turn(stall, stall.facing().getClockWise());
    }

    private static void check(ServerLevel level, String when, boolean started) {
        String note = started ? read() : null;
        String[] last = note == null ? null : note.split(",");
        int wrong = 0;
        for (int i = 0; i < STALLS; i++) {
            StallEntity stall = stall(level, i);
            ItemStack paper = level.getBlockEntity(middle(i).east(5)) instanceof ChestBlockEntity chest ? chest.getItem(0) : ItemStack.EMPTY;
            int number = paper.isEmpty() ? -1 : Integer.parseInt(paper.getHoverName().getString());
            String problem = stall == null ? number < 0 ? "chest and stall are both gone" : "ONLY THE STALL is gone" : number < 0 ? "only the chest is gone" : problem(stall, i, number);
            if (problem == null && last != null && number != Integer.parseInt(last[i])) problem = "older than the last stop";
            if (problem == null && !started && number != NUMBERS[i]) problem = "older than before";
            NUMBERS[i] = number;
            if (problem == null) continue;
            wrong++;
            TestMod.LOG.error("[FAIL] saves, {}: stall {} with number {}: {}", when, i, number, problem);
        }
        TestMod.LOG.info("[INFO] saves, {}{}: {} stalls checked, {} wrong", when, started ? last == null ? " after a crash" : " after a normal stop" : " (" + unloaded + " chunks were gone)", STALLS, wrong);
    }

    private static String problem(StallEntity stall, int index, int number) {
        var rows = stall.shop().rows();
        if (rows.size() != 2) return rows.size() + " rows";
        if (!ItemStack.listMatches(rows.getFirst().held(), List.of(goods(number)))) return "goods " + rows.getFirst().held();
        if (!ItemStack.listMatches(rows.getFirst().price(), List.of(new ItemStack(Items.EMERALD, 2)))) return "price " + rows.getFirst().price();
        if (rows.getLast().held().isEmpty() || !rows.getLast().held().getFirst().getHoverName().getString().equals("Sword " + index)) return "sword " + rows.getLast();
        if (!ItemStack.listMatches(stall.shop().earnings(), List.of(new ItemStack(Items.EMERALD, 1 + number / 64 % 64)))) return "earnings " + stall.shop().earnings();
        if (!OWNER.equals(stall.seller())) return "owner " + stall.look().data();
        return stall.progress().equals(new StallProgress(1 + index % 5, number)) ? null : "progress " + stall.progress();
    }

    private static void result(String how) {
        TestMod.LOG.info("[RESULT] saves: {}", how);
    }

    private static void write(Path file, String text) {
        try {
            Files.writeString(file, text);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** Null after a crash. Only once. */
    private static String read() {
        try {
            if (!Files.exists(NOTE)) return null;
            String text = Files.readString(NOTE);
            Files.delete(NOTE);
            return text;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}

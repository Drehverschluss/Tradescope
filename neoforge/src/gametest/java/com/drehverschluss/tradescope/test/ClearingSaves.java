package com.drehverschluss.tradescope.test;

import com.drehverschluss.tradescope.mixin.PlayerListAccessor;
import com.drehverschluss.tradescope.stall.Clearing;
import com.drehverschluss.tradescope.stall.StallData;
import com.drehverschluss.tradescope.stall.StallEntity;
import com.drehverschluss.tradescope.stall.StallProgress;
import com.drehverschluss.tradescope.stall.Stalls;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.locks.ReentrantLock;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.npc.VillagerProfession;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.entity.EntityTypeTest;
import net.minecraft.world.phys.Vec3;

/**
 * Stalls are cleared away and collected all the time while the server saves and dies at any moment: -Ptradescope.only=clearing for runTestSaves, again and again with the same
 * folder. The world, villagers, players and the storage are in different files. After every start each stall, its goods and its villager have to be there exactly once.
 */
final class ClearingSaves {
    private static final int STALLS = 10, GOODS = 10;
    private static final Path BUILT = Path.of("built.txt"), STOPPED = Path.of("stopped.txt");
    /** Building everything up again is no part of the test: nobody dies while this is held. */
    private static final ReentrantLock BUILDING = new ReentrantLock();
    private static final StallProgress[] NUMBERS = new StallProgress[STALLS];
    private static int tick, cleared, collected, rounds, deathTick, pause;
    private static Bot owner;

    private ClearingSaves() {}

    /** On both sides of a chunk border. */
    private static BlockPos main(int index) {
        return new ChunkPos(40 + index % 4 * 2, 40 + index / 4 * 2).getBlockAt(index % 2 == 0 ? 7 : 15, -60, index % 3 == 0 ? 15 : 7);
    }

    /** Places to collect, in different chunks. */
    private static Vec3 place(int index) {
        return Vec3.atBottomCenterOf(new ChunkPos(39 + index % 3 * 3, 38 + index / 3 * 8).getBlockAt(index % 2 == 0 ? 8 : 0, -60, 8));
    }

    static void tick(MinecraftServer server) {
        ServerLevel level = server.overworld();
        ThreadLocalRandom random = ThreadLocalRandom.current();
        tick++;
        if (tick == 1) {
            for (int i = 0; i < STALLS; i++) NUMBERS[i] = new StallProgress(5, 1000 + i);
            for (int x = 37; x <= 49; x++) for (int z = 36; z <= 48; z++) level.setChunkForced(x, z, true);
            deathTick = random.nextInt(65, 500);
            pause = new int[] {1, 5, 20}[random.nextInt(3)];
        } else if (tick == 40) {
            boolean again = Files.exists(BUILT);
            owner = new Bot(level, "Keeper", place(0), again);
            if (again) check(level);
            build(level);
            write(BUILT);
        } else if (tick > 40) {
            if (tick == deathTick) {
                TestMod.LOG.info("[RESULT] clearing: {} cleared away, {} times collected, built {} times", cleared, collected, rounds);
                if (random.nextInt(6) == 0) {
                    write(STOPPED);
                    server.halt(false);
                    return;
                }
                int wait = random.nextInt(120);
                Thread killer = new Thread(() -> {
                    try {
                        Thread.sleep(wait);
                    } catch (InterruptedException e) {
                        // then at once
                    }
                    BUILDING.lock();
                    Runtime.getRuntime().halt(0);
                });
                killer.start();
            }
            if (tick % pause == 0 || tick > deathTick) act(level, random);
            if (random.nextInt(15) == 0) server.saveAllChunks(true, false, true);
            if (random.nextInt(15) == 0) ((PlayerListAccessor) server.getPlayerList()).tradescope$save(owner.player());
        }
    }

    private static void act(ServerLevel level, ThreadLocalRandom random) {
        List<StallEntity> standing = java.util.stream.IntStream.range(0, STALLS).mapToObj(i -> stall(level, i)).filter(java.util.Objects::nonNull).toList();
        if (!standing.isEmpty() && random.nextInt(3) > 0) {
            if (Clearing.clear(standing.get(random.nextInt(standing.size()))) == null) cleared++;
        } else if (Clearing.hasSomething(owner.player())) {
            Vec3 place = place(random.nextInt(6));
            owner.player().teleportTo(level, place.x, place.y, place.z, 0, 0);
            if (Clearing.collect(owner.player())) collected++;
        } else if (standing.isEmpty()) build(level);
        owner.read();
    }

    private static StallEntity stall(ServerLevel level, int index) {
        return level.getBlockEntity(main(index)) instanceof StallEntity stall ? stall : null;
    }

    private static ItemStack goods(int index) {
        ItemStack stack = InventoryTests.named("Goods " + index);
        return stack.copyWithCount(Math.min(GOODS, stack.getMaxStackSize()));
    }

    /** Every stall new, and all files know it before anything else happens. */
    private static void build(ServerLevel level) {
        BUILDING.lock();
        try {
            rounds++;
            for (Villager villager : villagers(level)) villager.discard();
            owner.player().getInventory().clearContent();
            ClearingTests.forgetAll(level.getServer());
            for (int i = 0; i < STALLS; i++) {
                if (stall(level, i) != null) Mods.call(Stalls.class, "vanish", stall(level, i));
                StallEntity stall = Stalls.place(level, main(i), Direction.NORTH, StallData.NEW.withTier(5).withOwner(owner.player().getGameProfile()), NUMBERS[i]);
                Mods.call(stall.shop(), "setEarnings", List.of(goods(i)));
                Villager villager = EntityType.VILLAGER.create(level);
                villager.setNoAi(true);
                villager.setVillagerData(villager.getVillagerData().setProfession(VillagerProfession.MASON).setLevel(3));
                villager.setCustomName(Component.literal("Nr " + i));
                Mods.call(stall, "employ", Mods.create("com.drehverschluss.tradescope.stall.StallWorker", stall, villager.saveWithoutId(new CompoundTag()), StallData.MARKET, false));
            }
            level.getServer().saveAllChunks(true, true, true);
            // Fast Async World Save writes the file of a player a moment later: without waiting for it a crash right now would bring back what was collected before.
            com.drehverschluss.tradescope.stall.PlayerFile.save(owner.player());
        } finally {
            BUILDING.unlock();
        }
    }

    private static List<? extends Villager> villagers(ServerLevel level) {
        return level.getEntities(EntityTypeTest.forClass(Villager.class), Entity::isAlive);
    }

    private static void check(ServerLevel level) {
        boolean crashed = true;
        try {
            crashed = !Files.deleteIfExists(STOPPED);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        Object kept = Mods.call(Mods.type("com.drehverschluss.tradescope.stall.KeptStalls"), "find", level.getServer(), owner.player().getUUID());
        List<?> bundles = kept == null ? List.of() : (List<?>) Mods.call(kept, "bundles");
        List<ItemStack> items = new java.util.ArrayList<>(owner.player().getInventory().items);
        List<String> names = new java.util.ArrayList<>(villagers(level).stream().map(one -> one.getName().getString()).toList());
        var ops = level.registryAccess().createSerializationContext(NbtOps.INSTANCE);
        for (Object bundle : bundles) {
            for (Object tag : (List<?>) Mods.call(bundle, "items")) items.add(ItemStack.CODEC.parse(ops, (CompoundTag) tag).getOrThrow());
            for (Object tag : (List<?>) Mods.call(bundle, "villagers")) names.add(Component.Serializer.fromJson(((CompoundTag) tag).getString("CustomName"), level.registryAccess()).getString());
        }
        Map<String, Integer> results = new TreeMap<>();
        for (int i = 0; i < STALLS; i++) {
            StallEntity stall = stall(level, i);
            if (stall != null && stall.worker() != null) names.add(stall.worker().villager().getName().getString());
            ItemStack goods = goods(i);
            StallProgress number = NUMBERS[i];
            String name = "Nr " + i;
            int goodsThere = items.stream().filter(stack -> ItemStack.isSameItemSameComponents(stack, goods)).mapToInt(ItemStack::getCount).sum() + (stall == null ? 0 : stall.shop().earnings().stream().mapToInt(ItemStack::getCount).sum());
            int stalls = (int) items.stream().filter(stack -> number.equals(stack.get(StallProgress.COMPONENT))).count() + (stall == null ? 0 : 1), villagers = (int) names.stream().filter(name::equals).count();
            String result = goodsThere == goods.getCount() && stalls == 1 && villagers == 1 ? "ok, " + (stall != null ? "stands" : "cleared away or collected") : "WRONG";
            results.merge(result, 1, Integer::sum);
            if (!result.startsWith("ok")) TestMod.LOG.error("[FAIL] clearing, number {}: {} of {} goods, {} stalls, {} villagers", i, goodsThere, goods.getCount(), stalls, villagers);
        }
        TestMod.LOG.info("[INFO] clearing, after {}: {}, {} bundles waiting", crashed ? "a crash" : "a normal stop", results, bundles.size());
    }

    private static void write(Path file) {
        try {
            Files.writeString(file, "");
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}

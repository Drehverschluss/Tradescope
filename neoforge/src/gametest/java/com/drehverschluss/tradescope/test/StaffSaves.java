package com.drehverschluss.tradescope.test;

import com.drehverschluss.tradescope.gambler.Gambler;
import com.drehverschluss.tradescope.gambler.OwnTraders;
import com.drehverschluss.tradescope.network.stall.StallRequest.Action;
import com.drehverschluss.tradescope.stall.StallData;
import com.drehverschluss.tradescope.stall.StallEntity;
import com.drehverschluss.tradescope.stall.StallWorkerMenu;
import com.drehverschluss.tradescope.stall.Stalls;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.npc.AbstractVillager;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.npc.VillagerData;
import net.minecraft.world.entity.npc.VillagerProfession;
import net.minecraft.world.entity.npc.VillagerType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Villagers go in and out of their stalls all the time while the server saves and dies at any moment: -Ptradescope.only=staff for runTestSaves, again and again with the same folder.
 * Stalls and villagers are in different files. After every start each villager has to be there exactly once.
 * With -Ptradescope.only=gamblers all of them are own traders: half of them the gambler in his shop, the others one of a pack. With gamblers_release both together.
 * With -Ptradescope.only=release they only come in like that, and /tradescope shops release all lets them go again and again, a third of them in chunks nobody has loaded.
 */
final class StaffSaves {
    private static final int STALLS = 36;
    private static final Path BUILT = Path.of("built.txt"), STOPPED = Path.of("stopped.txt");
    private static final boolean RELEASE = System.getProperty("tradescope.only", "").endsWith("release"), GAMBLERS = System.getProperty("tradescope.only", "").startsWith("gamblers");
    private static final Map<String, Integer> refusals = new TreeMap<>();
    private static int waited, tick, moved, into, refused, deathTick, pause = 1, released;
    private static Bot owner;

    private StaffSaves() {}

    /** On both sides of a chunk border: the villager often stands in another chunk than the main part. */
    private static BlockPos main(int index) {
        return new ChunkPos(40 + index % 6 * 3, 40 + index / 6 * 3).getBlockAt(index % 2 == 0 ? 7 : 14, -60, index % 3 == 0 ? 15 : 7);
    }

    private static UUID number(int index) {
        return new UUID(0x7ade5c0beL, index);
    }

    static void tick(MinecraftServer server) {
        ServerLevel level = server.overworld();
        ThreadLocalRandom random = ThreadLocalRandom.current();
        // The game reads villagers in another thread. On a busy computer they come later than their chunk, and somebody who looks too early believes that they are gone.
        if (tick == 39 && waited++ < 1200) for (int i = 0; i < STALLS; i++) for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) if (!level.areEntitiesLoaded(ChunkPos.asLong((main(i).getX() >> 4) + x, (main(i).getZ() >> 4) + z))) return;
        tick++;
        level.setDayTime(18_000); // always night: at noon whoever stands in a shop gets new stock, and after enough starts it would be noon
        if (tick == 1) {
            for (int i = 0; i < STALLS; i++) for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) level.setChunkForced((main(i).getX() >> 4) + x, (main(i).getZ() >> 4) + z, true);
            deathTick = random.nextInt(65, 640);
            pause = new int[] {1, 6, 30}[random.nextInt(3)]; // sometimes most of them have stayed where they are for a while
        } else if (tick == 40) {
            owner = new Bot(level, "Keeper", Vec3.atBottomCenterOf(main(0).north(2)));
            if (Files.exists(BUILT)) check(level);
            else {
                for (int i = 0; i < STALLS; i++) build(level, i);
                server.saveAllChunks(true, true, true);
                write(BUILT);
            }
            // Whoever is far away: the command has to bring these chunks itself.
            if (RELEASE) for (int i = 0; i < STALLS; i += 3) for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) level.setChunkForced((main(i).getX() >> 4) + x, (main(i).getZ() >> 4) + z, false);
        } else if (tick > 40 && tick < deathTick) {
            release(server, random);
            if (tick % pause == 0) for (int i = 0; i < 4; i++) move(level, random.nextInt(STALLS));
            if (random.nextInt(25) == 0) server.saveAllChunks(true, false, true); // like every five minutes
        } else if (tick == deathTick) {
            TestMod.LOG.info("[RESULT] staff: {} times in or out, {} of them in, {} refused {}, {} times all released", moved, into, refused, refusals, released);
            if (random.nextInt(5) == 0) {
                write(STOPPED);
                server.halt(false);
                return;
            }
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
        } else if (tick > deathTick) {
            release(server, random);
            if (tick % pause == 0) for (int i = 0; i < 4; i++) move(level, random.nextInt(STALLS));
            if (tick % 2 == 0) server.saveAllChunks(true, false, true);
        }
    }

    private static void release(MinecraftServer server, ThreadLocalRandom random) {
        if (!RELEASE || com.drehverschluss.tradescope.stall.StallRelease.isRunning() || random.nextInt(20) != 0) return;
        server.getCommands().performPrefixedCommand(server.createCommandSourceStack().withSuppressedOutput(), "tradescope shops release all confirm");
        released++;
    }

    private static void build(ServerLevel level, int index) {
        StallData data = StallData.NEW.withOwner(owner.player().getGameProfile());
        Stalls.place(level, main(index), Direction.NORTH, isGambler(index) ? data.withForm(Gambler.ID) : data);
        if (GAMBLERS) {
            Gambler gambler = Gambler.of(level, OwnTraders.get(isGambler(index) ? Gambler.ID : HUNTER), 1 + index % 5);
            gambler.setUUID(number(index));
            gambler.setNoAi(true);
            gambler.setCustomName(Component.literal("Nr " + index));
            gambler.getOffers().getFirst().increaseUses();
            gambler.moveTo(Vec3.atBottomCenterOf(main(index).east(3)));
            level.addFreshEntity(gambler);
            return;
        }
        Villager villager = EntityType.VILLAGER.create(level);
        villager.setUUID(number(index));
        villager.setNoAi(true);
        villager.setVillagerData(new VillagerData(VillagerType.TAIGA, VillagerProfession.ARMORER, 1 + index % 5));
        villager.setVillagerXp(VillagerData.getMinXpPerLevel(1 + index % 5) + 3);
        villager.setCustomName(Component.literal("Nr " + index));
        villager.getOffers();
        villager.moveTo(Vec3.atBottomCenterOf(main(index).east(3)));
        level.addFreshEntity(villager);
    }

    private static StallEntity stall(ServerLevel level, int index) {
        return level.getBlockEntity(main(index)) instanceof StallEntity stall ? stall : null;
    }

    private static void move(ServerLevel level, int index) {
        if (!level.isLoaded(main(index))) return;
        StallEntity stall = stall(level, index);
        if (stall == null || RELEASE && stall.worker() != null) return;
        owner.openStall(stall);
        Component problem;
        if (stall.worker() != null) {
            if (owner.player().containerMenu instanceof StallWorkerMenu) owner.stall(Action.KEEP, 0, -1, 0);
            problem = owner.stall(Action.DISMISS, 0, -1, 0);
        } else {
            Entity villager = level.getEntity(number(index));
            problem = villager == null ? Component.literal("nobody there") : owner.stall(Action.TAKE_IN, villager.getId(), -1, 0);
        }
        if (problem == null) {
            moved++;
            if (stall.worker() != null) into++;
        } else if (refusals.merge(problem.getString(), 1, Integer::sum) == 1 & refused++ >= 0) TestMod.LOG.info("[INFO] staff, refused: {}", problem.getString());
        owner.close();
    }

    private static void check(ServerLevel level) {
        boolean crashed = true;
        try {
            crashed = !Files.deleteIfExists(STOPPED);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        Map<String, Integer> results = new TreeMap<>();
        for (int i = 0; i < STALLS; i++) {
            String name = "Nr " + i;
            int number = i, outside = level.getEntitiesOfClass(AbstractVillager.class, new AABB(main(i)).inflate(12), one -> one.isAlive() && name.equals(one.getName().getString())).size();
            StallEntity stall = stall(level, i);
            boolean inside = stall != null && stall.worker() != null;
            AbstractVillager one = inside ? stall.worker().merchant() : (AbstractVillager) level.getEntity(number(number));
            String result = stall == null ? "THE STALL IS GONE" : inside && outside > 0 ? "TWICE" : outside > 1 ? "TWICE OUTSIDE" : !inside && outside == 0 ? "GONE" : inside ? "ok, inside" : "ok, outside";
            if (result.startsWith("ok") && (one == null || !one.getName().getString().equals(name) || !isSame(one, i))) result = "ANOTHER ONE " + one + (one == null ? "" : ", uses " + one.getOffers().getFirst().getUses());
            results.merge(result, 1, Integer::sum);
            if (!result.startsWith("ok")) TestMod.LOG.error("[FAIL] staff, villager {}: {}", i, result);
        }
        TestMod.LOG.info("[INFO] staff, after {}: {}", crashed ? "a crash" : "a normal stop", results);
    }

    private static final ResourceLocation HUNTER = ResourceLocation.parse("tradescope_tests:hunter");

    private static boolean isGambler(int index) {
        return GAMBLERS && index % 2 == 0;
    }

    private static boolean isSame(AbstractVillager one, int index) {
        int level = 1 + index % 5;
        if (!GAMBLERS) return one instanceof Villager villager && villager.getVillagerData().getLevel() == level && villager.getVillagerXp() == VillagerData.getMinXpPerLevel(level) + 3;
        return one instanceof Gambler gambler && gambler.kind().equals(isGambler(index) ? Gambler.ID : HUNTER) && gambler.traderLevel() == level && gambler.getOffers().getFirst().getUses() == 1 && gambler.ticksLeft() > 10 * 1200;
    }

    private static void write(Path file) {
        try {
            Files.writeString(file, "");
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}

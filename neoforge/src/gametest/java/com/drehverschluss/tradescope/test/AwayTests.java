package com.drehverschluss.tradescope.test;

import static com.drehverschluss.tradescope.test.Market.done;
import static com.drehverschluss.tradescope.test.Market.refused;
import static com.drehverschluss.tradescope.test.Scene.check;
import static com.drehverschluss.tradescope.test.Scene.same;

import com.drehverschluss.tradescope.network.stall.StallRequest.Action;
import com.drehverschluss.tradescope.stall.OwnStallMenu;
import com.drehverschluss.tradescope.stall.StallData;
import com.drehverschluss.tradescope.stall.StallEntity;
import com.drehverschluss.tradescope.stall.StallForm;
import com.drehverschluss.tradescope.stall.StallList;
import com.drehverschluss.tradescope.stall.StallRelease;
import com.drehverschluss.tradescope.stall.StallWorkerMenu;
import com.drehverschluss.tradescope.stall.Stalls;
import com.mojang.authlib.GameProfile;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.minecraft.commands.CommandSource;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.npc.VillagerData;
import net.minecraft.world.entity.npc.VillagerProfession;
import net.minecraft.world.entity.npc.VillagerType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** V16: the mod of a profession is away for a while. V17: before Tradescope is taken out of a world, all merchants go out of their stalls. */
final class AwayTests {
    /** For one chunk, in nanoseconds. */
    private static final long PATIENCE = 120_000_000_000L;
    private static final String GONE = "a_mod_that_is_gone:baker";

    private AwayTests() {}

    static void register() {
        TestList.add("v17_chunks_nobody_has_seen", scene -> around(scene.level, scene.origin.offset(3200, 0, 3200))); // the other tests rely on it
        TestList.add("v16_mod_of_the_profession_is_away", scene -> StallStaffTests.with(scene, AwayTests::away));
        for (String command : new String[] {"setblock %s stone", "fill -8 0 -8 8 6 8 stone"}) TestList.add("v16_stall_is_gone_" + command.replaceAll("[^a-z]+", "_"), scene -> StallStaffTests.with(scene, stand -> gone(stand, command)));
        TestList.addSlow("v17_release_all", 2400, AwayTests::releaseAll);
        TestList.addSlow("v17_release_although_a_mod_takes_the_chunk_away", 2400, AwayTests::chunkTakenAway);
        TestList.add("v17_somebody_is_trading", scene -> StallStaffTests.with(scene, AwayTests::busy));
    }

    // ---------------------------------------------------------------- V16

    /** The stall is written into its chunk and read again, as if its villager had this profession. */
    private static CompoundTag reload(StallStaffTests.Stand stand, String profession) {
        StallEntity stall = stand.stall();
        CompoundTag tag = CopyTests.saved(stall);
        CompoundTag data = tag.getCompound("worker").getCompound("villager").getCompound("VillagerData");
        data.putString("profession", profession);
        if (tag.contains("shown")) tag.getCompound("shown").getCompound("data").putString("profession", profession);
        if (!profession.startsWith("minecraft")) tag.getCompound("stall").putString("form", profession);
        CompoundTag worker = tag.getCompound("worker").copy();
        var chunk = stand.level.getChunkAt(stall.getBlockPos());
        StallEntity again = CopyTests.loaded(stall, tag);
        chunk.removeBlockEntity(stall.getBlockPos());
        chunk.setBlockEntity(again);
        return worker;
    }

    private static void tick(StallStaffTests.Stand stand, int ticks) {
        for (int i = 0; i < ticks; i++) Mods.call(StallEntity.class, "tick", stand.level, stand.stall().getBlockPos(), stand.stall().getBlockState(), stand.stall());
    }

    private static CompoundTag worker(StallStaffTests.Stand stand) {
        return CopyTests.saved(stand.stall()).getCompound("worker");
    }

    private static void away(StallStaffTests.Stand stand) {
        Villager villager = StallStaffTests.rich(stand, UUID.randomUUID());
        CompoundTag before = StallStaffTests.data(villager);
        stand.takesIn(villager);
        stand.owner.close();
        CompoundTag kept = reload(stand, GONE);
        tick(stand, 220);
        StallEntity stall = stand.stall();
        check(stall.worker() != null && !stall.worker().works(), "somebody works there");
        check(stall.look().worker().isEmpty() && !stall.isSomebodyThere(), "somebody is shown");
        same(StallForm.known(stand.level.registryAccess(), stall.look().data().visible().form()), StallData.MARKET, "what the stall looks like");
        same(worker(stand), kept, "after some time");

        Bot customer = stand.scene.bot();
        stand.open(customer);
        check(customer.player().containerMenu == customer.player().inventoryMenu, "a customer gets a window");
        stand.open(stand.owner);
        check(stand.owner.player().containerMenu instanceof OwnStallMenu, "the owner gets no window: " + stand.owner.player().containerMenu.getClass());
        var shown = stand.owner.client.stall.worker().orElseThrow();
        check(shown.away() && !shown.replaceable(), "the window does not know that it is away");
        refused(shown.refusal().orElse(null), "trouble.missing", "the reason in the window");
        refused(stand.rested(stand.owner).stall(Action.DISMISS, 0, -1, 0), "trouble.missing", "dismissing");
        refused(stand.owner.stall(Action.TAKE_DOWN, 0, -1, 0), "trouble.missing", "taking down");
        done(stand.owner.stall(Action.TRADE, 0, -1, 0), "back to trading");
        check(stand.owner.player().containerMenu instanceof OwnStallMenu, "back to trading");
        for (Action action : new Action[] {Action.SELL_MYSELF, Action.HIRE, Action.ANOTHER, Action.FORM_AFTER, Action.TAKE_IN}) check(stand.rested(stand.owner).stall(action, 0, -1, 0) != null, action + " was possible");
        // What has nothing to do with the merchant still works.
        for (Action action : new Action[] {Action.LIGHT_OFF, Action.TURN, Action.LIGHT_ON, Action.TURN, Action.TURN, Action.TURN}) done(stand.owner.stall(action, 0, -1, 0), "" + action);
        stand.owner.close();
        stand.stall().setData(stand.stall().look().data().withOwner(new GameProfile(stand.owner.player().getUUID(), "NewName")));
        tick(stand, 220);
        same(worker(stand), kept, "after turning, light and a new name of the owner");
        same(stand.stall().look().data().form().toString(), GONE, "form");
        same(stand.stall().look().data().tier(), 3, "level");
        reload(stand, GONE);
        same(worker(stand), kept, "after another restart");

        reload(stand, "minecraft:mason");
        long time = stand.level.getDayTime();
        stand.level.setDayTime(18_000); // by day it could restock in these ticks, once in a while
        tick(stand, 2);
        stand.level.setDayTime(time);
        same(stand.stall().look().data().form().toString(), "tradescope:mason", "its stall is back");
        same(stand.stall().look().data().keeper(), StallData.Keeper.VILLAGER, "who is there");
        check(stand.stall().isSomebodyThere(), "nobody is shown");
        StallStaffTests.sameData(StallStaffTests.data(stand.worker()), before, "the mod is back");
        StallStaffTests.sameData(StallStaffTests.data(stand.dismisses()), before, "and out of the stall");
    }

    /** By a command: nobody can go into the world without a profession, so it waits for the owner. */
    private static void gone(StallStaffTests.Stand stand, String command) {
        ClearingTests.forgetAll(stand.level.getServer());
        try {
            Villager villager = StallStaffTests.rich(stand, UUID.randomUUID());
            stand.takesIn(villager);
            stand.owner.close();
            CompoundTag kept = reload(stand, GONE).getCompound("villager");
            String at = stand.main.getX() + " " + stand.main.getY() + " " + stand.main.getZ();
            var source = stand.level.getServer().createCommandSourceStack().withPosition(Vec3.atBottomCenterOf(stand.main)).withSuppressedOutput();
            stand.level.getServer().getCommands().performPrefixedCommand(source, command.startsWith("fill") ? command.replace("fill -8 0 -8 8 6 8", "fill ~-3 ~ ~-3 ~3 ~5 ~3") : command.formatted(at));
            check(stand.stall() == null, "the stall still stands");
            same(stand.outside().size(), 0, "villagers without a profession outside");
            Object store = Mods.call(Mods.type("com.drehverschluss.tradescope.stall.KeptStalls"), "find", stand.level.getServer(), stand.owner.player().getUUID());
            check(store != null, "nothing waits for the owner");
            Object bundle = ((List<?>) Mods.call(store, "bundles")).getFirst();
            same(((List<?>) Mods.call(bundle, "villagers")).getFirst(), kept, "what waits for the owner");
            check(!com.drehverschluss.tradescope.stall.Clearing.collect(stand.owner.player()), "it was collected");
            stand.owner.read();
            check(stand.owner.client.messages.getLast().toString().contains("kept.missing"), "the owner reads: " + stand.owner.client.messages.getLast());
            same(((List<?>) Mods.call(((List<?>) Mods.call(store, "bundles")).getFirst(), "villagers")).getFirst(), kept, "after trying to collect it");
        } finally {
            ClearingTests.forgetAll(stand.level.getServer());
        }
    }

    // ---------------------------------------------------------------- V17

    private static final int FAR = 21_000;

    private static BlockPos main(int index) {
        return new ChunkPos(FAR + index * 40, 3).getBlockAt(index % 2 == 0 ? 7 : 14, 100, 15); // some on both sides of a border
    }

    private static CommandSourceStack source(ServerLevel level, List<Component> heard) {
        return level.getServer().createCommandSourceStack().withSource(new CommandSource() {
            @Override
            public void sendSystemMessage(Component text) {
                heard.add(text);
            }

            @Override
            public boolean acceptsSuccess() {
                return true;
            }

            @Override
            public boolean acceptsFailure() {
                return true;
            }

            @Override
            public boolean shouldInformAdmins() {
                return false;
            }
        });
    }

    private static void run(ServerLevel level, List<Component> heard, String command) {
        heard.clear();
        level.getServer().getCommands().performPrefixedCommand(source(level, heard), command);
    }

    private static StallEntity build(ServerLevel level, int index, boolean floor) {
        BlockPos main = main(index);
        for (BlockPos pos : BlockPos.betweenClosed(main.offset(-9, -4, -9), main.offset(9, 8, 9))) level.setBlock(pos, floor && pos.getY() == 99 ? Blocks.STONE.defaultBlockState() : Blocks.AIR.defaultBlockState(), 2);
        return Stalls.place(level, main, Direction.NORTH, StallData.NEW.withOwner(new GameProfile(new UUID(7, index), "Owner" + index)));
    }

    private static UUID number(int index) {
        return new UUID(0x5e1ea5eL, index);
    }

    private static CompoundTag merchant(ServerLevel level, int index) {
        Villager villager = EntityType.VILLAGER.create(level);
        villager.setUUID(number(index));
        villager.setNoAi(true);
        villager.setVillagerData(new VillagerData(VillagerType.SNOW, VillagerProfession.MASON, 2 + index));
        villager.setVillagerXp(VillagerData.getMinXpPerLevel(2 + index) + 1);
        villager.getOffers().getFirst().increaseUses();
        villager.setPos(Vec3.atBottomCenterOf(main(index)));
        return villager.saveWithoutId(new CompoundTag());
    }

    /** 0 and 1: merchants, 2: one whose mod is away, 3: one in the air where nobody can stand, 4: a player sells there, 5: an empty stall. All of them far away and not loaded. */
    private static void releaseAll(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<Component> heard = new ArrayList<>();
        List<CompoundTag> before = new ArrayList<>();
        for (int i = 0; i < 6; i++) {
            StallEntity stall = build(level, i, i != 3);
            if (i < 4) {
                CompoundTag tag = merchant(level, i % 3);
                tag.putUUID("UUID", number(i));
                if (i == 2) tag.getCompound("VillagerData").putString("profession", GONE);
                before.add(tag);
                Object worker = Mods.create("com.drehverschluss.tradescope.stall.StallWorker", stall, tag, StallData.MARKET, false);
                if (i == 2) { // nobody could take it in, it was there before the mod has gone
                    CompoundTag saved = CopyTests.saved(stall);
                    saved.put("worker", (CompoundTag) Mods.call(worker, "save"));
                    var chunk = level.getChunkAt(stall.getBlockPos());
                    StallEntity again = CopyTests.loaded(stall, saved);
                    chunk.removeBlockEntity(stall.getBlockPos());
                    chunk.setBlockEntity(again);
                    Mods.call(StallList.class, "note", again);
                } else Mods.call(stall, "employ", worker);
            }
            if (i == 4) {
                stall.setData(stall.look().data().withKeeper(StallData.Keeper.OWNER));
                Mods.call(stall.shop(), "add", false, new ItemStack(Items.DIAMOND), 1, List.of(), List.of(new ItemStack(Items.DIAMOND, 5)));
            }
        }
        same(((Set<?>) Mods.call(StallList.of(level.getServer()), "staffed", level.getServer())).size(), 4, "stalls with a merchant in the list");
        run(level, heard, "tradescope shops release all");
        check(heard.getFirst().toString().contains("release.count'") && heard.getFirst().toString().contains("4"), "what the command says first: " + heard);
        check(!StallRelease.isRunning(), "it begins without being asked twice");

        helper.startSequence().thenWaitUntil(() -> {
            for (int i = 0; i < 6; i++) helper.assertTrue(!level.isLoaded(main(i)), "stall " + i + " is still loaded");
        }).thenExecute(() -> {
            run(level, heard, "tradescope shops release all confirm");
            check(StallRelease.isRunning(), "it does not begin: " + heard);
            List<Component> second = new ArrayList<>();
            run(level, second, "tradescope shops release all confirm");
            check(second.toString().contains("release.running"), "twice at the same time: " + second);
        }).thenWaitUntil(() -> helper.assertTrue(!StallRelease.isRunning(), "it is still running")).thenExecute(() -> {
            String all = heard.toString();
            TestMod.LOG.info("[INFO] v17: {}", heard.stream().map(Component::getString).toList());
            check(all.contains("release.done'") && heard.stream().anyMatch(text -> text.toString().contains("release.done'") && text.toString().contains("2")), "freed: " + all);
            check(all.contains("left.missing") && all.contains("left.no_place") && all.contains("release.full") && all.contains("Owner4") && !all.contains("Owner5") && !all.contains("release.clean"), "the rest: " + all);
            same(((Set<?>) Mods.call(StallList.of(level.getServer()), "staffed", level.getServer())).size(), 2, "stalls with a merchant afterwards");
        }).thenWaitUntil(() -> {
            for (int i = 0; i < 6; i++) helper.assertTrue(!level.isLoaded(main(i)), "the command keeps chunk " + i + " loaded");
        }).thenExecute(() -> {
            for (int i = 0; i < 6; i++) level.setChunkForced(main(i).getX() >> 4, main(i).getZ() >> 4, true);
        }).thenWaitUntil(() -> {
            for (int i = 0; i < 6; i++) for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) helper.assertTrue(level.areEntitiesLoaded(ChunkPos.asLong((main(i).getX() >> 4) + x, (main(i).getZ() >> 4) + z)), "not loaded again");
        }).thenExecute(() -> {
            try {
                for (int i = 0; i < 6; i++) {
                    StallEntity stall = (StallEntity) level.getBlockEntity(main(i));
                    List<Villager> outside = level.getEntitiesOfClass(Villager.class, new AABB(main(i)).inflate(12));
                    same(outside.size(), i < 2 ? 1 : 0, "villagers outside of stall " + i);
                    check(stall.worker() == null == (i < 2 || i > 3), "who is behind the counter of stall " + i);
                    if (i == 2) StallStaffTests.sameData(CopyTests.saved(stall).getCompound("worker").getCompound("villager"), before.get(i), "the one without its mod");
                    if (i == 4) same(stall.shop().rows().getFirst().count(), 5, "goods of the player");
                    if (i > 1) continue;
                    CompoundTag now = outside.getFirst().saveWithoutId(new CompoundTag());
                    for (String key : new String[] {"UUID", "Offers", "VillagerData", "Xp"}) same(now.get(key), before.get(i).get(key), key + " of merchant " + i);
                }
            } finally {
                for (int i = 0; i < 6; i++) {
                    StallTests.sweep(level, main(i));
                    level.getEntitiesOfClass(net.minecraft.world.entity.Entity.class, new AABB(main(i)).inflate(12)).forEach(net.minecraft.world.entity.Entity::discard);
                    level.setChunkForced(main(i).getX() >> 4, main(i).getZ() >> 4, false);
                }
                ClearingTests.forgetAll(level.getServer());
            }
            TestMod.LOG.info("[OK] v17_release_all");
        }).thenSucceed();
    }

    /** Limited Chunks removes all tickets it does not know from chunks without players. The merchant has to get out long before the command gives up. */
    private static void chunkTakenAway(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        int far = 9;
        ChunkPos chunk = new ChunkPos(main(far));
        StallEntity stall = build(level, far, true);
        CompoundTag tag = merchant(level, 0);
        tag.putUUID("UUID", number(far));
        Mods.call(stall, "employ", Mods.create("com.drehverschluss.tradescope.stall.StallWorker", stall, tag, StallData.MARKET, false));
        List<Component> heard = new ArrayList<>();
        @SuppressWarnings("unchecked")
        net.minecraft.server.level.TicketType<ChunkPos> ticket = (net.minecraft.server.level.TicketType<ChunkPos>) Mods.get(StallRelease.class, "TICKET");
        int[] taken = new int[1];
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(!level.isLoaded(main(far)) && !StallRelease.isRunning(), "still loaded"))
            .thenExecute(() -> run(level, heard, "tradescope shops release all confirm"))
            .thenExecuteFor(5, () -> {
                level.getChunkSource().removeRegionTicket(ticket, chunk, 2, chunk);
                taken[0]++;
            })
            .thenWaitUntil(() -> helper.assertTrue(!StallRelease.isRunning(), "it is still running")).thenExecute(() -> {
                check(taken[0] >= 5 && heard.toString().contains("release.done.one'") && !heard.toString().contains("left.unreachable"), "the command says: " + heard);
                TestMod.LOG.info("[OK] v17_release_although_a_mod_takes_the_chunk_away");
            }).thenExecute(() -> {
                StallTests.sweep(level, main(far));
                level.getEntitiesOfClass(net.minecraft.world.entity.Entity.class, new AABB(main(far)).inflate(12)).forEach(net.minecraft.world.entity.Entity::discard);
                ClearingTests.forgetAll(level.getServer());
            }).thenSucceed();
    }

    /**
     * Waits for the chunks around a place, with everything that stands in them. Tests lie at random places, so one of them can still be on its way, and within one tick
     * nothing arrives by itself: whoever stands there is not found until then. With several runs beside each other the whole computer can wait for its disk for more than 20 seconds, all of
     * them at the same moment, so this has a lot of patience.
     */
    static void around(ServerLevel level, BlockPos place) {
        ChunkPos middle = new ChunkPos(place);
        Mods.call(StallRelease.class, "hold", level, middle);
        for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) {
            ChunkPos near = new ChunkPos(middle.x + x, middle.z + z);
            level.getChunk(near.x, near.z);
            long start = System.nanoTime(), end = start + PATIENCE;
            // The entities of a chunk that is only being read now come in as a task of the server, not of the chunks. It does not run in the middle of a tick, only while the server waits for something.
            level.getServer().managedBlock(() -> {
                level.getChunkSource().pollTask();
                Mods.call(Mods.get(level, "entityManager"), "tick");
                return level.getChunkSource().getChunkNow(near.x, near.z) != null && level.areEntitiesLoaded(near.toLong()) || System.nanoTime() > end;
            });
            check(level.getChunkSource().getChunkNow(near.x, near.z) != null && level.areEntitiesLoaded(near.toLong()), "the chunk " + near + " never gets ready: chunk " + (level.getChunkSource().getChunkNow(near.x, near.z) != null) + ", entities " + level.areEntitiesLoaded(near.toLong()));
            if (System.nanoTime() - start > PATIENCE / 24) TestMod.LOG.info("[INFO] the chunk {} took {} ms", near, (System.nanoTime() - start) / 1_000_000);
        }
    }

    /** The window closes and nothing of a trade is lost. */
    private static void busy(StallStaffTests.Stand stand) {
        Villager villager = stand.villager(VillagerProfession.MASON, 3);
        stand.takesIn(villager);
        Bot customer = stand.scene.bot();
        stand.open(customer);
        check(customer.player().containerMenu instanceof StallWorkerMenu, "nobody trades");
        stand.rested(stand.owner);
        around(stand.level, stand.main);
        StallRelease.stopped(); // one of a slow test can still be running, then this one would never begin
        List<Component> heard = new ArrayList<>();
        run(stand.level, heard, "tradescope shops release all confirm");
        for (int i = 0; i < 2000 && StallRelease.isRunning(); i++) StallRelease.tick(); // everything happens in one tick here, this chunk is there
        check(!StallRelease.isRunning(), "it does not end");
        check(customer.player().containerMenu == customer.player().inventoryMenu, "the window is still open: " + heard);
        check(stand.stall().worker() == null, "it is still at the stall");
        same(stand.outside().size(), 1, "villagers outside");
        same(stand.outside().getFirst().getUUID(), villager.getUUID(), "who is outside");
    }
}

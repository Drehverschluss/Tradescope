package com.drehverschluss.tradescope.test;

import static com.drehverschluss.tradescope.test.Market.compare;
import static com.drehverschluss.tradescope.test.Market.of;
import static com.drehverschluss.tradescope.test.Scene.check;
import static com.drehverschluss.tradescope.test.Scene.same;

import com.drehverschluss.tradescope.stall.StallData;
import com.drehverschluss.tradescope.stall.StallEntity;
import com.drehverschluss.tradescope.stall.StallProgress;
import com.drehverschluss.tradescope.stall.StallSpace;
import com.drehverschluss.tradescope.stall.Stalls;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.RegistryAccess;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ImposterProtoChunk;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.storage.ChunkSerializer;
import net.minecraft.world.level.chunk.storage.RegionStorageInfo;
import net.neoforged.neoforge.common.util.BlockSnapshot;

/** Copies of a stall made by whoever: commands, builders, schematics. None of them ever has anything in it, but the world itself never loses anything. */
final class CopyTests {
    private static final int UP = 8;

    private CopyTests() {}

    static void register() {
        TestList.add("s1_every_way_to_ask", full(CopyTests::everyWayToAsk));
        TestList.add("s1_nobody_puts_anything_in", full(CopyTests::forged));
        TestList.add("s2_chunk_keeps_everything", full(CopyTests::chunk));
        TestList.add("s2_chunk_that_was_never_unpacked", full(CopyTests::packed));
        TestList.add("s3_undone_by_another_mod", full(CopyTests::undone));
        TestList.add("s3_no_single_part_by_a_wand", full(market -> {
            Bot bot = market.scene.bot();
            var context = new net.minecraft.world.item.context.BlockPlaceContext(bot.player(), net.minecraft.world.InteractionHand.MAIN_HAND, new ItemStack(Stalls.item),
                new net.minecraft.world.phys.BlockHitResult(net.minecraft.world.phys.Vec3.atCenterOf(market.main.offset(4, -1, 0)), Direction.UP, market.main.offset(4, -1, 0), false));
            check(Stalls.block.getStateForPlacement(context) == null, "a wand gets a single part");
        }));
        TestList.addWith("structurize", "s4_builder", full(CopyTests::builder));
        TestList.addWith("structurize", "s4_builder_without_the_tag", full(CopyTests::builderWithoutTag));
        TestList.addWith("minecolonies", "s4_builder_clears_nothing", scene -> check(Mods.type("com.minecolonies.api.entity.ai.workers.util.IBuilderUndestroyable").isInstance(Stalls.block), "builders clear stalls away"));
        TestList.addWith("create", "s5_create_data", full(CopyTests::createData));
        TestList.addSlowWith("create", "s5_create_deployers", 400, CreateMachines::deployers);
        TestList.addSlowWith("create", "s5_create_schematicannon", 600, CreateMachines::cannon);
    }

    /** With a stall that has goods, money, experience and a customer. */
    private static Consumer<Scene> full(Consumer<Market> test) {
        return scene -> {
            Market market = new Market(scene, 3);
            try {
                StallTradeTests.fillStall(market);
                Mods.call(market.stall(), "setProgress", new StallProgress(3, 99, List.of(new StallProgress.Customer(UUID.randomUUID(), 5, 2))));
                check(of(market.stall()).size() > 3, "nothing in it, this proves nothing");
                test.accept(market);
            } finally {
                for (BlockPos pos : BlockPos.betweenClosed(market.main.offset(-3, UP - 1, -3), market.main.offset(3, UP + 6, 3))) scene.level.setBlock(pos, Blocks.AIR.defaultBlockState(), 2);
                market.end();
            }
        };
    }

    /** What the world writes into its chunk. */
    static CompoundTag saved(StallEntity stall) {
        return stall.getLevel().getChunkAt(stall.getBlockPos()).getBlockEntityNbtForSaving(stall.getBlockPos(), stall.getLevel().registryAccess());
    }

    static StallEntity loaded(StallEntity stall, CompoundTag tag) {
        return (StallEntity) BlockEntity.loadStatic(stall.getBlockPos(), stall.getBlockState(), tag, stall.getLevel().registryAccess());
    }

    private static StallEntity empty(Market market) {
        return Stalls.place(market.scene.level, market.main.above(UP), Direction.NORTH, StallData.NEW);
    }

    private static void isNew(StallEntity stall, String what) {
        check(stall.isEmpty() && stall.shop().rows().isEmpty(), what + ": it has something in it: " + of(stall) + " " + stall.shop().rows());
        same(stall.look().data(), StallData.NEW, what + ": data");
        same(stall.progress(), StallProgress.NEW, what + ": progress");
    }

    static void sameStall(StallEntity now, StallEntity before, String what) {
        compare(of(now), of(before), what);
        same(now.shop().rows().size(), before.shop().rows().size(), what + ": rows");
        same(now.look(), before.look(), what + ": look");
        same(now.progress(), before.progress(), what + ": progress");
    }

    private static void everyWayToAsk(Market market) {
        StallEntity stall = market.stall(), copy = empty(market);
        RegistryAccess registries = market.scene.level.registryAccess();
        ItemStack item = new ItemStack(Stalls.item);
        stall.saveToItem(item, registries);
        Map<String, CompoundTag> ways = new LinkedHashMap<>();
        ways.put("saveWithFullMetadata", stall.saveWithFullMetadata(registries));
        ways.put("saveWithId", stall.saveWithId(registries));
        ways.put("saveWithoutMetadata", stall.saveWithoutMetadata(registries));
        ways.put("saveCustomOnly", stall.saveCustomOnly(registries));
        ways.put("saveCustomAndMetadata", stall.saveCustomAndMetadata(registries));
        ways.put("saveToItem", item.getOrDefault(net.minecraft.core.component.DataComponents.BLOCK_ENTITY_DATA, net.minecraft.world.item.component.CustomData.EMPTY).copyTag());
        ways.forEach((way, tag) -> {
            check(!tag.contains("shop") && !tag.contains("progress") && !tag.contains("stall"), way + " tells what is in the stall: " + tag);
            if (tag.contains("id")) isNew(loaded(stall, tag), way + ", loaded like a chunk does");
            copy.loadWithComponents(tag, registries);
            isNew(copy, way + ", given to another stall");
        });
        BlockItem.updateCustomBlockEntityTag(market.scene.level, null, copy.getBlockPos(), item);
        isNew(copy, "out of an item");
    }

    /** A builder can be given a file that somebody has made up on his own computer. */
    private static void forged(Market market) {
        StallEntity stall = market.stall(), other = empty(market);
        RegistryAccess registries = market.scene.level.registryAccess();
        CompoundTag tag = saved(stall);
        check(tag.contains("shop"), "nothing to put in, this proves nothing");
        other.loadWithComponents(tag, registries);
        isNew(other, "loadWithComponents");
        other.loadCustomOnly(tag, registries);
        isNew(other, "loadCustomOnly");
        // Structurize takes a stall of its own on the way.
        other.loadWithComponents(loaded(stall, tag).saveWithFullMetadata(registries), registries);
        isNew(other, "through a second one");
        var before = of(stall);
        StallData data = stall.look().data();
        StallProgress progress = stall.progress();
        stall.loadWithComponents(other.saveWithFullMetadata(registries), registries);
        compare(of(stall), before, "a stall that gets the data of an empty one");
        same(stall.look().data(), data, "its data");
        same(stall.progress(), progress, "its progress");
    }

    private static void chunk(Market market) {
        StallEntity stall = market.stall();
        ServerLevel level = market.scene.level;
        LevelChunk chunk = level.getChunkAt(market.main);
        for (int round = 0; round < 3; round++) { // saving changes nothing, and can be done again and again
            CompoundTag whole = ChunkSerializer.write(level, chunk);
            ListTag entities = whole.getList("block_entities", 10);
            CompoundTag tag = null;
            for (int i = 0; i < entities.size(); i++) if (BlockEntity.getPosFromTag(entities.getCompound(i)).equals(market.main)) tag = entities.getCompound(i);
            check(tag != null, "it is not in the chunk");
            sameStall(loaded(stall, tag), stall, "loaded again");
            // The whole way through the bytes of a file and the loader of the game.
            CompoundTag read = Files.throughBytes(whole);
            var loading = (ImposterProtoChunk) ChunkSerializer.read(level, level.getPoiManager(), new RegionStorageInfo("test", level.dimension(), "chunk"), new ChunkPos(market.main), read);
            loading.getWrapped().runPostLoad();
            sameStall((StallEntity) loading.getWrapped().getBlockEntities().get(market.main), stall, "the whole chunk loaded again");
        }
    }

    private static void packed(Market market) {
        StallEntity stall = market.stall();
        ServerLevel level = market.scene.level;
        var registries = level.registryAccess();
        CompoundTag tag = saved(stall);
        tag.putBoolean("keepPacked", true);
        LevelChunk chunk = new LevelChunk(level, new ChunkPos(market.main));
        chunk.getSection(chunk.getSectionIndex(market.main.getY())).setBlockState(market.main.getX() & 15, market.main.getY() & 15, market.main.getZ() & 15, stall.getBlockState());
        chunk.setBlockEntityNbt(tag);
        CompoundTag again = chunk.getBlockEntityNbtForSaving(market.main, registries);
        sameStall(loaded(stall, again), stall, "saved without ever being used");
    }

    /** NeoForge puts back blocks when another mod forbids something. What was in the stall lies on the ground by then, once. */
    private static void undone(Market market) {
        ServerLevel level = market.scene.level;
        market.scene.clearGround();
        var before = market.total();
        BlockSnapshot snapshot = BlockSnapshot.create(level.dimension(), level, market.main);
        level.setBlock(market.main, Blocks.AIR.defaultBlockState(), 3);
        level.restoringBlockSnapshots = true;
        try {
            snapshot.restore();
        } finally {
            level.restoringBlockSnapshots = false;
        }
        compare(market.total(), before, "after undoing");
    }

    // ---------------------------------------------------------------- Structurize, the builder of MineColonies

    private static final String HANDLERS = "com.ldtteam.structurize.placement.handlers.placement.PlacementHandlers";

    private static Object noRotation() {
        return Mods.get(Mods.type("com.ldtteam.structurize.api.RotationMirror"), "NONE");
    }

    /** Scans the stall and builds it again somewhere else. */
    private static void builder(Market market) {
        ServerLevel level = market.scene.level;
        BlockPos from = market.main.offset(-1, 0, 0), to = from.above(UP), planks = market.main.offset(0, 0, -1);
        level.setBlock(planks, Blocks.OAK_PLANKS.defaultBlockState(), 3);
        var before = market.total();
        Object blueprint = Mods.call(Mods.type("com.ldtteam.structurize.blueprints.v1.BlueprintUtil"), "createBlueprint", level, from.offset(0, 0, -1), false, (short) 3, (short) 5, (short) 3, "stall", Optional.empty());
        Object context = Mods.create("com.ldtteam.structurize.placement.SimplePlacementContext", false, noRotation());
        for (Object info : (List<?>) Mods.call(blueprint, "getBlockInfoAsList")) {
            BlockState state = (BlockState) Mods.call(info, "getState");
            if (state == null || state.isAir()) continue;
            BlockPos pos = to.offset(0, 0, -1).offset((BlockPos) Mods.call(info, "getPos"));
            Mods.call(Mods.type(HANDLERS), "handleBlockPlacement", level, pos, state, noRotation(), Mods.call(info, "getTileEntityData"));
        }
        check(level.getBlockState(planks.above(UP)).is(Blocks.OAK_PLANKS), "nothing was built at all");
        same(StallTests.parts(level, market.main.above(UP + 2)), 0, "parts of the copy");
        same(StallTests.parts(level, market.main), StallSpace.PARTS, "parts of the original");
        compare(market.total(), before, "everything");
        // A file from somewhere else that has a stall in it: the builder leaves it out and asks for nothing.
        BlockState part = level.getBlockState(market.main);
        Object handler = Mods.call(Mods.type(HANDLERS), "getHandler", level, market.main.above(UP), part);
        Mods.call(handler, "handle", level, market.main.above(UP), part, saved(market.stall()), context);
        check(level.getBlockState(market.main.above(UP)).isAir(), "it builds a stall");
    }

    /** Even if a pack takes the tag away. */
    private static void builderWithoutTag(Market market) {
        ServerLevel level = market.scene.level;
        BlockPos to = market.main.above(UP);
        for (CompoundTag data : List.of(market.stall().saveWithFullMetadata(level.registryAccess()), saved(market.stall()))) {
            for (int part = 0; part < StallSpace.PARTS; part++) {
                BlockPos offset = StallSpace.offset(Direction.NORTH, part);
                Mods.call(Mods.type(HANDLERS), "handleBlockPlacement", level, to.offset(offset), level.getBlockState(market.main.offset(offset)), noRotation(), part == StallSpace.MAIN ? data : null);
            }
            isNew((StallEntity) level.getBlockEntity(to), "built");
        }
    }

    // ---------------------------------------------------------------- Create, see also CreateMachines

    private static void createData(Market market) {
        ServerLevel level = market.scene.level;
        BlockState state = level.getBlockState(market.main);
        Class<?> helper = Mods.type("com.simibubi.create.foundation.utility.BlockHelper");
        check(Mods.call(helper, "prepareBlockEntityData", level, state, market.stall()) == null, "Create takes data along");
        check((Boolean) Mods.call(Mods.call(Mods.type("com.simibubi.create.content.schematics.requirement.ItemRequirement"), "of", state, market.stall()), "isInvalid"), "the schematicannon builds stalls");
        BlockPos to = market.main.above(UP);
        for (int part = 0; part < StallSpace.PARTS; part++) {
            BlockPos offset = StallSpace.offset(Direction.NORTH, part);
            Mods.call(helper, "placeSchematicBlock", level, level.getBlockState(market.main.offset(offset)), to.offset(offset), ItemStack.EMPTY, part == StallSpace.MAIN ? saved(market.stall()) : null);
        }
        isNew((StallEntity) level.getBlockEntity(to), "printed in creative mode");
        check(!(Boolean) Mods.call(Mods.type("com.simibubi.create.content.kinetics.mechanicalArm.ArmInteractionPoint"), "isInteractable", level, market.main, state), "a mechanical arm reaches in");
    }
}

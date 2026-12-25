package com.drehverschluss.tradescope.test;

import com.drehverschluss.tradescope.stall.StallData;
import com.drehverschluss.tradescope.stall.StallEntity;
import com.drehverschluss.tradescope.stall.StallSpace;
import com.drehverschluss.tradescope.stall.Stalls;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import java.util.List;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

/** Real machines of Create work on a stall. The same machine stands at an ordinary block beside it, to prove that it runs. */
final class CreateMachines {
    private CreateMachines() {}

    static void test(GameTestHelper helper, String machine) {
        ServerLevel level = helper.getLevel();
        BlockPos main = StallTests.floor(level, helper.absolutePos(BlockPos.ZERO));
        Stalls.place(level, main, Direction.NORTH, StallData.NEW.withTier(5));
        // What every machine that moves things asks first: elevators, bearings, gantries, trains
        Scene.same(Mods.call(Mods.type("com.simibubi.create.api.contraption.BlockMovementChecks"), "isMovementAllowed", level.getBlockState(main), level, main), false, "Create may move it");
        BlockPos target = main.offset(-1, 0, 0), proof = main.offset(-1, 0, 5);
        level.setBlock(proof, Blocks.OAK_PLANKS.defaultBlockState(), Block.UPDATE_ALL);
        if (machine.equals("roller")) level.setBlock(proof.above(), Blocks.OAK_PLANKS.defaultBlockState(), Block.UPDATE_ALL);
        for (BlockPos front : new BlockPos[] {target, proof}) build(level, front, machine);
        boolean[] worked = new boolean[1];
        helper.onEachTick(() -> worked[0] |= !level.getBlockState(proof).is(Blocks.OAK_PLANKS));
        helper.runAfterDelay(300, () -> {
            int parts = StallTests.parts(level, main), items = StallTests.dropped(level, main).size();
            StallTests.sweep(level, main);
            Scene.check(worked[0], "the " + machine + " does not work at all");
            Scene.same(parts, StallSpace.PARTS, machine + ": parts");
            Scene.same(items, 0, machine + ": items");
            helper.succeed();
        });
    }

    /** Works from the west to the east at the block {@code front}. */
    private static void build(ServerLevel level, BlockPos front, String machine) {
        switch (machine) {
            case "drill" -> {
                set(level, front.west(), "create:mechanical_drill[facing=east]");
                set(level, front.west(2), "create:creative_motor[facing=east]");
            }
            case "piston" -> piston(level, front.west());
            default -> { // a roller on the head of a piston drives into it
                set(level, front.west(2), "create:mechanical_roller[facing=east]");
                piston(level, front.west(3));
            }
        }
    }

    private static void piston(ServerLevel level, BlockPos pos) {
        for (int i = 1; i <= 3; i++) set(level, pos.west(i), "create:piston_extension_pole[facing=east]");
        set(level, pos, "create:sticky_mechanical_piston[facing=east,axis_along_first=true]");
        set(level, pos.above(), "create:creative_motor[facing=down]");
        set(level, pos.north(), "create:creative_motor[facing=south]");
    }

    // ---------------------------------------------------------------- deployer, schematicannon

    /** One holds planks and shall use them on the stall, one an axe and hits it, one a stall and shall place it. The last one places planks into the air, to prove that they work. */
    static void deployers(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos main = StallTests.floor(level, helper.absolutePos(BlockPos.ZERO));
        StallEntity stall = Stalls.place(level, main, Direction.NORTH, StallData.NEW.withTier(1).withOwner(new com.mojang.authlib.GameProfile(java.util.UUID.randomUUID(), "Somebody")).withKeeper(StallData.Keeper.OWNER));
        ItemStack diamonds = new ItemStack(Items.DIAMOND, 7);
        Mods.call(stall.shop(), "add", false, diamonds, 1, List.of(new ItemStack(Items.EMERALD)), List.of(diamonds));
        ItemStack[] held = {new ItemStack(Items.OAK_PLANKS, 9), new ItemStack(Items.DIAMOND_AXE), new ItemStack(Stalls.item), new ItemStack(Items.OAK_PLANKS, 9)};
        BlockPos[] at = {main.offset(-3, 0, 0), main.offset(-3, 1, 0), main.offset(-3, 0, 5), main.offset(-3, 1, 5)};
        for (int i = 0; i < at.length; i++) {
            set(level, at[i], "create:deployer[facing=east,axis_along_first=false]");
            set(level, at[i].north(), "create:creative_motor[facing=south]");
            Object deployer = level.getBlockEntity(at[i]);
            if (i == 1) Mods.call(deployer, "changeMode");
            Mods.set(deployer, Mods.type(DEPLOYER), "heldItem", held[i]);
        }
        int[] ticks = new int[1];
        boolean[] ready = new boolean[1];
        helper.onEachTick(() -> {
            if (++ticks[0] < 5 || ready[0]) return;
            for (int i = 0; i < at.length; i++) {
                Object player = Mods.call(level.getBlockEntity(at[i]), "getPlayer");
                if (player == null) return;
                ((net.minecraft.world.entity.player.Player) player).setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, held[i]);
            }
            ready[0] = true;
        });
        helper.runAfterDelay(300, () -> {
            boolean worked = level.getBlockState(at[3].east(2)).is(Blocks.OAK_PLANKS);
            int parts = StallTests.parts(level, main), items = StallTests.dropped(level, main).size();
            var left = Market.of(stall);
            boolean stands = !stall.isRemoved();
            StallTests.sweep(level, main);
            Scene.check(worked, "the deployers do not work at all");
            Scene.check(stands, "the stall is gone");
            Scene.same(parts, StallSpace.PARTS, "parts, also of a second stall");
            Scene.same(items, 0, "stalls on the ground");
            Scene.same(left.values().stream().mapToLong(Long::longValue).sum(), 7L, "what lies in it");
            helper.succeed();
        });
    }

    private static final String DEPLOYER = "com.simibubi.create.content.kinetics.deployer.DeployerBlockEntity";
    private static final String CANNON = "com.simibubi.create.content.schematics.cannon.SchematicannonBlockEntity";

    /** A real schematicannon with everything it needs builds a schematic with a full stall and planks. */
    static void cannon(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos main = StallTests.floor(level, helper.absolutePos(BlockPos.ZERO)), anchor = main.offset(-1, 7, 0);
        StallEntity stall = Stalls.place(level, main, Direction.NORTH, StallData.NEW.withTier(5));
        ItemStack diamonds = new ItemStack(Items.DIAMOND, 7);
        Mods.call(stall.shop(), "add", false, diamonds, 1, List.of(new ItemStack(Items.EMERALD)), List.of(diamonds));
        level.setBlock(main.offset(2, 0, 0), Blocks.OAK_PLANKS.defaultBlockState(), Block.UPDATE_ALL);
        var template = new net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate();
        template.fillFromWorld(level, main.offset(-1, 0, 0), new net.minecraft.core.Vec3i(4, 5, 2), false, null);
        try {
            var folder = ((java.nio.file.Path) Mods.get(Mods.type("com.simibubi.create.foundation.utility.CreatePaths"), "UPLOADED_SCHEMATICS_DIR")).resolve("tester");
            java.nio.file.Files.createDirectories(folder);
            net.minecraft.nbt.NbtIo.writeCompressed(template.save(new net.minecraft.nbt.CompoundTag()), folder.resolve("stall.nbt"));
        } catch (java.io.IOException e) {
            throw new IllegalStateException(e);
        }
        ItemStack schematic = (ItemStack) Mods.call(Mods.type("com.simibubi.create.content.schematics.SchematicItem"), "create", level, "stall.nbt", "tester");
        Class<?> components = Mods.type("com.simibubi.create.AllDataComponents");
        component(schematic, Mods.get(components, "SCHEMATIC_DEPLOYED"), true);
        component(schematic, Mods.get(components, "SCHEMATIC_ANCHOR"), anchor);
        BlockPos at = main.offset(-3, 0, -3);
        set(level, at, "create:schematicannon");
        set(level, at.west(), "create:creative_crate");
        Object cannon = level.getBlockEntity(at);
        Mods.call(Mods.get(cannon, "inventory"), "setStackInSlot", 0, schematic);
        Mods.set(cannon, Mods.type(CANNON), "replaceMode", 3);
        Mods.set(cannon, Mods.type(CANNON), "state", Mods.get(Mods.type(CANNON + "$State"), "RUNNING"));
        helper.runAfterDelay(500, () -> {
            boolean worked = level.getBlockState(anchor.offset(3, 0, 0)).is(Blocks.OAK_PLANKS);
            int parts = 0;
            for (BlockPos pos : BlockPos.betweenClosed(anchor, anchor.offset(3, 4, 1))) if (level.getBlockState(pos).is(Stalls.block)) parts++;
            String status = (String) Mods.get(cannon, "statusMsg");
            for (BlockPos pos : BlockPos.betweenClosed(anchor, anchor.offset(3, 4, 1))) level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
            StallTests.sweep(level, main);
            Scene.check(worked, "the schematicannon does not work at all: " + status);
            Scene.same(parts, 0, "parts it has built");
            helper.succeed();
        });
    }

    @SuppressWarnings("unchecked")
    private static void component(ItemStack stack, Object type, Object value) {
        stack.set((net.minecraft.core.component.DataComponentType<Object>) type, value);
    }

    private static void set(ServerLevel level, BlockPos pos, String block) {
        try {
            level.setBlock(pos, BlockStateParser.parseForBlock(BuiltInRegistries.BLOCK.asLookup(), block, true).blockState(), Block.UPDATE_ALL);
        } catch (CommandSyntaxException e) {
            throw new IllegalStateException(block, e);
        }
    }
}

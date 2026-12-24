package com.drehverschluss.tradescope.test;

import com.drehverschluss.tradescope.stall.StallData;
import com.drehverschluss.tradescope.stall.StallSpace;
import com.drehverschluss.tradescope.stall.Stalls;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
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

    private static void set(ServerLevel level, BlockPos pos, String block) {
        try {
            level.setBlock(pos, BlockStateParser.parseForBlock(BuiltInRegistries.BLOCK.asLookup(), block, true).blockState(), Block.UPDATE_ALL);
        } catch (CommandSyntaxException e) {
            throw new IllegalStateException(block, e);
        }
    }
}

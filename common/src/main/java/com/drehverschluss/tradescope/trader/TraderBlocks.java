package com.drehverschluss.tradescope.trader;

import com.drehverschluss.tradescope.Constants;
import com.drehverschluss.tradescope.platform.Services;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.function.BiConsumer;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.item.trading.Merchant;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;

/** The trader block of Easy Villagers, a villager inside a block. Only by reflection, so the mod stays optional. */
public final class TraderBlocks {
    private static final String ID = "easy_villagers", ROOT = "de.maxhenkel.easyvillagers.";
    @Nullable
    private static MethodHandle villager;
    private static boolean broken;

    /** Two times the same merchant in the hands of a machine: it never trades with a player. */
    private static final String MACHINE = "AutoTrader";

    private TraderBlocks() {}

    /** Can there be any? */
    public static boolean exist() {
        return !broken && Services.PLATFORM.isModLoaded(ID);
    }

    /** Every villager a player can trade with in one of these blocks. Only chunks that are there. */
    public static void forEachNear(ServerLevel level, BlockPos middle, int distance, BiConsumer<BlockPos, Villager> what) {
        for (int x = middle.getX() - distance >> 4; x <= middle.getX() + distance >> 4; x++) for (int z = middle.getZ() - distance >> 4; z <= middle.getZ() + distance >> 4; z++) {
            LevelChunk chunk = level.getChunkSource().getChunkNow(x, z);
            if (chunk == null || chunk.getBlockEntities().isEmpty()) continue;
            for (BlockEntity block : chunk.getBlockEntities().values()) {
                if (!block.getClass().getName().startsWith(ROOT) || block.getClass().getSimpleName().contains(MACHINE) || !(merchantIn(block) instanceof Villager villager) || !block.getBlockPos().closerThan(middle, distance)) continue;
                // It only gets its place when somebody opens the block, and until then it belongs to no village.
                if (!villager.isTrading()) villager.setPos(block.getBlockPos().getX() + 0.5, block.getBlockPos().getY() + 1.0, block.getBlockPos().getZ() + 0.5);
                what.accept(block.getBlockPos(), villager);
            }
        }
    }

    /** The merchant inside this block, null if there is none. */
    @Nullable
    public static Merchant merchantIn(@Nullable BlockEntity block) {
        if (block == null || broken || !block.getClass().getName().startsWith(ROOT) || !Services.PLATFORM.isModLoaded(ID)) return null;
        try {
            Class<?> trader = Class.forName(ROOT + "blocks.tileentity.TraderTileentityBase");
            if (!trader.isInstance(block)) return null;
            // Not by listing the methods: some classes of the mod name client classes.
            if (villager == null) villager = MethodHandles.publicLookup().findVirtual(trader, "getVillagerEntity", MethodType.methodType(Class.forName(ROOT + "entity.EasyVillagerEntity")));
            return villager.invoke(block) instanceof Merchant merchant ? merchant : null;
        } catch (Throwable e) {
            broken = true;
            Constants.LOG.warn("This version of Easy Villagers is not known, nobody is told that its traders are busy: {}", e.toString());
            return null;
        }
    }
}

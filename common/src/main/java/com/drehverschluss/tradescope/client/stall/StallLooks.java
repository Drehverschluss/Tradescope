package com.drehverschluss.tradescope.client.stall;

import com.drehverschluss.tradescope.stall.StallBlock;
import com.drehverschluss.tradescope.stall.StallData;
import com.drehverschluss.tradescope.stall.StallEntity;
import com.drehverschluss.tradescope.stall.StallForm;
import com.drehverschluss.tradescope.stall.StallSpace;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.RegistryAccess;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * What every stall around the player shows, for the threads that build chunks. They must not ask the main part itself: it is a block entity, and with Sodium a section
 * sees only two blocks beyond its border while the main part can be four blocks further down. The main parts tell this list when they come, change and go,
 * always on the main thread.
 */
public final class StallLooks {
    /** @param source who has told this, only to compare on the main thread, @param lamps those of the form, @param market those of the market stall that is shown if the look of the form is missing, @param smoke where the chimney is, @param sparks where fire burns */
    public record Shown(StallEntity source, Direction facing, StallEntity.Look look, List<StallForm.Lamp> lamps, List<StallForm.Lamp> market, Optional<Vec3> smoke, List<StallForm.Spark> sparks) {}

    private static final Map<BlockPos, Shown> SHOWN = new ConcurrentHashMap<>();
    /** The world the list belongs to. */
    @Nullable
    private static Level level;

    private StallLooks() {}

    /** Called from any thread. */
    @Nullable
    public static Shown at(BlockPos main) {
        return SHOWN.get(main);
    }

    /** The real block of the lamp that burns in this part, the part itself if there is none. Called from any thread. */
    public static BlockState burningLamp(BlockPos pos, BlockState part) {
        Shown stall = at(StallSpace.mainOf(pos, part.getValue(StallBlock.FACING), part.getValue(StallBlock.PART)));
        if (stall != null) for (StallForm.Lamp lamp : stall.lamps) if (lamp.part() == part.getValue(StallBlock.PART) && stall.look.burns(lamp)) return lamp.shown(true);
        return part;
    }

    public static void changed(StallEntity stall) {
        Level world = Minecraft.getInstance().level;
        if (world == null || stall.getLevel() != world) return; // a stall in the preview of another mod
        if (level != world) {
            clear();
            level = world;
        }
        RegistryAccess registries = world.registryAccess();
        StallData known = StallForm.shown(registries, stall.look().data());
        StallForm.Tier tier = StallForm.tier(registries, known);
        SHOWN.put(stall.getBlockPos().immutable(), new Shown(stall, stall.facing(), new StallEntity.Look(known, stall.look().candles()), StallMaterials.lamps(known, tier.lamps()), StallForm.tier(registries, known.shownAs(StallData.MARKET)).lamps(), tier.smoke(), tier.sparks()));
        // The other parts may lie in other sections, and those may have been built before this part was here.
        for (int part = 0; part < StallSpace.PARTS; part++) world.sendBlockUpdated(stall.getBlockPos().offset(StallSpace.offset(stall.facing(), part)), stall.getBlockState(), stall.getBlockState(), Block.UPDATE_IMMEDIATE);
    }

    /** Taken down, or its chunk is gone. Not if another one stands at the same place already. */
    public static void gone(StallEntity stall) {
        SHOWN.computeIfPresent(stall.getBlockPos(), (pos, shown) -> shown.source == stall ? null : shown);
    }

    /** Other looks are there than before. */
    public static void refresh() {
        for (Shown shown : List.copyOf(SHOWN.values())) changed(shown.source);
    }

    /** Another world, or none. */
    public static void clear() {
        SHOWN.clear();
        level = null;
    }

    /** By the place of the main part. */
    static void forEach(BiConsumer<BlockPos, Shown> what) {
        SHOWN.forEach(what);
    }

    public static int size() {
        return SHOWN.size();
    }
}

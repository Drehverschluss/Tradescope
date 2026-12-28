package com.drehverschluss.tradescope.client.stall;

import com.drehverschluss.tradescope.stall.StallBlock;
import com.drehverschluss.tradescope.stall.StallData;
import com.drehverschluss.tradescope.stall.StallEntity;
import com.drehverschluss.tradescope.stall.StallForm;
import com.drehverschluss.tradescope.stall.StallSpace;
import com.drehverschluss.tradescope.stall.Stalls;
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
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * What every stall around the player shows, for the threads that build chunks. They must not ask the main part itself: it is a block entity, and with Sodium a section
 * sees only two blocks beyond its border while the main part can be four blocks further down. The main parts tell this list when they come, change and go,
 * always on the main thread.
 */
public final class StallLooks {
    /** @param source who has told this, only to compare on the main thread, @param lamps those of the form, @param market those of the market stall that is shown if the model of the form is missing, @param smoke where the chimney is, @param sparks where fire burns, @param hidden it is just being built and draws itself, see {@link StallBuilding} */
    public record Shown(StallEntity source, Direction facing, StallEntity.Look look, List<StallForm.Lamp> lamps, List<StallForm.Lamp> market, Optional<Vec3> smoke, List<StallForm.Spark> sparks, boolean hidden) {
        private Shown with(boolean hidden) {
            return new Shown(source, facing, look, lamps, market, smoke, sparks, hidden);
        }
    }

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
        if (pos == ShaderBlocks.NOWHERE) return Blocks.LANTERN.defaultBlockState();
        Shown stall = at(StallSpace.mainOf(pos, part.getValue(StallBlock.FACING), part.getValue(StallBlock.PART)));
        if (stall != null && !stall.hidden) for (StallForm.Lamp lamp : stall.lamps) if (lamp.part() == part.getValue(StallBlock.PART) && stall.look.burns(lamp)) return lamp.shown(true);
        return part;
    }

    /** Data came from the server. */
    public static void changed(StallEntity stall) {
        Shown now = read(stall);
        if (now == null) return;
        put(now.with(StallBuilding.changed(at(stall.getBlockPos()), now)));
    }

    /** Null: it is in the preview of another mod. */
    @Nullable
    private static Shown read(StallEntity stall) {
        Level world = Minecraft.getInstance().level;
        if (world == null || stall.getLevel() != world) return null;
        if (level != world) {
            clear();
            level = world;
        }
        RegistryAccess registries = world.registryAccess();
        StallData known = StallForm.shown(registries, stall.look().data());
        StallForm.Tier tier = StallForm.tier(registries, known);
        StallForm.Tier market = StallForm.tier(registries, known.shownAs(StallData.MARKET)), seen = StallGeometry.isMissing(known) ? market : tier; // no fire in the air
        return new Shown(stall, stall.facing(), new StallEntity.Look(known, stall.look().candles()), StallMaterials.lamps(known, tier.lamps()), market.lamps(), seen.smoke(), seen.sparks(), false);
    }

    private static void put(Shown now) {
        StallEntity stall = now.source;
        SHOWN.put(stall.getBlockPos().immutable(), now);
        // The other parts may lie in other sections, and those may have been built before this part was here.
        for (int part = 0; part < StallSpace.PARTS; part++) stall.getLevel().sendBlockUpdated(stall.getBlockPos().offset(StallSpace.offset(stall.facing(), part)), stall.getBlockState(), stall.getBlockState(), Block.UPDATE_IMMEDIATE);
    }

    /** From now on the chunk shows it again. */
    static void show(StallEntity stall) {
        Shown shown = at(stall.getBlockPos());
        if (shown != null && shown.source == stall && shown.hidden) put(shown.with(false));
    }

    /** By its main part. */
    public static boolean isHidden(BlockPos main) {
        Shown shown = at(main);
        return shown != null && shown.hidden;
    }

    /** Taken down, or its chunk is gone. Not if another one stands at the same place already. */
    public static void gone(StallEntity stall) {
        Shown shown = at(stall.getBlockPos());
        if (shown == null || shown.source != stall) return;
        SHOWN.remove(stall.getBlockPos());
        BlockState now = level == null || Stalls.chunkArrives || !level.hasChunkAt(stall.getBlockPos()) ? null : level.getBlockState(stall.getBlockPos());
        StallBuilding.gone(shown, now != null && !(now.is(Stalls.block) && now.getValue(StallBlock.PART) == StallSpace.MAIN && now.getValue(StallBlock.FACING) == shown.facing));
    }

    /** Other skins are there than before. Nobody has changed the stalls, so nothing is built. */
    public static void refresh() {
        StallBuilding.clear();
        for (Shown shown : List.copyOf(SHOWN.values())) {
            Shown now = read(shown.source);
            if (now != null) put(now);
        }
    }

    /** Another world, or none. */
    public static void clear() {
        StallBuilding.clear();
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

package com.drehverschluss.tradescope.market;

import com.drehverschluss.tradescope.platform.Services;
import com.drehverschluss.tradescope.stall.StallEntity;
import com.drehverschluss.tradescope.stall.StallSpace;
import com.drehverschluss.tradescope.stall.StallTrouble;
import com.drehverschluss.tradescope.stall.StallTrouble.Reason;
import com.drehverschluss.tradescope.stall.Stalls;
import com.drehverschluss.tradescope.stall.Stalls.Spot;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Where a stall fits into a marketplace, the same for the preview and the server. Who may place one there is not decided here, see {@link com.drehverschluss.tradescope.server.Land}.
 * On open markets a way stays free: in front of every stall with both corners, and on both sides. Not behind it.
 */
public final class MarketRules {
    /** @param free blocks that stay free around the stalls of an open market */
    public record Known(List<Area> areas, int free) {
        public static final Known NONE = new Known(List.of(), 1);
    }

    /** Client only: what the server has told about the places nearby. */
    public static Supplier<Known> onClient = () -> Known.NONE;
    /** A player walks up this without jumping. */
    private static final double STEP = 0.6;
    /** The lower edge of what hangs above the way has to be this much higher than the ground of the second block. */
    private static final double HEAD = 0.8;

    private MarketRules() {}

    /** Columns of blocks, both ends included. */
    public record Rectangle(int minX, int minZ, int maxX, int maxZ) {
        boolean touches(Rectangle other) {
            return minX <= other.maxX && maxX >= other.minX && minZ <= other.maxZ && maxZ >= other.minZ;
        }

        public boolean contains(int x, int z) {
            return x >= minX && x <= maxX && z >= minZ && z <= maxZ;
        }

        private static Rectangle around(BlockPos one, BlockPos other) {
            return new Rectangle(Math.min(one.getX(), other.getX()), Math.min(one.getZ(), other.getZ()), Math.max(one.getX(), other.getX()), Math.max(one.getZ(), other.getZ()));
        }
    }

    public static Known known(Level level) {
        return level instanceof ServerLevel world ? new Known(Markets.of(world.getServer()).areas(world.dimension()), Services.CONFIG.marketFreeBlocks()) : onClient.get();
    }

    /** The area this stall stands in with all of it, null if there is none. */
    @Nullable
    public static Area areaOf(List<Area> areas, Spot spot) {
        for (Area area : areas) if (area.fit(spot) == Area.Fit.WHOLE) return area;
        return null;
    }

    /** Is any part of it on a marketplace? */
    public static boolean touches(List<Area> areas, Spot spot) {
        for (Area area : areas) if (area.fit(spot) != Area.Fit.NOTHING) return true;
        return false;
    }

    /**
     * On a plot the stall moves by itself so that all of it is inside, wherever somebody points in it. It keeps its direction. In that direction one of the three rows stays free, and
     * the stall always stands on the block that was clicked. Everywhere else the place stays as it is.
     */
    public static Spot snap(List<Area> areas, Spot spot, BlockPos clicked) {
        for (Area area : areas) {
            if (!area.isPlot() || !area.contains(clicked.below())) continue;
            BlockPos middle = new BlockPos(area.minX() + 1, clicked.getY(), area.minZ() + 1);
            BlockPos away = spot.main().subtract(middle);
            int ahead = away.getX() * spot.facing().getStepX() + away.getZ() * spot.facing().getStepZ();
            return new Spot(ahead > 0 ? middle.relative(spot.facing()) : middle, spot.facing());
        }
        return spot;
    }

    // ---------------------------------------------------------------- the ways

    public static Rectangle footprint(Spot spot) {
        Direction side = spot.facing().getClockWise();
        return Rectangle.around(spot.main().relative(side, -1), spot.main().relative(side, 1).relative(spot.facing(), 1 - StallSpace.DEPTH));
    }

    /** What stays free around a stall, together with the stall itself. */
    public static Rectangle way(Spot spot, int free) {
        Direction side = spot.facing().getClockWise();
        return Rectangle.around(spot.main().relative(side, -1 - free).relative(spot.facing(), free), spot.main().relative(side, 1 + free).relative(spot.facing(), 1 - StallSpace.DEPTH));
    }

    /** Only the rows before the counter, with both corners. */
    private static Rectangle front(Spot spot, int free) {
        Direction side = spot.facing().getClockWise();
        return Rectangle.around(spot.main().relative(side, -1 - free).relative(spot.facing(), free), spot.main().relative(side, 1 + free).relative(spot.facing(), 1));
    }

    /** Does the other stall stand where somebody walks? One that is far above or below is not in the way. */
    private static boolean blocks(Spot other, Spot spot, Rectangle way) {
        int ground = spot.main().getY(), bottom = other.main().getY();
        return way.touches(footprint(other)) && bottom <= ground + 1 && bottom + StallSpace.HEIGHT - 1 >= ground;
    }

    /** Null if the stall may stand here as far as the marketplace is concerned. Outside of all areas nothing is asked for. @param old the same stall as it stands now */
    @Nullable
    public static StallTrouble check(Level level, Spot spot, @Nullable StallEntity old) {
        Known known = known(level);
        if (known.areas.isEmpty() || !touches(known.areas, spot)) return null;
        Area area = areaOf(known.areas, spot);
        if (area == null) return new StallTrouble(Reason.NOT_WHOLE, spot.main());
        if (area.isPlot() || known.free <= 0) return null;
        List<Spot> others = near(level, spot, known.free, old);
        for (Spot other : others) {
            Area there = areaOf(known.areas, other);
            if (there == null || there.isPlot() || !blocks(spot, other, way(other, known.free))) continue;
            return new StallTrouble(blocks(spot, other, front(other, known.free)) ? Reason.WAY_OF_OTHER : Reason.WAY_BESIDE, spot.main(), other);
        }
        for (Spot other : others) if (blocks(other, spot, way(spot, known.free))) return new StallTrouble(blocks(other, spot, front(spot, known.free)) ? Reason.WAY_OF_THIS : Reason.WAY_BESIDE, spot.main(), spot);
        for (int row = 1; row <= known.free; row++) for (int column = -1; column <= 1; column++) {
            BlockPos pos = spot.main().relative(spot.facing(), row).relative(spot.facing().getClockWise(), column);
            BlockPos wall = wall(level, pos, old);
            if (wall != null) return new StallTrouble(Reason.WAY_BLOCKED, wall, level.getBlockState(wall).getBlock().getName());
        }
        return null;
    }

    /** What stops somebody who walks here, null if nothing does. */
    @Nullable
    private static BlockPos wall(Level level, BlockPos pos, @Nullable StallEntity old) {
        if (!level.isLoaded(pos)) return null;
        VoxelShape low = shape(level, pos, old), high = shape(level, pos.above(), old);
        if (!low.isEmpty() && low.max(Direction.Axis.Y) > STEP) return pos;
        return !high.isEmpty() && high.min(Direction.Axis.Y) < HEAD ? pos.above() : null;
    }

    private static VoxelShape shape(Level level, BlockPos pos, @Nullable StallEntity old) {
        BlockState state = level.getBlockState(pos);
        return state.is(Stalls.block) && old != null && Stalls.find(level, pos, state) == old ? net.minecraft.world.phys.shapes.Shapes.empty() : state.getCollisionShape(level, pos);
    }

    /** Every other stall that could have to do with the ways around this place. */
    static List<Spot> near(Level level, Spot spot, int free, @Nullable StallEntity old) {
        List<Spot> found = new ArrayList<>();
        int away = StallSpace.WIDTH + StallSpace.DEPTH + free;
        BlockPos main = spot.main();
        for (int x = SectionPos.blockToSectionCoord(main.getX() - away); x <= SectionPos.blockToSectionCoord(main.getX() + away); x++)
            for (int z = SectionPos.blockToSectionCoord(main.getZ() - away); z <= SectionPos.blockToSectionCoord(main.getZ() + away); z++) {
                if (!(level.getChunk(x, z, ChunkStatus.FULL, false) instanceof LevelChunk chunk)) continue;
                for (BlockEntity block : chunk.getBlockEntities().values())
                    if (block instanceof StallEntity stall && stall != old && !stall.isRemoved() && stall.getBlockPos().distManhattan(main) <= 2 * away + StallSpace.HEIGHT) found.add(stall.spot());
            }
        return found;
    }

    /** Is there a stall on this plot? */
    public static boolean isTaken(Level level, Area area) {
        Rectangle plot = new Rectangle(area.minX(), area.minZ(), area.maxX(), area.maxZ());
        BlockPos middle = new BlockPos((area.minX() + area.maxX()) / 2, area.low() + 1, (area.minZ() + area.maxZ()) / 2);
        for (Spot spot : near(level, new Spot(middle, Direction.NORTH), 0, null)) if (footprint(spot).touches(plot) && area.fit(spot) != Area.Fit.NOTHING) return true;
        return false;
    }
}

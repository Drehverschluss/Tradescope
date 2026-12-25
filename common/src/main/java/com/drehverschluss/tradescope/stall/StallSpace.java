package com.drehverschluss.tradescope.stall;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * The room of a stall: 3 wide, 2 deep, 5 high, the same for every form and tier. The files of the stalls count in pixels with the front to the north,
 * x and z start in the middle of the stall. The main part is the one in the middle of the front, at the bottom.
 */
public final class StallSpace {
    public static final int WIDTH = 3, DEPTH = 2, HEIGHT = 5, PARTS = WIDTH * DEPTH * HEIGHT;
    public static final int MAIN = 1;

    private StallSpace() {}

    /** @param column 0 to 2, from the west if the stall faces north, @param row 0 is the front */
    private static int part(int column, int height, int row) {
        return (height * DEPTH + row) * WIDTH + column;
    }

    /** The part a point lies in. What sticks out a little belongs to the part beside it. */
    public static int partAt(double x, double y, double z) {
        return part(Mth.clamp(Mth.floor((x + 24) / 16), 0, WIDTH - 1), Mth.clamp(Mth.floor(y / 16), 0, HEIGHT - 1), Mth.clamp(Mth.floor((z + 16) / 16), 0, DEPTH - 1));
    }

    /** From the main part to another one. */
    public static BlockPos offset(Direction facing, int part) {
        int x = part % WIDTH - 1, z = part / WIDTH % DEPTH, y = part / (WIDTH * DEPTH);
        return switch (facing) {
            case EAST -> new BlockPos(-z, y, x);
            case SOUTH -> new BlockPos(-x, y, -z);
            case WEST -> new BlockPos(z, y, -x);
            default -> new BlockPos(x, y, z);
        };
    }

    public static BlockPos mainOf(BlockPos pos, Direction facing, int part) {
        return pos.subtract(offset(facing, part));
    }

    /** All 30 parts in the world. */
    public static AABB room(BlockPos main, Direction facing) {
        AABB room = new AABB(main);
        for (int part = 0; part < PARTS; part++) room = room.minmax(new AABB(main.offset(offset(facing, part))));
        return room;
    }

    /**
     * The stall has another shape now, a new level for example. Whoever stands where there is something now gets the nearest free place beside the stall, so nobody
     * is stuck in the counter or in a post.
     */
    static void free(StallEntity stall) {
        Level level = stall.getLevel();
        BlockPos main = stall.getBlockPos();
        AABB room = room(main, stall.facing());
        VoxelShape shape = stall.tier().whole(stall.look().data(), stall.facing()).move(main.getX(), main.getY(), main.getZ());
        for (Entity entity : level.getEntities((Entity) null, room.inflate(0.5), one -> one.blocksBuilding && !one.isSpectator() && !one.noPhysics && !one.isPassenger())) {
            if (!Shapes.joinIsNotEmpty(shape, Shapes.create(entity.getBoundingBox().deflate(0.001)), BooleanOp.AND)) continue;
            Vec3 place = beside(level, entity, room);
            if (place != null) entity.teleportTo(place.x, place.y, place.z);
        }
    }

    @Nullable
    private static Vec3 beside(Level level, Entity entity, AABB room) {
        double away = entity.getBbWidth() / 2 + 0.05;
        AABB around = room.inflate(away, 0, away);
        List<Vec3> places = new ArrayList<>();
        for (double height : new double[] {entity.getY(), room.minY}) {
            for (double x = around.minX; x <= around.maxX + 0.01; x += 0.25) for (double z : new double[] {around.minZ, around.maxZ}) places.add(new Vec3(x, height, z));
            for (double z = around.minZ; z <= around.maxZ + 0.01; z += 0.25) for (double x : new double[] {around.minX, around.maxX}) places.add(new Vec3(x, height, z));
        }
        places.sort(Comparator.comparingDouble(entity::distanceToSqr));
        AABB body = entity.getBoundingBox();
        // With something to stand on first, then anywhere beside it, and between walls on top of it.
        for (boolean ground : new boolean[] {true, false}) for (Vec3 place : places) {
            AABB there = body.move(place.subtract(entity.position()));
            if (level.noCollision(entity, there) && (!ground || !level.noCollision(entity, there.move(0, -0.6, 0)))) return place;
        }
        Vec3 above = new Vec3(entity.getX(), room.maxY + 0.05, entity.getZ());
        return level.noCollision(entity, body.move(above.subtract(entity.position()))) ? above : null;
    }

    /** A point of the file in blocks, seen from the corner of the main part. */
    public static Vec3 toWorld(Direction facing, double x, double y, double z) {
        double a = x / 16, b = z / 16 + 0.5;
        return switch (facing) {
            case EAST -> new Vec3(0.5 - b, y / 16, 0.5 + a);
            case SOUTH -> new Vec3(0.5 - a, y / 16, 0.5 - b);
            case WEST -> new Vec3(0.5 + b, y / 16, 0.5 - a);
            default -> new Vec3(0.5 + a, y / 16, 0.5 + b);
        };
    }
}

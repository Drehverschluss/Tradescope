package com.drehverschluss.tradescope.stall;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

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

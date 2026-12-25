package com.drehverschluss.tradescope.client.stall;

import com.drehverschluss.tradescope.stall.StallSpace;
import java.util.Arrays;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;

/** The highest corner of a stall in every small square of its ground, in pixels. Only corners count: nothing between them can hide more than they do. */
final class Skyline {
    private static final int CELL = 2, ACROSS = 32, DEEP = 24;
    private final double[] corners = new double[ACROSS * DEEP * 3];

    Skyline() {
        for (int i = 1; i < corners.length; i += 3) corners[i] = -1;
    }

    void add(double x, double y, double z) {
        int column = Math.clamp((int) Math.floor(x / CELL) + ACROSS / 2, 0, ACROSS - 1), row = Math.clamp((int) Math.floor(z / CELL) + DEEP / 2, 0, DEEP - 1), at = (row * ACROSS + column) * 3;
        if (y <= corners[at + 1]) return;
        corners[at] = x;
        corners[at + 1] = y;
        corners[at + 2] = z;
    }

    void add(Skyline other) {
        for (int i = 0; i < corners.length; i += 3) if (other.corners[i + 1] >= 0) add(other.corners[i], other.corners[i + 1], other.corners[i + 2]);
    }

    /** All of them in blocks, seen from the corner of the main part. */
    double[] points(Direction facing) {
        double[] points = new double[corners.length];
        int count = 0;
        for (int i = 0; i < corners.length; i += 3) {
            if (corners[i + 1] < 0) continue;
            Vec3 at = StallSpace.toWorld(facing, corners[i], corners[i + 1], corners[i + 2]);
            points[count++] = at.x;
            points[count++] = at.y;
            points[count++] = at.z;
        }
        return Arrays.copyOf(points, count);
    }
}

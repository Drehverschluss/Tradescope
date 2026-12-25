package com.drehverschluss.tradescope.look;

/**
 * Where the name above a stall hangs, so the stall itself never hides it: seen from near, a wheel at the front of the roof is higher in the picture than a sign above the middle.
 * It only comes nearer to the eye, at the same height, and no further than needed.
 */
public final class SignPlace {
    /** Never nearer than this, in blocks. Whoever stands that near looks past it anyway. */
    private static final double NEAREST = 1;

    private SignPlace() {}

    /**
     * Everything counts in blocks from the eye.
     *
     * @param points  x, y and z of the highest points of the stall, one after the other
     * @param x       to the sign as it hangs without a stall in the way, @param bottom its lower edge
     * @param toX     where the camera looks, level and one block long
     * @return how much of the way to the sign is left: 1 it hangs where it always does.
     */
    public static double way(double[] points, double x, double bottom, double z, double toX, double toZ) {
        double deep = x * toX + z * toZ; // the sign stands upright in the picture, so all of it is equally far away in this direction
        if (deep <= NEAREST) return 1;
        double least = deep;
        for (int i = 0; i < points.length; i += 3) {
            double height = points[i + 1], near = points[i] * toX + points[i + 2] * toZ;
            if (height <= 0 || near <= 0) continue; // below the eye or behind it
            // The line from the eye over this point is as high as the sign after so many blocks
            least = Math.min(least, near * bottom / height);
        }
        return Math.max(least, NEAREST) / deep;
    }
}

package com.drehverschluss.tradescope.look.motion;

/**
 * Where something is: 12 numbers, three rows of a matrix with the way it is moved as the last one of each row. Everything counts in pixels like the files of the stalls. Written
 * into arrays that are there already, so nothing is made anew while the game draws.
 */
public final class Places {
    public static final int SIZE = 12;
    public static final double[] NOWHERE_ELSE = {1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0};

    private Places() {}

    /** Turned around x, then y, then z, each around the pivot, like Blockbench does it. Size first, the way last. */
    static void own(double[] into, int at, double[] pivot, int from, double turnX, double turnY, double turnZ, double moveX, double moveY, double moveZ, double sizeX, double sizeY, double sizeZ) {
        double sx = sin(turnX), cx = cos(turnX), sy = sin(turnY), cy = cos(turnY), sz = sin(turnZ), cz = cos(turnZ);
        into[at] = cz * cy * sizeX;
        into[at + 1] = (cz * sy * sx - sz * cx) * sizeY;
        into[at + 2] = (cz * sy * cx + sz * sx) * sizeZ;
        into[at + 4] = sz * cy * sizeX;
        into[at + 5] = (sz * sy * sx + cz * cx) * sizeY;
        into[at + 6] = (sz * sy * cx - cz * sx) * sizeZ;
        into[at + 8] = -sy * sizeX;
        into[at + 9] = cy * sx * sizeY;
        into[at + 10] = cy * cx * sizeZ;
        double x = pivot[from], y = pivot[from + 1], z = pivot[from + 2];
        for (int row = 0; row < 3; row++) {
            int i = at + row * 4;
            into[i + 3] = (row == 0 ? x + moveX : row == 1 ? y + moveY : z + moveZ) - into[i] * x - into[i + 1] * y - into[i + 2] * z;
        }
    }

    private static double sin(double degrees) {
        return degrees == 0 ? 0 : Math.sin(Math.toRadians(degrees));
    }

    private static double cos(double degrees) {
        return degrees == 0 ? 1 : Math.cos(Math.toRadians(degrees));
    }

    /** The second one, seen from inside of the first one. The result may take the place of the second. */
    public static void inside(double[] outer, int a, double[] inner, int b, double[] into, int at) {
        for (int column = 0; column < 4; column++) {
            double x = inner[b + column], y = inner[b + 4 + column], z = inner[b + 8 + column];
            for (int row = 0; row < 3; row++) into[at + row * 4 + column] = outer[a + row * 4] * x + outer[a + row * 4 + 1] * y + outer[a + row * 4 + 2] * z + (column == 3 ? outer[a + row * 4 + 3] : 0);
        }
    }

    /** Something that is turned in one go, for example a part inside of a group. */
    public static double[] turned(double[] outer, double[] pivot, double[] turn) {
        double[] place = new double[SIZE];
        own(place, 0, pivot, 0, turn[0], turn[1], turn[2], 0, 0, 0, 1, 1, 1);
        inside(outer, 0, place, 0, place, 0);
        return place;
    }

    /** Where a point is. */
    public static double[] of(double[] places, int at, double x, double y, double z) {
        double[] point = new double[3];
        for (int row = 0; row < 3; row++) point[row] = places[at + row * 4] * x + places[at + row * 4 + 1] * y + places[at + row * 4 + 2] * z + places[at + row * 4 + 3];
        return point;
    }

    /** Three rows that say where something looks that looks along an axis inside. Its length means nothing, and for something mirrored it is the other way round. */
    public static void normals(double[] m, int at, double[] into) {
        for (int row = 0; row < 3; row++) for (int column = 0; column < 3; column++) {
            int r = (row + 1) % 3 * 4, s = (row + 2) % 3 * 4, c = (column + 1) % 3, d = (column + 2) % 3;
            into[row * 3 + column] = m[at + r + c] * m[at + s + d] - m[at + r + d] * m[at + s + c];
        }
    }

    /** The point inside that is at 0, 0, 0 outside. @return how many times larger everything is outside, 0 if it is flat */
    public static double origin(double[] m, int at, double[] into) {
        double volume = volume(m, at);
        if (Math.abs(volume) < 1e-15) return 0;
        for (int axis = 0; axis < 3; axis++) {
            int c = (axis + 1) % 3, d = (axis + 2) % 3;
            double sum = 0;
            for (int row = 0; row < 3; row++) {
                int r = (row + 1) % 3 * 4, s = (row + 2) % 3 * 4;
                sum += (m[at + r + c] * m[at + s + d] - m[at + r + d] * m[at + s + c]) * m[at + row * 4 + 3];
            }
            into[axis] = -sum / volume;
        }
        return Math.cbrt(Math.abs(volume));
    }

    /** How much larger the room inside is, less than 0 if it is mirrored. 0: flat, so there is nothing to see. */
    public static double volume(double[] m, int at) {
        return m[at] * (m[at + 5] * m[at + 10] - m[at + 6] * m[at + 9]) - m[at + 1] * (m[at + 4] * m[at + 10] - m[at + 6] * m[at + 8]) + m[at + 2] * (m[at + 4] * m[at + 9] - m[at + 5] * m[at + 8]);
    }
}

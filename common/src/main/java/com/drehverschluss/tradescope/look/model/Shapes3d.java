package com.drehverschluss.tradescope.look.model;

import com.drehverschluss.tradescope.look.model.BlockbenchModel.Cube;
import com.drehverschluss.tradescope.look.model.BlockbenchModel.Turn;
import com.drehverschluss.tradescope.look.motion.Places;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.BitSet;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/** The geometry behind a stall: what stops somebody, the outline, where the owner has room. All numbers are pixels, the front looks to the north and the middle is at 0. */
final class Shapes3d {
    static final int[][] ROOM = {{-24, 24}, {0, 80}, {-16, 16}};
    /** So far a roof may stick out of the room, below and above on every axis. The ground hides the corner of something that is turned. */
    static final double[][] OVERHANG = {{2, 2}, {2, 0.1}, {2, 2}};
    private static final int CELL = 2;
    /** Axis and direction of a side. */
    static final Map<String, int[]> SIDE = Map.of("east", new int[] {0, 1}, "west", new int[] {0, -1}, "up", new int[] {1, 1}, "down", new int[] {1, -1}, "south", new int[] {2, 1}, "north", new int[] {2, -1});
    static final Map<String, String> OPPOSITE = Map.of("east", "west", "west", "east", "up", "down", "down", "up", "south", "north", "north", "south");
    /** The two other axes a point moves along when it turns around the first one. */
    private static final int[][] PLANE = {{1, 2}, {2, 0}, {0, 1}};

    private Shapes3d() {}

    // ---------------------------------------------------------------- corners and turning

    /** @param way 1 turns with the part, -1 back */
    static double[] turned(double x, double y, double z, Turn turn, int way) {
        double[] point = {x, y, z};
        if (turn == null) return point;
        int a = PLANE[turn.axis()][0], b = PLANE[turn.axis()][1];
        double c = Math.cos(Math.toRadians(turn.angle())), s = way * Math.sin(Math.toRadians(turn.angle()));
        double u = point[a] - turn.origin()[a], v = point[b] - turn.origin()[b];
        point[a] = turn.origin()[a] + u * c - v * s;
        point[b] = turn.origin()[b] + u * s + v * c;
        return point;
    }

    static List<double[]> corners(Cube cube) {
        List<double[]> corners = new ArrayList<>();
        for (double x : new double[] {cube.from()[0], cube.to()[0]}) for (double y : new double[] {cube.from()[1], cube.to()[1]}) for (double z : new double[] {cube.from()[2], cube.to()[2]})
            corners.add(cube.moves() ? Places.of(cube.place(), 0, x, y, z) : turned(x, y, z, cube.turn(), 1));
        return corners;
    }

    /** Lowest and highest corner after turning. */
    static double[][] bounds(Cube cube, double more) {
        double[] low = {1e9, 1e9, 1e9}, high = {-1e9, -1e9, -1e9};
        for (double[] corner : corners(cube)) for (int i = 0; i < 3; i++) {
            low[i] = Math.min(low[i], corner[i]);
            high[i] = Math.max(high[i], corner[i]);
        }
        for (int i = 0; i < 3; i++) {
            low[i] -= more;
            high[i] += more;
        }
        return new double[][] {low, high};
    }

    static double[] middle(Cube cube) {
        double[] middle = new double[3];
        List<double[]> corners = corners(cube);
        for (double[] corner : corners) for (int i = 0; i < 3; i++) middle[i] += corner[i];
        for (int i = 0; i < 3; i++) middle[i] /= corners.size();
        return middle;
    }

    private static boolean overlap(double[][] a, double[][] b) {
        for (int i = 0; i < 3; i++) if (!(a[0][i] < b[1][i] && a[1][i] > b[0][i])) return false;
        return true;
    }

    // ---------------------------------------------------------------- what stops somebody

    /** Cells of 2 pixels that are at least half full, as few boxes as possible. So coins, cords and cloths fall out, and nothing reaches out of the room. */
    static List<double[]> collision(List<Cube> cubes) {
        int sx = ROOM[0][1] - ROOM[0][0], sy = ROOM[1][1] - ROOM[1][0], sz = ROOM[2][1] - ROOM[2][0];
        BitSet full = new BitSet(sx * sy * sz);
        for (Cube cube : cubes) {
            double[][] bounds = bounds(cube, 2);
            int[] low = new int[3], high = new int[3];
            for (int i = 0; i < 3; i++) {
                low[i] = Math.max((int) Math.floor(bounds[0][i]) - ROOM[i][0], 0);
                high[i] = Math.min((int) Math.ceil(bounds[1][i]) - ROOM[i][0], ROOM[i][1] - ROOM[i][0]);
            }
            for (int x = low[0]; x < high[0]; x++) for (int y = low[1]; y < high[1]; y++) for (int z = low[2]; z < high[2]; z++) {
                double[] p = turned(x + ROOM[0][0] + 0.5, y + ROOM[1][0] + 0.5, z + ROOM[2][0] + 0.5, cube.turn(), -1);
                if (isInside(p, cube, 0)) full.set((x * sy + y) * sz + z);
            }
        }
        int cx = sx / CELL, cy = sy / CELL, cz = sz / CELL;
        boolean[][][] left = new boolean[cx][cy][cz];
        int remaining = 0;
        for (int x = 0; x < cx; x++) for (int y = 0; y < cy; y++) for (int z = 0; z < cz; z++) {
            int count = 0;
            for (int i = 0; i < 8; i++) if (full.get(((x * 2 + (i & 1)) * sy + y * 2 + (i >> 1 & 1)) * sz + z * 2 + (i >> 2))) count++;
            if (count >= 4) {
                left[x][y][z] = true;
                remaining++;
            }
        }
        List<double[]> boxes = new ArrayList<>();
        int[] size = {cx, cy, cz};
        while (remaining > 0) {
            int most = 0, seen = 0;
            int[] bestLow = null, bestHigh = null;
            search:
            for (int x = 0; x < cx; x++) for (int y = 0; y < cy; y++) for (int z = 0; z < cz; z++) {
                if (!left[x][y][z]) continue;
                if (seen++ == 40) break search; // the largest box at one of the first corners
                for (int[] order : new int[][] {{0, 1, 2}, {1, 0, 2}, {2, 1, 0}, {0, 2, 1}}) {
                    int[] low = {x, y, z}, high = {x + 1, y + 1, z + 1};
                    for (int axis : order) while (high[axis] < size[axis] && isFull(left, low, high, axis)) high[axis]++;
                    int volume = (high[0] - low[0]) * (high[1] - low[1]) * (high[2] - low[2]);
                    if (volume > most) {
                        most = volume;
                        bestLow = low;
                        bestHigh = high;
                    }
                }
            }
            for (int x = bestLow[0]; x < bestHigh[0]; x++) for (int y = bestLow[1]; y < bestHigh[1]; y++) for (int z = bestLow[2]; z < bestHigh[2]; z++) left[x][y][z] = false;
            remaining -= most;
            if (most <= 1) continue;
            double[] box = new double[6];
            for (int i = 0; i < 3; i++) {
                box[i] = bestLow[i] * CELL + ROOM[i][0];
                box[i + 3] = bestHigh[i] * CELL + ROOM[i][0];
            }
            boxes.add(box);
        }
        return boxes;
    }

    /** The next slice in this direction. */
    private static boolean isFull(boolean[][][] cells, int[] low, int[] high, int axis) {
        int[] from = low.clone(), to = high.clone();
        from[axis] = high[axis];
        to[axis] = high[axis] + 1;
        for (int x = from[0]; x < to[0]; x++) for (int y = from[1]; y < to[1]; y++) for (int z = from[2]; z < to[2]; z++) if (!cells[x][y][z]) return false;
        return true;
    }

    private static boolean isInside(double[] p, Cube cube, double less) {
        for (int i = 0; i < 3; i++) if (!(p[i] > cube.from()[i] + less && p[i] < cube.to()[i] - less)) return false;
        return true;
    }

    /** Those that stop nobody: everything that does not stand on the ground, not even on something else of the same group. */
    static List<Cube> loose(List<Cube> cubes) {
        List<double[][]> bounds = cubes.stream().map(cube -> bounds(cube, 0.3)).toList();
        Set<Integer> standing = new HashSet<>();
        List<Integer> todo = new ArrayList<>();
        for (int i = 0; i < bounds.size(); i++) if (bounds.get(i)[0][1] < 1.2 && standing.add(i)) todo.add(i);
        while (!todo.isEmpty()) {
            double[][] below = bounds.get(todo.removeLast());
            for (int i = 0; i < bounds.size(); i++) if (!standing.contains(i) && overlap(bounds.get(i), below)) {
                standing.add(i);
                todo.add(i);
            }
        }
        List<Cube> loose = new ArrayList<>();
        for (int i = 0; i < cubes.size(); i++) if (!standing.contains(i)) loose.add(cubes.get(i));
        return loose;
    }

    // ---------------------------------------------------------------- the outline

    private static final Set<String> BODY = Set.of("front", "seite", "leiste", "sockel", "leiste_oben", "sockel_seite", "eckpfosten", "mauer", "mauer_seite", "wollwand", "wollwand_seite", "stamm", "stamm_seite", "latte", "latte_seite", "pfosten",
        "wanne", "rippe", "fass", "hackstock", "klotz", "kiste", "kiste_rand", "steinblock", "wollballen", "fuss", "stein", "stapelholz", "bein", "buch", "buch_seiten", "buch_ruecken");
    private static final Set<String> TOP = Set.of("platte", "platte_seite", "kante", "kante_seite", "brett", "bohle", "steinplatte"), POSTS = Set.of("pfosten", "pfosten_vorne", "pfosten_hinten", "vorne", "hinten", "pfeiler", "seitenpfosten");
    /** They stand out differently on purpose, so the line follows every one of them. */
    private static final Set<String> UNEVEN = Set.of("brett", "bohle", "planke", "heck");

    /** The counter and the posts, exactly on their edges. Empty: the stall has no counter, then its whole shape is the outline. */
    static List<double[]> outline(List<Cube> counter, List<Cube> posts) {
        List<Cube> straight = counter.stream().filter(cube -> cube.turn() == null).toList();
        List<Cube> body = straight.stream().filter(cube -> BODY.contains(cube.name())).toList(), top = straight.stream().filter(cube -> TOP.contains(cube.name())).toList();
        List<double[]> boxes = new ArrayList<>();
        if (body.isEmpty() && top.isEmpty()) boxes.addAll(whole(straight)); // names nobody knows: one box around everything that touches
        else {
            if (!top.isEmpty()) { // a ball of hay beside it is no counter
                double low = top.stream().mapToDouble(cube -> cube.from()[0]).min().orElseThrow(), high = top.stream().mapToDouble(cube -> cube.to()[0]).max().orElseThrow();
                body = body.stream().filter(cube -> cube.from()[0] < high - 1 && cube.to()[0] > low + 1).toList();
            }
            for (List<Cube> part : List.of(body, top)) if (!part.isEmpty()) boxes.addAll(tidy(part, part.stream().anyMatch(cube -> UNEVEN.contains(cube.name())) ? 0.3 : 0.75));
        }
        List<Cube> standing = posts.stream().filter(cube -> cube.turn() == null && POSTS.contains(cube.name())).toList();
        if (standing.isEmpty()) standing = posts.stream().filter(cube -> cube.turn() == null && cube.to()[1] - cube.from()[1] > 2 * Math.max(cube.to()[0] - cube.from()[0], cube.to()[2] - cube.from()[2])).toList();
        List<double[]> middles = new ArrayList<>();
        List<List<Cube>> columns = new ArrayList<>();
        for (Cube cube : standing) { // pieces above each other belong together
            double[] middle = {(cube.from()[0] + cube.to()[0]) / 2, (cube.from()[2] + cube.to()[2]) / 2};
            int column = 0;
            while (column < middles.size() && Math.max(Math.abs(middles.get(column)[0] - middle[0]), Math.abs(middles.get(column)[1] - middle[1])) >= 1.5) column++;
            if (column == middles.size()) {
                middles.add(middle);
                columns.add(new ArrayList<>());
            }
            columns.get(column).add(cube);
        }
        for (List<Cube> column : columns) boxes.addAll(tidy(column, 0.5));
        return boxes;
    }

    private static List<double[]> boxes(List<Cube> cubes) {
        List<double[]> boxes = new ArrayList<>();
        for (Cube cube : cubes) boxes.add(new double[] {cube.from()[0], cube.from()[1], cube.from()[2], cube.to()[0], cube.to()[1], cube.to()[2]});
        return boxes;
    }

    private static List<double[]> whole(List<Cube> cubes) {
        List<double[]> piles = boxes(cubes);
        boolean joined = true;
        while (joined) {
            joined = false;
            search:
            for (int a = 0; a < piles.size(); a++) for (int b = 0; b < a; b++) {
                double[] one = piles.get(a), other = piles.get(b);
                boolean touch = true;
                for (int i = 0; i < 3; i++) touch &= one[i] < other[i + 3] + 0.3 && other[i] < one[i + 3] + 0.3;
                if (!touch) continue;
                piles.remove(a);
                piles.remove(b);
                piles.add(around(one, other));
                joined = true;
                break search;
            }
        }
        return piles;
    }

    private static double[] around(double[] a, double[] b) {
        double[] both = new double[6];
        for (int i = 0; i < 6; i++) both[i] = i < 3 ? Math.min(a[i], b[i]) : Math.max(a[i], b[i]);
        return both;
    }

    /** Few boxes with the same edges. Boards are a little apart from each other in a model, so nothing flickers: what is nearer than the gap becomes one edge, the outermost. */
    private static List<double[]> tidy(List<Cube> cubes, double gap) {
        List<double[]> boxes = boxes(cubes);
        for (int axis = 0; axis < 3; axis++) {
            TreeSet<Double> sorted = new TreeSet<>();
            for (double[] box : boxes) {
                sorted.add(box[axis]);
                sorted.add(box[axis + 3]);
            }
            List<List<Double>> groups = new ArrayList<>();
            double last = Double.NEGATIVE_INFINITY;
            for (double value : sorted) {
                if (value - last > gap) groups.add(new ArrayList<>());
                groups.getLast().add(value);
                last = value;
            }
            for (int i = 0; i < groups.size(); i++) {
                List<Double> group = groups.get(i);
                int from = axis, to = axis + 3;
                boolean starts = boxes.stream().anyMatch(box -> group.contains(box[from])), ends = boxes.stream().anyMatch(box -> group.contains(box[to]));
                double edge = i == 0 || starts && !ends ? group.getFirst() : i == groups.size() - 1 || ends && !starts ? group.getLast() : group.stream().mapToDouble(value -> value).sum() / group.size();
                for (int side : new int[] {from, to}) for (double[] box : boxes) if (group.contains(box[side])) box[side] = edge;
            }
        }
        Comparator<double[]> order = Arrays::compare;
        List<double[]> left = new ArrayList<>();
        for (double[] box : boxes.stream().sorted(order).toList()) {
            if (!left.isEmpty() && Arrays.equals(left.getLast(), box)) continue;
            left.add(box);
        }
        left.removeIf(box -> !(box[3] - box[0] > 0.01 && box[4] - box[1] > 0.01 && box[5] - box[2] > 0.01));
        while (joinTwo(left)) {}
        left.sort(order);
        return left;
    }

    /** One that lies in another, or that goes on exactly where the other ends. */
    private static boolean joinTwo(List<double[]> boxes) {
        for (double[] a : boxes) for (double[] b : boxes) {
            if (a == b) continue;
            boolean inside = true;
            int differ = 0, where = 0;
            for (int i = 0; i < 3; i++) {
                inside &= a[i] >= b[i] && a[i + 3] <= b[i + 3];
                if (a[i] == b[i] && a[i + 3] == b[i + 3]) continue;
                if (differ++ == 0) where = i;
            }
            double[] both;
            if (inside) both = b;
            else if (differ == 1 && a[where] <= b[where + 3] && b[where] <= a[where + 3]) both = around(a, b);
            else continue;
            boxes.removeIf(box -> box == a || box == b);
            boxes.add(both);
            return true;
        }
        return false;
    }

    // ---------------------------------------------------------------- open boards

    /**
     * Roof boards: a side is missing because the next board lies there, but it does not cover it completely. Blockbench shows the inside through such a gap, the game does not, and
     * one could look through the stall. The numbers of the parts that need their insides as well. Pictures and cloths only have a front and a back on purpose.
     */
    static Set<Integer> open(List<Cube> cubes) {
        double[] steps = new double[16];
        steps[0] = 0.01;
        steps[1] = 0.03;
        for (int i = 0; i < 12; i++) steps[i + 2] = (i + 0.5) / 12;
        steps[14] = 0.97;
        steps[15] = 0.99;
        Set<String> found = new HashSet<>();
        List<double[][]> bounds = cubes.stream().map(cube -> bounds(cube, 0.05)).toList();
        for (int i = 0; i < cubes.size(); i++) {
            Cube cube = cubes.get(i);
            if (found.contains(cube.name()) || cube.faces().size() < 3 || cube.to()[0] - cube.from()[0] < 0.1 || cube.to()[1] - cube.from()[1] < 0.1 || cube.to()[2] - cube.from()[2] < 0.1) continue;
            for (Map.Entry<String, int[]> side : SIDE.entrySet()) if (!cube.faces().containsKey(side.getKey()) && isOpen(cubes, bounds, i, side.getValue()[0], side.getValue()[1], steps)) {
                found.add(cube.name());
                break;
            }
        }
        Set<Integer> open = new HashSet<>();
        for (Cube cube : cubes) if (found.contains(cube.name()) && cube.faces().size() >= 3 && cube.faces().size() < 6) open.add(cube.number()); // through one open board somebody sees into the next one
        return open;
    }

    private static boolean isOpen(List<Cube> cubes, List<double[][]> bounds, int index, int axis, int way, double[] steps) {
        Cube cube = cubes.get(index);
        int a = axis == 0 ? 1 : 0, b = axis == 2 ? 1 : 2;
        List<double[]> points = new ArrayList<>();
        for (double u : steps) for (double v : steps) {
            double[] point = new double[3];
            point[axis] = (way > 0 ? cube.to() : cube.from())[axis] + way * 0.01;
            point[a] = cube.from()[a] + u * (cube.to()[a] - cube.from()[a]);
            point[b] = cube.from()[b] + v * (cube.to()[b] - cube.from()[b]);
            point = turned(point[0], point[1], point[2], cube.turn(), 1);
            if (point[1] > 0.05) points.add(point); // nobody sees what lies on the ground
        }
        for (int j = 0; j < cubes.size() && !points.isEmpty(); j++) {
            if (j == index) continue;
            Cube other = cubes.get(j);
            double[][] near = bounds.get(j);
            points.removeIf(point -> {
                for (int i = 0; i < 3; i++) if (point[i] < near[0][i] || point[i] > near[1][i]) return false;
                return isInside(turned(point[0], point[1], point[2], other.turn(), -1), other, -1e-4);
            });
        }
        return !points.isEmpty();
    }

    // ---------------------------------------------------------------- room for whoever stands there

    /** Who can stand at a stall. The head of a villager turns, so it is round here. */
    enum Somebody { OWNER, VILLAGER }

    private static final int REACH = 72, TALL = 140;

    private static List<int[]> cells(Somebody who) {
        List<int[]> cells = new ArrayList<>();
        double[][] boxes = who == Somebody.OWNER ? new double[][] {{-4.5, 23.5, -4.5, 4.5, 32.5, 4.5}, {-8, 12, -2, 8, 24, 2}, {-4, 0, -2, 4, 12, 2}} : new double[][] {{-4.3, 0, -3.3, 4.3, 22.5, 3.3}, {-7.5, 14.4, -6.1, 7.5, 22, 2}};
        for (double[] box : boxes) for (double x = box[0] + 0.125; x < box[3]; x += 0.25) for (double y = box[1] + 0.125; y < box[4]; y += 0.25) for (double z = box[2] + 0.125; z < box[5]; z += 0.25) cells.add(cell(x, y, z));
        if (who == Somebody.VILLAGER) for (double x = -6; x <= 6; x += 0.25) for (double z = -6; z <= 6; z += 0.25) if (Math.hypot(x, z) <= 6) for (double y = 22.625; y < 32.4; y += 0.25) cells.add(cell(x, y, z));
        return cells;
    }

    private static int[] cell(double x, double y, double z) {
        return new int[] {(int) Math.floor(x * 4) + REACH, (int) Math.floor(y * 4), (int) Math.floor(z * 4) + REACH};
    }

    /** The nearest place where nobody is stuck in the model, rather to the front than to the side. Null if there is none. */
    static double[] place(double[] wanted, List<Cube> cubes, List<Somebody> who) {
        boolean[][][] grid = new boolean[2 * REACH][TALL][2 * REACH];
        double[] start = {wanted[0] - REACH / 4.0, wanted[1], wanted[2] - REACH / 4.0};
        int[] size = {2 * REACH, TALL, 2 * REACH};
        for (Cube cube : cubes) {
            double[][] bounds = bounds(cube, 0);
            int[] low = new int[3], high = new int[3];
            for (int i = 0; i < 3; i++) {
                low[i] = Math.clamp((long) Math.floor((bounds[0][i] - start[i]) * 4), 0, size[i]);
                high[i] = Math.clamp((long) Math.ceil((bounds[1][i] - start[i]) * 4), 0, size[i]);
            }
            for (int x = low[0]; x < high[0]; x++) for (int y = low[1]; y < high[1]; y++) for (int z = low[2]; z < high[2]; z++)
                if (isInside(turned(start[0] + (x + 0.5) / 4, start[1] + (y + 0.5) / 4, start[2] + (z + 0.5) / 4, cube.turn(), -1), cube, 0.05)) grid[x][y][z] = true;
        }
        List<List<int[]>> figures = who.stream().map(Shapes3d::cells).toList();
        List<int[]> steps = new ArrayList<>();
        for (int x = -12; x <= 12; x++) for (int z = -16; z <= 8; z++) steps.add(new int[] {x, z});
        steps.sort(Comparator.<int[]>comparingDouble(step -> Math.abs(step[0]) * 1.5 + Math.abs(step[1])).thenComparingInt(step -> step[0]).thenComparingInt(step -> step[1]));
        for (int[] step : steps) if (figures.stream().allMatch(figure -> figure.stream().noneMatch(cell -> grid[cell[0] + step[0]][cell[1]][cell[2] + step[1]]))) return new double[] {wanted[0] + step[0] / 4.0, wanted[1], wanted[2] + step[1] / 4.0};
        return null;
    }
}

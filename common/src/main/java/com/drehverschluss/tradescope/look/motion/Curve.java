package com.drehverschluss.tradescope.look.motion;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonSyntaxException;
import java.util.Locale;
import net.minecraft.util.GsonHelper;

/**
 * How one thing of a group changes over the time: its turning, its way or its size. Calculated like Blockbench does it, everything that stays the same is prepared once.
 * The same calculation is in make_stalls.py.
 */
final class Curve {
    private enum Way { LINEAR, STEP, CATMULLROM, BEZIER }

    /** So near to a point Blockbench takes exactly its value. */
    private static final double SAME = 1 / 1200.0;
    private static final int MOST = 20_000;
    private final double[] times, values;
    private final Way[] ways;
    /** For every point and axis, what the curve needs from here to the next point: time and value of both handles. */
    private final double[] handles;
    /** By axis: it never changes. */
    private final boolean[] still = {true, true, true};
    private final boolean loop;

    private Curve(int count, boolean loop) {
        times = new double[count];
        values = new double[count * 3];
        ways = new Way[count];
        handles = new double[count * 12];
        this.loop = loop;
    }

    /** Throws if something in it is wrong. */
    static Curve read(JsonArray keys, boolean loop) {
        if (keys.isEmpty() || keys.size() > MOST) throw new JsonSyntaxException("a curve with " + keys.size() + " points");
        Curve curve = new Curve(keys.size(), loop);
        for (int i = 0; i < keys.size(); i++) {
            JsonObject key = GsonHelper.convertToJsonObject(keys.get(i), "point of a curve");
            curve.times[i] = number(GsonHelper.getAsDouble(key, "time"));
            if (i > 0 && curve.times[i] < curve.times[i - 1]) throw new JsonSyntaxException("the points of a curve are not in their order");
            three(GsonHelper.getAsJsonArray(key, "value"), curve.values, i * 3);
            try {
                curve.ways[i] = Way.valueOf(GsonHelper.getAsString(key, "curve", "linear").toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException e) {
                throw new JsonSyntaxException("unknown curve: " + key.get("curve"));
            }
            if (curve.ways[i] != Way.BEZIER) continue;
            both(key, "before", curve.handles, i * 12);
            both(key, "after", curve.handles, i * 12 + 6);
        }
        for (int axis = 0; axis < 3; axis++) for (int i = 0; i < curve.times.length; i++)
            curve.still[axis] &= curve.values[i * 3 + axis] == curve.values[axis] && curve.handles[i * 12 + 3 + axis] == 0 && curve.handles[i * 12 + 9 + axis] == 0;
        return curve;
    }

    private static void both(JsonObject key, String name, double[] into, int at) {
        JsonArray handle = GsonHelper.getAsJsonArray(key, name);
        if (handle.size() != 2) throw new JsonSyntaxException(name + ": a time and a value are needed");
        three(handle.get(0).getAsJsonArray(), into, at);
        three(handle.get(1).getAsJsonArray(), into, at + 3);
    }

    static void three(JsonArray numbers, double[] into, int at) {
        if (numbers.size() != 3) throw new JsonSyntaxException("three numbers are needed: " + numbers);
        for (int i = 0; i < 3; i++) into[at + i] = number(numbers.get(i).getAsDouble());
    }

    private static double number(double value) {
        if (!(Math.abs(value) < 1e6)) throw new JsonSyntaxException("this is no number for a stall: " + value);
        return value;
    }

    /** The values at this second. */
    void at(double time, double[] into) {
        int next = 0, last = times.length;
        while (next < last) { // the first point after this time
            int middle = (next + last) >>> 1;
            if (times[middle] <= time + SAME) next = middle + 1;
            else last = middle;
        }
        int a = next - 1;
        if (a < 0 || next == times.length || Math.abs(times[a] - time) < SAME || ways[a] == Way.STEP) {
            System.arraycopy(values, Math.max(a, 0) * 3, into, 0, 3);
            return;
        }
        double length = times[next] - times[a], h = (time - times[a]) / length;
        for (int axis = 0; axis < 3; axis++) into[axis] = still[axis] ? values[axis] : between(a, axis, h, length);
    }

    private double between(int a, int axis, double h, double length) {
        int b = a + 1, count = times.length;
        double p = values[a * 3 + axis], q = values[b * 3 + axis];
        if (ways[a] == Way.LINEAR && (ways[b] == Way.LINEAR || ways[b] == Way.STEP)) return p + (q - p) * h;
        if (ways[a] == Way.CATMULLROM || ways[b] == Way.CATMULLROM) {
            boolean around = loop && count >= 3;
            double before = a > 0 ? values[(a - 1) * 3 + axis] : around ? values[(count - 2) * 3 + axis] : p, after = b + 1 < count ? values[(b + 1) * 3 + axis] : around ? values[3 + axis] : q;
            return 0.5 * (2 * p + (q - before) * h + (2 * before - 5 * p + 4 * q - after) * h * h + (3 * p - before - 3 * q + after) * h * h * h);
        }
        double t1 = 0, v1 = 0, t2 = 1, v2 = 0;
        if (ways[a] == Way.BEZIER) {
            t1 = Math.clamp(handles[a * 12 + 6 + axis] / length, 0, 1);
            v1 = handles[a * 12 + 9 + axis];
        }
        if (ways[b] == Way.BEZIER) {
            t2 = 1 + Math.clamp(handles[b * 12 + axis] / length, -1, 0);
            v2 = handles[b * 12 + 3 + axis];
        }
        double s = solve(t1, t2, h), r = 1 - s;
        return r * r * r * p + 3 * r * r * s * (p + v1) + 3 * r * s * s * (q + v2) + s * s * s * q;
    }

    /** Where the curve reaches this part of its time. It never goes back in time, so there is one place, and it is found from both sides if the quick way does not lead there. */
    private static double solve(double t1, double t2, double h) {
        double c = 3 * t1, b = 3 * (t2 - t1) - c, a = 1 - c - b, low = 0, high = 1, s = h;
        for (int i = 0; i < 60; i++) {
            double off = ((a * s + b) * s + c) * s - h;
            if (Math.abs(off) < 1e-9) break;
            if (off < 0) low = s;
            else high = s;
            double slope = (3 * a * s + 2 * b) * s + c, next = s - off / slope;
            s = next > low && next < high ? next : (low + high) / 2; // also if the slope is 0
        }
        return s;
    }
}

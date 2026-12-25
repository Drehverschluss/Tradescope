package com.drehverschluss.tradescope.look.motion;

import com.drehverschluss.tradescope.look.motion.Motion.Animation;

/**
 * Where all parts are at one moment. Begin with {@link #rest}, add as many animations as run right now, each with its own time, then {@link #finish}. Used again for every stall and
 * every picture, so nothing is made anew. Only for one thread.
 */
public final class Pose {
    private final Motion motion;
    /** For every part: turned by, moved by and how large. */
    private final double[] state, one = new double[3];
    /** For every part 12 numbers, see {@link Places}. */
    public final double[] places;

    public Pose(Motion motion) {
        this.motion = motion;
        state = new double[motion.parts.size() * 9];
        places = new double[motion.parts.size() * Places.SIZE];
    }

    /** As the model stands in Blockbench without an animation. */
    public Pose rest() {
        for (int part = 0; part < motion.parts.size(); part++) for (int axis = 0; axis < 3; axis++) {
            state[part * 9 + axis] = motion.turns[part * 3 + axis];
            state[part * 9 + 3 + axis] = 0;
            state[part * 9 + 6 + axis] = 1;
        }
        return this;
    }

    /**
     * Turning and ways of several animations are added, sizes multiplied.
     *
     * @param seconds a loop begins again by itself, everything else stays in its last picture. Whoever plays it leaves it out if it shall be over
     */
    public Pose add(Animation animation, double seconds) {
        return add(animation, seconds, 1);
    }

    /** @param weight 1: all of it, 0: nothing. What has turned around several times comes back on the short way */
    Pose add(Animation animation, double seconds, double weight) {
        double time = animation.loop() ? seconds - Math.floor(seconds / animation.length()) * animation.length() : Math.clamp(seconds, 0, animation.length());
        for (int part = 0; part < motion.parts.size(); part++) {
            Curve[] curves = animation.curves()[part];
            if (curves == null) continue;
            for (int what = 0; what < 3; what++) {
                if (curves[what] == null) continue;
                curves[what].at(time, one);
                for (int axis = 0; axis < 3; axis++) {
                    int at = part * 9 + what * 3 + axis;
                    double value = one[axis];
                    if (weight != 1) value = what == 2 ? 1 + (value - 1) * weight : what == 1 ? value * weight : (value - 360 * Math.rint(value / 360)) * weight;
                    state[at] = what == 2 ? state[at] * value : state[at] + value;
                }
            }
        }
        return this;
    }

    public Pose finish() {
        for (int part = 0; part < motion.parts.size(); part++) {
            int from = part * 9, at = part * Places.SIZE, outer = motion.parts.get(part).outer();
            Places.own(places, at, motion.pivots, part * 3, state[from], state[from + 1], state[from + 2], state[from + 3], state[from + 4], state[from + 5], state[from + 6], state[from + 7], state[from + 8]);
            if (outer >= 0) Places.inside(places, outer * Places.SIZE, places, at, places, at);
        }
        return this;
    }

    /** Where a point of this part is now, in pixels. */
    public double[] of(int part, double x, double y, double z) {
        return Places.of(places, part * Places.SIZE, x, y, z);
    }

    public double[] pivot(int part) {
        return new double[] {motion.pivots[part * 3], motion.pivots[part * 3 + 1], motion.pivots[part * 3 + 2]};
    }
}

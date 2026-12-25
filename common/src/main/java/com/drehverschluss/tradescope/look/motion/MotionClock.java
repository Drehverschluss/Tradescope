package com.drehverschluss.tradescope.look.motion;

import com.drehverschluss.tradescope.look.motion.Motion.Animation;
import java.util.random.RandomGenerator;

/**
 * What one stall is doing right now. "idle" runs all the time and begins somewhere else at every stall, "sometimes" comes after a pause of its own. Far away everything stands
 * still where it is, only "sometimes" goes on to its end first: nobody shall see a dragon that hangs in the middle of a beat. Every player has clocks of his own, nothing of it is sent.
 */
public final class MotionClock {
    /** Shortest and longest pause before "sometimes", in seconds. */
    public record Pause(double least, double most) {
        public static final Pause USUAL = new Pause(8, 20);
        public static final double LONGEST = 3600;

        public Pause {
            if (!(least >= 0 && most >= least && most <= LONGEST)) throw new IllegalArgumentException("two numbers from 0 to 3600 are needed, the smaller one first");
        }

        double next(RandomGenerator random) {
            return least + random.nextDouble() * (most - least);
        }
    }

    /** Longer than this between two pictures: nobody has looked at it, so it stood still. */
    private static final double LONGEST_STEP = 0.1;
    private final Motion motion;
    private final Pause pause;
    private final RandomGenerator random;
    private double last = Double.NaN, idle, wait, sometimes = -1;

    /** @param start from 0 to 1: where in "idle" it begins */
    public MotionClock(Motion motion, Pause pause, double start, RandomGenerator random) {
        this.motion = motion;
        this.pause = pause;
        this.random = random;
        Animation always = motion.animation(Motion.IDLE);
        idle = always == null ? 0 : start * always.length();
        wait = pause.next(random);
    }

    /** @param now seconds on the clock of the game, which stands while the game is paused or frozen. @param near whether something new may happen */
    public void tick(double now, boolean near) {
        double passed = Double.isNaN(last) ? 0 : Math.clamp(now - last, 0, LONGEST_STEP);
        last = now;
        Animation always = motion.animation(Motion.IDLE), rare = motion.animation(Motion.SOMETIMES);
        if (near && always != null) idle = (idle + passed) % always.length();
        if (rare == null) return;
        if (sometimes >= 0) {
            sometimes += passed;
            if (sometimes < rare.length()) return;
            sometimes = -1;
            wait = pause.next(random);
        } else if (near && (wait -= passed) <= 0) sometimes = 0;
    }

    public void pose(Pose pose) {
        pose.rest();
        Animation always = motion.animation(Motion.IDLE), rare = motion.animation(Motion.SOMETIMES);
        if (always != null) pose.add(always, idle);
        if (rare != null && sometimes >= 0) pose.add(rare, sometimes);
        pose.finish();
    }

    /** Seconds in "idle". */
    public double idle() {
        return idle;
    }

    /** Seconds in "sometimes", less than 0 during the pause. */
    public double sometimes() {
        return sometimes;
    }
}

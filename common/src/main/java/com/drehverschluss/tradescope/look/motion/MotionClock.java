package com.drehverschluss.tradescope.look.motion;

import com.drehverschluss.tradescope.look.motion.Motion.Animation;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;
import java.util.random.RandomGenerator;
import javax.annotation.Nullable;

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
    private final List<ControlClock> controls = new ArrayList<>();
    private double last = Double.NaN, idle, wait, sometimes = -1, fading = -1;

    /** @param start from 0 to 1: where in "idle" it begins */
    public MotionClock(Motion motion, Pause pause, double start, RandomGenerator random) {
        this(motion, pause, start, random, control -> true);
    }

    /** @param isOn by the name of a switch: is it on right now? */
    public MotionClock(Motion motion, Pause pause, double start, RandomGenerator random, Predicate<String> isOn) {
        this.motion = motion;
        this.pause = pause;
        this.random = random;
        Animation always = motion.animation(Motion.IDLE);
        idle = always == null ? 0 : start * always.length();
        wait = pause.next(random);
        for (Motion.Control control : motion.controls().values()) controls.add(new ControlClock(control, pause, isOn.test(control.name()), start, random));
    }

    @Nullable
    private ControlClock control(String name) {
        for (ControlClock one : controls) if (one.control.name().equals(name)) return one;
        return null;
    }

    /** Somebody has clicked this part. "sometimes" makes room if it moves the same thing, so nobody has to wait for it. @param age seconds since then */
    public void click(String name, boolean on, double age) {
        ControlClock control = control(name);
        if (control == null) return;
        control.play(on);
        control.tick(age, false);
        Animation rare = motion.animation(Motion.SOMETIMES);
        if (sometimes >= 0 && fading < 0 && control.moving() != null && control.moving().shares(rare)) fading = ControlClock.FADE;
    }

    /** It is switched already, without anything to see. */
    public void jump(String name, boolean on) {
        ControlClock control = control(name);
        if (control != null) control.jump(on);
    }

    /** @param now seconds on the clock of the game, which stands while the game is paused or frozen. @param near whether something new may happen */
    public void tick(double now, boolean near) {
        double real = Double.isNaN(last) ? 0 : Math.max(now - last, 0), passed = Math.min(real, LONGEST_STEP);
        last = now;
        Animation always = motion.animation(Motion.IDLE), rare = motion.animation(Motion.SOMETIMES);
        if (near && always != null) idle = (idle + passed) % always.length();
        // A click has its time whether somebody looks at it or not, its sounds have it too
        for (ControlClock control : controls) control.tick(real, near);
        if (rare == null) return;
        if (sometimes >= 0) {
            sometimes += passed;
            if (sometimes < rare.length() && (fading < 0 || (fading -= passed) >= 0)) return;
            sometimes = fading = -1;
            wait = pause.next(random);
        } else if (near && controls.stream().noneMatch(control -> control.moving() != null && control.moving().shares(rare)) && (wait -= passed) <= 0) sometimes = 0;
    }

    public void pose(Pose pose) {
        pose.rest();
        Animation always = motion.animation(Motion.IDLE), rare = motion.animation(Motion.SOMETIMES);
        if (always != null) pose.add(always, idle);
        if (rare != null && sometimes >= 0) pose.add(rare, sometimes, fading >= 0 ? fading / ControlClock.FADE : 1);
        for (ControlClock control : controls) control.pose(pose);
        pose.finish();
    }

    /** For somebody who does not want to see anything move: at rest, and what is switched off as it stands in the end. */
    public void still(Pose pose) {
        pose.rest();
        for (ControlClock control : controls) control.still(pose);
        pose.finish();
    }

    /** Seconds in "idle". */
    public double idle() {
        return idle;
    }

    /** Seconds in what this part does all the time, and how fast it runs right now. */
    public double run(String name) {
        return control(name).run();
    }

    public double tempo(String name) {
        return control(name).tempo();
    }

    /** Seconds in "sometimes", less than 0 during the pause. */
    public double sometimes() {
        return sometimes;
    }
}

package com.drehverschluss.tradescope.look.motion;

import com.drehverschluss.tradescope.look.motion.Motion.Animation;
import com.drehverschluss.tradescope.look.motion.Motion.Control;
import com.drehverschluss.tradescope.look.motion.Motion.Tempo;
import java.util.random.RandomGenerator;
import javax.annotation.Nullable;

/**
 * What one part somebody can click is doing at one stall. What it does all the time has a clock with a speed of its own: switched off it slows down, stands wherever it is, and goes on
 * from there. Whether a click counts is up to the server, here it has happened already.
 */
final class ControlClock {
    /** Seconds in which something that is in the way fades out. */
    static final double FADE = 0.25;
    /** As in the drawing board of the models: a change always takes some time. */
    private static final double SHORTEST = 0.01;
    final Control control;
    private final MotionClock.Pause pause;
    private final RandomGenerator random;
    private boolean isOn;
    private double run, tempo, target, rate;
    /** The last thing that was started. It stays, because switched off its last picture stays. */
    @Nullable
    private Animation playing;
    private double since;
    private int commands;
    private double rare = -1, wait, fading = -1;

    /** @param start from 0 to 1: where a switch begins to run */
    ControlClock(Control control, MotionClock.Pause pause, boolean isOn, double start, RandomGenerator random) {
        this.control = control;
        this.pause = pause;
        this.random = random;
        if (control.isSwitch() && control.run() != null) run = start * control.run().length();
        wait = pause.next(random);
        jump(isOn);
    }

    /** Done at once, without anything to see on the way. */
    void jump(boolean on) {
        isOn = control.isSwitch() && on;
        tempo = target = control.steady(isOn);
        rate = 0;
        playing = control.isSwitch() && !on ? control.off() : null;
        since = playing == null ? 0 : playing.length();
        commands = Integer.MAX_VALUE;
        rare = fading = -1;
    }

    /** From its first picture on. */
    void play(boolean on) {
        isOn = control.isSwitch() && on;
        playing = control.isSwitch() && !on ? control.off() : control.on();
        since = 0;
        commands = 0;
        if (rare >= 0 && playing.shares(control.rare())) fading = FADE;
    }

    /** What moves right now because of a click, null if nothing does. */
    @Nullable
    Animation moving() {
        return playing != null && since < playing.length() ? playing : null;
    }

    /** @param passed seconds, any number of them, @param near false: what runs all the time stands, and nothing new begins. What has begun goes on to its end */
    void tick(double passed, boolean near) {
        advance(passed, near);
        if (control.rare() == null) return;
        if (rare >= 0) {
            rare += passed * (control.isSwitch() ? tempo : 1); // a gust slows down with the sails
            if (fading >= 0 && (fading -= passed) < 0 || rare >= control.rare().length()) {
                rare = fading = -1;
                wait = pause.next(random);
            }
        } else if (near && moving() == null && isOn == control.isSwitch() && (wait -= passed) <= 0) rare = 0;
    }

    /** In steps from one change of the speed to the next one, so it does not matter how many pictures there are. */
    private void advance(double passed, boolean near) {
        for (int guard = 0; guard < 1000; guard++) {
            Tempo next = playing != null && commands < playing.tempo().size() ? playing.tempo().get(commands) : null;
            double command = next == null ? Double.MAX_VALUE : Math.max(0, next.at() - since), reached = rate == 0 ? Double.MAX_VALUE : (target - tempo) / rate;
            double step = Math.min(passed, Math.min(command, reached)), before = tempo;
            tempo = step == reached ? target : tempo + rate * step;
            if (near) run += (before + tempo) / 2 * step;
            since += step;
            passed -= step;
            if (step == reached) rate = 0;
            if (next != null && step == command) {
                target = next.target();
                rate = (target - tempo) / Math.max(next.seconds(), SHORTEST);
                commands++;
            } else if (passed <= 0) return;
        }
    }

    void pose(Pose pose) {
        if (control.run() != null) pose.add(control.run(), run);
        if (rare >= 0) pose.add(control.rare(), rare, fading >= 0 ? fading / FADE : 1);
        if (playing != null && (playing == control.off() || since < playing.length())) pose.add(playing, since);
    }

    /** Where it stands if nothing moves at all. */
    void still(Pose pose) {
        if (control.isSwitch() && !isOn) pose.add(control.off(), control.off().length());
    }

    /** Seconds in what runs all the time. */
    double run() {
        return run;
    }

    double tempo() {
        return tempo;
    }
}

package com.drehverschluss.tradescope.test;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.function.BooleanSupplier;

/** Steps one after the other, each one waits until its condition is true. Runs with every frame or tick. */
final class Script {
    private record Step(String name, long timeout, BooleanSupplier until, Runnable run) {}

    /** Longest time for a step, in milliseconds. */
    private static final long PATIENCE = 20_000;

    private final Deque<Step> steps = new ArrayDeque<>();
    private Step current;
    private long started;
    int checks, failures;
    /** What may help to understand why nothing has happened. */
    static java.util.function.Supplier<String> details = () -> "";

    void step(String name, Runnable run, BooleanSupplier until) {
        steps.add(new Step(name, PATIENCE, until, run));
    }

    void step(String name, long timeout, Runnable run, BooleanSupplier until) {
        steps.add(new Step(name, timeout, until, run));
    }

    void act(String name, Runnable run) {
        step(name, run, () -> true);
    }

    /** The next step starts so many calls later: with frames the game has drawn the window again by then. */
    void pause(int calls) {
        int[] left = {calls};
        step("pause", () -> {}, () -> left[0]-- <= 0);
    }

    void check(String what, boolean ok) {
        checks++;
        if (ok) {
            TestMod.LOG.info("[OK] {}", what);
            return;
        }
        failures++;
        TestMod.LOG.error("[FAIL] {}", what);
    }

    void same(String what, Object actual, Object expected) {
        check(what + ": " + actual + (expected.equals(actual) ? "" : ", expected " + expected), expected.equals(actual));
    }

    boolean done() {
        return current == null && steps.isEmpty();
    }

    void run() {
        while (true) {
            if (current == null) {
                current = steps.poll();
                if (current == null) return;
                started = System.currentTimeMillis();
                try {
                    current.run.run();
                } catch (RuntimeException | LinkageError e) {
                    failures++;
                    TestMod.LOG.error("[FAIL] {}", current.name, e);
                }
            }
            if (!current.until.getAsBoolean()) {
                if (System.currentTimeMillis() - started <= current.timeout) return;
                failures++;
                TestMod.LOG.error("[FAIL] {}: waited too long. {}", current.name, details.get());
            }
            boolean waited = !current.name.equals("pause");
            current = null;
            if (!waited) return;
        }
    }
}

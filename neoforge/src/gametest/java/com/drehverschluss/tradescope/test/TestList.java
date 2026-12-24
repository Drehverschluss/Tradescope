package com.drehverschluss.tradescope.test;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestGenerator;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestFunction;
import net.neoforged.neoforge.gametest.GameTestHolder;

/** All tests without a window. The names start with the point of the check list they belong to. */
@GameTestHolder(TestMod.ID)
public final class TestList {
    private static final List<TestFunction> TESTS = new ArrayList<>();

    private TestList() {}

    /** Every test runs within one tick, so no two tests ever see each other. */
    static void add(String name, Consumer<Scene> test) {
        TESTS.add(new TestFunction("tradescope", name, TestMod.ID + ":empty", 100, 0, true, helper -> {
            long start = System.nanoTime();
            try (Scene scene = new Scene(helper)) {
                test.accept(scene);
            } catch (GameTestAssertException e) {
                TestMod.LOG.error("[FAIL] {}: {}", name, e.getMessage());
                throw e;
            } catch (RuntimeException e) {
                TestMod.LOG.error("[FAIL] {}", name, e);
                throw e;
            } finally {
                TestMod.onTrade = event -> {};
            }
            TestMod.LOG.info("[OK] {} ({} ms)", name, (System.nanoTime() - start) / 1_000_000);
            helper.succeed();
        }));
    }

    /** Only with this mod. Without it the test is left out and says so. */
    static void addWith(String mod, String name, Consumer<Scene> test) {
        if (Mods.loaded(mod)) add(name, test);
        else TestMod.LOG.warn("[SKIPPED] {}: {} is not there", name, mod);
    }

    /** Takes many ticks and cleans up itself. A batch of its own, so it has the place for itself. */
    static void addSlow(String name, int ticks, Consumer<GameTestHelper> test) {
        TESTS.add(new TestFunction("tradescope_" + name, name, TestMod.ID + ":empty", ticks, 0, true, test));
    }

    static void addSlowWith(String mod, String name, int ticks, Consumer<GameTestHelper> test) {
        if (Mods.loaded(mod)) addSlow(name, ticks, test);
        else TestMod.LOG.warn("[SKIPPED] {}: {} is not there", name, mod);
    }

    @GameTestGenerator
    public static Collection<TestFunction> tests() {
        TESTS.clear();
        TimingTests.register();
        InventoryTests.register();
        ForgeryTests.register();
        MerchantTests.register();
        ItemTests.register();
        ModTests.register();
        FileTests.register();
        EditorTests.register();
        EditorModTests.register();
        SwapTests.register();
        RequestTests.register();
        StallTests.register();
        RandomTests.register();
        RandomSwaps.register();
        List<String> only = List.of(System.getProperty("tradescope.only", "").split(","));
        TESTS.removeIf(test -> only.stream().noneMatch(test.testName()::startsWith));
        return TESTS;
    }
}

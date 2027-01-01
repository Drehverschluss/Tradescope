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
            com.drehverschluss.tradescope.config.ServerConfig.USE_FTB_CHUNKS.set(false); // most tests stand in the wilderness; those about claims turn it on
            try (Scene scene = new Scene(helper)) {
                test.accept(scene);
            } catch (GameTestAssertException e) {
                TestMod.LOG.error("[FAIL] {}: {}", name, e.getMessage());
                throw e;
            } catch (RuntimeException e) {
                TestMod.LOG.error("[FAIL] {}", name, e);
                throw e;
            } finally {
                com.drehverschluss.tradescope.config.ServerConfig.TRADE_FULL_BOXES.set(false);
                com.drehverschluss.tradescope.config.ServerConfig.USE_FTB_CHUNKS.set(true);
                LimitTests.off(null);
                CoinTests.off(helper.getLevel().getServer());
                TestMod.onTrade = event -> {};
            }
            TestMod.LOG.info("[OK] {} ({} ms)", name, (System.nanoTime() - start) / 1_000_000);
            helper.succeed();
        }));
    }

    /**
     * Random sequences run with and without picking things up while a window is open, half of them each. -Ptradescope.pickup=true always picks up, as it was before there was
     * a setting: so the results can be compared with an older version.
     */
    static void pickup(int sequence) {
        com.drehverschluss.tradescope.config.ServerConfig.LEAVE_ITEMS_ON_GROUND.set(!Boolean.getBoolean("tradescope.pickup") && sequence % 2 == 0);
    }

    static void usualPickup() {
        com.drehverschluss.tradescope.config.ServerConfig.LEAVE_ITEMS_ON_GROUND.set(true);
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
        MouseTests.register();
        ShopHandTests.register();
        NoteTests.register();
        PickupTests.register();
        ForgeryTests.register();
        PacketTests.register();
        WikiTests.register();
        MerchantTests.register();
        ItemTests.register();
        ModTests.register();
        FileTests.register();
        VillagerPackTests.register();
        EditorTests.register();
        EditorModTests.register();
        SwapTests.register();
        SwapMoneyTests.register();
        RequestTests.register();
        NameTests.register();
        StallTests.register();
        StallTradeTests.register();
        StallMoneyTests.register();
        StallWishTests.register();
        StallNewsTests.register();
        UsualDataTests.register();
        FoundTests.register();
        WantedTests.register();
        RollTests.register();
        LimitTests.register();
        FundsTests.register();
        SaleTests.register();
        CoinTests.register();
        MoneyStartTests.register();
        CoinWorldTests.register();
        CoinRandomTests.register();
        MysteryTests.register();
        MysteryEditTests.register();
        MysteryModsTests.register();
        MysteryPowerTests.register();
        TemplateTests.register();
        StallStaffTests.register();
        GamblerTests.register();
        CopyTests.register();
        BoxTests.register();
        LandTests.register();
        MarketTests.register();
        ClearingTests.register();
        SkinTests.register();
        SkinRuleTests.register();
        StatisticTests.register();
        ClickTests.register();
        ControlTests.register();
        ImportTests.register();
        ProfessionTests.register();
        AwayTests.register();
        MotionTests.register();
        ConstructionTests.register();
        RandomStalls.register();
        RandomTests.register();
        RandomSwaps.register();
        List<String> only = List.of(System.getProperty("tradescope.only", "").split(","));
        TESTS.removeIf(test -> only.stream().noneMatch(test.testName()::startsWith));
        // For a test that fails only sometimes: TIMES=20 in the environment runs everything that often, one after the other.
        List<TestFunction> once = List.copyOf(TESTS);
        for (int i = 1; i < Integer.parseInt(java.util.Objects.requireNonNullElse(System.getenv("TIMES"), "1")); i++) TESTS.addAll(once);
        return TESTS;
    }
}

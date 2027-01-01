package com.drehverschluss.tradescope.test;

import java.io.IOException;
import net.minecraft.client.CloudStatus;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.AccessibilityOnboardingScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.tutorial.TutorialSteps;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.client.event.RenderTooltipEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.apache.commons.io.FileUtils;
import org.lwjgl.glfw.GLFW;

/** Client only: starts the tests that need a real window or a real connection. The game closes itself afterwards. */
@Mod(value = TestMod.ID, dist = Dist.CLIENT)
public final class TestClient {
    /** window: singleplayer with real clicks, editor: the same for the editor, lists: the editor with JEI, REI or EMI, swap: trading with an artificial player, stall: market stalls, wire: the client of the dedicated server. Empty: no tests. */
    static final String MODE = System.getProperty("tradescope.test", "");
    static final Minecraft MC = Minecraft.getInstance();
    static final Script SCRIPT = new Script();
    private boolean started, finished;

    public TestClient() {
        if (MODE.isEmpty()) return;
        ClientInput.active = true;
        NeoForge.EVENT_BUS.addListener(RenderFrameEvent.Post.class, event -> frame());
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, RenderTooltipEvent.GatherComponents.class, event -> {
            if (!event.getItemStack().isEmpty()) ClientTests.tooltip = event.getTooltipElements().stream().flatMap(line -> line.left().stream()).map(FormattedText::getString).toList();
        });
    }

    /** For a test that is about them. */
    static boolean keepsToasts;

    private void frame() {
        if (!keepsToasts) MC.getToasts().clear();
        if (!started) {
            if (MC.getOverlay() == null && MC.screen instanceof AccessibilityOnboardingScreen) { // the very first start
                MC.options.onboardingAccessibilityFinished();
                MC.setScreen(new TitleScreen());
            }
            if (!(MC.screen instanceof TitleScreen) || MC.getOverlay() != null) return;
            started = true;
            options();
            if (MODE.equals("window")) {
                world();
                ClientTests.script(SCRIPT);
            } else if (MODE.equals("editor")) {
                world();
                EditorClientTests.script(SCRIPT);
            } else if (MODE.equals("lists")) {
                world();
                ItemListTests.script(SCRIPT);
            } else if (MODE.equals("swap")) {
                world();
                SwapClientTests.script(SCRIPT);
            } else if (MODE.equals("stall")) {
                world();
                StallClientTests.script(SCRIPT);
            } else if (MODE.equals("swapwire") && System.getProperty("tradescope.only", "").equals("money")) MoneyWire.script(SCRIPT);
            else if (MODE.equals("swapwire") && System.getProperty("tradescope.only", "").equals("together")) TogetherWire.script(SCRIPT);
            else if (MODE.equals("swapwire")) SwapWire.script(SCRIPT);
            else if (MODE.equals("stallwire")) StallWire.script(SCRIPT);
            else if (MODE.equals("startwire")) StartWire.script(SCRIPT);
            else if (MODE.equals("marketwire")) MarketWire.script(SCRIPT);
            else if (MODE.equals("skinwire")) SkinWire.script(SCRIPT);
            else if (MODE.equals("mysterywire")) MysteryWire.script(SCRIPT);
            else if (MODE.equals("gearscopewire")) GearscopeWire.script(SCRIPT);
            else ClientWire.script(SCRIPT);
        }
        SCRIPT.run();
        if (SCRIPT.done() && !finished) {
            finished = true;
            finish(SCRIPT);
        }
    }

    /** The exit code tells Gradle whether something failed. */
    static void finish(Script script) {
        TestMod.LOG.info("[RESULT] {}: {} checks, {} failures", MODE, script.checks, script.failures);
        // The game closes its window itself: ending the process at once can crash the graphics driver, and Gradle would see that.
        Runtime.getRuntime().addShutdownHook(new Thread(() -> Runtime.getRuntime().halt(script.failures == 0 ? 0 : 1)));
        MC.stop();
    }

    private static void options() {
        MC.options.pauseOnLostFocus = false;
        MC.options.getSoundSourceOptionInstance(SoundSource.MASTER).set(Double.parseDouble(System.getProperty("tradescope.sound", "0"))); // only if somebody wants to listen
        MC.options.enableVsync().set(false);
        MC.options.framerateLimit().set(260);
        MC.options.renderDistance().set(2);
        MC.options.cloudStatus().set(CloudStatus.OFF);
        MC.options.guiScale().set(2);
        MC.options.tutorialStep = TutorialSteps.NONE;
        // Small windows side by side on the main screen
        long window = MC.getWindow().getWindow();
        GLFW.glfwSetWindowSize(window, 940, 480);
        GLFW.glfwSetWindowPos(window, 8 + Integer.getInteger("tradescope.window", 0) % 2 * 955, 31 + Integer.getInteger("tradescope.window", 0) / 2 * 512);
    }

    static void world() {
        SCRIPT.step("world", 120_000, () -> {
            try {
                FileUtils.deleteDirectory(MC.gameDirectory.toPath().resolve("saves/tests").toFile());
            } catch (IOException e) {
                throw new IllegalStateException(e);
            }
            GameRules rules = new GameRules();
            rules.getRule(GameRules.RULE_DAYLIGHT).set(false, null);
            rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false, null);
            LevelSettings settings = new LevelSettings("tests", GameType.SURVIVAL, false, Difficulty.PEACEFUL, true, rules, WorldDataConfiguration.DEFAULT);
            MC.createWorldOpenFlows().createFreshLevel("tests", settings, new WorldOptions(1, false, false),
                registries -> registries.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions(), new TitleScreen());
        }, () -> MC.player != null && MC.level != null && MC.screen == null);
    }
}

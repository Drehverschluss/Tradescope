package com.drehverschluss.tradescope.test;

import static com.drehverschluss.tradescope.test.TestClient.MC;

import com.drehverschluss.tradescope.client.ClientSkins;
import com.drehverschluss.tradescope.client.ClientStall;
import com.drehverschluss.tradescope.client.screen.StallScreen;
import com.drehverschluss.tradescope.client.screen.TradeScreen;
import com.drehverschluss.tradescope.client.stall.StallBuilding;
import com.drehverschluss.tradescope.client.stall.StallGeometry;
import com.drehverschluss.tradescope.client.stall.StallLooks;
import com.drehverschluss.tradescope.skin.Skins;
import com.drehverschluss.tradescope.stall.StallData;
import com.drehverschluss.tradescope.stall.StallEntity;
import com.drehverschluss.tradescope.stall.StallSpace;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.DisconnectedScreen;
import net.minecraft.client.gui.screens.GenericMessageScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/** The real client of {@link SkinWireServer}: says no to the pack, then yes while playing, leaves, looks for remains and comes back with yes. */
final class SkinWire {
    private static final BlockPos OCEAN = SkinWireServer.OCEAN, WHEEL = SkinWireServer.WHEEL, SHOP = SkinWireServer.SHOP;
    private static Script s;
    private static long nextTry, waited;
    private static int asked;
    private static double before;

    private SkinWire() {}

    static void script(Script script) {
        s = script;
        ClientTests.use(s);
        s.act("nothing here", () -> s.check("this client has none of the pictures", !has(SkinWireServer.COLORS) && !has(SkinWireServer.MODEL)));

        // 1. no
        join(false);
        note("ready1");
        settled();
        s.act("without the pictures", () -> {
            s.check("it was asked before the world appeared", asked == 1);
            s.check("the client knows both skins", Skins.isThere(SkinWireServer.COLORS) && Skins.isThere(SkinWireServer.MODEL));
            for (BlockPos main : new BlockPos[] {OCEAN, WHEEL, SHOP}) s.check("the stall at " + main.toShortString() + " shows the market stall", StallGeometry.isMissing(data(main)) && StallGeometry.of(data(main)) == StallGeometry.of(StallData.NEW.withTier(data(main).tier())));
        });
        shot("1_no");
        preview("1_no_preview");
        window("1_no", true);
        trade();
        s.act("traded", () -> Wire.write("traded1", ""));

        // 2. yes, while playing, with the window open
        openOwn();
        s.act("the hint", () -> s.check("the page says that pictures are missing", hint() != null));
        s.act("ask again", () -> {
            MC.getConnection().getServerData().setResourcePackStatus(ServerData.ServerPackStatus.PROMPT); // what somebody sets in the list of servers
            Wire.write("push", "");
        });
        answer(true);
        s.step("the pack is loaded", 120_000, () -> {}, () -> has(SkinWireServer.MODEL) && MC.getOverlay() == null);
        s.act("the hint is gone", () -> s.check("nothing is missing any more, screen " + MC.screen, !(MC.screen instanceof StallScreen) || hint() == null));
        s.act("close", () -> { if (MC.screen != null) MC.player.closeContainer(); });
        settled();
        everythingThere("2_yes_while_playing");

        // 3. somewhere else
        leave();
        s.step("the pack is gone", 120_000, () -> {}, () -> !has(SkinWireServer.MODEL) && !has(SkinWireServer.COLORS) && MC.getOverlay() == null);
        TestClient.world();
        s.pause(20);
        s.act("another world", () -> {
            s.check("a world of its own knows nothing of these skins: " + Skins.all().stream().map(skin -> skin.id().toString()).toList(), Skins.all().stream().noneMatch(skin -> skin.id().getNamespace().equals("my_pack")) && ClientSkins.shown().stream().noneMatch(skin -> skin.id().getNamespace().equals("my_pack")));
            s.check("no picture is left", !has(SkinWireServer.MODEL) && StallLooks.size() == 0);
        });
        waiting(9000); // the game never ends if a world is closed while chunks are still made, see TESTLAUF-FEHLER.md
        leave();

        // 4. yes from the beginning
        join(true);
        note("ready2");
        settled();
        everythingThere("3_yes");
        preview("3_yes_preview");
        window("3_yes", false);
        clickPart();
        rebuild();
        turnedOff();
        trade();
        s.act("traded", () -> Wire.write("traded2", ""));
        s.pause(40);
        leave();
        s.step("the server is done", 120_000, () -> {}, () -> Wire.has("done"));
    }

    // ---------------------------------------------------------------- what is there

    private static boolean has(ResourceLocation skin) {
        return StallGeometry.exactly(StallData.NEW.shownAs(skin)) != null;
    }

    private static StallEntity stall(BlockPos main) {
        return MC.level != null && MC.level.getBlockEntity(main) instanceof StallEntity stall ? stall : null;
    }

    private static StallData data(BlockPos main) {
        return stall(main).look().data();
    }

    private static void everythingThere(String name) {
        s.act("with the pictures", () -> {
            for (BlockPos main : new BlockPos[] {OCEAN, WHEEL, SHOP}) {
                StallLooks.Shown shown = StallLooks.at(main);
                s.check("the stall at " + main.toShortString() + " shows its skin", !StallGeometry.isMissing(data(main)) && shown != null && !shown.hidden() && StallGeometry.exactly(shown.look().data()) == StallGeometry.of(data(main)));
            }
            s.check("the lanterns of the ocean are those of its file: " + StallLooks.at(OCEAN).lamps(), StallLooks.at(OCEAN).lamps().stream().anyMatch(lamp -> lamp.block().is(net.minecraft.world.level.block.Blocks.SOUL_LANTERN)));
            s.check("parts of the model move", StallGeometry.exactly(data(WHEEL)).moving() != null);
        });
        shot(name);
    }

    // ---------------------------------------------------------------- coming and going

    /** As somebody does it: the game asks, and one of the two buttons is pressed. */
    private static void join(boolean yes) {
        s.step("join", 240_000, () -> { nextTry = 0; asked = 0; }, () -> {
            if (MC.player != null && MC.level != null && MC.getConnection() != null && MC.getOverlay() == null) return true;
            if (MC.screen instanceof ConfirmScreen screen) press(screen, yes);
            boolean idle = (MC.screen instanceof TitleScreen || MC.screen instanceof DisconnectedScreen) && MC.getOverlay() == null;
            if (idle && Wire.has("up") && System.currentTimeMillis() > nextTry) {
                nextTry = System.currentTimeMillis() + 5000;
                String address = "127.0.0.1:" + SkinWireServer.PORT;
                ConnectScreen.startConnecting(new TitleScreen(), MC, ServerAddress.parseString(address), new ServerData("tests", address, ServerData.Type.OTHER), false, null);
            }
            return false;
        });
    }

    private static void answer(boolean yes) {
        s.step("the question", 60_000, () -> asked = 0, () -> {
            if (MC.screen instanceof ConfirmScreen screen) press(screen, yes);
            return asked > 0;
        });
    }

    private static void press(ConfirmScreen screen, boolean yes) {
        Component wanted = yes ? CommonComponents.GUI_YES : CommonComponents.GUI_NO;
        for (var child : screen.children()) if (child instanceof AbstractButton button && button.active && button.getMessage().equals(wanted)) {
            asked++;
            button.onPress();
            return;
        }
    }

    private static void leave() {
        s.act("leave", () -> {
            MC.level.disconnect();
            MC.disconnect(new GenericMessageScreen(Component.literal("leaving")));
            MC.setScreen(new TitleScreen());
        });
        s.step("away", 60_000, () -> {}, () -> MC.level == null);
    }

    private static void note(String name) {
        s.step("wait for " + name, 200_000, () -> {}, () -> Wire.has(name));
    }

    static void waiting(long millis) {
        s.step("waiting", millis + 20_000, () -> waited = System.currentTimeMillis(), () -> System.currentTimeMillis() - waited > millis);
    }

    /** The stalls are there and nothing is being built. */
    private static void settled() {
        s.step("the client sees the stalls", 60_000, () -> {}, () -> stall(OCEAN) != null && stall(WHEEL) != null && stall(SHOP) != null && MC.screen == null);
        waiting(3000);
        s.act("draw everything again", () -> MC.levelRenderer.allChanged()); // Sodium misses blocks that are set right after joining, see TESTLAUF-FEHLER.md
        waiting(2500);
    }

    // ---------------------------------------------------------------- what somebody does

    private static void shot(String name) {
        stand(0.5, -3.5);
        s.act("view", () -> { MC.options.hideGui = true; MC.player.setYRot(0); MC.player.setXRot(-4); MC.player.getInventory().selected = 8; });
        waiting(700);
        s.act("picture", () -> { Screenshot.grab(MC.gameDirectory, name + ".png", MC.getMainRenderTarget(), message -> {}); MC.options.hideGui = false; });
        s.pause(5);
    }

    /** With the stall in the hand, looking at free ground. */
    private static void preview(String name) {
        stand(0.5, -1.5);
        s.act("look at the ground", () -> { MC.player.getInventory().selected = 0; MC.player.setYRot(180); MC.player.setXRot(32); });
        waiting(900);
        s.act("preview", () -> {
            s.check("there is a preview", Mods.get(Mods.type("com.drehverschluss.tradescope.client.stall.StallPreview"), "ghost") != null);
            Screenshot.grab(MC.gameDirectory, name + ".png", MC.getMainRenderTarget(), message -> {});
        });
        s.act("back", () -> { MC.player.getInventory().selected = 8; MC.player.setYRot(0); MC.player.setXRot(0); });
        waiting(300);
    }

    private static Component hint() {
        return (Component) Mods.call(MC.screen, "standingNotice");
    }

    /** In reach of whoever stands behind this counter, or back where all three can be seen. */
    private static void stand(double x, double z) {
        s.act("walk", () -> { MC.player.setPos(x, -60, z); MC.player.setDeltaMovement(Vec3.ZERO); });
        waiting(500);
    }

    private static void openOwn() {
        stand(0.5, 1);
        s.step("the own stall", 30_000, () -> MC.gameMode.useItemOn(MC.player, InteractionHand.MAIN_HAND, Aim.at(MC.level, OCEAN)), () -> MC.screen instanceof StallScreen window && Mods.get(window, "view") != null);
        s.act("set up", () -> Mods.call(MC.screen, "showSetup"));
        s.pause(5);
    }

    private static void window(String name, boolean missing) {
        openOwn();
        s.act("set up", () -> {
            s.same("the page says that pictures are missing", hint() != null, missing);
            Screenshot.grab(MC.gameDirectory, name + "_set_up.png", MC.getMainRenderTarget(), message -> {});
        });
        s.act("skins", () -> Mods.call(MC.screen, "showSkins"));
        waiting(500);
        s.act("the skins", () -> Screenshot.grab(MC.gameDirectory, name + "_skins.png", MC.getMainRenderTarget(), message -> {}));
        s.act("close", () -> MC.player.closeContainer());
        s.step("closed", () -> {}, () -> MC.screen == null);
    }

    /** At the stall of somebody else, with real clicks. */
    private static void trade() {
        stand(SHOP.getX() + 0.5, 1);
        s.step("the stall of Alex", 30_000, () -> MC.gameMode.useItemOn(MC.player, InteractionHand.MAIN_HAND, Aim.at(MC.level, SHOP)), () -> MC.screen instanceof TradeScreen && ClientTests.ready());
        s.pause(10);
        ClientTests.clickAt(() -> ClientInput.offer(0), 0);
        ClientTests.clickAt(StallClientTests.TRADE, 0);
        s.step("bread", 20_000, () -> {}, () -> MC.player.getInventory().countItem(net.minecraft.world.item.Items.BREAD) > 0);
        s.pause(20);
        s.act("close", () -> MC.player.closeContainer());
        s.step("closed", () -> {}, () -> MC.screen == null);
    }

    /** The pinwheel stops when somebody clicks it, and turns before. */
    private static void clickPart() {
        stand(WHEEL.getX() + 0.5, 0);
        s.act("click the wheel", () -> {
            var control = stall(WHEEL).tier().controls().get("wheel");
            List<Double> box = control.boxes().getFirst(); // in pixels: from, then to
            Vec3 at = StallSpace.toWorld(Direction.NORTH, (box.get(0) + box.get(3)) / 2, (box.get(1) + box.get(4)) / 2, box.get(2)).add(Vec3.atLowerCornerOf(WHEEL));
            s.check("it is on", stall(WHEEL).controls().isOn("wheel"));
            MC.player.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES, at);
            MC.gameMode.useItemOn(MC.player, InteractionHand.MAIN_HAND, new BlockHitResult(at, Direction.NORTH, BlockPos.containing(at.add(0, 0, 0.001)), false));
        });
        s.step("it is off", 20_000, () -> {}, () -> !stall(WHEEL).controls().isOn("wheel"));
    }

    /** Somebody writes the name of a skin into the config of the server and saves the file, while its page is open here. */
    private static void turnedOff() {
        openOwn();
        s.act("its page", () -> { Mods.call(MC.screen, "showSkins"); Object page = Mods.get(MC.screen, "skin"); Mods.set(page, page.getClass(), "chosen", SkinWireServer.MODEL); });
        s.pause(20);
        for (boolean off : new boolean[] {true, false}) {
            s.act("the file", () -> Wire.write(off ? "off" : "on", ""));
            s.step(off ? "nobody can choose it" : "it is back", 60_000, () -> {}, () -> Skins.isThere(SkinWireServer.MODEL) != off && data(OCEAN).visible().form().equals(off ? StallData.MARKET : SkinWireServer.MODEL));
            s.pause(20);
            s.act("the page", () -> s.same("the page is still open, and the skin is in the list", MC.screen instanceof StallScreen ? ClientSkins.shown().stream().anyMatch(skin -> skin.id().equals(SkinWireServer.MODEL)) : "closed", !off));
        }
        s.act("close", () -> MC.player.closeContainer());
        s.step("closed", () -> {}, () -> MC.screen == null);
    }

    /** From the colors to the model: the stall is built up out of pictures that came from the server. */
    private static void rebuild() {
        openOwn();
        s.act("choose", () -> { StallScreen window = (StallScreen) MC.screen; Mods.call(window, "showSkins"); ClientStall.chooseSkin(window.getMenu(), SkinWireServer.MODEL); });
        s.step("the server has changed it", 20_000, () -> {}, () -> data(OCEAN).visible().form().equals(SkinWireServer.MODEL));
        s.act("close", () -> MC.player.closeContainer());
        s.step("it is being built", 20_000, () -> {}, () -> StallLooks.isHidden(OCEAN));
        waiting(700);
        s.act("halfway", () -> { MC.options.hideGui = true; });
        s.pause(2);
        s.act("picture", () -> Screenshot.grab(MC.gameDirectory, "3_yes_rebuild.png", MC.getMainRenderTarget(), message -> {}));
        s.step("it stands", 30_000, () -> {}, () -> !StallLooks.isHidden(OCEAN));
        shot("3_yes_rebuilt");
    }
}

package com.drehverschluss.tradescope.test;

import static com.drehverschluss.tradescope.test.TestClient.MC;

import com.drehverschluss.tradescope.client.ClientStall;
import com.drehverschluss.tradescope.client.screen.StallScreen;
import com.drehverschluss.tradescope.network.stall.StallRequest;
import com.drehverschluss.tradescope.network.stall.StallView;
import com.drehverschluss.tradescope.stall.StallTrouble;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.DisconnectedScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.ClientChatReceivedEvent;
import net.neoforged.neoforge.common.NeoForge;

/** One of the two real clients of {@link MarketWireServer}. Does what the server says, one order after the other, and answers what it sees. */
final class MarketWire {
    static final int PORT = 25596;
    private static final List<Component> CHAT = new ArrayList<>(), ABOVE = new ArrayList<>();
    private static long nextTry, ready;
    private static int next = 1;
    private static String order;

    private MarketWire() {}

    static void script(Script s) {
        NeoForge.EVENT_BUS.addListener(ClientChatReceivedEvent.System.class, event -> (event.isOverlay() ? ABOVE : CHAT).add(event.getMessage()));
        s.step("join", 240_000, () -> nextTry = 0, () -> {
            if (MC.player != null && MC.level != null && MC.getConnection() != null) return true;
            if ((MC.screen instanceof TitleScreen || MC.screen instanceof DisconnectedScreen) && Wire.has("up") && System.currentTimeMillis() > nextTry) {
                nextTry = System.currentTimeMillis() + 3000;
                String address = "127.0.0.1:" + PORT;
                ConnectScreen.startConnecting(new TitleScreen(), MC, ServerAddress.parseString(address), new ServerData("tests", address, ServerData.Type.OTHER), false, null);
            }
            return false;
        });
        s.step("orders", 400_000, () -> {}, () -> {
            if (Wire.has("done")) return true;
            if (order == null) {
                // The numbers are the same for both clients: skip those of the other one.
                String other = MC.getUser().getName().equals("Dev1") ? "Dev2" : "Dev1";
                while (Wire.has("answer" + next + "_" + other)) next++;
                if (!Wire.has("order" + next + "_" + MC.getUser().getName())) return false;
                order = Wire.read("order" + next + "_" + MC.getUser().getName());
                run();
                ready = System.currentTimeMillis() + (order.startsWith("look") ? 900 : order.equals("click") ? 500 : 250);
            } else if (System.currentTimeMillis() > ready) {
                Wire.write("answer" + next++ + "_" + MC.getUser().getName(), answer());
                order = null;
            }
            return false;
        });
    }

    private static void run() {
        String[] words = order.split(" ");
        switch (words[0]) {
            case "look" -> {
                MC.player.getInventory().selected = 0;
                MC.player.lookAt(EntityAnchorArgument.Anchor.EYES, new Vec3(Double.parseDouble(words[1]), Double.parseDouble(words[2]), Double.parseDouble(words[3])));
            }
            case "click" -> {
                CHAT.clear();
                ABOVE.clear();
                Mods.call(MC, "startUseItem");
            }
            case "run" -> {
                CHAT.clear();
                MC.getConnection().sendCommand(order.substring(4));
            }
            case "word" -> MC.getConnection().sendUnsignedCommand(word());
            case "take" -> { if (MC.screen instanceof StallScreen window) ClientStall.ask(window.getMenu(), StallRequest.Action.TAKE_IN, Integer.parseInt(words[1])); }
            case "shot" -> net.minecraft.client.Screenshot.grab(MC.gameDirectory, words[1] + ".png", MC.getMainRenderTarget(), message -> {});
            case "close" -> { if (MC.screen != null) MC.player.closeContainer(); }
            default -> {}
        }
    }

    private static String word() {
        for (int i = CHAT.size() - 1; i >= 0; i--) {
            String[] found = new String[1];
            CHAT.get(i).visit((style, text) -> {
                if (style.getClickEvent() != null) found[0] = style.getClickEvent().getValue().substring(1);
                return Optional.empty();
            }, Style.EMPTY);
            if (found[0] != null) return found[0];
        }
        return "nothing to click";
    }

    private static String answer() {
        return switch (order.split(" ")[0]) {
            case "look" -> preview() + " looking at " + MC.hitResult.getLocation();
            case "screen" -> MC.screen == null ? "none" : MC.screen.getClass().getSimpleName();
            case "stall" -> !(MC.screen instanceof StallScreen window) ? "no window" : ((StallView) Mods.get(window, "view")).nearby().size() + " " + ((StallView) Mods.get(window, "view")).forOwners();
            case "inventory" -> WireServer.inventory(MC.player);
            default -> CHAT.stream().map(text -> "chat " + key(text)).toList() + (ABOVE.isEmpty() ? "" : " above " + ABOVE);
        };
    }

    private static String preview() {
        Object ghost = Mods.get(Mods.type("com.drehverschluss.tradescope.client.stall.StallPreview"), "ghost");
        if (ghost == null) return "no preview";
        if (Mods.call(ghost, "trouble") instanceof StallTrouble trouble) return trouble.reason().key();
        return ((Optional<?>) Mods.call(ghost, "land")).map(text -> key((Component) text)).orElse("fits");
    }

    private static String key(Component text) {
        return text.getContents() instanceof TranslatableContents content ? content.getKey() : text.getString();
    }
}

package com.drehverschluss.tradescope.test;

import static com.drehverschluss.tradescope.test.TestClient.MC;

import com.drehverschluss.tradescope.client.ClientPurse;
import com.drehverschluss.tradescope.client.TradeTable;
import com.drehverschluss.tradescope.client.screen.SwapScreen;
import com.drehverschluss.tradescope.trade.Currency;
import java.util.List;
import net.minecraft.client.GuiMessage;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.DisconnectedScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.world.item.Items;

/** One of the two real clients of {@link StartWireServer}: Dev1 stands at a trader, Dev2 trades with another player. Both come back after every start. */
final class StartWire {
    static final int PORT = 25588;
    private static Script s;
    private static boolean first;
    private static long nextTry;

    private StartWire() {}

    static void script(Script script) {
        s = script;
        first = MC.getUser().getName().equals("Dev1");
        ClientTests.use(s);
        Mods.set(null, SwapClientTests.class, "s", s);
        for (int start = 1; start <= StartWireServer.STARTS; start++) one(start);
    }

    private static void one(int start) {
        String me = MC.getUser().getName();
        s.step("join", 240_000, () -> nextTry = 0, () -> {
            if (MC.player != null && MC.level != null && MC.getConnection() != null) return true;
            boolean idle = MC.screen instanceof TitleScreen || MC.screen instanceof DisconnectedScreen;
            if (idle && Wire.has("up") && Wire.read("up").equals("" + start) && System.currentTimeMillis() > nextTry) {
                nextTry = System.currentTimeMillis() + 3000;
                String address = "127.0.0.1:" + PORT;
                ConnectScreen.startConnecting(new TitleScreen(), MC, ServerAddress.parseString(address), new ServerData("tests", address, ServerData.Type.OTHER), false, null);
            }
            return false;
        });
        s.act("empty chat", () -> MC.gui.getChat().clearMessages(false));
        int coins = start == 2 ? 0 : start == 4 ? 2 : 3; // 0: emeralds
        if (start < StartWireServer.STARTS) {
            s.step("go", 120_000, () -> {}, () -> Wire.has("go_" + start));
            s.act("money", () -> s.same("start " + start + ", this client knows what it pays with", coins(), coins));
            if (first) table(start);
            else offer(start);
        } else s.step("money", 30_000, () -> {}, () -> coins() == coins);
        s.step("close", 120_000, () -> {}, () -> Wire.has("close_" + start));
        s.step("no window", () -> { for (int i = 0; i < 8 && MC.screen != null; i++) MC.screen.onClose(); }, () -> MC.screen == null);
        s.act("still", () -> s.same("nothing has jumped", coins(), coins));
        if (first && start < StartWireServer.STARTS) ClientTests.shot("told_" + start);
        s.act("seen", () -> Wire.write("seen_" + me + "_" + start, "" + chat("only change when the server restarts")));
        if (first && start == 3) {
            s.step("what is wrong", 60_000, () -> {}, () -> chat("Nothing changes for now") == 1);
            s.act("read it", () -> Wire.write("wrong", ""));
        }
        s.step("the server is gone", 120_000, () -> {}, () -> MC.level == null);
    }

    private static int coins() {
        return Currency.current().hasPurse() ? Currency.current().coins().size() : 0;
    }

    private static long chat(String part) {
        return ((List<?>) Mods.get(MC.gui.getChat(), "allMessages")).stream().filter(line -> ((GuiMessage) line).content().getString().contains(part)).count();
    }

    private static String onTable() {
        TradeTable table = (TradeTable) Mods.get(MC.screen, "table");
        return table.lines().stream().map(line -> line.toString()).toList() + " " + table.plan().balance() + " " + table.currency().coins().size();
    }

    private static void table(int start) {
        s.step("the trader", 60_000, () -> {}, () -> ClientTests.ready() && Currency.current().hasPurse() == ClientPurse.wallet().most() > 0);
        s.pause(40);
        for (int i = 0; i < 3; i++) ClientTests.clickAt(() -> ClientInput.offer(0), 0);
        String[] before = new String[1];
        s.act("the table", () -> { before[0] = onTable(); Wire.write("table_" + start, before[0]); });
        s.step("the file has changed", 60_000, () -> {}, () -> Wire.has("changed_" + start));
        s.act("the same table", () -> s.same("the table is as before, start " + start, onTable(), before[0]));
        int[] bread = new int[1];
        s.act("bread", () -> bread[0] = MC.player.getInventory().countItem(Items.BREAD));
        ClientTests.clickAt(() -> new int[] {229, 80}, 0);
        s.step("18 bread", 20_000, () -> {}, () -> ClientTests.ready() && MC.player.getInventory().countItem(Items.BREAD) == bread[0] + 18);
        s.pause(20);
        s.act("tell", () -> Wire.write("traded_Dev1_" + start, ""));
    }

    private static void offer(int start) {
        s.step("the other player", 60_000, () -> {}, () -> MC.screen instanceof SwapScreen);
        s.pause(40);
        SwapClientTests.one(9);
        s.step("offered", 20_000, () -> {}, () -> !SwapClientTests.places(true).equals("[]") && !SwapClientTests.swap().isWaiting());
        s.act("tell", () -> Wire.write("offered_" + start, ""));
        s.step("the file has changed", 60_000, () -> {}, () -> Wire.has("changed_" + start));
        s.act("the offers", () -> s.same("both offers are as before, start " + start, SwapClientTests.places(true) + " " + SwapClientTests.places(false) + " " + SwapClientTests.swap().view().theirMoney(), "[1 minecraft:diamond] " + (start == 2 ? "[3 minecraft:iron_ingot] 0" : "[] 640")));
        s.step("quiet", 20_000, () -> {}, () -> !SwapClientTests.swap().isWaiting() && SwapClientTests.swap().seconds() == 0 && SwapClientTests.swap().view().theyReady());
        s.pause(3);
        ClientTests.clickAt(start == 2 ? SwapClientTests.TRADE_BUTTON : MoneyWire.TRADE, 0);
        s.step("traded", 20_000, () -> {}, () -> SwapClientTests.swap().view().isEmpty() && SwapClientTests.places(true).equals("[]"));
        s.pause(20);
        s.act("tell", () -> Wire.write("traded_Dev2_" + start, ""));
    }
}

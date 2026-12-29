package com.drehverschluss.tradescope.test;

import static com.drehverschluss.tradescope.test.ClientInput.*;
import static com.drehverschluss.tradescope.test.ClientTests.*;
import static com.drehverschluss.tradescope.test.ClientTests.offerAll;
import static com.drehverschluss.tradescope.test.ClientTests.step;
import static com.drehverschluss.tradescope.test.TestClient.MC;

import com.drehverschluss.tradescope.client.ClientServices;
import com.drehverschluss.tradescope.client.TradeTable;
import com.drehverschluss.tradescope.client.editor.DraftEntry;
import com.drehverschluss.tradescope.client.screen.TradeScreen;
import com.drehverschluss.tradescope.config.ServerConfig;
import com.drehverschluss.tradescope.config.ServerConfig.Extra;
import com.drehverschluss.tradescope.limit.PriceRules;
import com.drehverschluss.tradescope.limit.TradeDay;
import com.drehverschluss.tradescope.limit.Villages;
import com.drehverschluss.tradescope.trade.TradeReason;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.screens.inventory.MerchantScreen;
import net.minecraft.client.resources.language.ClientLanguage;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.npc.VillagerProfession;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.trading.ItemCost;
import net.minecraft.world.item.trading.Merchant;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.phys.AABB;
import org.lwjgl.glfw.GLFW;

/** Limits in the real window: what is left, why nothing is left, a new day while the window is open, and the number in the editor. */
final class LimitClientTests {
    private static final int BREAD = 0, CAKE = 1, BOOK = 2, WHEAT = 3, SHIFT = GLFW.GLFW_KEY_LEFT_SHIFT;
    private static final Supplier<int[]> TRADE = () -> new int[] {229, 80}, AWAY = () -> new int[] {150, 118};
    private static Script s;
    private static Merchant merchant; // on the server

    private LimitClientTests() {}

    // ---------------------------------------------------------------- helpers

    /** Noon after a morning awake: whatever is used up comes back at the next sunrise. */
    private static void on(ServerPlayer player) {
        for (var one : List.of(ServerConfig.DAILY_LIMIT, ServerConfig.STEADY_PRICES, ServerConfig.DISCOUNT_LIMIT)) one.set(Extra.ON);
        PriceRules.update();
        ServerLevel level = player.server.overworld();
        level.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(true, player.server);
        level.setDayTime(24_000L * 30 + 6000);
        TradeDay day = TradeDay.of(player.server);
        Mods.set(day, TradeDay.class, "awake", 6000.0);
        day.resetAll();
        ((Map<?, ?>) Mods.get(Villages.of(player.server), "all")).clear();
        TradeDay.tick(player.server);
    }

    private static void off(ServerPlayer player) {
        for (var one : List.of(ServerConfig.DAILY_LIMIT, ServerConfig.STEADY_PRICES, ServerConfig.DISCOUNT_LIMIT)) one.set(Extra.AUTOMATIC);
        player.removeAllEffects(); // the Hero of the Village would make the prices of the next part lower
        PriceRules.update();
        player.server.overworld().getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false, player.server);
    }

    private static MerchantOffer offer(ItemCost cost, ItemStack goods, int stock) {
        return new MerchantOffer(cost, goods, stock, 1, 0.05F);
    }

    private static void stock(ServerPlayer player) {
        player.getInventory().clearContent();
        player.getInventory().setItem(9, new ItemStack(Items.EMERALD, 64));
        player.getInventory().setItem(10, new ItemStack(Items.EMERALD, 64));
        for (int slot = 12; slot < 15; slot++) player.getInventory().setItem(slot, new ItemStack(Items.WHEAT, 64));
    }

    private static void offers() {
        merchant.getOffers().clear();
        merchant.getOffers().addAll(List.of(offer(new ItemCost(Items.EMERALD, 1), new ItemStack(Items.BREAD, 6), 3), offer(new ItemCost(Items.EMERALD, 20), new ItemStack(Items.CAKE), 12),
            offer(new ItemCost(Items.EMERALD, 5), new ItemStack(Items.BOOK), 12), offer(new ItemCost(Items.WHEAT, 20), new ItemStack(Items.EMERALD), 2)));
    }

    /** @param type a farmer if it is a villager */
    private static void meet(ServerPlayer player, EntityType<? extends Mob> type) {
        player.serverLevel().getEntitiesOfClass(Mob.class, new AABB(player.blockPosition()).inflate(20)).forEach(Mob::discard);
        Mob mob = type.create(player.serverLevel());
        if (mob instanceof Villager villager) villager.setVillagerData(villager.getVillagerData().setProfession(VillagerProfession.FARMER));
        merchant = (Merchant) mob;
        offers();
        mob.setNoAi(true);
        mob.moveTo(player.getX(), player.getY(), player.getZ() + 2);
        player.serverLevel().addFreshEntity(mob);
    }

    private static void close() {
        s.step("close", () -> { hold(); if (MC.screen != null) MC.screen.onClose(); }, () -> MC.screen == null && server(player -> player.containerMenu == player.inventoryMenu));
    }

    private static void talk() {
        onServer("open", player -> player.interactOn((Mob) merchant, InteractionHand.MAIN_HAND));
        waitFor("window", () -> ready() || MC.screen instanceof MerchantScreen);
        waitFor("inventory has arrived", () -> ghosts() == null);
        s.pause(3);
    }

    private static TradeTable table() {
        return (TradeTable) Mods.get(MC.screen, "table");
    }

    /** The lower line of a row. */
    private static String status(int offer) {
        return (String) Mods.call(Mods.call(Mods.type("com.drehverschluss.tradescope.client.screen.OfferRow"), "of", table(), offer), "stock");
    }

    private static void rows(String what, String bread, String wheat) {
        waitFor(what, () -> MC.screen instanceof TradeScreen && status(BREAD).equals(bread) && status(WHEAT).equals(wheat));
        s.act(what, () -> s.same(what, status(BREAD) + ", " + status(WHEAT), bread + ", " + wheat));
    }

    /** What stands at the mouse on the text of a row. */
    @SuppressWarnings("unchecked")
    private static String hint(int offer) {
        List<Component> lines = (List<Component>) Mods.call(Mods.type("com.drehverschluss.tradescope.client.screen.Hints"), "offer", table(), table().one(offer, null), java.util.Set.of(com.drehverschluss.tradescope.trade.PriceReason.HERO_OF_THE_VILLAGE));
        return String.join(" | ", lines.stream().map(Component::getString).toList());
    }

    private static Supplier<int[]> text(int offer) {
        return () -> new int[] {60, ClientInput.offer(offer)[1]};
    }

    private static void everything(int offer) {
        s.act("shift", () -> hold(SHIFT));
        clickAt(() -> ClientInput.offer(offer), 0);
        s.act("no shift", () -> hold());
    }

    private static void trade(String what) {
        clickAt(TRADE, 0);
        waitFor("answer", ClientTests::ready);
        agree(what);
    }

    /** The next morning, while whatever is open stays open. */
    private static void sunrise() {
        onServer("sunrise", player -> {
            TradeDay day = TradeDay.of(player.server);
            Mods.set(day, TradeDay.class, "awake", 12_000.0);
            Mods.set(day, TradeDay.class, "lastTime", 24_000L * 31 - 1);
            Mods.set(day, TradeDay.class, "lastTick", player.server.getTickCount() - 1);
            player.server.overworld().setDayTime(24_000L * 31);
            TradeDay.tick(player.server);
        });
    }

    // ---------------------------------------------------------------- the trade window

    static void script(Script script) {
        s = script;
        window();
        visitor();
        inGame();
        pictures();
        onServer("off", LimitClientTests::off);
    }

    private static void window() {
        close();
        onServer("limits", player -> { on(player); stock(player); player.addEffect(new MobEffectInstance(MobEffects.HERO_OF_THE_VILLAGE, 100_000, 4)); meet(player, EntityType.VILLAGER); });
        talk();
        rows("what a day allows", "12 left", "2 left");
        s.act("hint", () -> {
            s.same("hint of the bread", hint(BREAD), "Click: once · Shift: as many as possible | 12 a day, 12 left today. Counts for all Farmers in this village.");
            s.check("a discount that is stopped says so: " + hint(CAKE), hint(CAKE).contains("More than 50% is not possible."));
            s.same("offers about other goods", table().info(CAKE).limit().orElseThrow().left(), 48);
        });
        everything(BREAD);
        s.act("table", () -> {
            s.same("as many as a day allows", table().received().getFirst().count(), 72L);
            s.same("one more", table().one(BREAD, null).reason(), TradeReason.NOT_ENOUGH_STOCK);
            s.check("and why not: " + hint(BREAD), hint(BREAD).contains("There is no more of it for you right now."));
        });
        trade("after buying everything");
        rows("used up", "Again tomorrow", "2 left");
        s.act("hint", () -> s.same("hint", hint(BREAD), "Enough of this for today. Again after sunrise. | 12 a day, 0 left today. Counts for all Farmers in this village."));
        clickAt(text(BREAD), 0);
        s.act("click", () -> s.check("a click puts nothing on the table and says why: " + Mods.get(MC.screen, "clickProblem"), table().isEmpty() && ((Component) Mods.get(MC.screen, "clickProblem")).getString().startsWith("Enough of this for today")));
        // Wheat, which the merchant pays for.
        step(12);
        everything(WHEAT);
        trade("after selling");
        rows("both used up", "Again tomorrow", "Again tomorrow");
        offerAll(13);
        s.act("sell", () -> s.check("in the inventory the reason is the same: " + Mods.get(MC.screen, "clickProblem"), ("" + Mods.get(MC.screen, "clickProblem")).contains("limit.sunrise")));
        at(AWAY);
        // Another farmer of the same village.
        close();
        onServer("another farmer", player -> meet(player, EntityType.VILLAGER));
        talk();
        rows("the second farmer has nothing left either", "Again tomorrow", "Again tomorrow");
        // Too little of the day was spent awake.
        close();
        onServer("late", player -> { player.server.overworld().setDayTime(24_000L * 30 + 18_000); Mods.set(TradeDay.of(player.server), TradeDay.class, "awake", 5000.0); });
        talk();
        s.act("second sunrise", () -> s.check("the sunrise after next: " + hint(BREAD), hint(BREAD).startsWith("Enough of this for today. Again after the sunrise after next.")));
        clickAt(() -> ClientInput.offer(BOOK), 0);
        s.act("table", () -> s.check("a book is on the table", !table().isEmpty()));
        sunrise();
        rows("a new day in the open window", "12 left", "2 left");
        s.act("table", () -> s.check("what was on the table stays there: " + table().plan().reason(), !table().isEmpty() && table().plan().reason().ok()));
        trade("the first trade of the day");
        // The sun stands still.
        close();
        onServer("no sun", player -> player.server.overworld().getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false, player.server));
        onServer("money", LimitClientTests::stock);
        talk();
        everything(BREAD);
        trade("everything once more");
        s.act("no sun", () -> { s.same("row", status(BREAD), "Again later"); s.check("in minutes: " + hint(BREAD), hint(BREAD).startsWith("Enough of this for now. Again in about 20 minutes.")); });
        close();
    }

    private static void visitor() {
        onServer("wandering trader", player -> { on(player); stock(player); meet(player, EntityType.WANDERING_TRADER); });
        waitFor("it has lived for some ticks", () -> ((Mob) merchant).tickCount > 5); // a pause only counts pictures, and there can be a thousand of them in a second
        onServer("only our offers", player -> offers()); // Quark puts a quill first in the first tick of every wandering trader
        talk();
        s.act("hint", () -> s.same("for the whole stay", hint(BREAD), "Click: once · Shift: as many as possible | 3 for you, 3 left."));
        everything(BREAD);
        trade("everything it has");
        s.act("used up", () -> { s.same("row", status(BREAD), "Used up"); s.check("hint: " + hint(BREAD), hint(BREAD).startsWith("This trader has no more of it for you. | 3 for you, 0 left.")); });
        at(text(BREAD));
        shot("limit_visitor");
        close();
    }

    private static void inGame() {
        s.act("own window off", () -> ClientServices.CLIENT.setScreenEnabled(false));
        onServer("farmer", player -> { on(player); stock(player); meet(player, EntityType.VILLAGER); });
        talk();
        s.act("offers", () -> s.same("nothing is used up", ((MerchantScreen) MC.screen).getMenu().getOffers().getFirst().getMaxUses(), 12));
        clickAt(() -> new int[] {30, 27}, 0);
        s.act("take all", () -> MC.gameMode.handleInventoryMouseClick(MC.player.containerMenu.containerId, 2, 0, net.minecraft.world.inventory.ClickType.QUICK_MOVE, MC.player));
        s.pause(10);
        agree("the window of the game");
        s.act("bread", () -> s.same("12 times 6 and nothing more", MC.player.getInventory().countItem(Items.BREAD), 72));
        s.act("used up", () -> s.check("used up", ((MerchantScreen) MC.screen).getMenu().getOffers().getFirst().isOutOfStock()));
        close();
        talk();
        s.act("reason", () -> s.check("and why", ((MerchantScreen) MC.screen).getMenu().getOffers().getFirst().getResult().getTooltipLines(net.minecraft.world.item.Item.TooltipContext.of(MC.level), MC.player, net.minecraft.world.item.TooltipFlag.NORMAL).stream()
            .anyMatch(line -> line.getString().equals("Enough of this for today. Again after sunrise."))));
        at(() -> new int[] {75, 27});
        shot("limit_window_of_the_game");
        sunrise();
        waitFor("a new day in the window of the game", () -> !((MerchantScreen) MC.screen).getMenu().getOffers().getFirst().isOutOfStock());
        s.act("own window on", () -> ClientServices.CLIENT.setScreenEnabled(true));
        close();
    }

    /** Every style in both languages on the smallest screen: every text has room, and pictures of all of it. */
    private static void pictures() {
        Language[] before = new Language[1];
        s.act("small", () -> { before[0] = Language.getInstance(); GLFW.glfwSetWindowSize(MC.getWindow().getWindow(), 640, 480); });
        s.pause(20);
        for (String style : List.of("vanilla", "ashen", "hudscope")) for (String language : List.of("en_us", "de_de")) {
            String name = style + "_" + language;
            style(style);
            s.act("language", () -> Language.inject(ClientLanguage.loadFrom(MC.getResourceManager(), List.of("en_us", language), false)));
            onServer("farmer", player -> { on(player); stock(player); meet(player, EntityType.VILLAGER); });
            talk();
            everything(BREAD);
            trade("bread");
            clickAt(() -> ClientInput.offer(BOOK), 0);
            trade("a book");
            at(text(BREAD));
            shot("limit_used_up_" + name);
            s.act("rows", () -> {
                for (int i = 0; i < 4; i++) s.check(name + ": \"" + status(i) + "\" has room", (boolean) Mods.call(tiny(), "canWrite", status(i)) && (int) Mods.call(tiny(), "width", status(i)) <= 65 && !status(i).matches("\\d+"));
                for (String kind : new String[] {"sunrise", "second_sunrise", "minutes", "never"}) {
                    String row = Component.translatable("tradescope.limit.row." + kind).getString();
                    s.check(name + ": \"" + row + "\" fits into a row", (boolean) Mods.call(tiny(), "canWrite", row) && (int) Mods.call(tiny(), "width", row) <= 65);
                }
            });
            at(text(BOOK));
            shot("limit_left_" + name);
            at(text(CAKE));
            s.act("discount", () -> s.check(name + ": " + hint(CAKE), hint(CAKE).contains("50") && table().offers().get(CAKE).getCostA().getCount() >= 10));
            shot("limit_discount_" + name);
            close();
        }
        s.act("usual language", () -> { Language.inject(before[0]); GLFW.glfwSetWindowSize(MC.getWindow().getWindow(), 940, 480); });
        style("vanilla");
        s.pause(20);
    }

    private static Class<?> tiny() {
        return Mods.type("com.drehverschluss.tradescope.client.screen.TinyFont");
    }

    // ---------------------------------------------------------------- the editor

    private static DraftEntry entry() {
        return (DraftEntry) Mods.get(MC.screen, "selected");
    }

    private static AbstractWidget button(String name, int row) {
        return ((AbstractWidget[]) Mods.get(MC.screen, name))[row];
    }

    private static Supplier<int[]> middle(String name, int row) {
        return () -> new int[] {button(name, row).getX() + 5 - (int) Mods.get(MC.screen, "left"), button(name, row).getY() + 5 - (int) Mods.get(MC.screen, "top")};
    }

    static void editor(Script script) {
        s = script;
        EditorClientTests.trade(1, "farmer", EditorClientTests.FARMER);
        EditorClientTests.edit();
        s.act("without limits", () -> { s.check("no number for a day", entry().perDay() == null && !button("minus", 3).visible); });
        shot("per_day_off");
        onServer("limits", LimitClientTests::on);
        EditorClientTests.trade(1, "farmer", EditorClientTests.FARMER);
        EditorClientTests.edit();
        s.act("automatic", () -> { s.same("bread: 4 times 12", entry().perDay(), 48); s.check("automatic", entry().isUsualPerDay() && button("minus", 3).visible); });
        clickAt(middle("plus", 2), 0);
        s.act("stock", () -> s.same("follows the stock", entry().perDay(), 52));
        clickAt(middle("minus", 2), 0);
        clickAt(middle("minus", 3), 0);
        s.act("set", () -> s.check("one less is a number of its own: " + EditorClientTests.draft().pools().getFirst().isChanged(), entry().perDay() == 47 && !entry().isUsualPerDay()));
        clickAt(() -> new int[] {178, middle("plus", 3).get()[1]}, 0);
        s.act("type", () -> { type("5"); key(GLFW.GLFW_KEY_ENTER); });
        s.pause(2);
        s.act("typed", () -> s.same("typed in", entry().perDay(), 5));
        clickAt(EditorClientTests.SAVE, 0);
        waitFor("saved", () -> EditorClientTests.saveButton().startsWith("saved") || !EditorClientTests.dialogs().isEmpty());
        s.act("file", () -> s.check("in the file: " + server(player -> Files.all().toString()), server(player -> Files.all().toString()).replace(" ", "").contains("\"per_day\":5")));
        s.act("answer", () -> { while (!EditorClientTests.dialogs().isEmpty()) Mods.call(EditorClientTests.dialogs().getFirst(), "dismiss"); });
        s.pause(3);
        s.act("used at once", () -> s.same("the merchant follows", server(player -> com.drehverschluss.tradescope.limit.Limits.of(player, ((net.minecraft.world.inventory.MerchantMenu) player.containerMenu).trader, ((net.minecraft.world.inventory.MerchantMenu) player.containerMenu).trader.getOffers()).values().stream()
            .anyMatch(limit -> limit.most() == 5)), true));
        clickAt(() -> new int[] {178, middle("plus", 3).get()[1]}, 0);
        s.act("empty", () -> { key(GLFW.GLFW_KEY_BACKSPACE); key(GLFW.GLFW_KEY_ENTER); });
        s.pause(2);
        s.act("automatic again", () -> s.check("left empty it is automatic again: " + entry().perDay(), entry().isUsualPerDay() && entry().perDay() == 48));
        // Wheat is what the merchant pays for, so once the stock.
        clickAt(EditorClientTests.row(3), 0);
        s.act("wheat", () -> s.same("wheat: once 16", entry().perDay(), 16));
        onServer("off", LimitClientTests::off);
    }

    static void editorPictures(Script script) {
        s = script;
        Language[] before = new Language[1];
        s.act("small", () -> { before[0] = Language.getInstance(); GLFW.glfwSetWindowSize(MC.getWindow().getWindow(), 640, 480); });
        s.pause(20);
        onServer("limits", LimitClientTests::on);
        for (String style : List.of("vanilla", "ashen", "hudscope")) for (String language : List.of("en_us", "de_de")) {
            style(style);
            s.act("language", () -> Language.inject(ClientLanguage.loadFrom(MC.getResourceManager(), List.of("en_us", language), false)));
            EditorClientTests.trade(1, "farmer", EditorClientTests.FARMER);
            EditorClientTests.edit();
            at(() -> new int[] {130, middle("plus", 3).get()[1]});
            shot("per_day_" + style + "_" + language);
            clickAt(EditorClientTests.row(3), 0);
            at(EditorClientTests.EXTRA);
            shot("per_day_wheat_" + style + "_" + language);
        }
        s.act("usual language", () -> { Language.inject(before[0]); GLFW.glfwSetWindowSize(MC.getWindow().getWindow(), 940, 480); });
        style("vanilla");
        onServer("off", LimitClientTests::off);
    }
}

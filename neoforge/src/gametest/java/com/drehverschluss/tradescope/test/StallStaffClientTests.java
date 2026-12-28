package com.drehverschluss.tradescope.test;

import static com.drehverschluss.tradescope.test.ClientInput.*;
import static com.drehverschluss.tradescope.test.ClientTests.*;
import static com.drehverschluss.tradescope.test.StallClientTests.*;
import static com.drehverschluss.tradescope.test.TestClient.MC;

import com.drehverschluss.tradescope.client.screen.StallScreen;
import com.drehverschluss.tradescope.client.screen.TradeScreen;
import com.drehverschluss.tradescope.stall.StallData;
import com.drehverschluss.tradescope.stall.StallStaff.Nearby;
import java.util.List;
import java.util.function.Supplier;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.npc.VillagerData;
import net.minecraft.world.entity.npc.VillagerProfession;
import net.minecraft.world.entity.npc.VillagerType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.AABB;

/** V with a real client: the list of an empty stall, trading there, the gear, the page of the villager. */
final class StallStaffClientTests {
    static final Supplier<int[]> DISMISS = () -> new int[] {102, 146}, TO_TRADE = () -> new int[] {238, 167};
    private static Script s;

    private StallStaffClientTests() {}

    /** The button of a row, counted from the top. */
    static Supplier<int[]> takeIn(int row) {
        return () -> new int[] {155, nearby().size() < 4 || com.drehverschluss.tradescope.client.style.Styles.showsHotbar() ? 105 + row * 28 : 103 + row * 22};
    }

    static List<Nearby> nearby() {
        return MC.screen instanceof StallScreen screen && com.drehverschluss.tradescope.client.ClientStall.view(screen.getMenu()) != null ? com.drehverschluss.tradescope.client.ClientStall.view(screen.getMenu()).nearby() : List.of();
    }

    private static String page() {
        return MC.screen instanceof StallScreen ? Mods.get(MC.screen, "page").getClass().getSimpleName() : MC.screen == null ? "none" : MC.screen.getClass().getSimpleName();
    }

    /** @param x blocks beside the middle of the stall */
    static Villager villager(ServerPlayer player, VillagerProfession profession, int level, double x, double z) {
        Villager villager = EntityType.VILLAGER.create(player.serverLevel());
        villager.setNoAi(true);
        villager.setVillagerData(new VillagerData(VillagerType.PLAINS, profession, level));
        villager.setVillagerXp(VillagerData.getMinXpPerLevel(level));
        villager.moveTo(main.getX() + x + 0.5, main.getY(), main.getZ() + z + 0.5, 180, 0);
        player.serverLevel().addFreshEntity(villager);
        return villager;
    }

    static void clear(ServerPlayer player) {
        player.serverLevel().getEntitiesOfClass(Villager.class, new AABB(main).inflate(20)).forEach(Entity::discard);
    }

    private static boolean shown(String button) {
        return ((AbstractWidget) Mods.get(MC.screen, button)).visible;
    }

    private static int place(String button) {
        return ((AbstractWidget) Mods.get(MC.screen, button)).getX() - (int) Mods.get(MC.screen, "left");
    }

    private static String header() {
        StringBuilder text = new StringBuilder();
        for (String button : new String[] {"stall", "reroll", "edit"}) if (shown(button)) text.append(button).append(' ').append(place(button)).append(' ');
        return text.toString().trim();
    }

    private static com.drehverschluss.tradescope.network.stall.StallView view() {
        return MC.screen instanceof StallScreen screen ? com.drehverschluss.tradescope.client.ClientStall.view(screen.getMenu()) : null;
    }

    static void press(String what, Supplier<int[]> place, String page) {
        s.step("a second between two of them", () -> {}, () -> view() == null || !view().pausing());
        clickAt(place, 0);
        s.step(what, () -> {}, () -> page().equals(page) && (MC.screen instanceof StallScreen ? idle() : ready()));
        s.pause(3);
    }

    private static final Supplier<int[]> GEAR = () -> new int[] {265, 12};

    static final Supplier<int[]> PENCIL_OF_STALL = () -> new int[] {265, 12}, HIRE = () -> new int[] {102, 78}, FORM_BEFORE = () -> new int[] {80, 113}, FORM_AFTER = () -> new int[] {178, 113}, ANOTHER = () -> new int[] {102, 114};

    static Supplier<int[]> tier(int tier) {
        return () -> new int[] {59 + tier * 23, 137};
    }

    private static String look() {
        return server(player -> stall(player).look().data().form().getPath() + " " + stall(player).look().data().tier());
    }

    /** The forms an operator goes through: market, armorer, butcher. Mods with stalls of their own are in between. */
    private static String form(int number) {
        return server(player -> com.drehverschluss.tradescope.stall.StallForm.all(player.registryAccess()).get(number).getPath());
    }

    /** In singleplayer the game reads the own player from the file of the world, so that one has to know at once that the item is gone. */
    private static void itemSaved() {
        onServer("an item of Easy Villagers", player -> { clear(player); player.setGameMode(GameType.SURVIVAL); });
        StallClientTests.place(1, null);
        onServer("in the hand", player -> {
            player.getInventory().selected = 0;
            player.getInventory().setItem(0, StallStaffTests.packed(villager(player, VillagerProfession.MASON, 3, 3, 0)));
            player.server.saveEverything(true, true, true);
            s.check("the file of the world knows the item", worldFile(player).contains("easy_villagers"));
        });
        s.step("in the hand of the client", () -> {}, () -> !MC.player.getMainHandItem().isEmpty());
        s.act("click", () -> MC.gameMode.useItemOn(MC.player, net.minecraft.world.InteractionHand.MAIN_HAND, new net.minecraft.world.phys.BlockHitResult(net.minecraft.world.phys.Vec3.atCenterOf(main), net.minecraft.core.Direction.NORTH, main, false)));
        s.step("behind the counter", () -> {}, () -> server(player -> stall(player).worker() != null));
        onServer("the files", player -> s.check("the item is gone from the file of the world", !worldFile(player).contains("easy_villagers")));
        s.step("close", () -> { if (MC.screen != null) MC.screen.onClose(); }, () -> MC.screen == null);
        onServer("done", player -> { Mods.call(stall(player), "workerLeft"); clear(player); });
    }

    private static String worldFile(net.minecraft.server.level.ServerPlayer player) {
        try {
            return net.minecraft.nbt.NbtIo.readCompressed(player.server.getWorldPath(net.minecraft.world.level.storage.LevelResource.LEVEL_DATA_FILE), net.minecraft.nbt.NbtAccounter.unlimitedHeap()).getCompound("Data").getCompound("Player").get("Inventory").toString();
        } catch (java.io.IOException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Hiring needs creative mode and the rights of an operator. The pencil opens it, and the stall in the world changes at once. */
    private static void operators() {
        onServer("start", player -> { clear(player); player.setGameMode(GameType.CREATIVE); });
        StallClientTests.place(1, null);
        onServer("creative", player -> player.setGameMode(GameType.CREATIVE));
        s.step("creative", () -> {}, () -> MC.player.isCreative());
        onServer("rights", player -> player.server.getPlayerList().getOps().add(new net.minecraft.server.players.ServerOpListEntry(player.getGameProfile(), 4, false)));
        s.pause(10);
        open();
        s.act("closed", () -> s.check("the list is shown first", !((AbstractWidget) Mods.get(Mods.get(MC.screen, "empty"), "hire")).visible));
        StallClientTests.press(PENCIL_OF_STALL);
        shot("staff_operator");
        StallClientTests.press(FORM_AFTER);
        StallClientTests.press(FORM_AFTER);
        s.act("form", () -> s.same("two forms further", look(), form(2) + " 1"));
        StallClientTests.press(FORM_BEFORE);
        StallClientTests.press(tier(3));
        s.act("level", () -> s.same("one back, level 3", look(), form(1) + " 3"));
        s.step("the client shows it", () -> {}, () -> MC.level.getBlockEntity(main) instanceof com.drehverschluss.tradescope.stall.StallEntity stall && stall.look().data().tier() == 3);
        shot("staff_operator_armorer");
        press("hiring", HIRE, "StallWorkerPage");
        s.act("hired", () -> s.same("somebody of this profession and level 3", server(player -> net.minecraft.core.registries.BuiltInRegistries.VILLAGER_PROFESSION.getKey(stall(player).worker().villager().getVillagerData().getProfession()).getPath() + " " + stall(player).worker().villager().getVillagerData().getLevel()), form(1) + " 3"));
        shot("staff_hired");
        java.util.UUID[] number = new java.util.UUID[1];
        s.act("number", () -> number[0] = server(player -> stall(player).worker().villager().getUUID()));
        press("another one", ANOTHER, "StallWorkerPage");
        s.act("another", () -> s.check("it is another one", !server(player -> stall(player).worker().villager().getUUID()).equals(number[0])));
        press("dismissing", DISMISS, "StallEmptyPage");
        s.act("the form of before", () -> s.same("the stall", look(), form(1) + " 3"));
        s.act("still hiring", () -> s.check("the pencil has closed by itself", ((AbstractWidget) Mods.get(Mods.get(MC.screen, "empty"), "hire")).visible));
        s.step("close", () -> MC.screen.onClose(), () -> MC.screen == null);
        onServer("no rights", player -> { player.server.getPlayerList().getOps().remove(player.getGameProfile()); clear(player); });
    }

    static void script(Script script) {
        s = script;
        StallClientTests.place(1, null);
        open();
        s.act("nobody", () -> { s.same("nobody is there", nearby().size(), 0); s.same("page", page(), "StallEmptyPage"); });
        shot("staff_nobody");
        // The list follows what happens beside the stall while the window is open.
        onServer("three come", player -> {
            villager(player, VillagerProfession.FARMER, 3, 3, 0);
            villager(player, VillagerProfession.FISHERMAN, 1, -3, 0);
            villager(player, VillagerProfession.NONE, 1, 3, 1).setBaby(true);
        });
        s.step("they are in the list", () -> {}, () -> nearby().size() == 3);
        s.act("list", () -> s.same("who can come in", nearby().stream().map(one -> one.refusal().orElse("yes")).toList(), List.of("yes", "yes", "child")));
        shot("staff_list");
        onServer("one leaves", player -> player.serverLevel().getEntitiesOfClass(Villager.class, new AABB(main).inflate(20), Villager::isBaby).forEach(Entity::discard));
        s.step("it is gone from the list", () -> {}, () -> nearby().size() == 2);
        onServer("many", player -> { for (int i = 0; i < 4; i++) villager(player, VillagerProfession.CLERIC, 1 + i, -3 + i % 2, 2 + i / 2); });
        s.step("six", () -> {}, () -> nearby().size() == 6);
        s.pause(3); // the window has drawn all six before somebody scrolls
        s.act("scroll", () -> { move(60, 120); wheel(-1); });
        s.pause(3);
        shot("staff_scrolled");
        s.act("scrolled", () -> s.same("first row", Mods.get(Mods.get(MC.screen, "empty"), "scroll"), 1));
        s.act("back", () -> { move(60, 120); wheel(3); wheel(1); });
        s.pause(3);

        press("taking in", takeIn(0), "StallWorkerPage");
        // The answer to the click comes at once, what everybody nearby sees only at the end of the tick
        s.step("the client draws it", () -> {}, () -> MC.level.getBlockEntity(main) instanceof com.drehverschluss.tradescope.stall.StallEntity stall && stall.look().worker().isPresent() && stall.look().data().keeper() == StallData.Keeper.VILLAGER);
        s.act("the farmer", () -> {
            s.same("on the server", server(player -> stall(player).look().data().form().getPath() + " " + stall(player).look().data().tier()), "farmer 3");
            s.check("no taking down", !((AbstractWidget) Mods.get(MC.screen, "takeDown")).active);
        });
        shot("staff_page");
        StallClientTests.press(TURN);
        s.act("turned", () -> { s.same("still its page", page(), "StallWorkerPage"); Object notice = Mods.get(MC.screen, "notice"); s.same("facing" + (notice == null ? "" : ", the window says: " + ((net.minecraft.network.chat.Component) notice).getString()), server(player -> stall(player).facing().getName()), "east"); });
        onServer("turn back", player -> {
            com.drehverschluss.tradescope.stall.Stalls.turn(stall(player), net.minecraft.core.Direction.NORTH);
            main = stall(player).getBlockPos();
            player.teleportTo(player.serverLevel(), main.getX() + 0.5, main.getY(), main.getZ() - 2.5, 0, 10);
        });
        s.step("window", () -> {}, () -> MC.screen == null);
        s.pause(30);
        open();
        s.act("everybody trades there", () -> { s.same("window", page(), "TradeScreen"); s.same("with experience there is no rolling", header(), "stall 258"); });
        shot("staff_trade");
        press("the gear", GEAR, "StallWorkerPage");
        press("back to trading", TO_TRADE, "TradeScreen");
        press("the gear again", GEAR, "StallWorkerPage");
        press("dismissing", DISMISS, "StallEmptyPage");
        s.step("it is in the list again", () -> {}, () -> nearby().stream().anyMatch(one -> one.shown().data().getProfession() == VillagerProfession.FARMER && one.refusal().isEmpty()));
        shot("staff_dismissed");

        // Somebody without experience, in creative mode: all three buttons, and nothing jumps when one of them goes.
        onServer("only one", player -> { clear(player); villager(player, VillagerProfession.FARMER, 1, 3, 0).setOffers(Deals.all()); player.setGameMode(GameType.CREATIVE); set(player, 9, Items.EMERALD, 20); });
        s.step("alone", () -> {}, () -> nearby().size() == 1 && MC.player.isCreative());
        press("taking in", takeIn(0), "StallWorkerPage");
        press("trading", TO_TRADE, "TradeScreen");
        s.act("from the right", () -> s.same("header", header(), "stall 258 reroll 241 edit 224"));
        shot("staff_fresh");
        clickAt(() -> offer(1), 0);
        clickAt(TRADE, 0);
        s.step("traded", () -> {}, () -> ready() && !shown("reroll"));
        s.act("a gap", () -> s.same("header after the first trade", header(), "stall 258 edit 224"));
        shot("staff_after_trade");
        s.step("close", () -> MC.screen.onClose(), () -> MC.screen == null);
        s.pause(10);
        open();
        s.act("closed up", () -> s.same("header next time", header(), "stall 258 edit 241"));
        clickAt(EditorClientTests.PENCIL, 0);
        s.step("the editor", () -> {}, () -> page().equals("EditorScreen"));
        s.pause(5);
        shot("staff_editor");
        clickAt(EditorClientTests.PENCIL, 0);
        s.step("the same button closes it", () -> {}, () -> page().equals("TradeScreen"));
        s.step("close", () -> MC.screen.onClose(), () -> MC.screen == null);

        if (Mods.loaded("easy_villagers")) itemSaved();
        operators();
        // At the stall of somebody else: customers see no gear, operators in creative mode do.
        onServer("survival", player -> player.setGameMode(GameType.SURVIVAL));
        s.pause(10);
        StallClientTests.place(2, "Alex");
        onServer("goods", player -> Mods.call(stall(player).shop(), "add", false, new ItemStack(Items.APPLE), 1, List.of(new ItemStack(Items.EMERALD)), List.of(new ItemStack(Items.APPLE, 9))));
        open();
        s.act("no gear", () -> s.same("header of a customer", header(), ""));
        onServer("creative", player -> player.setGameMode(GameType.CREATIVE));
        s.step("the gear comes", () -> {}, () -> header().equals("stall 258"));
        s.act("name", () -> s.same("name of the button", ((AbstractWidget) Mods.get(MC.screen, "stall")).getMessage(), Component.translatable("tradescope.stall.window.keep")));
        press("the page of the other stall", GEAR, "StallSellPage");
        s.step("close", () -> MC.screen.onClose(), () -> MC.screen == null);
        onServer("clean up", player -> { clear(player); player.setGameMode(GameType.SURVIVAL); });
        s.pause(10);
    }
}

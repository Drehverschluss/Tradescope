package com.drehverschluss.tradescope.test;

import static com.drehverschluss.tradescope.test.ClientInput.*;
import static com.drehverschluss.tradescope.test.ClientTests.*;
import static com.drehverschluss.tradescope.test.TestClient.MC;

import com.drehverschluss.tradescope.client.ClientStall;
import com.drehverschluss.tradescope.client.screen.StallScreen;
import com.drehverschluss.tradescope.client.screen.TradeScreen;
import com.drehverschluss.tradescope.stall.StallData;
import com.drehverschluss.tradescope.stall.StallEntity;
import com.drehverschluss.tradescope.stall.StallShop;
import com.drehverschluss.tradescope.stall.Stalls;
import com.mojang.authlib.GameProfile;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Supplier;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.lwjgl.glfw.GLFW;

/** R with a real client: the three pages of the owner and the trade window at a stall, with real clicks, keys and dragging. */
final class StallClientTests {
    static final int SHIFT = GLFW.GLFW_KEY_LEFT_SHIFT;
    static final Supplier<int[]> SELL_MYSELF = () -> new int[] {102, 52}, GOODS = () -> new int[] {122, 43}, PRICE = () -> new int[] {174, 43}, PRICE_2 = () -> new int[] {192, 43}, FILL = () -> new int[] {157, 80},
        TAKE = () -> new int[] {157, 99}, COLLECT = () -> new int[] {239, 62}, SAVE = () -> new int[] {239, 84}, SET_UP = () -> new int[] {239, 105}, LIGHT = () -> new int[] {238, 39}, TURN = () -> new int[] {238, 60},
        TAKE_DOWN = () -> new int[] {238, 108}, SAVE_TEXT = () -> new int[] {238, 146}, BACK = () -> new int[] {238, 167}, TRADE = () -> new int[] {229, 80}, AWAY = () -> new int[] {150, 119};
    private static Script s;
    /** On the server. */
    static BlockPos main;

    private StallClientTests() {}

    static void script(Script script) {
        s = script;
        use(script);
        s.pause(60);
        Map<String, Runnable> parts = new LinkedHashMap<>();
        parts.put("compare", () -> ModCompareTests.script(script, "own"));
        parts.put("large", () -> ModCompareTests.large(script, "own"));
        parts.put("hand", () -> ShopHandClientTests.script(script));
        for (String style : new String[] {"vanilla", "ashen", "hudscope"}) parts.put("tags_" + style, () -> ShopHandClientTests.pictures(script, style));
        for (String style : new String[] {"vanilla", "ashen", "hudscope"}) parts.put("pricetags_" + style, () -> PriceTagClientTests.shop(script, style));
        parts.put("plain", () -> PlainInventoryTests.script(script, "own"));
        parts.put("owner", () -> { selling(); buying(); leaving(); });
        parts.put("setup", StallClientTests::settingUp);
        parts.put("key", StallClientTests::turningKey);
        parts.put("skin", StallClientTests::skins);
        parts.put("names", StallClientTests::skinNames);
        parts.put("customer", () -> { customer(); halves(); });
        parts.put("level", () -> { levelUp(); limit(); });
        parts.put("staff", () -> StallStaffClientTests.script(script));
        parts.put("boxes", StallClientTests::boxes);
        parts.put("land", StallClientTests::land);
        for (String which : new String[] {"vanilla", "ashen", "hudscope", "small", "lost"}) parts.put("wish_" + which, () -> StallWishClientTests.script(script, which));
        for (String which : new String[] {"vanilla", "ashen", "hudscope", "small", "settings", "beside", "real"}) parts.put("toast_" + which, () -> StallToastClientTests.script(script, which));
        parts.put("money", () -> MoneyClientTests.stallMoney(script));
        parts.put("summary", () -> MoneyClientTests.summaries(script));
        for (String style : new String[] {"vanilla", "ashen", "hudscope"}) parts.put("moneypics_" + style, () -> MoneyClientTests.stallPictures(script, style));
        parts.put("mods", StallClientTests::mods);
        parts.put("clicks", StallClientTests::everyClick);
        List<String> only = List.of(System.getProperty("tradescope.only", "").split(","));
        parts.forEach((name, part) -> { if (only.stream().anyMatch(name::startsWith)) part.run(); });
    }

    // ---------------------------------------------------------------- helpers

    static StallEntity stall(ServerPlayer player) {
        for (BlockPos pos : BlockPos.betweenClosed(main.offset(-3, -1, -3), main.offset(3, 1, 3))) if (player.serverLevel().getBlockEntity(pos) instanceof StallEntity stall) return stall;
        return null;
    }

    static <R> R shop(Function<StallShop, R> what) {
        return server(player -> what.apply(stall(player).shop()));
    }

    /** A new stall in front of the player. @param owner null for the player */
    static void place(int tier, String owner) {
        s.step("no window", () -> { if (MC.screen != null) MC.player.closeContainer(); }, () -> MC.screen == null);
        onServer("a stall", player -> {
            player.setGameMode(GameType.SURVIVAL);
            player.setInvulnerable(true);
            if (main == null) main = player.blockPosition().offset(0, 0, 3);
            for (StallEntity old; (old = stall(player)) != null; ) player.serverLevel().setBlock(old.getBlockPos(), net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 3);
            player.serverLevel().getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, new net.minecraft.world.phys.AABB(main).inflate(20)).forEach(net.minecraft.world.entity.Entity::discard);
            player.getInventory().clearContent();
            player.inventoryMenu.sendAllDataToRemote(); // no other menu says anything about the other hand
            player.teleportTo(player.serverLevel(), main.getX() + 0.5, main.getY(), main.getZ() - 2.5, 0, 10);
            GameProfile profile = owner == null ? player.getGameProfile() : new GameProfile(UUID.nameUUIDFromBytes(owner.getBytes()), owner);
            StallData data = StallData.NEW.withTier(tier).withOwner(profile);
            Stalls.place(player.serverLevel(), main, Direction.NORTH, owner == null ? data : data.withKeeper(StallData.Keeper.OWNER));
        });
        s.step("the client sees it", () -> {}, () -> MC.level.getBlockEntity(main) instanceof StallEntity now && now.look().data().tier() == tier && MC.player.distanceToSqr(Vec3.atBottomCenterOf(main)) < 16);
        // The server ignores clicks until the client has answered the teleport
        s.step("the teleport is answered", () -> {}, () -> Mods.get(MC.getSingleplayerServer().getPlayerList().getPlayers().getFirst().connection, "awaitingPositionFromClient") == null);
        s.pause(25);
    }

    static void open() {
        s.step("a right click", () -> MC.gameMode.useItemOn(MC.player, InteractionHand.MAIN_HAND, Aim.at(MC.level, main)),
            () -> MC.screen instanceof TradeScreen ? ready() : MC.screen instanceof StallScreen && idle());
        s.pause(3);
    }

    /** Everything that was asked for is answered. */
    static boolean idle() {
        return MC.screen instanceof StallScreen screen && !ClientStall.isWaiting(screen.getMenu());
    }

    static void press(Supplier<int[]> place) {
        clickAt(place, 0);
        s.step("answer", () -> {}, () -> !(MC.screen instanceof StallScreen) || idle());
        s.pause(2);
    }

    static Object sellPage() {
        return Mods.get(MC.screen, "sell");
    }

    /** Middle of the slot of a line of the list: "goods", "wish" for the empty places, otherwise the number of the row from the top. */
    static Supplier<int[]> line(Object which) {
        return () -> {
            int number = 0;
            for (Object row : (List<?>) Mods.get(sellPage(), "rows")) {
                Object entry = Mods.call(row, "entry");
                int tier = (int) Mods.call(row, "tier"), y = (int) Mods.call(row, "y") - (int) Mods.get(sellPage(), "scroll") + 9;
                if (entry != null ? which.equals(number++) : tier == 0 && which.equals((boolean) Mods.call(row, "buys") ? "wish" : "goods")) return new int[] {17, y};
            }
            throw new IllegalStateException("no line " + which);
        };
    }

    /** A stack to a place of the shop. What is still in the hand afterwards, because it was only a note or because there was no room, goes back into its slot. */
    static void carry(int slot, Supplier<int[]> to) {
        clickAt(() -> slot(slot), 0);
        press(to);
        putDown(slot);
    }

    static void putDown(int slot) {
        at(() -> slot(slot));
        s.act("put down", () -> { if (!MC.player.containerMenu.getCarried().isEmpty()) click(0); });
        s.pause(1);
    }

    static void turnWheel(Supplier<int[]> place, int notches) {
        at(place);
        s.act("wheel", () -> { for (int i = 0; i < Math.abs(notches); i++) wheel(Math.signum(notches)); });
        s.pause(2);
    }

    static void set(ServerPlayer player, Object... slotsItemsCounts) {
        Inventory inventory = player.getInventory();
        for (int i = 0; i < slotsItemsCounts.length; i += 3) inventory.setItem((int) slotsItemsCounts[i], new ItemStack((Item) slotsItemsCounts[i + 1], (int) slotsItemsCounts[i + 2]));
    }

    private static void items(Object... slotsItemsCounts) {
        onServer("items", player -> set(player, slotsItemsCounts));
        s.pause(20);
    }

    private static void see(String what, Supplier<Object> actual, Object expected) {
        s.act(what, () -> s.same(what, actual.get(), expected));
    }

    private static String text() {
        return shop(shop -> {
            StringBuilder text = new StringBuilder();
            for (StallShop.Row row : shop.rows()) text.append(row.buys() ? "wants " : "sells ").append(row.amount()).append(' ').append(row.item().getItem()).append(" for ").append(row.price()).append(" with ").append(row.held()).append("; ");
            return text.append(shop.earnings()).toString().replace("minecraft:", "");
        });
    }

    private static boolean active(Object page, String button) {
        return ((AbstractWidget) Mods.get(page, button)).active;
    }

    private static String label(Object page, String button) {
        return ((AbstractWidget) Mods.get(page, button)).getMessage().getString();
    }

    private static void noGhosts(String what) {
        s.pause(5);
        s.act("ghosts", () -> s.check(what + ": the client shows what the server has: " + ghosts(), ghosts() == null));
    }

    static void sellMyself() {
        open();
        press(SELL_MYSELF);
        s.step("the page for selling", () -> {}, () -> idle() && ((StallScreen) MC.screen).getMenu() != null && Mods.get(MC.screen, "page") == sellPage());
    }

    // ---------------------------------------------------------------- the key for turning

    /** Combat Roll and Quark use R as well. With a stall in the hand it only turns the stall. */
    private static void turningKey() {
        int[] heard = new int[1];
        net.minecraft.client.KeyMapping other = new net.minecraft.client.KeyMapping("tradescope.test.other", net.neoforged.neoforge.client.settings.KeyConflictContext.IN_GAME, com.mojang.blaze3d.platform.InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_R, "tradescope.test");
        s.act("another mod", () -> MC.options.keyMappings = org.apache.commons.lang3.ArrayUtils.add(MC.options.keyMappings, other));
        for (boolean stall : new boolean[] {false, true}) {
            place(1, null);
            onServer("in the hand", player -> { player.getInventory().selected = 0; player.getInventory().setItem(0, stall ? Stalls.toItem(StallData.NEW) : new ItemStack(Items.STICK)); });
            s.step("it has arrived", () -> {}, () -> MC.player.getInventory().items.getFirst().is(stall ? Stalls.item : Items.STICK));
            int[] since = new int[1];
            s.step("the preview knows about it", () -> since[0] = MC.player.tickCount, () -> MC.player.tickCount > since[0] + 6); // ticks, frames can be much faster
            Object[] before = new Object[1];
            s.act("R", () -> { MC.player.getInventory().selected = 0; before[0] = Mods.get(com.drehverschluss.tradescope.client.stall.StallPreview.class, "turns"); heard[0] = 0; key(GLFW.GLFW_KEY_R); while (other.consumeClick()) heard[0]++; });
            s.step("the next ticks", () -> since[0] = MC.player.tickCount, () -> MC.player.tickCount > since[0] + 3);
            s.act("what happened", () -> {
                s.same("with " + (stall ? "a stall" : "a stick") + " in the hand another mod hears R so often", heard[0], stall ? 0 : 1);
                s.same("turned", Mods.get(com.drehverschluss.tradescope.client.stall.StallPreview.class, "turns").equals(before[0]), !stall);
            });
        }
        s.act("no other mod", () -> MC.options.keyMappings = org.apache.commons.lang3.ArrayUtils.removeElement(MC.options.keyMappings, other));
    }

    // ---------------------------------------------------------------- land of somebody else, with FTB Chunks

    private static void land() {
        if (!Mods.loaded("ftbchunks")) {
            s.act("no claims", () -> s.check("FTB Chunks to test with", false));
            return;
        }
        BlockPos[] border = new BlockPos[1];
        place(1, null);
        onServer("somebody else claims the chunk in the west", player -> {
            for (StallEntity old; (old = stall(player)) != null; ) player.serverLevel().setBlock(old.getBlockPos(), net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 3);
            border[0] = new BlockPos((player.blockPosition().getX() >> 4) + 1 << 4, player.blockPosition().getY(), (player.blockPosition().getZ() >> 4 << 4) + 6);
            Bot landlord = new Bot(player.serverLevel(), "Landlord", Vec3.atBottomCenterOf(border[0].offset(8, 0, 0)));
            LandTests.claim(landlord.player(), new net.minecraft.world.level.ChunkPos(border[0].west()));
            landlord.disconnect();
            LandTests.claim(player, new net.minecraft.world.level.ChunkPos(border[0])); // with FTB Chunks a stall needs an own claim, in singleplayer too
            player.getInventory().clearContent();
            player.getInventory().setItem(0, Stalls.toItem(StallData.NEW));
        });
        // one column of the stall would stand in the west, then the whole stall
        for (int east : new int[] {0, -4, 3}) {
            onServer("stand in front", player -> { player.getInventory().selected = 0; player.teleportTo(player.serverLevel(), border[0].getX() + east + 0.5, border[0].getY(), border[0].getZ() - 2.5, 0, 35); });
            s.pause(30);
            s.act("select", () -> MC.player.getInventory().selected = 0);
            s.pause(60);
            s.act("the server says it before the click", () -> s.same("allowed, " + east + " blocks east of the border", com.drehverschluss.tradescope.client.ClientMarkets.problemAt(new Stalls.Spot(border[0].offset(east, 0, 0), Direction.NORTH)).isEmpty(), east > 0));
            s.act("place it", () -> MC.gameMode.useItemOn(MC.player, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atBottomCenterOf(border[0].offset(east, 0, 0)), Direction.UP, border[0].offset(east, -1, 0), false)));
            s.pause(15);
            shot("land_" + (east == 0 ? "border" : east < 0 ? "inside" : "free"));
            boolean free = east > 0;
            s.act("result", () -> {
                s.same("a stall stands, " + east + " blocks east of the border", MC.level.getBlockState(border[0].offset(east, 0, 0)).is(Stalls.block), free);
                s.same("it is in the hand", MC.player.getInventory().getItem(0).is(Stalls.item) && server(player -> player.getInventory().getItem(0).is(Stalls.item)), !free);
            });
            s.pause(60);
        }
        noGhosts("placing at a border");
        onServer("take it away", player -> { for (StallEntity old; (old = stall(player)) != null; ) player.serverLevel().setBlock(old.getBlockPos(), net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 3); });
        s.act("forget the place", () -> main = null);
    }

    // ---------------------------------------------------------------- boxes

    /** For the lists of all items, see {@link ItemListTests}. */
    static void with(Script script) {
        s = script;
    }

    static String all() {
        return text();
    }

    static String problem() {
        Object notice = Mods.get(MC.screen, "notice");
        return notice == null ? "" : ((net.minecraft.network.chat.Component) notice).getString();
    }

    private static void fillInventory(ServerPlayer player) {
        ItemStack bundle = new ItemStack(Items.BUNDLE);
        bundle.set(net.minecraft.core.component.DataComponents.BUNDLE_CONTENTS, new net.minecraft.world.item.component.BundleContents(List.of(new ItemStack(Items.STICK), new ItemStack(Items.COAL))));
        Inventory inventory = player.getInventory();
        inventory.setItem(0, Deals.box(new ItemStack(Items.DIAMOND)));
        inventory.setItem(9, Deals.box(new ItemStack(Items.DIAMOND)));
        inventory.setItem(10, BoxTests.emptyBox());
        inventory.setItem(11, bundle);
        inventory.setItem(12, new ItemStack(Items.BUNDLE));
        inventory.setItem(13, new ItemStack(Items.EMERALD, 30));
        if (Mods.loaded("sophisticatedbackpacks")) {
            ItemStack full = new ItemStack(Mods.item("sophisticatedbackpacks:gold_backpack"));
            BoxTests.put(full, new ItemStack(Items.DIAMOND));
            inventory.setItem(14, full);
            inventory.setItem(15, new ItemStack(Mods.item("sophisticatedbackpacks:gold_backpack")));
        }
        if (Mods.loaded("relics")) inventory.setItem(16, new ItemStack(Mods.item("relics:astral_satchel")));
    }

    private static String locked() {
        StringBuilder slots = new StringBuilder();
        for (int i = 0; i < 36; i++) if (com.drehverschluss.tradescope.client.ClientBoxes.isLocked(i)) slots.append(i).append(' ');
        return slots.toString().trim();
    }

    private static void boxes() {
        String all = Mods.loaded("sophisticatedbackpacks") ? "0 9 11 14" : "0 9 11";
        place(5, null);
        onServer("boxes", StallClientTests::fillInventory);
        sellMyself();
        s.pause(15);
        see("full ones are locked", StallClientTests::locked, all);
        for (int slot : new int[] {9, 11, 0}) {
            clickAt(() -> slot(slot), 0);
            see("like in a chest it can be moved", () -> !MC.player.containerMenu.getCarried().isEmpty(), true);
            s.pause(15);
            press(line("goods"));
            see("why", StallClientTests::problem, "Not empty. Take everything out first.");
            s.act("no message", () -> Mods.set(MC.screen, com.drehverschluss.tradescope.client.screen.ItemWindow.class, "notice", null));
            press(line("wish"));
            see("no pattern either", StallClientTests::problem, "Not empty. Take everything out first.");
            putDown(slot);
            s.pause(15);
            s.act("no message", () -> Mods.set(MC.screen, com.drehverschluss.tradescope.client.screen.ItemWindow.class, "notice", null));
            s.act("shift", () -> hold(SHIFT));
            press(() -> slot(slot));
            s.act("no shift", () -> hold());
            see("why with Shift", StallClientTests::problem, "Not empty. Take everything out first.");
        }
        see("nothing in the stall", StallClientTests::text, "[]");
        shot("boxes_own");
        carry(10, line("goods"));
        carry(12, line("goods"));
        s.act("empty ones", () -> s.check("empty boxes are goods: " + text(), text().contains("sells 1 shulker_box") && text().contains("sells 1 bundle")));
        clickAt(() -> slot(13), 0);
        clickAt(PRICE, 1);
        putDown(13);
        press(SAVE);
        shot("boxes_own_goods");
        keysAndClicks("own stall");
        place(5, "Alex");
        onServer("boxes", player -> {
            fillInventory(player);
            Mods.call(stall(player).shop(), "add", true, new ItemStack(Items.SHULKER_BOX), 1, List.of(new ItemStack(Items.EMERALD, 5)), List.of(new ItemStack(Items.EMERALD, 20)));
            Mods.call(stall(player).shop(), "add", false, Deals.box(new ItemStack(Items.DIAMOND)), 1, List.of(new ItemStack(Items.EMERALD, 5)), List.of(Deals.box(new ItemStack(Items.DIAMOND))));
            player.getInventory().setItem(10, new ItemStack(Items.SHULKER_BOX));
        });
        open();
        s.pause(15);
        see("full ones are locked for customers as well", StallClientTests::locked, all);
        ClientTests.offerAll(9);
        see("why", () -> ((net.minecraft.network.chat.Component) Mods.get(MC.screen, "clickProblem")).getString(), "Not empty. Take everything out first.");
        shot("boxes_customer");
        ClientTests.step(10);
        press(TRADE);
        s.step("answer", () -> {}, ClientTests::ready);
        s.act("sold", () -> s.check("the empty box is sold", server(player -> count(player, Items.EMERALD)) == 35 && server(player -> player.getInventory().getItem(10).isEmpty())));
        keysAndClicks("customer");
    }

    /** Keys and clicks of other mods that open or use a box anywhere else. */
    static void keysAndClicks(String where) {
        String[] before = new String[1];
        net.minecraft.client.gui.screens.Screen[] window = new net.minecraft.client.gui.screens.Screen[1];
        s.act("before", () -> { before[0] = everything(); window[0] = MC.screen; });
        for (int slot : new int[] {14, 15, 16, 11, 9}) {
            at(() -> slot(slot));
            s.act("key B", () -> key(GLFW.GLFW_KEY_B));
            s.pause(3);
            s.act("right click", () -> click(1));
            s.pause(2);
            s.act("put down again", () -> { if (!MC.player.containerMenu.getCarried().isEmpty()) click(1); }); // like in a chest it hangs at the mouse now, or what was in a bundle
            s.pause(2);
            s.act("wheel", () -> { wheel(1); wheel(-1); wheel(1); });
            s.pause(3);
            s.act("the same window", () -> {
                s.check(where + ": slot " + slot + " has opened " + MC.screen, MC.screen == window[0]);
                if (Mods.loaded("relics")) s.check(where + ": the satchel is open", Mods.get(Mods.type("it.hurts.sskirillss.relics.client.astral.AstralStorageOverlay"), "active") == null);
            });
        }
        s.pause(10);
        s.act("the same", () -> s.same(where + ": everything after keys and clicks on boxes", everything(), before[0]));
    }

    // ---------------------------------------------------------------- the owner

    private static void selling() {
        place(3, null);
        items(9, Items.IRON_INGOT, 50, 10, Items.GOLD_INGOT, 12, 11, Items.EMERALD, 30, 12, Items.IRON_INGOT, 20, 2, Items.IRON_INGOT, 9);
        sellMyself();
        carry(9, line("goods"));
        see("goods lie in the stall at once", StallClientTests::text, "sells 1 iron_ingot for [] with [50 iron_ingot]; []");
        turnWheel(GOODS, 2);
        clickAt(() -> slot(10), 0);
        clickAt(PRICE, 1);
        clickAt(PRICE, 1);
        see("the gold stays in the hand", () -> MC.player.containerMenu.getCarried().getCount(), 12);
        putDown(10);
        see("not before it is saved", StallClientTests::text, "sells 1 iron_ingot for [] with [50 iron_ingot]; []");
        see("red button", () -> label(sellPage(), "save"), "Save");
        press(SAVE);
        see("saved", StallClientTests::text, "sells 3 iron_ingot for [2 gold_ingot] with [50 iron_ingot]; []");
        see("green button", () -> label(sellPage(), "save"), "Saved");
        press(FILL);
        see("filled up from the inventory, not from the hotbar", StallClientTests::text, "sells 3 iron_ingot for [2 gold_ingot] with [64 iron_ingot]; []");
        see("the hotbar is as before", () -> MC.player.getInventory().getItem(2).getCount(), 9);
        press(TAKE);
        see("taken out", StallClientTests::text, "sells 3 iron_ingot for [2 gold_ingot] with []; []");
        see("nothing left to take", () -> label(sellPage(), "take"), "Remove");
        s.act("shift", () -> hold(SHIFT));
        press(() -> slot(2));
        s.act("no shift", () -> hold());
        see("shift-click in the hotbar", StallClientTests::text, "sells 3 iron_ingot for [2 gold_ingot] with [9 iron_ingot]; []");
        clickAt(() -> slot(11), 0);
        clickAt(PRICE_2, 1);
        putDown(11);
        turnWheel(PRICE_2, 4);
        clickAt(PRICE, 0);
        press(SAVE);
        see("gold is out of the price again", StallClientTests::text, "sells 3 iron_ingot for [5 emerald] with [9 iron_ingot]; []");
        noGhosts("selling");
    }

    private static void buying() {
        items(13, Items.WHEAT, 20);
        carry(13, line("wish"));
        see("a pattern stays in the inventory", () -> MC.player.getInventory().getItem(13).getCount(), 20);
        see("nothing to pay with yet", () -> active(sellPage(), "fill"), false);
        carry(11, PRICE);
        turnWheel(PRICE, -29);
        press(SAVE);
        s.act("rows", () -> s.check("the wish is saved: " + text(), text().contains("wants 20 wheat for [1 emerald] with []")));
        press(() -> new int[] {157, 73});
        s.act("rows", () -> s.check("30 emeralds are paid in: " + text(), text().contains("wants 20 wheat for [1 emerald] with [30 emerald]")));
        press(() -> new int[] {157, 89});
        press(() -> new int[] {157, 89});
        s.act("rows", () -> s.check("taken back and deleted: " + text(), !text().contains("wheat")));
        noGhosts("buying");
    }

    private static void leaving() {
        turnWheel(GOODS, 1);
        s.act("escape", () -> key(GLFW.GLFW_KEY_ESCAPE));
        s.pause(3);
        see("a question", () -> MC.screen instanceof StallScreen && Mods.get(MC.screen, "dialog") != null, true);
        s.act("escape", () -> key(GLFW.GLFW_KEY_ESCAPE));
        see("still open", () -> MC.screen instanceof StallScreen && Mods.get(MC.screen, "dialog") == null, true);
        s.act("escape", () -> key(GLFW.GLFW_KEY_ESCAPE));
        s.pause(3);
        s.step("save and close", () -> ((AbstractWidget) ((List<?>) Mods.call(Mods.get(MC.screen, "dialog"), "buttons")).getFirst()).onClick(0, 0), () -> MC.screen == null);
        s.pause(5);
        s.act("saved", () -> s.check("closing has saved: " + text(), text().contains("sells 4 iron_ingot")));
        noGhosts("leaving");
        // Everything changes while the window is open.
        open();
        turnWheel(GOODS, 1);
        onServer("somebody turns it", player -> Stalls.turn(stall(player), Direction.EAST));
        s.step("the window closes", () -> {}, () -> MC.screen == null);
        noGhosts("turned by somebody else");
    }

    // ---------------------------------------------------------------- setting up

    private static void settingUp() {
        place(1, null);
        open();
        press(LIGHT);
        see("light on an empty stall", () -> server(player -> stall(player).look().data().light()), StallData.Light.ON);
        press(TURN);
        see("turned, and the window is still open", () -> MC.screen instanceof StallScreen && server(player -> stall(player).facing()) == Direction.EAST, true);
        press(TURN);
        press(TURN);
        press(TURN);
        press(SELL_MYSELF);
        press(SET_UP);
        clickAt(() -> new int[] {50, 39}, 0);
        s.act("write", () -> type("Alex's Waren and much more than fits"));
        s.act("cut like on a sign", () -> { String line = String.valueOf(Mods.call(Mods.call(Mods.get(MC.screen, "setup"), "line", 0), "text")); s.check("as wide as a sign: " + line, line.startsWith("Alex's Waren") && MC.font.width(line) <= 90 && MC.font.width(line) > 80); });
        clickAt(() -> new int[] {144, 98}, 0); // bold
        s.act("bold is wider", () -> { var line = (com.drehverschluss.tradescope.stall.StallText.Line) Mods.call(Mods.get(MC.screen, "setup"), "line", 0); s.check("bold: " + line, line.bold() && MC.font.width(line.component()) <= 90); });
        clickAt(() -> new int[] {134 + 2 * 14 + 5, 32 + 14 + 5}, 0); // yellow
        s.act("two lines further", () -> { key(GLFW.GLFW_KEY_ENTER); key(GLFW.GLFW_KEY_ENTER); }); // the first line is still being written
        s.act("write", () -> type("eQ1"));
        see("letters are only letters", () -> MC.screen instanceof StallScreen, true);
        s.act("not saved", () -> s.check("before saving", server(player -> stall(player).look().data().text().isEmpty())));
        press(SAVE_TEXT);
        s.act("saved", () -> { var text = server(player -> stall(player).look().data().text()); s.check("saved text: " + text, text.line(0).bold() && text.line(0).color() == net.minecraft.world.item.DyeColor.YELLOW && text.line(1).text().isEmpty() && text.line(2).text().equals("eQ1")); });
        s.step("everybody sees it", () -> {}, () -> MC.level.getBlockEntity(main) instanceof StallEntity now && now.look().data().text().line(2).text().equals("eQ1"));
        clickAt(() -> new int[] {238, 93}, 0); // text back
        press(SAVE_TEXT);
        s.act("empty again", () -> s.check("the usual text again", server(player -> stall(player).look().data().text().isEmpty())));
        // Who may click levers and cranks: only at a stall that has some
        Supplier<Object> button = () -> ((AbstractWidget) Mods.get(Mods.get(MC.screen, "setup"), "use")).visible;
        see("nothing to set at a market stall", button, false);
        if (Mods.loaded("create")) partsToClick(button);
        press(TAKE_DOWN);
        s.step("yes", () -> ((AbstractWidget) ((List<?>) Mods.call(Mods.get(MC.screen, "dialog"), "buttons")).getFirst()).onClick(0, 0), () -> MC.screen == null);
        s.act("taken down", () -> s.check("one stall in the inventory", server(player -> stall(player) == null && player.getInventory().countItem(Stalls.item) == 1)));
        noGhosts("taking down");
    }

    /** Only with the skin of Create: the skins for tests are not there in tests with a window. */
    private static void partsToClick(Supplier<Object> button) {
        for (String name : new String[] {"create", null}) {
            onServer("another skin", player -> {
                if (name != null) com.drehverschluss.tradescope.skin.SkinUnlocks.unlock(player.server, player.getUUID(), SkinTests.own(name), com.drehverschluss.tradescope.skin.Unlock.Way.COMMAND);
                stall(player).setData(stall(player).look().data().withSkin(java.util.Optional.ofNullable(name).map(SkinTests::own)));
            });
            s.step("the window again", () -> MC.player.closeContainer(), () -> MC.screen == null); // it does not hear of what is changed past it
            s.pause(20);
            open();
            press(SET_UP);
            see("something to set: " + name, button, name != null);
            for (StallData.Use use : name == null ? new StallData.Use[0] : new StallData.Use[] {StallData.Use.OWNER, StallData.Use.EVERYBODY}) {
                press(() -> new int[] {150, 118});
                see("who may click", () -> server(player -> stall(player).look().data().use()), use);
            }
        }
    }

    // ---------------------------------------------------------------- how it looks

    private static String shownSkin() {
        return MC.level.getBlockEntity(stallHere()) instanceof StallEntity stall ? stall.look().data().visible().form().getPath() : "none";
    }

    private static BlockPos stallHere() {
        for (BlockPos pos : BlockPos.betweenClosed(main.offset(-3, -1, -3), main.offset(3, 1, 3))) if (MC.level.getBlockEntity(pos) instanceof StallEntity) return pos.immutable();
        return main;
    }

    /** Main parts the client knows around the stall, and how many of them the chunks are built with. */
    private static String known() {
        int parts = 0;
        for (BlockPos pos : BlockPos.betweenClosed(main.offset(-5, -1, -5), main.offset(5, 6, 5))) if (MC.level.getBlockEntity(pos) instanceof StallEntity) parts++;
        return parts + " " + com.drehverschluss.tradescope.client.stall.StallLooks.size();
    }

    private static final List<List<String>> NAMES = List.of(
        List.of("Market", "Dragon Hoard", "Golden Hoard", "Nether", "End", "Wither", "Frozen Palace", "Create"), List.of("Markt", "Drachenhort", "Goldschatz", "Nether", "Ende", "Wither", "Verlassene Mine", "Create"),
        List.of("Eis", "Drachenhort", "Eis", "Markt", "Ende", "Goldschatz", "Ende", "Eis"), List.of("Tiefseeschatzkammer", "The Very Old Frozen Palace", "Donaudampfschiff Kapit\u00e4nskaj\u00fcte", "i", "Ein Stand", "WWWWWWWW WWWWWWWW", "Ice", "Ice and Fire", "Fire", "Mine"));

    /** Below the small stalls: no name touches another one, and only what fits nowhere is cut. */
    private static void skinNames() {
        place(3, null);
        onServer("a keeper", player -> stall(player).setData(stall(player).look().data().withKeeper(StallData.Keeper.OWNER)));
        s.step("the client sees the keeper", () -> {}, () -> MC.level.getBlockEntity(main) instanceof StallEntity now && now.look().data().keeper() == StallData.Keeper.OWNER);
        s.pause(20);
        open();
        s.act("the page", () -> Mods.call(MC.screen, "showSkins"));
        for (boolean small : new boolean[] {false, true}) for (boolean hotbar : new boolean[] {true, false}) {
            ClientTests.showHotbar(hotbar);
            s.act("the page", () -> Mods.call(MC.screen, "showSkins"));
            s.act("size", () -> org.lwjgl.glfw.GLFW.glfwSetWindowSize(MC.getWindow().getWindow(), small ? 640 : 940, 480));
            s.pause(20);
            for (String style : List.of("vanilla", "ashen", "hudscope")) {
                ClientTests.style(style);
                for (int set = 0; set < NAMES.size(); set++) {
                    List<String> names = NAMES.get(set);
                    String what = (small ? "320 x 240, " : "") + (hotbar ? "" : "no hotbar, ") + style + ", names " + set;
                    s.act("names", () -> {
                        List<com.drehverschluss.tradescope.skin.Skin> all = new java.util.ArrayList<>();
                        for (int i = 0; i < names.size(); i++) all.add(new com.drehverschluss.tradescope.skin.Skin(i == 0 ? StallData.MARKET : SkinTests.own("name_" + i), net.minecraft.network.chat.Component.literal(names.get(i)), net.minecraft.network.chat.Component.empty(), net.minecraft.network.chat.Component.empty(), i, false, true));
                        com.drehverschluss.tradescope.client.ClientSkins.receive(new com.drehverschluss.tradescope.network.stall.SkinList(all, java.util.Set.of()));
                    });
                    s.act(what, () -> placed(what, names));
                    ClientTests.at(() -> new int[] {names.size() > 8 ? 30 : 150, 100 + (names.size() > 8 ? 0 : 110)});
                    ClientTests.shot("names_" + (small ? "small_" : "") + (hotbar ? "" : "low_") + style + "_" + set);
                }
                ClientTests.at(() -> new int[] {30, 90});
                see(style + ": the whole name at the mouse", () -> ((net.minecraft.network.chat.Component) ((List<?>) Mods.call(Mods.get(MC.screen, "skin"), "hint", 30, 90)).getFirst()).getString(), "Tiefseeschatzkammer");
            }
        }
        ClientTests.style("vanilla");
        ClientTests.showHotbar(true);
        s.act("size", () -> org.lwjgl.glfw.GLFW.glfwSetWindowSize(MC.getWindow().getWindow(), 940, 480));
        onServer("the real ones", com.drehverschluss.tradescope.skin.SkinUnlocks::joined);
        s.act("close", () -> MC.player.closeContainer());
    }

    /** Measured with the real font, as the page does it. */
    private static void placed(String what, List<String> names) {
        java.util.function.ToIntFunction<String> measure = MC.font::width;
        List<String> cut = new java.util.ArrayList<>();
        for (int first = 0; first < names.size(); first += 4) {
            List<String> row = names.subList(first, Math.min(first + 4, names.size()));
            int[] ends = {0, 0};
            List<?> all = (List<?>) Mods.call(Mods.type("com.drehverschluss.tradescope.client.screen.SkinNames"), "row", row, 11, 44, 10, 194, measure);
            for (int i = 0; i < row.size(); i++) {
                List<?> lines = (List<?>) Mods.get(all.get(i), "lines");
                StringBuilder text = new StringBuilder();
                for (int line = 0; line < lines.size(); line++) {
                    int x = (int) Mods.get(lines.get(line), "x"), width = (int) Mods.get(lines.get(line), "width");
                    text.append(line == 0 ? "" : " ").append(Mods.get(lines.get(line), "text"));
                    if (x < 10 || x + width > 194 || x < ends[line] + 1) s.check(what + ": \"" + row.get(i) + "\" touches something at " + x, false);
                    ends[line] = x + width;
                }
                if (lines.size() > 2) s.check(what + ": more than two lines", false);
                boolean shortened = (boolean) Mods.get(all.get(i), "cut");
                if (shortened) cut.add(row.get(i));
                if (!shortened && !text.toString().equals(row.get(i))) s.check(what + ": \"" + row.get(i) + "\" became \"" + text + "\"", false);
            }
        }
        // Only a single word that is wider than its place, between two others that leave no room for it
        s.check(what + ": cut are " + cut, names.size() > 8 || names.contains("Verlassene Mine") && cut.stream().allMatch(name -> java.util.Arrays.stream(name.split(" ")).anyMatch(word -> MC.font.width(word) > 44)) || cut.isEmpty());
    }

    /** With the mouse: a skin that is locked stays locked, one that is not is there at once, and nothing else changes. */
    private static void skins() {
        Supplier<int[]> skin = () -> new int[] {238, 75}, end = () -> new int[] {121, 64}, wither = () -> new int[] {165, 64}, take = () -> new int[] {238, 176}, back = () -> new int[] {238, 194}, levelTwo = () -> new int[] {131, 190};
        place(3, null);
        onServer("skins", player -> {
            for (String one : new String[] {"end", "nether", "wither"}) com.drehverschluss.tradescope.skin.SkinUnlocks.lock(player.server, player.getUUID(), SkinTests.own(one));
            com.drehverschluss.tradescope.skin.SkinUnlocks.unlock(player.server, player.getUUID(), SkinTests.own("end"), com.drehverschluss.tradescope.skin.Unlock.Way.COMMAND);
            stall(player).setData(stall(player).look().data().withKeeper(StallData.Keeper.OWNER));
            goods(player);
        });
        // Trading only works at the keeper: with many frames per second twenty of them are over before the client knows about him.
        s.step("the client sees the keeper", () -> {}, () -> MC.level.getBlockEntity(main) instanceof StallEntity now && now.look().data().keeper() == StallData.Keeper.OWNER);
        s.pause(20);
        open();
        String[] before = new String[1];
        s.act("count", () -> before[0] = everything());
        press(SET_UP);
        press(skin);
        see("the page of the skins", () -> Mods.get(MC.screen, "page") == Mods.get(MC.screen, "skin"), true);
        press(take);
        see("the market stall is in use already", StallClientTests::shownSkin, "market");
        press(wither);
        press(take);
        s.pause(20);
        see("a locked skin", StallClientTests::shownSkin, "market");
        press(end);
        Supplier<Object> turned = () -> net.minecraft.Util.getMillis() - (long) Mods.get(Mods.get(MC.screen, "skin"), "turning") > 1000;
        s.step("the large picture turns", () -> {}, () -> (boolean) turned.get());
        press(levelTwo);
        see("another level turns on", turned, true);
        press(end);
        see("the same skin turns on", turned, true);
        press(wither);
        see("another skin starts from the front", turned, false);
        press(end);
        see("the pictures only", () -> server(player -> stall(player).look().data().tier()), 3);
        press(take);
        s.step("taken, and everybody sees it", () -> {}, () -> shownSkin().equals("end"));
        see("its level", () -> server(player -> stall(player).look().data().tier()), 3);
        press(back);
        see("back on the page before", () -> Mods.get(MC.screen, "page") == Mods.get(MC.screen, "setup"), true);
        for (int i = 0; i < 4; i++) {
            press(TURN);
            see("one stall for the client after turning " + (i + 1) + " times", StallClientTests::known, "1 1");
        }
        see("still the same skin", StallClientTests::shownSkin, "end");
        s.act("goods", () -> s.same("everything in the stall and the inventory", everything(), before[0]));
        // Somebody else reads what the owner has done
        place(3, "Alex");
        onServer("the skin of Alex", player -> {
            com.drehverschluss.tradescope.skin.SkinUnlocks.unlock(player.server, stall(player).owner(), SkinTests.own("end"), com.drehverschluss.tradescope.skin.Unlock.Way.ADVANCEMENT);
            stall(player).setData(stall(player).look().data().withSkin(java.util.Optional.of(SkinTests.own("end"))));
            goods(player);
        });
        open();
        see("the hint at the name", () -> ((List<?>) Mods.call(MC.screen, "fieldHint", 20, 11, 0, 0)).stream().map(line -> ((net.minecraft.network.chat.Component) line).getString()).toList().toString(), "[Alex's Shop, Skin: End (Dragon defeated)]");
        noGhosts("skins");
        // The market stall made of other things. What the file does not name, and what is not there, stays
        String[] counters = {"diamond_block", "gold_block", "diamond_block", "diamond_block", "emerald_block"};
        for (int tier = 1; tier <= StallData.TIERS; tier++) {
            StallData market = StallData.NEW.withTier(tier), data = StallData.NEW.withForm(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(TestMod.ID, "for_everybody")).withTier(tier);
            see("materials on level " + tier, () -> materials(data).stream().filter(one -> one.endsWith("_block") && !one.contains("hay")).toList().toString(), "[" + counters[tier - 1] + "]");
            see("the rest on level " + tier, () -> materials(data).containsAll(materials(market).stream().filter(one -> !one.endsWith("_planks")).toList()), true);
            see("lanterns on level " + tier, () -> lanterns(data).equals(lanterns(market).replace("lantern", "soul_lantern")), true);
        }
        for (StallData.Light light : StallData.Light.values()) see("lamps of a skin with light " + light, () -> materials(StallData.NEW.withForm(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(TestMod.ID, "lamps")).withTier(5).withLight(light)).stream().filter(one -> one.startsWith("redstone_lamp")).toList().toString(),
            light == StallData.Light.OFF ? "[redstone_lamp]" : "[redstone_lamp_on]");
        see("a picture that only the list of a skin brings", () -> sprite("tradescope_tests:shop/bat"), "tradescope_tests:shop/bat");
        see("the star of the game, whatever the resource packs say", () -> pictures(StallData.NEW.withForm(SkinTests.own("wither")).withTier(5)).stream().filter(name -> name.contains("nether_star")).toList().toString(), "[tradescope:shop/item/nether_star]");
        see("what moves at the dragon", () -> com.drehverschluss.tradescope.client.stall.StallGeometry.of(StallData.NEW.withForm(SkinTests.own("end")).withTier(5)).moving().motion.animations().keySet().toString(), "[idle, sometimes]");
        see("nothing moves at a market stall", () -> String.valueOf(com.drehverschluss.tradescope.client.stall.StallGeometry.of(StallData.NEW.withTier(5)).moving()), "null");
        // Every face is there while it stands still, for the item and the preview: two bones and two skins a wing, three cubes a crystal
        see("faces of the dragon standing still", () -> java.util.stream.IntStream.range(0, com.drehverschluss.tradescope.stall.StallSpace.PARTS).map(part -> {
            StallData dragon = StallData.NEW.withForm(SkinTests.own("end")).withTier(5);
            return com.drehverschluss.tradescope.client.stall.StallGeometry.of(dragon).still(dragon, Direction.NORTH, part).size();
        }).sum(), 2 * (2 * 6 + 2 * 2) + 2 * 3 * 6);
    }

    private static String sprite(String id) {
        return MC.getTextureAtlas(net.minecraft.world.inventory.InventoryMenu.BLOCK_ATLAS).apply(net.minecraft.resources.ResourceLocation.parse(id)).contents().name().toString();
    }

    /** All pictures on a stall, also on what moves. */
    private static java.util.Set<String> pictures(StallData data) {
        java.util.Set<String> pictures = new java.util.TreeSet<>();
        var geometry = com.drehverschluss.tradescope.client.stall.StallGeometry.of(data);
        for (int part = 0; part < com.drehverschluss.tradescope.stall.StallSpace.PARTS; part++) {
            for (var quad : geometry.part(new com.drehverschluss.tradescope.stall.StallEntity.Look(data, false), Direction.NORTH, part).quads()) pictures.add(quad.getSprite().contents().name().toString());
            for (var quad : geometry.still(data, Direction.NORTH, part)) pictures.add(quad.getSprite().contents().name().toString());
        }
        return pictures;
    }

    /** Only their names, without the folders. */
    private static java.util.Set<String> materials(StallData data) {
        return new java.util.TreeSet<>(pictures(data).stream().map(name -> name.replaceAll(".*/", "")).toList());
    }

    private static String lanterns(StallData data) {
        return com.drehverschluss.tradescope.client.stall.StallMaterials.lamps(data, com.drehverschluss.tradescope.stall.StallForm.tier(MC.level.registryAccess(), data).lamps()).stream()
            .filter(lamp -> lamp.block().hasProperty(net.minecraft.world.level.block.state.properties.BlockStateProperties.HANGING)).map(lamp -> net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(lamp.block().getBlock()).getPath()).distinct().toList().toString();
    }

    // ---------------------------------------------------------------- a customer

    static void goods(ServerPlayer player) {
        StallShop shop = stall(player).shop();
        ItemStack sword = new ItemStack(Items.DIAMOND_SWORD);
        Mods.call(shop, "add", false, new ItemStack(Items.IRON_INGOT), 3, List.of(new ItemStack(Items.GOLD_INGOT, 2)), List.of(new ItemStack(Items.IRON_INGOT, 48)));
        Mods.call(shop, "add", false, sword, 1, List.of(new ItemStack(Items.EMERALD, 24)), List.of(sword.copy()));
        Mods.call(shop, "add", false, new ItemStack(Items.BREAD), 6, List.of(new ItemStack(Items.EMERALD, 1)), List.of(new ItemStack(Items.BREAD, 48)));
        Mods.call(shop, "add", true, new ItemStack(Items.WHEAT), 20, List.of(new ItemStack(Items.EMERALD, 1)), List.of(new ItemStack(Items.EMERALD, 5)));
        Mods.call(shop, "add", true, new ItemStack(Items.DIAMOND), 1, List.of(new ItemStack(Items.EMERALD, 8), new ItemStack(Items.GOLD_INGOT, 1)), List.of(new ItemStack(Items.EMERALD, 40), new ItemStack(Items.GOLD_INGOT, 3)));
    }

    private static void customer() {
        place(3, "Alex");
        onServer("goods", player -> { goods(player); set(player, 9, Items.GOLD_INGOT, 9, 10, Items.WHEAT, 34, 11, Items.EMERALD, 12, 12, Items.DIAMOND, 2); });
        open();
        see("the trade window", () -> MC.screen instanceof TradeScreen, true);
        see("whose stall it is", () -> MC.screen.getTitle().getString(), "Alex's Shop");
        clickAt(() -> offer(0), 0);
        clickAt(() -> offer(2), 0);
        ClientTests.step(10);
        ClientTests.step(12);
        press(TRADE);
        s.step("answer", () -> {}, ClientTests::ready);
        see("everything in one trade", () -> server(player -> count(player, Items.IRON_INGOT) + " iron, " + count(player, Items.BREAD) + " bread, " + count(player, Items.GOLD_INGOT) + " gold, " + count(player, Items.EMERALD) + " emeralds, " + count(player, Items.WHEAT) + " wheat, " + count(player, Items.DIAMOND) + " diamonds"),
            "3 iron, 6 bread, 8 gold, 20 emeralds, 14 wheat, 1 diamonds");
        noGhosts("a trade");
        // The owner changes the price while something lies on the table: only this row leaves it.
        clickAt(() -> offer(0), 0);
        clickAt(() -> offer(2), 0);
        onServer("another price", player -> { StallShop shop = stall(player).shop(); Mods.call(shop, "change", shop.rows().getFirst(), new ItemStack(Items.IRON_INGOT), 3, List.of(new ItemStack(Items.GOLD_INGOT, 5))); });
        s.pause(20);
        see("the bread is still on the table", () -> ((com.drehverschluss.tradescope.client.TradeTable) Mods.get(MC.screen, "table")).lines().size(), 1);
        onServer("gone", player -> player.serverLevel().setBlock(main, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 3));
        s.step("the window closes", () -> {}, () -> MC.screen == null);
        noGhosts("the stall is gone");
    }

    private static int count(ServerPlayer player, Item item) {
        return player.getInventory().countItem(item);
    }

    /** Not more of a stack than there is of it: whole bundles only. */
    private static void halves() {
        place(3, "Alex");
        onServer("goods", player -> { goods(player); set(player, 9, Items.WHEAT, 64, 10, Items.WHEAT, 64, 11, Items.DIAMOND, 5); });
        open();
        for (int i = 0; i < 3; i++) ClientTests.step(11);
        see("three of five diamonds", () -> given(Items.DIAMOND), 3L);
        ClientTests.step(9);
        see("one bundle of 64 wheat", () -> given(Items.WHEAT), 20L);
    }

    private static long given(Item item) {
        return ((com.drehverschluss.tradescope.client.TradeTable) Mods.get(MC.screen, "table")).given().stream().filter(entry -> entry.stack().is(item)).mapToLong(entry -> entry.count()).sum();
    }

    // ---------------------------------------------------------------- levels, limits

    /** Somebody else has traded, or the customer has: both windows stay open, and nothing on the table is lost. */
    private static void levelUp() {
        place(1, null);
        sellMyself();
        s.act("two places, eight more to come", () -> s.same("lines of the list", ((List<?>) Mods.get(sellPage(), "rows")).size(), 2 + 8));
        onServer("somebody has traded", player -> { Mods.call(stall(player), "setProgress", new com.drehverschluss.tradescope.stall.StallProgress(1, 8)); Bot kim = new Bot(player.serverLevel(), "Kim", player.position()); Mods.call(stall(player), "traded", kim.player()); kim.disconnect(); });
        s.step("the new places", () -> {}, () -> MC.screen instanceof StallScreen && (int) Mods.call(sellPage(), "places") == 4);
        see("the first empty place is free now", () -> ((List<?>) Mods.get(sellPage(), "rows")).size(), 2 + 6);
        s.step("it looks like level 2", () -> {}, () -> MC.level.getBlockEntity(main) instanceof StallEntity now && now.look().data().tier() == 2);
        noGhosts("level up as the owner");

        place(1, "Alex");
        onServer("goods", player -> {
            StallShop shop = stall(player).shop();
            Mods.call(shop, "add", false, new ItemStack(Items.BREAD), 6, List.of(new ItemStack(Items.EMERALD, 1)), List.of(new ItemStack(Items.BREAD, 48)));
            Mods.call(stall(player), "setProgress", new com.drehverschluss.tradescope.stall.StallProgress(1, 8));
            set(player, 11, Items.EMERALD, 12);
        });
        open();
        clickAt(() -> offer(0), 0);
        clickAt(() -> offer(0), 0);
        onServer("somebody else trades", player -> { Bot kim = new Bot(player.serverLevel(), "Kim", player.position()); Mods.call(stall(player), "traded", kim.player()); kim.disconnect(); });
        s.step("level 2", () -> {}, () -> MC.level.getBlockEntity(main) instanceof StallEntity now && now.look().data().tier() == 2);
        s.pause(10);
        see("the bread is still on the table", () -> MC.screen instanceof TradeScreen ? ((com.drehverschluss.tradescope.client.TradeTable) Mods.get(MC.screen, "table")).lines().getFirst().pieces() : 0, 12);
        press(TRADE);
        s.step("answer", () -> {}, ClientTests::ready);
        see("and can be bought", () -> server(player -> count(player, Items.BREAD)), 12);
        noGhosts("level up as a customer");
    }

    private static void limit() {
        s.act("only one", () -> com.drehverschluss.tradescope.config.ServerConfig.STALL_MOST.set(0));
        place(2, null);
        open();
        see("grey button", () -> active(Mods.get(MC.screen, "empty"), "sell"), false);
        press(SELL_MYSELF);
        see("nobody sells", () -> server(player -> stall(player).seller() == null), true);
        s.act("the usual number", () -> com.drehverschluss.tradescope.config.ServerConfig.STALL_MOST.set(3));
    }

    // ---------------------------------------------------------------- other mods

    /** Sorting, emptying and other keys of inventory mods in both windows. Only what they really do to the own inventory may change. */
    private static void mods() {
        for (boolean own : new boolean[] {true, false}) {
            place(5, own ? null : "Alex");
            if (own) sellMyself();
            onServer("goods", player -> { goods(player); set(player, 0, Items.IRON_INGOT, 5, 9, Items.WHEAT, 14, 12, Items.EMERALD, 12, 20, Items.WHEAT, 20, 24, Items.EMERALD, 7, 30, Items.GOLD_INGOT, 9, 33, Items.STONE, 40); });
            if (!own) open();
            s.pause(10);
            if (!own) {
                clickAt(() -> offer(2), 0);
                ClientTests.offerAll(9);
            }
            String[] before = new String[1];
            s.act("count", () -> before[0] = everything());
            for (int round = 0; round < 3; round++) for (int[] place : new int[][] {{119, 135}, {137, 153}, {17, 43}, {17, 130}, {122, 43}, {174, 43}, {221, 43}, {229, 80}, {150, 119}, {-20, 60}, {300, 60}}) {
                s.act("mouse", () -> { move(place[0], place[1]); click(2); wheel(1); wheel(-1); });
                s.pause(1);
                s.act("keys", () -> { for (int key : new int[] {GLFW.GLFW_KEY_R, GLFW.GLFW_KEY_O, GLFW.GLFW_KEY_B, GLFW.GLFW_KEY_X, GLFW.GLFW_KEY_C, GLFW.GLFW_KEY_V}) if (MC.screen instanceof StallScreen || MC.screen instanceof TradeScreen) key(key); });
                s.pause(1);
                s.act("back", () -> { if (MC.screen != null && !(MC.screen instanceof StallScreen) && !(MC.screen instanceof TradeScreen)) MC.screen.onClose(); });
                s.pause(1);
            }
            s.step("answers", () -> {}, () -> !(MC.screen instanceof StallScreen) || idle());
            s.pause(20);
            s.act("the same", () -> s.same("everything with inventory mods, " + (own ? "own stall" : "customer"), everything(), before[0]));
            // The back button of the mouse closes the window with Quark.
            s.act("back button", () -> { move(119, 135); click(3); click(4); });
            s.pause(10);
            s.act("the same", () -> s.same("everything after the back button, " + (own ? "own stall" : "customer"), everything(), before[0]));
            s.step("closed", () -> { if (MC.screen != null) MC.player.closeContainer(); }, () -> MC.screen == null);
            s.pause(5);
            open();
            // Trash Slot and others that delete something: never out of the stall.
            String[] shop = new String[1];
            s.act("the stall", () -> shop[0] = text());
            for (int[] place : new int[][] {{17, 43}, {17, 61}, {122, 43}, {221, 43}, {209, 41}}) {
                s.act("delete", () -> { move(place[0], place[1]); key(GLFW.GLFW_KEY_DELETE); hold(SHIFT); key(GLFW.GLFW_KEY_DELETE); hold(); });
                s.pause(2);
            }
            s.pause(10);
            s.act("the stall is as before", () -> s.same("goods after the delete key", text(), shop[0]));
            if (!own) {
                clickAt(() -> offer(2), 0);
                press(TRADE);
                s.step("answer", () -> {}, ClientTests::ready);
                s.act("bread", () -> s.check("a trade works after sorting", server(player -> count(player, Items.BREAD)) >= 6));
            }
            noGhosts("inventory mods, " + (own ? "own stall" : "customer"));
        }
    }

    // ---------------------------------------------------------------- every click

    /** Every button with every key on many places: the sum of inventory and stall stays the same, and nothing falls to the ground. */
    private static void everyClick() {
        for (boolean shown : new boolean[] {true, false}) {
            showHotbar(shown);
            place(5, null);
            sellMyself();
            onServer("goods", player -> { goods(player); set(player, 0, Items.IRON_INGOT, 5, 9, Items.GOLD_INGOT, 9, 10, Items.WHEAT, 34, 11, Items.EMERALD, 12, 12, Items.DIAMOND, 2, 13, Items.IRON_INGOT, 30, 14, Items.BREAD, 60); });
            s.pause(10);
            String[] before = new String[1];
            s.act("count", () -> before[0] = everywhere());
            for (int[] keys : new int[][] {{}, {SHIFT}, {GLFW.GLFW_KEY_LEFT_CONTROL}, {GLFW.GLFW_KEY_LEFT_ALT}}) for (int button : new int[] {0, 1, 2, 3}) for (int from : new int[] {0, 9, 13, 14, 20}) {
                for (int[] place : new int[][] {{17, 43}, {17, 61}, {60, 61}, {17, 130}, {122, 43}, {174, 43}, {192, 43}, {157, 80}, {157, 99}, {221, 43}, {239, 62}, {-9, 60}, {-30, 60}, {150, 119}, {128, 135}, {128, 193}}) {
                    s.act("click", () -> {
                        if (!(MC.screen instanceof StallScreen) || !idle()) return;
                        if (Mods.get(MC.screen, "dialog") != null) key(GLFW.GLFW_KEY_ESCAPE);
                        hold(keys);
                        int[] slot = slot(from);
                        move(slot[0], slot[1]);
                        click(button);
                        move(place[0], place[1]);
                        click(button);
                        button(button, true);
                        move(slot[0], slot[1]);
                        button(button, false);
                        hold();
                    });
                    s.pause(1);
                }
            }
            s.step("answer", () -> {}, StallClientTests::idle);
            s.pause(5);
            s.act("the same as before", () -> s.same("everything after many clicks, hotbar " + shown, everywhere(), before[0]));
            s.act("on an item", () -> { int[] at = slot(13); move(at[0], at[1]); });
            s.pause(2);
            s.act("keys", () -> { for (int key : new int[] {GLFW.GLFW_KEY_Q, GLFW.GLFW_KEY_F, GLFW.GLFW_KEY_1, GLFW.GLFW_KEY_9, GLFW.GLFW_KEY_DELETE, GLFW.GLFW_KEY_TAB, GLFW.GLFW_KEY_ENTER}) key(key); });
            s.pause(5);
            s.act("the same as before", () -> s.same("everything after some keys", everywhere(), before[0]));
            noGhosts("many clicks");
            onServer("clean", player -> player.serverLevel().getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, player.getBoundingBox().inflate(20)).forEach(net.minecraft.world.entity.Entity::discard));
        }
        showHotbar(true);
    }

    /** The same if something may have been thrown away: it only has to be somewhere. */
    static String everywhere() {
        return everything(true);
    }

    /** Inventory, stall and ground, each item with its number. */
    static String everything() {
        return everything(false);
    }

    private static String everything(boolean thrown) {
        return server(player -> {
            Map<String, Integer> count = new java.util.TreeMap<>();
            for (ItemStack stack : player.getInventory().items) add(count, stack);
            for (StallShop.Row row : stall(player).shop().rows()) row.held().forEach(stack -> add(count, stack));
            stall(player).shop().earnings().forEach(stack -> add(count, stack));
            add(count, player.containerMenu.getCarried());
            player.serverLevel().getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, player.getBoundingBox().inflate(20)).forEach(entity -> { if (thrown) add(count, entity.getItem()); else count.merge("on the ground: " + entity.getItem(), 1, Integer::sum); });
            for (int i = 36; i < 41; i++) add(count, player.getInventory().getItem(i));
            return count.toString();
        });
    }

    private static void add(Map<String, Integer> count, ItemStack stack) {
        if (!stack.isEmpty()) count.merge(stack.getItem().toString(), stack.getCount(), Integer::sum);
    }
}

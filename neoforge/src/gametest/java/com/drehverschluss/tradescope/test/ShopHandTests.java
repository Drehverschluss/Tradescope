package com.drehverschluss.tradescope.test;

import static com.drehverschluss.tradescope.test.Market.done;
import static com.drehverschluss.tradescope.test.Market.refused;
import static com.drehverschluss.tradescope.test.Scene.check;
import static com.drehverschluss.tradescope.test.Scene.same;

import com.drehverschluss.tradescope.coin.Coins;
import com.drehverschluss.tradescope.network.PurseRequest;
import com.drehverschluss.tradescope.network.stall.StallRequest;
import com.drehverschluss.tradescope.network.stall.StallRequest.Action;
import com.drehverschluss.tradescope.stall.OwnStallMenu;
import com.drehverschluss.tradescope.stall.StallShop.Row;
import com.drehverschluss.tradescope.stall.Stalls;
import com.drehverschluss.tradescope.trade.TradeReason;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** K10: the own shop with an item at the mouse. What lies there is real, and only the server knows what it is: nothing gets more or less, whatever happens in between and whatever a client claims. */
final class ShopHandTests {
    private static final int MOUSE = StallRequest.MOUSE;

    private ShopHandTests() {}

    static void register() {
        add("k10_put_down_and_take_up", 3, ShopHandTests::putAndTake);
        add("k10_earnings_like_in_a_chest", 3, ShopHandTests::earnings);
        add("k10_shift_and_a_click", 1, ShopHandTests::send);
        add("k10_forged_claims_about_the_mouse", 3, ShopHandTests::forged);
        add("k10_all_in_one_tick", 3, ShopHandTests::inOneTick);
        add("k10_somebody_buys_meanwhile", 3, ShopHandTests::customer);
        add("k10_boxes_bundles_and_mystery_goods", 5, ShopHandTests::special);
        endings().forEach((name, event) -> add("k10_put_back_when_" + name, 3, market -> putBack(market, name, event)));
        add("k10_dying_with_goods_at_the_mouse", 3, ShopHandTests::dying);
        TestList.add("k10_coins_go_into_the_purse", scene -> { CoinTests.on(scene.level.getServer()); try { with(scene, 3, ShopHandTests::coins); } finally { CoinTests.off(scene.level.getServer()); } });
    }

    private static void add(String name, int tier, Consumer<Market> test) {
        TestList.add(name, scene -> with(scene, tier, test));
    }

    private static void with(Scene scene, int tier, Consumer<Market> test) {
        Market market = new Market(scene, tier);
        try {
            market.owner.player().getInventory().clearContent();
            test.accept(market);
        } finally {
            market.end();
        }
    }

    private static ItemStack of(Item item, int count) {
        return new ItemStack(item, count);
    }

    private static ItemStack held(Bot bot) {
        return bot.player().containerMenu.getCarried();
    }

    /** The number of a slot of the inventory in the menu of the owner. */
    private static int at(int slot) {
        return slot < 9 ? slot + 27 : slot - 9;
    }

    private static void click(Bot owner, int slot, int button) {
        owner.click(at(slot), button, ClickType.PICKUP);
    }

    static Component mouse(Bot owner, Action action, int row, int count) {
        return owner.stall(owner.containerId(), action, row, MOUSE, count, held(owner).copyWithCount(1));
    }

    static Component earned(Bot owner, Action action, ItemStack kind) {
        return owner.stall(owner.containerId(), action, 0, MOUSE, 1, kind.copyWithCount(1));
    }

    private static Component send(Bot owner, int row, int slot) {
        return owner.stall(Action.SEND, row, slot, owner.item(slot).getCount());
    }

    // ----------------------------------------------------------------

    private static void putAndTake(Market market) {
        Bot owner = market.owner;
        owner.set(9, of(Items.IRON_INGOT, 50)).set(10, of(Items.IRON_INGOT, 40)).set(11, of(Items.DIAMOND, 7));
        market.step("into the hand", () -> click(owner, 9, 0));
        market.step("one of them into a new row", () -> done(mouse(owner, Action.PUT, 0, 1), "one"));
        same(held(owner).getCount() + " " + market.row(0).count(), "49 1", "one has left the hand");
        int id = market.row(0).id();
        for (int i = 0; i < 3; i++) market.step("one more", () -> done(mouse(owner, Action.FILL, id, 1), "one more"));
        market.step("the rest", () -> done(mouse(owner, Action.FILL, id, 46), "the rest"));
        check(held(owner).isEmpty() && market.row(0).count() == 50, "all of it: " + held(owner) + ", " + market.row(0));
        market.step("more than there is room for", () -> { click(owner, 10, 0); done(mouse(owner, Action.FILL, id, 40), "up to a stack"); });
        same(held(owner).getCount() + " " + market.row(0).count(), "26 64", "the rest stays in the hand");
        market.step("full", () -> refused(mouse(owner, Action.FILL, id, 26), "answer.row_full", "full"));
        market.step("taking with a full hand", () -> done(owner.stall(Action.TAKE_UP, id, -1, 0), "nothing happens or as much as fits"));
        same(held(owner).getCount() + " " + market.row(0).count(), "64 26", "the same item: as much as fits");
        market.step("put down", () -> click(owner, 20, 0));
        market.step("half of it", () -> done(owner.stall(Action.TAKE_HALF, id, -1, 0), "half"));
        same(held(owner).getCount() + " " + market.row(0).count(), "13 13", "half");
        market.step("put down", () -> click(owner, 21, 0));
        market.step("another item in the hand", () -> { click(owner, 11, 0); done(owner.stall(Action.TAKE_UP, id, -1, 0), "nothing happens"); });
        same(held(owner) + " " + market.row(0).count(), "7 minecraft:diamond 13", "nothing has happened");
        market.step("other goods into a row that is not empty", () -> refused(mouse(owner, Action.PUT, id, 7), "answer.take_out_first", "diamonds"));
        market.step("diamonds as iron", () -> refused(mouse(owner, Action.FILL, id, 7), "answer.nothing_to_fill", "diamonds"));
        market.step("put down", () -> click(owner, 22, 0));
        done(owner.stallSave(id, market.row(0).mark(), ItemStack.EMPTY, 3, of(Items.GOLD_INGOT, 2)), "a price");
        market.step("all of it", () -> done(owner.stall(Action.TAKE_UP, id, -1, 0), "all"));
        same(held(owner).getCount() + " " + market.row(0).count() + " " + market.row(0).price(), "13 0 [2 minecraft:gold_ingot]", "the row and its price stay");
        market.step("an empty row", () -> done(owner.stall(Action.TAKE_HALF, id, -1, 0), "nothing happens"));
        market.step("back again", () -> done(mouse(owner, Action.FILL, id, 13), "back"));
        same(market.row(0).count() + " " + market.row(0).price(), "13 [2 minecraft:gold_ingot]", "for the same price");
        market.step("and out", () -> done(owner.stall(Action.TAKE_OUT, id, -1, 0), "out"));
        market.step("other goods never go for the old price", () -> { click(owner, 22, 0); done(mouse(owner, Action.PUT, id, 7), "diamonds"); });
        same(market.row(0).item() + " " + market.row(0).price(), "1 minecraft:diamond []", "without a price");
        market.step("a row that is gone", () -> refused(owner.stall(Action.TAKE_UP, 77, -1, 0), "answer.row_gone", "row 77"));
        // What it pays with
        owner.set(9, of(Items.EMERALD, 9));
        done(owner.stallSave(0, 0, of(Items.WHEAT, 1), 20, of(Items.EMERALD, 2)), "a wish");
        int wish = market.row(1).id();
        market.step("payment out of the hand", () -> { click(owner, 9, 0); done(mouse(owner, Action.FILL, wish, 4), "four"); });
        same(held(owner).getCount() + " " + market.row(1).count(), "5 4", "four of nine");
    }

    private static void earnings(Market market) {
        Bot owner = market.owner;
        ItemStack sword = InventoryTests.named("N0");
        Mods.call(market.shop(), "setEarnings", List.of(of(Items.GOLD_INGOT, 64), of(Items.EMERALD, 5), of(Items.GOLD_INGOT, 64), sword, of(Items.GOLD_INGOT, 10)));
        market.step("a stack of 138", () -> done(earned(owner, Action.TAKE_UP, of(Items.GOLD_INGOT, 1)), "gold"));
        same(held(owner) + " " + market.shop().earnings(), "64 minecraft:gold_ingot [64 minecraft:gold_ingot, 5 minecraft:emerald, 10 minecraft:gold_ingot, 1 minecraft:diamond_sword]", "never more than a stack");
        market.step("no room in the hand", () -> done(earned(owner, Action.TAKE_UP, of(Items.GOLD_INGOT, 1)), "nothing happens"));
        same(held(owner).getCount(), 64, "still one stack");
        market.step("something else", () -> done(earned(owner, Action.TAKE_UP, of(Items.EMERALD, 1)), "nothing happens"));
        same(held(owner).getCount(), 64, "still gold");
        market.step("put 60 down", () -> { click(owner, 9, 0); click(owner, 9, 1); click(owner, 10, 1); });
        market.step("put down", () -> click(owner, 11, 0));
        market.step("half of the emeralds", () -> done(earned(owner, Action.TAKE_HALF, of(Items.EMERALD, 1)), "half"));
        same(held(owner).getCount(), 3, "half of five like in a chest");
        market.step("the rest to them", () -> done(earned(owner, Action.TAKE_UP, of(Items.EMERALD, 1)), "the rest"));
        same(held(owner).getCount(), 5, "all of them");
        market.step("put down", () -> click(owner, 20, 0));
        market.step("only the gold", () -> done(earned(owner, Action.COLLECT, of(Items.GOLD_INGOT, 1)), "gold"));
        same(market.shop().earnings().toString(), "[1 minecraft:diamond_sword]", "the sword stays");
        market.step("a sword without this name", () -> done(earned(owner, Action.COLLECT, of(Items.DIAMOND_SWORD, 1)), "nothing happens"));
        same(market.shop().earnings().size(), 1, "another sword");
        for (int i = 0; i < 36; i++) if (owner.item(i).isEmpty()) owner.set(i, of(Items.DIRT, 64));
        market.step("no room", () -> refused(earned(owner, Action.COLLECT, sword), "answer.inventory_full", "full"));
        market.step("but in the hand", () -> done(earned(owner, Action.TAKE_UP, sword), "the sword"));
        check(ItemStack.matches(held(owner), sword) && market.shop().earnings().isEmpty(), "with its name: " + held(owner));
    }

    /** Level 1 has two places. */
    private static void send(Market market) {
        Bot owner = market.owner;
        owner.set(9, of(Items.IRON_INGOT, 40)).set(10, of(Items.IRON_INGOT, 40)).set(11, of(Items.IRON_INGOT, 5)).set(12, of(Items.EMERALD, 30)).set(2, of(Items.IRON_INGOT, 3)).set(13, of(Items.DIAMOND, 1));
        market.step("new goods", () -> done(send(owner, 0, 9), "new"));
        same(market.row(0).count(), 40, "all of the stack");
        int iron = market.row(0).id();
        market.step("fills up", () -> done(send(owner, 0, 10), "more"));
        same(market.row(0).count() + " " + owner.item(10).getCount() + " " + market.shop().rows().size(), "64 16 1", "the row that sells it, the rest stays");
        market.step("a wish", () -> done(owner.stallSave(0, 0, of(Items.WHEAT, 1), 20, of(Items.EMERALD, 2)), "wheat"));
        int wheat = market.row(1).id();
        market.step("full everywhere", () -> refused(send(owner, 0, 11), "answer.full_everywhere", "iron"));
        market.step("no place", () -> refused(send(owner, 0, 13), "answer.no_place", "a diamond"));
        market.step("payment for another row than the one in the middle", () -> refused(send(owner, iron, 12), "answer.no_place", "emeralds"));
        market.step("payment for the row in the middle", () -> done(send(owner, wheat, 12), "emeralds"));
        same(market.row(1).count() + " " + owner.item(12).getCount(), "30 0", "paid in");
        market.step("out", () -> done(owner.stall(Action.TAKE_OUT, iron, -1, 0), "out"));
        market.step("the empty row that sells it, also from the hotbar", () -> done(send(owner, wheat, 2), "three"));
        same(market.row(0).count() + " " + market.shop().rows().size(), "3 2", "its own row");
        market.step("nothing there", () -> refused(owner.stall(owner.containerId(), Action.SEND, 0, 2, 3, of(Items.IRON_INGOT, 1)), "answer.item_gone", "an empty slot"));
    }

    private static void forged(Market market) {
        Bot owner = market.owner;
        Row iron = market.sell(of(Items.IRON_INGOT, 20), 1, of(Items.GOLD_INGOT, 1));
        owner.set(9, of(Items.DIRT, 10)).set(10, of(Items.DIAMOND, 3));
        for (Action action : new Action[] {Action.PUT, Action.FILL, Action.SEND}) for (int row : new int[] {0, iron.id()})
            market.step("nothing at the mouse: " + action, () -> check(owner.stall(owner.containerId(), action, row, MOUSE, 64, of(Items.DIAMOND, 1)) != null, "accepted"));
        market.step("dirt into the hand", () -> click(owner, 9, 0));
        for (Action action : new Action[] {Action.PUT, Action.FILL, Action.SEND}) for (Item lie : new Item[] {Items.DIAMOND, Items.IRON_INGOT, Items.NETHER_STAR})
            market.step("dirt that is called " + lie, () -> refused(owner.stall(owner.containerId(), action, action == Action.PUT ? 0 : iron.id(), MOUSE, 5, of(lie, 1)), "answer.item_gone", "a lie"));
        for (int count : new int[] {0, -1, Integer.MIN_VALUE}) market.step("count " + count, () -> refused(mouse(owner, Action.PUT, 0, count), "answer.item_gone", "count " + count));
        for (int slot : new int[] {-2, 37, 40, 41, Integer.MAX_VALUE}) market.step("slot " + slot, () -> check(owner.stall(owner.containerId(), Action.PUT, 0, slot, 1, of(Items.DIRT, 1)) != null, "accepted"));
        market.step("more than there is", () -> done(mouse(owner, Action.PUT, 0, Integer.MAX_VALUE), "all of it"));
        same(market.row(1).count() + " " + held(owner), "10 0 minecraft:air", "ten");
        // Earnings that are not there, and those of a row
        for (Action action : new Action[] {Action.TAKE_UP, Action.TAKE_HALF, Action.COLLECT}) {
            market.step("earnings that are not there: " + action, () -> done(earned(owner, action, of(Items.NETHER_STAR, 64)), "nothing happens"));
            market.step("nothing named: " + action, () -> done(owner.stall(action, 0, -1, 0), "nothing happens"));
        }
        check(held(owner).isEmpty(), "out of nothing: " + held(owner));
        // Somebody else, with the number of the window of the owner and with the own one
        Bot stranger = market.scene.bot();
        stranger.player().getInventory().clearContent();
        stranger.set(9, of(Items.IRON_INGOT, 9));
        stranger.openStall(market.stall());
        for (Action action : new Action[] {Action.PUT, Action.FILL, Action.SEND, Action.TAKE_UP, Action.TAKE_HALF, Action.COLLECT, Action.TAKE_OUT}) for (int window : new int[] {owner.containerId(), stranger.containerId()})
            market.step("a stranger: " + action, () -> stranger.stall(window, action, iron.id(), MOUSE, 5, of(Items.IRON_INGOT, 1)));
        check(held(stranger).isEmpty() && market.row(0).count() == 20, "a stranger has got something");
        // An old window
        int old = owner.containerId();
        owner.close();
        owner.openStall(market.stall());
        market.step("the number of an old window", () -> owner.stall(old, Action.TAKE_UP, iron.id(), -1, 0, ItemStack.EMPTY));
        same(market.row(0).count(), 20, "an old window");
    }

    /** No tick in between: every packet is dealt with when it arrives, and the next one finds what the last one has left. */
    private static void inOneTick(Market market) {
        Bot owner = market.owner;
        owner.set(9, of(Items.IRON_INGOT, 50));
        market.step("pick up, put down in the shop, put down again and in a slot", () -> {
            click(owner, 9, 0);
            ItemStack seen = held(owner).copyWithCount(1);
            for (int i = 0; i < 3; i++) owner.stall(owner.containerId(), Action.PUT, 0, MOUSE, 50, seen);
            click(owner, 10, 0);
        });
        same(market.shop().rows().size() + " " + market.row(0).count() + " " + owner.item(10).getCount(), "1 50 0", "once");
        int id = market.row(0).id();
        market.step("taken twice, thrown away and taken again", () -> {
            owner.stall(Action.TAKE_UP, id, -1, 0);
            owner.stall(Action.TAKE_UP, id, -1, 0);
            owner.click(-999, 0, ClickType.PICKUP);
            owner.stall(Action.TAKE_UP, id, -1, 0);
        });
        check(held(owner).isEmpty() && market.row(0).count() == 0, "once: " + held(owner));
        market.scene.clearGround();
        owner.set(9, of(Items.IRON_INGOT, 30));
        market.step("the same stack from the slot and from the mouse", () -> {
            click(owner, 9, 0);
            check(owner.stall(owner.containerId(), Action.FILL, id, 9, 30, of(Items.IRON_INGOT, 1)) != null, "the slot is empty");
            mouse(owner, Action.FILL, id, 10);
            click(owner, 9, 0);
            owner.stall(Action.SEND, id, 9, 20);
        });
        same(market.row(0).count() + " " + owner.item(9).getCount(), "30 0", "all of it once");
        market.step("a number key while it is in the hand", () -> {
            owner.stall(Action.TAKE_HALF, id, -1, 0);
            owner.click(at(9), 4, ClickType.SWAP);
            mouse(owner, Action.FILL, id, 15);
            owner.stall(Action.TAKE_OUT, id, -1, 0);
        });
        same(owner.player().getInventory().countItem(Items.IRON_INGOT), 30, "all of it back");
        market.step("turned with something in the hand", () -> {
            click(owner, 9, 0);
            done(owner.stall(Action.TURN, 0, -1, 0), "turning");
            done(mouse(owner, Action.FILL, id, 5), "the same window goes on");
        });
        same(market.stall().facing() + " " + market.row(0).count(), Direction.EAST + " 5", "turned");
    }

    /** The owner takes the goods into the hand in the same moment in which a customer pays for them, in both orders. */
    private static void customer(Market market) {
        Bot owner = market.owner, customer = market.scene.bot();
        Row bread = market.sell(of(Items.BREAD, 20), 10, of(Items.GOLD_INGOT, 1));
        customer.player().getInventory().clearContent();
        customer.set(9, of(Items.GOLD_INGOT, 9));
        customer.openStall(market.stall());
        market.step("the owner is faster", () -> {
            done(owner.stall(Action.TAKE_HALF, bread.id(), -1, 0), "half");
            same(market.trade(customer, Market.line(bread, 1, 9, 1)), TradeReason.OK, "ten are left");
            check(!market.trade(customer, Market.line(bread, 1, 9, 1)).ok(), "sold what hangs at the mouse of the owner");
        });
        same(held(owner).getCount() + " " + market.row(0).count() + " " + customer.player().getInventory().countItem(Items.BREAD), "10 0 10", "ten and ten");
        market.step("back, sold, and the money into the hand", () -> {
            done(mouse(owner, Action.FILL, bread.id(), 10), "back");
            same(market.trade(customer, Market.line(bread, 1, 9, 1)), TradeReason.OK, "and sold");
            done(owner.stall(Action.TAKE_UP, bread.id(), -1, 0), "nothing left");
            done(earned(owner, Action.TAKE_UP, of(Items.GOLD_INGOT, 1)), "the money");
        });
        same(held(owner).toString(), "2 minecraft:gold_ingot", "two gold");
    }

    private static void special(Market market) {
        Bot owner = market.owner;
        owner.set(9, Deals.box(of(Items.DIAMOND, 2))).set(10, BoxTests.emptyBox()).set(11, of(Items.BUNDLE, 1)).set(12, of(Items.COAL, 9)).set(13, BoxTests.elsewhere("Hand"));
        market.step("a full box", () -> { click(owner, 9, 0); check(mouse(owner, Action.PUT, 0, 1) != null, "a full box lies in the shop"); });
        market.step("put down", () -> click(owner, 9, 0));
        market.step("with Shift", () -> check(send(owner, 0, 9) != null, "a full box lies in the shop"));
        market.step("an empty one", () -> { click(owner, 10, 0); done(mouse(owner, Action.PUT, 0, 1), "an empty box"); });
        market.step("a backpack that is filled while it hangs at the mouse", () -> { click(owner, 13, 0); BoxTests.fill("Hand", true); });
        market.step("full", () -> check(mouse(owner, Action.PUT, 0, 1) != null, "a full backpack lies in the shop"));
        BoxTests.fill("Hand", false);
        market.step("put down", () -> click(owner, 13, 0));
        market.step("a bundle", () -> { click(owner, 11, 0); done(mouse(owner, Action.PUT, 0, 1), "an empty bundle"); });
        int bundle = market.shop().rows().getLast().id();
        market.step("out again", () -> done(owner.stall(Action.TAKE_UP, bundle, -1, 0), "out"));
        click(owner, 12, 1); // coal into it
        check(mouse(owner, Action.PUT, 0, 1) != null && mouse(owner, Action.FILL, bundle, 1) != null, "a bundle with coal lies in the shop: " + market.shop().rows());
        click(owner, 14, 0);
        // Mystery goods stay closed in the hand, and in the shop
        owner.player().containerMenu.setCarried(MysteryTests.closed("weapon"));
        com.drehverschluss.tradescope.mystery.Reveals.tick(owner.player());
        check(com.drehverschluss.tradescope.mystery.Mystery.isMystery(held(owner)), "opened at the mouse");
        ItemStack closed = held(owner).copy();
        market.step("mystery goods", () -> done(mouse(owner, Action.PUT, 0, 1), "mystery goods"));
        market.step("out again", () -> done(owner.stall(Action.TAKE_UP, market.shop().rows().getLast().id(), -1, 0), "out"));
        check(ItemStack.matches(held(owner), closed), "the same one, still closed");
    }

    // ---------------------------------------------------------------- the window goes away

    private static Map<String, Consumer<Market>> endings() {
        Map<String, Consumer<Market>> endings = new LinkedHashMap<>();
        endings.put("the_window_is_closed", market -> market.owner.close());
        endings.put("the_player_disconnects", market -> market.owner.disconnect());
        endings.put("the_shop_is_gone", market -> market.scene.level.setBlock(market.stall().getBlockPos(), net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 3));
        endings.put("somebody_else_turns_it", market -> Stalls.turn(market.stall(), Direction.EAST));
        endings.put("too_far_away", market -> market.owner.player().teleportTo(market.scene.level, market.owner.player().getX() + 40, market.owner.player().getY(), market.owner.player().getZ(), 0, 0));
        endings.put("another_window_opens", market -> market.owner.player().openMenu(new net.minecraft.world.SimpleMenuProvider((id, inventory, player) -> net.minecraft.world.inventory.ChestMenu.threeRows(id, inventory), Component.literal("chest"))));
        endings.put("it_is_taken_down", market -> {
            for (Row row : List.copyOf(market.shop().rows())) market.owner.stall(Action.TAKE_OUT, row.id(), -1, 0);
            done(market.owner.stall(Action.TAKE_DOWN, 0, -1, 0), "taking down");
        });
        return endings;
    }

    private static void putBack(Market market, String name, Consumer<Market> event) {
        Bot owner = market.owner;
        Row iron = market.sell(of(Items.IRON_INGOT, 40), 1, of(Items.GOLD_INGOT, 1));
        market.step("goods into the hand", () -> done(owner.stall(Action.TAKE_HALF, iron.id(), -1, 0), "half"));
        same(held(owner).getCount(), 20, "at the mouse");
        event.accept(market);
        if (owner.online()) owner.tick(); // then the game asks whether the window is still possible
        market.scene.pass(3);
        check(!(owner.player().containerMenu instanceof OwnStallMenu) || !owner.online(), "the window is still open after " + name);
        check(held(owner).isEmpty() && owner.player().inventoryMenu.getCarried().isEmpty(), "still at the mouse after " + name);
        int own = owner.player().getInventory().countItem(Items.IRON_INGOT), ground = market.scene.ground().stream().filter(one -> one.getItem().is(Items.IRON_INGOT)).mapToInt(one -> one.getItem().getCount()).sum(), there = market.stall() == null ? 0 : market.shop().rows().stream().mapToInt(Row::count).sum();
        same(own + ground + there, 40, "iron after " + name + ": " + own + " own, " + ground + " on the ground, " + there + " in the shop");
        check(own + (owner.online() ? 0 : ground) >= 20, "it did not come back after " + name);
        if (owner.online()) {
            market.step("nothing can be done with the old window", () -> owner.stall(owner.containerId(), Action.TAKE_UP, iron.id(), -1, 0, ItemStack.EMPTY));
            check(held(owner).isEmpty(), "taken without a window after " + name);
        }
    }

    private static void dying(Market market) {
        if (Mods.loaded("tombstone") || Mods.loaded("quark")) return; // a grave takes it
        Bot owner = market.owner;
        Row iron = market.sell(of(Items.IRON_INGOT, 40), 1, of(Items.GOLD_INGOT, 1));
        done(owner.stall(Action.TAKE_HALF, iron.id(), -1, 0), "half");
        Mods.set(owner.player(), net.minecraft.server.level.ServerPlayer.class, "spawnInvulnerableTime", 0);
        owner.die();
        market.scene.pass(2);
        owner.respawn();
        market.scene.pass(2);
        int ground = market.scene.ground().stream().filter(one -> one.getItem().is(Items.IRON_INGOT)).mapToInt(one -> one.getItem().getCount()).sum(), own = owner.player().getInventory().countItem(Items.IRON_INGOT);
        same(ground + own + " " + market.row(0).count(), "20 20", "half of it with the player, half of it in the shop");
    }

    /** Shift and a click on coins is the same everywhere. */
    private static void coins(Market market) {
        Bot owner = market.owner;
        owner.set(20, new ItemStack(CoinTests.coin(Coins.SILVER), 7)).set(21, new ItemStack(CoinTests.coin(Coins.SILVER), 5));
        long before = CoinTests.purse(owner.player());
        market.step("one stack", () -> owner.send(PurseRequest.store(20)));
        same(CoinTests.purse(owner.player()) - before, 70L, "in the purse");
        market.step("everything else is for the other windows", () -> { owner.send(PurseRequest.storeAll()); owner.send(PurseRequest.take(Bot.amount(10))); });
        same(CoinTests.purse(owner.player()) - before + " " + owner.item(21).getCount(), "70 5", "only one stack");
    }
}

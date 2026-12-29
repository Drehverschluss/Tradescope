package com.drehverschluss.tradescope.test;

import static com.drehverschluss.tradescope.test.Scene.check;
import static com.drehverschluss.tradescope.test.Scene.same;

import com.drehverschluss.tradescope.network.PurseRequest;
import com.drehverschluss.tradescope.network.TradeRequest;
import com.drehverschluss.tradescope.stall.StallShop;
import com.drehverschluss.tradescope.swap.SwapEnd;
import com.drehverschluss.tradescope.swap.SwapTrouble;
import com.drehverschluss.tradescope.trade.TradeReason;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** K9: something hangs at the mouse while a player trades. It is in no slot, so nothing is settled before it is put down, and it never gets lost. */
final class MouseTests {
    private static final int FIRST = 3 - 9; // slot 9 of the inventory is slot 3 of a merchant

    private MouseTests() {}

    static void register() {
        TestList.add("k9_merchant_waits", MouseTests::merchant);
        TestList.add("k9_merchant_in_one_tick", MouseTests::inOneTick);
        TestList.add("k9_double_click_collects", MouseTests::collects);
        TestList.add("k9_shop_waits", MouseTests::shop);
        TestList.add("k9_players_wait", MouseTests::players);
        TestList.add("k9_tidying_up_is_no_change", MouseTests::tidyingUp);
        TestList.add("k9_no_room_after_tidying_up", MouseTests::noRoom);
        TestList.add("k9_another_item_put_in_the_place", MouseTests::exchanged);
        endings().forEach((name, event) -> TestList.add("k9_put_back_when_" + name, scene -> putBack(scene, name, event)));
        TestList.add("k9_box_stays_closed", MouseTests::closedBox);
        TestList.add("k9_bundle_takes_what_is_offered", MouseTests::bundle);
        TestList.add("k9_dying_with_something_at_the_mouse", MouseTests::dying);
        TestList.add("k9_mystery_goods_at_the_mouse", MouseTests::mystery);
        TestList.add("k9_coins_into_the_purse", scene -> { CoinTests.on(scene.level.getServer()); try { purse(scene); } finally { CoinTests.off(scene.level.getServer()); } });
        TestList.add("k9_values_of_the_item_at_the_mouse", scene -> { FoundTests.on(scene, FoundTests.RULES); try { values(scene); } finally { FoundTests.off(); } });
    }

    private static ItemStack held(Bot bot) {
        return bot.player().containerMenu.getCarried();
    }

    // ---------------------------------------------------------------- at a merchant

    private static void merchant(Scene scene) {
        Bot bot = scene.customer();
        TradeRequest wheat = bot.request(List.of(Deals.picked(bot, Deals.SELL_WHEAT, 1, new int[36])));
        scene.step("something else into the hand", () -> bot.click(FIRST + 14, 0, ClickType.PICKUP));
        check(!held(bot).isEmpty(), "nothing at the mouse");
        ItemStack before = held(bot).copy();
        scene.expect("with something at the mouse", bot, wheat, TradeReason.ITEM_AT_MOUSE);
        check(ItemStack.matches(before, held(bot)), "it still hangs there");
        for (int i = 0; i < 20; i++) scene.send(bot, wheat);
        same(bot.revision(), 0, "nothing was settled");
        scene.step("put down", () -> bot.click(FIRST + 14, 0, ClickType.PICKUP));
        scene.expect("and now", bot, bot.request(wheat.lines()), TradeReason.OK);
    }

    /** Every order of the packets, all of them within one tick. */
    private static void inOneTick(Scene scene) {
        Bot bot = scene.customer();
        for (int round = 0; round < 6; round++) {
            Scene.stock(bot);
            bot.player().containerMenu.setCarried(ItemStack.EMPTY);
            bot.tick();
            int way = round;
            TradeRequest request = bot.request(List.of(Deals.picked(bot, Deals.SELL_WHEAT, 1, new int[36])));
            int slot = request.lines().getFirst().slots().getFirst().slot(), at = FIRST + slot;
            long uses = scene.merchants.getFirst().getOffers().get(Deals.SELL_WHEAT).getUses();
            scene.step("round " + round, () -> {
                switch (way) {
                    case 0 -> { bot.click(at, 0, ClickType.PICKUP); bot.send(request); } // what is offered hangs at the mouse
                    case 1 -> { bot.click(at, 0, ClickType.PICKUP); bot.send(request); bot.click(at, 0, ClickType.PICKUP); }
                    case 2 -> { bot.click(at, 0, ClickType.THROW); bot.click(at, 1, ClickType.THROW); bot.send(request); }
                    case 3 -> { bot.click(at, 3, ClickType.SWAP); bot.send(request); }
                    case 4 -> { bot.click(at, 1, ClickType.PICKUP); bot.send(request); bot.click(-999, 0, ClickType.PICKUP); }
                    default -> { bot.click(at, 0, ClickType.PICKUP); bot.click(at, 0, ClickType.PICKUP); }
                }
            });
            same(scene.merchants.getFirst().getOffers().get(Deals.SELL_WHEAT).getUses(), (int) uses, "nothing was sold in round " + round);
            scene.clearGround();
        }
    }

    /** The game forbids it at a merchant. Only slots of the inventory give something, never those for the payment and the result. */
    private static void collects(Scene scene) {
        Bot bot = scene.customer();
        for (int i = 0; i < 36; i++) bot.set(i, ItemStack.EMPTY);
        bot.set(9, new ItemStack(Items.WHEAT, 5)).set(2, new ItemStack(Items.WHEAT, 6)).set(30, new ItemStack(Items.WHEAT, 7)).set(20, new ItemStack(Items.EMERALD, 5));
        bot.tick();
        scene.step("payment into the slot of the game", () -> { bot.click(FIRST + 30, 1, ClickType.PICKUP); bot.click(0, 0, ClickType.PICKUP); });
        scene.step("a double click", () -> { bot.click(FIRST + 9, 0, ClickType.PICKUP); bot.click(FIRST + 9, 0, ClickType.PICKUP_ALL); });
        same(held(bot).getCount(), 5 + 6 + 3, "everything of the inventory");
        same(bot.player().containerMenu.getSlot(0).getItem().getCount(), 4, "the payment stays");
        scene.step("close", bot::close);
        same(bot.player().getInventory().countItem(Items.WHEAT), 18, "all of it is back");
    }

    // ---------------------------------------------------------------- at the shop of a player

    private static void shop(Scene scene) {
        Market market = new Market(scene, 3);
        try {
            StallShop.Row bread = market.sell(new ItemStack(Items.BREAD, 20), 2, new ItemStack(Items.GOLD_INGOT));
            Bot customer = scene.bot();
            customer.player().getInventory().clearContent();
            customer.set(9, new ItemStack(Items.GOLD_INGOT, 9)).set(10, new ItemStack(Items.DIRT, 3));
            customer.openStall(market.stall());
            customer.tick();
            customer.click(FIRST + 10, 0, ClickType.PICKUP);
            same(customer.stallTrade(Market.line(bread, 1, 9, 1)), TradeReason.ITEM_AT_MOUSE, "with something at the mouse");
            same(customer.player().getInventory().countItem(Items.BREAD) + " " + held(customer), "0 3 minecraft:dirt", "nothing has happened");
            customer.click(FIRST + 11, 0, ClickType.PICKUP);
            same(customer.stallTrade(Market.line(bread, 1, 9, 1)), TradeReason.OK, "and now");
            same(customer.player().getInventory().countItem(Items.BREAD), 2, "bought");
        } finally {
            market.end();
        }
    }

    // ---------------------------------------------------------------- between two players

    private static final int SWORD = 12;

    private static Bot[] agreed(Scene scene) {
        Bot[] bots = SwapTests.trading(scene);
        scene.step("offers", () -> { bots[0].offer(9, 5); bots[1].offer(9, 12); });
        scene.pass(SwapTests.QUIET);
        return bots;
    }

    /** Whoever takes something into the hand has not agreed any more, only this player. Items change hands by a click on the button and never by putting something down. */
    private static void players(Scene scene) {
        Bot[] bots = agreed(scene);
        scene.step("a sword into the hand", () -> bots[0].click(SWORD, 0, ClickType.PICKUP));
        scene.step("agree with it", bots[0]::confirm);
        check(!bots[0].client.view.ready(), "nobody agrees with something at the mouse");
        scene.step("put down and agree", () -> { bots[0].click(SWORD, 0, ClickType.PICKUP); bots[0].confirm(); });
        check(bots[0].client.view.ready(), "agreed");
        int state = bots[1].client.view.state();
        scene.step("into the hand once more", () -> bots[0].click(SWORD, 0, ClickType.PICKUP));
        scene.pass(1);
        check(!bots[0].client.view.ready() && !bots[1].client.view.theyReady(), "still agreed with something at the mouse");
        same(bots[1].client.view.theirTrouble() + " " + bots[1].client.view.running() + " " + bots[1].client.view.quiet() + " " + (bots[1].client.view.state() - state), "NONE true 0 0", "the other one sees that the player chooses again, and nothing else");
        scene.step("the other one agrees", bots[1]::confirm);
        scene.pass(60);
        check(bots[1].client.view.ready() && !SwapTests.traded(bots[1]), "the other one has agreed and waits");
        scene.step("put down", () -> bots[0].click(SWORD, 0, ClickType.PICKUP));
        scene.pass(60);
        check(!SwapTests.traded(bots[0]) && !SwapTests.traded(bots[1]), "exchanged by putting something down");
        check(!bots[0].client.view.ready() && bots[1].client.view.ready() && bots[1].client.view.quiet() == 0 && bots[1].client.view.state() == state, "only the first one has to agree again, and at once");
        scene.step("agree again", bots[0]::confirm);
        check(SwapTests.traded(bots[0]) && SwapTests.traded(bots[1]), "exchanged with the click");
        same(bots[0].player().getInventory().countItem(Items.EMERALD) + " " + bots[1].player().getInventory().countItem(Items.DIAMOND), "12 5", "what both have agreed to");
        // Taken and put down before the server has looked once: over a slow connection everything arrives together
        scene.step("the next one", () -> { bots[0].offer(10, 64); bots[1].offer(0, 30); });
        scene.pass(SwapTests.QUIET);
        scene.step("agree, take and put down, and the other one agrees, all in one tick", () -> {
            bots[0].confirm();
            bots[0].click(SWORD, 0, ClickType.PICKUP);
            bots[0].click(SWORD, 0, ClickType.PICKUP);
            bots[1].confirm();
        });
        scene.pass(3);
        same(bots[0].player().getInventory().countItem(Items.BREAD), 0, "exchanged although the first one has not agreed any more");
        check(!bots[0].client.view.ready() && bots[1].client.view.ready(), "only the second one has agreed");
        scene.step("both take something", () -> { bots[0].click(SWORD, 0, ClickType.PICKUP); bots[1].click(20, 0, ClickType.PICKUP); });
        scene.pass(1);
        check(!bots[0].client.view.ready() && !bots[1].client.view.ready(), "nobody has agreed");
        scene.step("both put it down", () -> { bots[0].click(SWORD, 0, ClickType.PICKUP); bots[1].click(20, 0, ClickType.PICKUP); });
        scene.pass(3);
        same(bots[0].player().getInventory().countItem(Items.BREAD), 0, "not yet");
        scene.step("both agree", () -> { bots[1].confirm(); bots[0].confirm(); });
        same(bots[0].player().getInventory().countItem(Items.BREAD), 30, "exchanged");
    }

    private static void tidyingUp(Scene scene) {
        Bot[] bots = agreed(scene);
        scene.step("the first one agrees", bots[0]::confirm);
        int state = bots[1].client.view.state();
        scene.step("both sort without anything at the mouse", () -> {
            for (Bot bot : bots) {
                bot.click(10, 4, ClickType.SWAP);
                bot.click(25, 4, ClickType.SWAP);
                ItemStack offered = bot.item(9); // a mod sorts, also what is offered
                bot.set(9, bot.item(30)).set(30, offered);
            }
        });
        scene.pass(10);
        check(bots[0].client.view.ready() && bots[1].client.view.state() == state && bots[1].client.view.quiet() == 0, "sorting has changed something about the trade");
        scene.step("the other one tidies up with the mouse", () -> { bots[1].click(25, 0, ClickType.PICKUP); scene.pass(3); bots[1].click(26, 0, ClickType.PICKUP); });
        scene.pass(10);
        check(bots[0].client.view.ready() && bots[1].client.view.state() == state && bots[1].client.view.quiet() == 0, "the first one has not agreed any more, or the time began again");
        // What is offered is taken into the hand: that is a change, whatever the client says, and nobody has agreed to it.
        scene.step("the diamonds", () -> { bots[1].click(30, 0, ClickType.PICKUP); scene.pass(5); });
        check(!bots[0].client.view.ready() && bots[0].client.view.theirs().isEmpty() && bots[0].client.view.quiet() > 0, "taken off the table: " + bots[0].client.view.theirs());
    }

    /** With the item from the hand back in the inventory there is one slot less. */
    private static void noRoom(Scene scene) {
        Bot[] bots = SwapTests.trading(scene);
        for (int i = 0; i < 36; i++) if (bots[0].item(i).isEmpty()) bots[0].set(i, new ItemStack(Items.DIRT, 64));
        bots[0].set(35, new ItemStack(Items.COBBLESTONE, 10));
        bots[0].tick();
        scene.step("two stones into the hand, the others away", () -> { bots[0].click(35, 0, ClickType.PICKUP); bots[1].offer(10, 50); });
        scene.pass(SwapTests.QUIET);
        same(bots[0].client.view.trouble(), SwapTrouble.NONE, "there is a free slot");
        scene.step("the other one agrees", bots[1]::confirm);
        scene.step("put down", () -> { bots[0].click(35, 0, ClickType.PICKUP); scene.pass(1); });
        same(bots[0].client.view.trouble() + " " + bots[1].client.view.ready(), SwapTrouble.NO_ROOM + " false", "the usual message");
        scene.step("agree all the same", () -> { bots[0].confirm(); bots[1].confirm(); });
        check(!SwapTests.traded(bots[0]), "nothing was exchanged");
    }

    /** The sword that is put where another one was offered has not changed by itself. */
    private static void exchanged(Scene scene) {
        Bot[] bots = SwapTests.trading(scene);
        bots[0].set(13, InventoryTests.named("Fake"));
        bots[0].tick();
        scene.step("offer", () -> bots[0].offer(SWORD, 1));
        scene.pass(3);
        scene.step("the other one into the hand", () -> bots[0].click(13, 0, ClickType.PICKUP));
        scene.pass(3);
        scene.step("and into its place", () -> bots[0].click(SWORD, 0, ClickType.PICKUP));
        scene.pass(5); // the other one hears of it every four ticks
        check(bots[1].client.view.theirs().isEmpty(), "offered now: " + bots[1].client.view.theirs());
    }

    // ---------------------------------------------------------------- the window goes away

    private static Map<String, Consumer<Bot[]>> endings() {
        Map<String, Consumer<Bot[]>> endings = new LinkedHashMap<>();
        endings.put("the_other_one_leaves", bots -> bots[1].leave());
        endings.put("the_other_one_disconnects", bots -> bots[1].disconnect());
        endings.put("the_own_client_leaves", bots -> { bots[0].leave(); bots[0].close(); });
        endings.put("another_window_opens", bots -> bots[0].player().openMenu(new net.minecraft.world.SimpleMenuProvider((id, inventory, player) -> net.minecraft.world.inventory.ChestMenu.threeRows(id, inventory), net.minecraft.network.chat.Component.literal("chest"))));
        endings.put("too_far_away", bots -> bots[0].player().teleportTo(bots[0].player().serverLevel(), bots[0].player().getX() + 40, bots[0].player().getY(), bots[0].player().getZ(), 0, 0));
        endings.put("both_have_agreed", bots -> { bots[1].confirm(); bots[1].leave(); });
        return endings;
    }

    private static void putBack(Scene scene, String name, Consumer<Bot[]> event) {
        Bot[] bots = agreed(scene);
        scene.step("agree, and the sword into the hand", () -> { bots[0].confirm(); bots[0].click(SWORD, 0, ClickType.PICKUP); });
        event.accept(bots);
        scene.pass(2);
        check(bots[0].player().inventoryMenu.getCarried().isEmpty(), "still at the mouse after " + name);
        check(bots[0].player().getInventory().items.stream().anyMatch(stack -> stack.is(Items.DIAMOND_SWORD) && stack.getHoverName().getString().equals("A")), "the sword is gone after " + name);
        same(bots[0].player().getInventory().countItem(Items.DIAMOND), 20, "diamonds after " + name);
        if (name.equals("too_far_away")) same(SwapTests.end(bots[0]), SwapEnd.TOO_FAR, "why");
        check(scene.ground().isEmpty(), "something fell to the ground");
    }

    /** With Quark a right click in the inventory opens a shulker box. That would end the trade: here it is taken, like in a chest. */
    private static void closedBox(Scene scene) {
        Bot[] bots = agreed(scene);
        bots[0].set(20, BoxTests.emptyBox());
        bots[0].tick();
        scene.step("a right click on a box", () -> bots[0].click(20, 1, ClickType.PICKUP));
        scene.pass(2);
        check(bots[0].player().containerMenu == bots[0].player().inventoryMenu && bots[0].swapId() >= 0, "it has opened " + bots[0].player().containerMenu);
        check(held(bots[0]).is(Items.SHULKER_BOX), "at the mouse: " + held(bots[0]));
        scene.step("put down", () -> bots[0].click(21, 1, ClickType.PICKUP));
        check(bots[0].item(21).is(Items.SHULKER_BOX), "put down");
    }

    /** Wheat that is offered goes into a bundle at the mouse, in the same tick as the trade. */
    private static void bundle(Scene scene) {
        for (boolean players : new boolean[] {false, true}) {
            Bot[] bots = players ? SwapTests.trading(scene) : new Bot[] {scene.customer()};
            Bot bot = bots[0];
            bot.set(20, new ItemStack(Items.BUNDLE)).set(9, new ItemStack(Items.WHEAT, 40));
            for (int i = 10; i < 20; i++) bot.set(i, ItemStack.EMPTY);
            bot.tick();
            int first = players ? 0 : FIRST, all = bot.player().getInventory().countItem(Items.WHEAT);
            TradeRequest request = players ? null : bot.request(List.of(Deals.picked(bot, Deals.SELL_WHEAT, 1, new int[36])));
            if (players) {
                scene.step("offers", () -> { bot.offer(9, 40); bots[1].offer(9, 3); });
                scene.pass(SwapTests.QUIET);
                bots[1].confirm();
            }
            scene.step("the bundle takes the wheat, and trade at once", () -> {
                bot.click(first + 20, 0, ClickType.PICKUP);
                bot.click(first + 9, 1, ClickType.PICKUP);
                if (players) bot.confirm();
                else bot.send(request);
                bot.click(first + 20, 0, ClickType.PICKUP);
                if (players) bot.confirm();
                else bot.send(request);
            });
            scene.pass(3);
            var contents = bot.item(20).get(net.minecraft.core.component.DataComponents.BUNDLE_CONTENTS);
            int inside = contents == null ? 0 : contents.itemCopyStream().mapToInt(ItemStack::getCount).sum();
            same(inside, 40, "in the bundle");
            same(bot.player().getInventory().countItem(Items.WHEAT), all - 40, "outside of it");
            if (players) check(!SwapTests.traded(bot) && bots[1].client.view.theirs().isEmpty(), "still offered");
            else bot.close();
        }
    }

    /** Like in every window of the game: it lies on the ground, or it is still there with keepInventory. */
    private static void dying(Scene scene) {
        if (Mods.loaded("tombstone") || Mods.loaded("quark")) return; // a grave takes it
        var keep = scene.level.getGameRules().getRule(net.minecraft.world.level.GameRules.RULE_KEEPINVENTORY);
        boolean kept = keep.get();
        try {
            for (boolean keeps : new boolean[] {false, true}) {
                keep.set(keeps, scene.level.getServer());
                scene.clearGround();
                Bot[] bots = agreed(scene);
                Mods.set(bots[0].player(), net.minecraft.server.level.ServerPlayer.class, "spawnInvulnerableTime", 0);
                bots[0].confirm();
                bots[1].confirm();
                same(bots[0].player().getInventory().countItem(Items.EMERALD) > 0, true, "the first trade");
                bots[0].click(SWORD, 0, ClickType.PICKUP);
                bots[0].die();
                scene.pass(2);
                bots[0].respawn();
                scene.pass(2);
                long ground = scene.ground().stream().filter(one -> one.getItem().is(Items.DIAMOND_SWORD) && one.getItem().getHoverName().getString().equals("A")).count();
                long own = bots[0].player().getInventory().items.stream().filter(one -> one.is(Items.DIAMOND_SWORD) && one.getHoverName().getString().equals("A")).count();
                same(ground + own, 1L, "one sword, keepInventory " + keeps + ": " + ground + " on the ground");
                scene.clearGround();
                scene.bots.forEach(Bot::leave);
            }
        } finally {
            keep.set(kept, scene.level.getServer());
        }
    }

    /** Nobody finds out what is in it while it hangs at the mouse, and it is opened once, in its slot. */
    private static void mystery(Scene scene) {
        Bot[] bots = agreed(scene);
        bots[0].player().inventoryMenu.setCarried(MysteryTests.closed("weapon"));
        bots[0].confirm();
        bots[1].confirm();
        com.drehverschluss.tradescope.mystery.Reveals.tick(bots[0].player());
        scene.pass(3);
        check(com.drehverschluss.tradescope.mystery.Mystery.isMystery(bots[0].player().inventoryMenu.getCarried()), "opened at the mouse");
        check(!SwapTests.traded(bots[0]), "exchanged with something at the mouse");
        bots[0].click(25, 0, ClickType.PICKUP);
        check(com.drehverschluss.tradescope.mystery.Mystery.isMystery(bots[0].item(25)), "put down");
        com.drehverschluss.tradescope.mystery.Reveals.tick(bots[0].player());
        check(!bots[0].item(25).isEmpty() && !com.drehverschluss.tradescope.mystery.Mystery.isMystery(bots[0].item(25)), "opened in its slot");
        ItemStack opened = bots[0].item(25).copy();
        bots[0].confirm();
        scene.pass(3);
        check(SwapTests.traded(bots[0]) && ItemStack.matches(opened, bots[0].item(25)), "exchanged after that, and it is still the same item");
    }

    // ---------------------------------------------------------------- what the client is told

    private static void purse(Scene scene) {
        Bot[] bots = SwapTests.trading(scene);
        bots[0].set(20, new ItemStack(CoinTests.coin(com.drehverschluss.tradescope.coin.Coins.SILVER), 7)).set(21, new ItemStack(CoinTests.coin(com.drehverschluss.tradescope.coin.Coins.SILVER), 5));
        long before = CoinTests.purse(bots[0].player());
        bots[0].send(PurseRequest.store(20));
        same(CoinTests.purse(bots[0].player()) - before, 70L, "one stack goes into the purse while two players trade");
        check(bots[0].item(20).isEmpty() && bots[0].item(21).getCount() == 5, "only this one");
        bots[0].send(PurseRequest.storeAll());
        bots[0].send(PurseRequest.take(Bot.amount(10)));
        same(CoinTests.purse(bots[0].player()) - before, 70L, "everything else waits until the trade is over");
        // Offered coins that go into the purse are no longer on the table.
        scene.pass(1);
        bots[0].offer(21, 5);
        bots[0].send(PurseRequest.store(21));
        scene.pass(5);
        check(bots[1].client.view.theirs().isEmpty() && bots[1].client.view.theirMoney() == 0, "still offered: " + bots[1].client.view.theirs());
        for (int slot : new int[] {-1, 36, 40, 99}) bots[0].send(PurseRequest.store(slot));
        same(CoinTests.purse(bots[0].player()) - before, 120L, "nothing out of slots that do not exist");
    }

    private static void values(Scene scene) {
        Bot bot = scene.bot();
        bot.player().getInventory().clearContent();
        bot.set(9, new ItemStack(Items.DIAMOND_SWORD));
        bot.open(scene.villager("minecraft:weaponsmith", 1, null));
        bot.tick();
        scene.pass(2);
        String worth = value(bot);
        check(!worth.equals("-"), "a sword is worth something");
        bot.click(FIRST + 9, 0, ClickType.PICKUP);
        com.drehverschluss.tradescope.server.MerchantSession.tick(scene.level.getServer()); // or the last answer is still the one from before
        scene.pass(2);
        same(value(bot), worth, "the same while it hangs at the mouse");
        bot.click(FIRST + 20, 0, ClickType.PICKUP);
        com.drehverschluss.tradescope.server.MerchantSession.tick(scene.level.getServer()); // or the last answer is still the one from before
        scene.pass(2);
        same(value(bot), worth, "and in another slot");
    }

    /** The client finds it by the item, never by the slot: it may have moved it on already. */
    private static String value(Bot bot) {
        return bot.client.found.getLast().items().stream().filter(one -> one.item().is(Items.DIAMOND_SWORD)).map(one -> "" + one.thousandths()).findFirst().orElse("-");
    }
}

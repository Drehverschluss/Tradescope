package com.drehverschluss.tradescope.test;

import static com.drehverschluss.tradescope.test.Deals.*;
import static com.drehverschluss.tradescope.test.Scene.same;

import com.drehverschluss.tradescope.network.TradeRequest;
import com.drehverschluss.tradescope.trade.TradeReason;
import java.util.List;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** B and D: the inventory changes between the click and the trade, and the vanilla menu below is used at the same time. */
final class InventoryTests {
    private InventoryTests() {}

    static void register() {
        TestList.add("b1_thrown_away", scene -> changed(scene, TradeReason.ITEMS_MOVED, bot -> { bot.player().getInventory().selected = 2; bot.set(2, bot.item(9)); bot.set(9, ItemStack.EMPTY); bot.drop(true); }));
        TestList.add("b1_used_up", scene -> { scene.foreign(new ItemStack(Items.WHEAT), -50); changed(scene, TradeReason.ITEMS_MISSING, bot -> bot.item(9).shrink(50)); });
        TestList.add("b1_moved", scene -> changed(scene, TradeReason.ITEMS_MOVED, bot -> { bot.set(30, bot.item(9)); bot.set(9, ItemStack.EMPTY); }));
        TestList.add("b1_swapped_with_the_same_item", scene -> changed(scene, TradeReason.ITEMS_MISSING, bot -> { ItemStack stack = bot.item(9); bot.set(9, bot.item(10)); bot.set(10, stack); }));
        TestList.add("b1_swapped_with_another_item", scene -> changed(scene, TradeReason.ITEMS_MOVED, bot -> { ItemStack stack = bot.item(9); bot.set(9, bot.item(14)); bot.set(14, stack); }));
        TestList.add("b1_command", scene -> { scene.foreign(new ItemStack(Items.WHEAT), -114); changed(scene, TradeReason.ITEMS_MOVED, bot -> command(bot, "clear @s wheat")); });
        TestList.add("b1_picked_up", InventoryTests::pickedUp);
        TestList.add("b2_other_special_item_in_the_slot", scene -> replaced(scene, named("A"), named("B")));
        TestList.add("b2_special_item_instead_of_a_plain_one", scene -> replaced(scene, new ItemStack(Items.DIAMOND_SWORD), named("Keepsake")));
        TestList.add("b2_same_item_with_other_wear", scene -> replaced(scene, worn(900), new ItemStack(Items.DIAMOND_SWORD)));
        TestList.add("b2_box_with_other_content", scene -> replaced(scene, box(new ItemStack(Items.DIRT)), box(new ItemStack(Items.DIAMOND, 64))));
        TestList.add("b3_inventory_full_since_the_preview", InventoryTests::fullSincePreview);
        TestList.add("d1_payment_slots_then_trade_then_close", InventoryTests::paymentThenClose);
        TestList.add("d2_items_at_the_cursor", InventoryTests::cursor);
        TestList.add("d2_result_taken_and_trade_in_one_tick", InventoryTests::resultAndTrade);
        TestList.add("d2_last_stock_for_both", InventoryTests::lastStock);
        TestList.add("d3_vanilla_offer_trade_reroll_result", InventoryTests::rerollBetween);
        TestList.add("d_same_items_in_both", InventoryTests::sameItems);
        TestList.add("k2_every_click_on_every_slot", InventoryTests::everyClick);
        TestList.add("k2_invalid_slots", InventoryTests::invalidSlots);
    }

    static ItemStack named(String name) {
        ItemStack sword = new ItemStack(Items.DIAMOND_SWORD);
        sword.set(DataComponents.CUSTOM_NAME, Component.literal(name));
        return sword;
    }

    private static ItemStack worn(int damage) {
        ItemStack sword = new ItemStack(Items.DIAMOND_SWORD);
        sword.setDamageValue(damage);
        return sword;
    }

    private static void command(Bot bot, String command) {
        bot.player().getServer().getCommands().performPrefixedCommand(bot.player().createCommandSourceStack().withPermission(4).withSuppressedOutput(), command);
    }

    private interface Change {
        void apply(Bot bot);
    }

    /** 60 wheat from slot 9 are on the table, then something happens to them, then the trade is sent in the same tick. */
    private static void changed(Scene scene, TradeReason expected, Change change) {
        Bot bot = scene.customer();
        TradeRequest request = bot.request(List.of(line(bot, SELL_WHEAT, 3, use(bot, 9, 60)), line(bot, BUY_CAKE, 1)));
        scene.step("change", () -> change.apply(bot));
        scene.expect("trade after the change", bot, request, expected);
    }

    private static void pickedUp(Scene scene) {
        Bot bot = scene.customer();
        TradeRequest request = bot.request(List.of(line(bot, SELL_WHEAT, 3, use(bot, 9, 60))));
        scene.foreign(new ItemStack(Items.WHEAT, 64), 1);
        com.drehverschluss.tradescope.config.ServerConfig.LEAVE_ITEMS_ON_GROUND.set(false); // otherwise it stays on the ground, see PickupTests
        scene.step("pick up", () -> {
            ItemEntity entity = new ItemEntity(scene.level, bot.player().getX(), bot.player().getY(), bot.player().getZ(), new ItemStack(Items.WHEAT, 64));
            entity.setNoPickUpDelay();
            scene.level.addFreshEntity(entity);
            entity.playerTouch(bot.player());
            Scene.check(entity.isRemoved(), "it was not picked up");
        });
        com.drehverschluss.tradescope.config.ServerConfig.LEAVE_ITEMS_ON_GROUND.set(true);
        scene.expect("trade", bot, request, TradeReason.OK);
    }

    /** The slot holds something else than the player clicked, and the merchant would take it just as well. Never sell that. */
    private static void replaced(Scene scene, ItemStack chosen, ItemStack now) {
        Bot bot = scene.customer();
        int offer = chosen.is(Items.SHULKER_BOX) ? SELL_BOX : SWORD_TO_BOW;
        bot.set(20, chosen).set(21, now);
        TradeRequest request = bot.request(List.of(line(bot, offer, 1, use(bot, 20, 1))));
        bot.set(20, now).set(21, chosen);
        scene.expect("the other item is in the slot now", bot, request, TradeReason.ITEMS_MOVED);
        scene.trade("chosen again", bot, TradeReason.OK, line(bot, offer, 1, use(bot, 21, 1)));
        Scene.check(ItemStack.matches(bot.item(20), now), "the other item is still there");
    }

    private static void fullSincePreview(Scene scene) {
        Bot bot = scene.customer();
        TradeRequest request = bot.request(List.of(line(bot, BUY_CAKE, 2)));
        bot.set(1, ItemStack.EMPTY);
        bot.fill(new ItemStack(Items.DIRT));
        scene.expect("full", bot, request, TradeReason.INVENTORY_FULL);
        bot.set(35, ItemStack.EMPTY);
        scene.expect("room for one cake only", bot, request, TradeReason.INVENTORY_FULL);
        bot.set(34, ItemStack.EMPTY);
        scene.expect("room for both", bot, request, TradeReason.OK);
    }

    private static void paymentThenClose(Scene scene) {
        for (int offer : new int[] {SELL_WHEAT, PICKAXE_TO_DIAMONDS, BLOCK_TO_EMERALDS}) {
            Bot bot = scene.customer();
            scene.step("vanilla picks offer " + offer, () -> bot.selectOffer(offer));
            scene.trade("trade with items in the payment slots", bot, TradeReason.OK, line(bot, COBBLE_TO_CLAY, 2, use(bot, 14, 20)));
            scene.step("close", bot::close);
            scene.removeMerchants();
        }
    }

    private static void cursor(Scene scene) {
        Bot bot = scene.customer();
        TradeRequest request = bot.request(List.of(line(bot, SELL_WHEAT, 1, use(bot, 9, 20))));
        scene.step("pick up the wheat", () -> bot.click(3, 0, ClickType.PICKUP));
        scene.expect("it is at the cursor, not in the slot", bot, request, TradeReason.ITEM_AT_MOUSE);
        scene.trade("another trade with a full cursor", bot, TradeReason.ITEM_AT_MOUSE, line(bot, BUY_CAKE, 1));
        scene.step("put it down", () -> bot.click(3, 0, ClickType.PICKUP));
        scene.step("close", bot::close);
    }

    private static void resultAndTrade(Scene scene) {
        Bot bot = scene.customer();
        scene.step("vanilla picks an offer", () -> bot.selectOffer(SELL_WHEAT));
        scene.step("shift click on the result, then a trade", () -> {
            bot.click(2, 0, ClickType.QUICK_MOVE);
            bot.send(bot.request(List.of(line(bot, COBBLE_TO_CLAY, 1, use(bot, 14, 10)))));
            bot.click(2, 0, ClickType.QUICK_MOVE);
        });
        Scene.check(bot.offers().get(COBBLE_TO_CLAY).getUses() == 1 && bot.offers().get(SELL_WHEAT).getUses() >= 1, "both were booked");
    }

    /** One bundle is left, the vanilla result slot shows it and the table has it too. */
    private static void lastStock(Scene scene) {
        for (boolean vanillaFirst : new boolean[] {true, false}) {
            Bot bot = scene.customer();
            var offer = bot.offers().get(SELL_WHEAT);
            while (offer.getUses() < offer.getMaxUses() - 1) offer.increaseUses();
            scene.step("vanilla picks the offer", () -> bot.selectOffer(SELL_WHEAT));
            int slot = bot.item(10).is(Items.WHEAT) && bot.item(10).getCount() >= 20 ? 10 : 9;
            bot.set(slot, new ItemStack(Items.WHEAT, 64));
            bot.tick();
            TradeRequest request = bot.request(List.of(line(bot, SELL_WHEAT, 1, use(bot, slot, 20))));
            scene.step("both want the last one", () -> {
                if (vanillaFirst) bot.click(2, 0, ClickType.QUICK_MOVE);
                bot.send(request);
                bot.click(2, 0, ClickType.QUICK_MOVE);
                bot.click(2, 0, ClickType.PICKUP);
            });
            same(offer.getUses(), offer.getMaxUses(), "sold out");
            scene.removeMerchants();
        }
    }

    private static void rerollBetween(Scene scene) {
        Bot bot = scene.bot();
        Scene.stock(bot);
        bot.set(20, new ItemStack(Items.EMERALD, 64)).set(21, new ItemStack(Items.BEETROOT, 64)).set(22, new ItemStack(Items.CARROT, 64)).set(23, new ItemStack(Items.POTATO, 64));
        scene.villager("minecraft:farmer", 1, null);
        scene.open(bot);
        for (int i = 0; i < 50; i++) {
            int offer = i % bot.offers().size();
            scene.step("vanilla picks an offer", () -> bot.selectOffer(offer));
            scene.step("reroll and take the result", () -> { same(bot.reroll(), TradeReason.OK, "reroll"); bot.click(2, 0, ClickType.QUICK_MOVE); });
            if (bot.offers().stream().noneMatch(o -> o.getUses() > 0)) continue;
            same(bot.reroll(), TradeReason.REROLL_HAS_EXPERIENCE, "reroll after a trade");
            scene.step("close", bot::close);
            scene.removeMerchants();
            Scene.stock(bot);
            bot.set(20, new ItemStack(Items.EMERALD, 64)).set(21, new ItemStack(Items.BEETROOT, 64)).set(22, new ItemStack(Items.CARROT, 64)).set(23, new ItemStack(Items.POTATO, 64));
            scene.villager("minecraft:farmer", 1, null);
            scene.open(bot);
        }
    }

    /** The table names the wheat, but the vanilla menu has already taken it into the payment slot. */
    private static void sameItems(Scene scene) {
        Bot bot = scene.customer();
        TradeRequest request = bot.request(List.of(line(bot, SELL_WHEAT, 3, use(bot, 9, 60))));
        scene.step("vanilla takes the wheat", () -> bot.selectOffer(SELL_WHEAT));
        TradeReason reason = scene.trade("the same wheat again", bot, request);
        Scene.check(!reason.ok(), "refused");
        scene.step("take the result", () -> bot.click(2, 0, ClickType.QUICK_MOVE));
    }

    /** Every kind of click with every button on every slot, right before and right after a trade. */
    private static void everyClick(Scene scene) {
        Bot bot = scene.bot();
        for (ClickType type : ClickType.values()) {
            int[] buttons = switch (type) {
                case SWAP -> new int[] {0, 4, 8, 40};
                case QUICK_CRAFT -> new int[] {0, 1, 2, 4, 5, 6, 8, 9, 10};
                case CLONE -> new int[] {2};
                default -> new int[] {0, 1};
            };
            for (int button : buttons) {
                scene.villager();
                for (int slot = -1; slot < 39; slot++) {
                    int at = slot < 0 ? -999 : slot;
                    String what = type + " " + button + " on slot " + at;
                    Scene.stock(bot);
                    bot.player().containerMenu.setCarried(ItemStack.EMPTY);
                    scene.merchants.getLast().getOffers().forEach(net.minecraft.world.item.trading.MerchantOffer::resetUses);
                    scene.open(bot);
                    scene.step(what + ", vanilla offer", () -> bot.selectOffer(at < 0 ? 0 : at % 7));
                    int[] used = new int[36];
                    TradeRequest first = bot.request(List.of(java.util.Objects.requireNonNullElse(picked(bot, COBBLE_TO_CLAY, 1, used), line(bot, BUY_BREAD, 1))));
                    scene.step(what + " before the trade", () -> { bot.click(at, button, type); bot.send(first); });
                    TradeRequest second = bot.request(List.of(line(bot, BUY_BREAD, 1)));
                    scene.step(what + " after the trade", () -> { bot.send(second); bot.click(at, button, type); bot.click(at, button, type); });
                    scene.step(what + ", close", bot::close);
                    scene.clearGround();
                }
                scene.removeMerchants();
            }
        }
    }

    private static void invalidSlots(Scene scene) {
        Bot bot = scene.customer();
        for (ClickType type : ClickType.values()) for (int slot : new int[] {-2, -1, 39, 40, 9999, 32767, -32768}) for (int button : new int[] {0, 1, 40, 99, -1}) {
            scene.step(type + " " + button + " on slot " + slot, () -> bot.click(slot, button, type));
        }
        scene.trade("the menu still works", bot, TradeReason.OK, line(bot, BUY_CAKE, 1));
    }
}

package com.drehverschluss.tradescope.test;

import static com.drehverschluss.tradescope.test.Deals.*;
import static com.drehverschluss.tradescope.test.Scene.check;
import static com.drehverschluss.tradescope.test.Scene.same;

import com.drehverschluss.tradescope.inventory.InventoryDraft;
import com.drehverschluss.tradescope.trade.Currency;
import com.drehverschluss.tradescope.trade.TradePlan;
import com.drehverschluss.tradescope.trade.TradeReason;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.network.Filterable;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.BundleContents;
import net.minecraft.world.item.component.WrittenBookContent;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.item.trading.ItemCost;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.level.saveddata.maps.MapId;

/** F and G: special items and money. */
final class ItemTests {
    private ItemTests() {}

    static void register() {
        TestList.add("f1_items_with_content", ItemTests::content);
        TestList.addWith("sophisticatedbackpacks", "f1_backpacks", ItemTests::backpacks);
        TestList.add("f2_stack_sizes", ItemTests::stackSizes);
        TestList.add("f3_worn_enchanted_named", ItemTests::special);
        TestList.addWith("apotheosis", "f3_apotheosis_items", ItemTests::apotheosis);
        TestList.add("f4_no_shared_stacks", ItemTests::noSharedStacks);
        TestList.add("g1_blocks_and_change", ItemTests::change);
        TestList.add("g1_change_does_not_fit", ItemTests::changeDoesNotFit);
        TestList.add("g1_keepsakes_are_no_money", ItemTests::keepsakes);
        TestList.add("g2_emeralds_and_blocks_in_circles", ItemTests::circles);
        TestList.add("g3_buy_and_sell_the_same", ItemTests::sameGoods);
        TestList.add("g_prices_with_discount_and_demand", ItemTests::prices);
    }

    private static List<ItemStack> withContent(Scene scene) {
        ItemStack bundle = new ItemStack(Items.BUNDLE), book = new ItemStack(Items.WRITTEN_BOOK), map = new ItemStack(Items.FILLED_MAP);
        bundle.set(DataComponents.BUNDLE_CONTENTS, new BundleContents(List.of(new ItemStack(Items.DIAMOND, 5), InventoryTests.named("In the bundle"))));
        book.set(DataComponents.WRITTEN_BOOK_CONTENT, new WrittenBookContent(Filterable.passThrough("Title"), "Author", 1, List.of(Filterable.passThrough(Component.literal("Page"))), true));
        map.set(DataComponents.MAP_ID, new MapId(4711));
        ItemStack enchanted = new ItemStack(Items.DIAMOND_SWORD);
        enchanted.enchant(scene.level.registryAccess().registryOrThrow(Registries.ENCHANTMENT).getHolderOrThrow(Enchantments.SHARPNESS), 5);
        return List.of(box(new ItemStack(Items.NETHERITE_INGOT, 64)), bundle, book, map, enchanted);
    }

    /** Sold, bought and swapped: the content stays complete and never exists twice. */
    private static void content(Scene scene) {
        Bot bot = scene.bot();
        for (ItemStack item : withContent(scene)) {
            scene.villager("minecraft:farmer", 1, of(offer(item.getItem(), 1, new ItemStack(Items.EMERALD, 5)), offer(Items.EMERALD, 5, item.copy()), offer(item.getItem(), 1, new ItemStack(Items.DIAMOND))));
            bot.player().getInventory().clearContent();
            bot.set(20, item.copy()).set(21, item.copy()).set(9, new ItemStack(Items.EMERALD, 10));
            scene.open(bot);
            scene.trade("sell " + item, bot, TradeReason.OK, line(bot, 0, 1, use(bot, 20, 1)));
            scene.trade("buy " + item, bot, TradeReason.OK, line(bot, 1, 2));
            scene.trade("swap and buy " + item, bot, TradeReason.OK, line(bot, 2, 1, use(bot, 21, 1)), line(bot, 1, 1));
            scene.step("close", bot::close);
            scene.removeMerchants();
        }
    }

    private static UUID uuid(ItemStack backpack) {
        Object wrapper = Mods.call(Mods.type("net.p3pp3rf1y.sophisticatedbackpacks.backpack.wrapper.BackpackWrapper"), "fromStack", backpack);
        return ((java.util.Optional<?>) Mods.call(wrapper, "getContentsUuid")).map(UUID.class::cast).orElse(null);
    }

    /** The content of a backpack lies in the world save, the item only has a key to it. */
    private static void backpacks(Scene scene) {
        Bot bot = scene.bot();
        ItemStack[] packs = new ItemStack[3];
        Set<UUID> keys = new HashSet<>();
        for (int i = 0; i < packs.length; i++) {
            packs[i] = new ItemStack(Mods.item("sophisticatedbackpacks:backpack"));
            Object wrapper = Mods.call(Mods.type("net.p3pp3rf1y.sophisticatedbackpacks.backpack.wrapper.BackpackWrapper"), "fromStack", packs[i]);
            Object handler = Mods.call(wrapper, "getInventoryHandler");
            Mods.call(handler, "setStackInSlot", 0, new ItemStack(Items.DIAMOND, 10 + i));
            check(uuid(packs[i]) != null && keys.add(uuid(packs[i])), "backpack " + i + " has its own key");
            bot.set(20 + i, packs[i]);
        }
        scene.villager("minecraft:farmer", 1, of(offer(packs[0].getItem(), 1, new ItemStack(Items.EMERALD, 5)), offer(Items.EMERALD, 1, new ItemStack(Items.BREAD)), offer(packs[0].getItem(), 1, new ItemStack(packs[0].getItem()))));
        scene.open(bot);
        scene.trade("sell the second one", bot, TradeReason.OK, line(bot, 0, 1, use(bot, 21, 1)), line(bot, 1, 2));
        scene.trade("swap the first one for a new one", bot, TradeReason.OK, line(bot, 2, 1, use(bot, 20, 1)));
        Set<UUID> left = new HashSet<>();
        int count = 0;
        for (int i = 0; i < 36; i++) if (bot.item(i).is(packs[0].getItem())) {
            count++;
            UUID key = uuid(bot.item(i));
            check(key == null || left.add(key), "two backpacks with the same key");
        }
        same(count, 2, "backpacks");
        check(left.contains(uuid(packs[2])), "the third one kept its key");
        Object wrapper = Mods.call(Mods.type("net.p3pp3rf1y.sophisticatedbackpacks.backpack.wrapper.BackpackWrapper"), "fromStack", bot.item(22));
        same(((ItemStack) Mods.call(Mods.call(wrapper, "getInventoryHandler"), "getStackInSlot", 0)).getCount(), 12, "content of the third one");
    }

    private static void stackSizes(Scene scene) {
        Bot bot = scene.bot();
        ItemStack big = new ItemStack(Items.STICK, 99), eggs = new ItemStack(Items.EGG, 40);
        big.set(DataComponents.MAX_STACK_SIZE, 99);
        for (int i = 0; i < 4; i++) bot.set(9 + i, big.copy());
        bot.set(13, new ItemStack(Items.EMERALD, 64)).set(14, new ItemStack(Items.EMERALD_BLOCK, 64)).set(15, new ItemStack(Items.STICK, 64));
        scene.villager("minecraft:farmer", 1, of(offer(Items.STICK, 64, new ItemStack(Items.EMERALD)), offer(Items.EMERALD, 1, big), offer(Items.EMERALD, 1, eggs), offer(Items.EMERALD, 2, new ItemStack(Items.DIAMOND_SWORD, 3)),
            offer(Items.EMERALD, 1, new ItemStack(Items.ENDER_PEARL, 16))));
        scene.open(bot);
        scene.trade("sticks of two kinds in one trade", bot, TradeReason.OK, line(bot, 0, 4, use(bot, 9, 99), use(bot, 10, 93), use(bot, 15, 64)));
        scene.trade("stacks of 99", bot, TradeReason.OK, line(bot, 1, 2));
        scene.trade("eggs, 16 per slot", bot, TradeReason.OK, line(bot, 2, 2));
        scene.trade("three swords per bundle", bot, TradeReason.OK, line(bot, 3, 2));
        scene.trade("too many swords", bot, TradeReason.INVENTORY_FULL, line(bot, 3, 10));
        scene.trade("pearls", bot, TradeReason.OK, line(bot, 4, 1));
    }

    private static void special(Scene scene) {
        Bot bot = scene.customer();
        ItemStack worn = new ItemStack(Items.DIAMOND_SWORD);
        worn.setDamageValue(1500);
        List<ItemStack> swords = List.of(new ItemStack(Items.DIAMOND_SWORD), worn, InventoryTests.named("Mine"), withContent(scene).getLast());
        for (int chosen = 0; chosen < swords.size(); chosen++) {
            for (int i = 0; i < swords.size(); i++) bot.set(20 + i, swords.get(i).copy());
            scene.trade("sword " + chosen, bot, TradeReason.OK, line(bot, SWORD_TO_BOW, 1, use(bot, 20 + chosen, 1)));
            for (int i = 0; i < swords.size(); i++) check(i == chosen ? !bot.item(20 + i).is(Items.DIAMOND_SWORD) : ItemStack.matches(bot.item(20 + i), swords.get(i)), "sword " + i + " after selling " + chosen);
        }
    }

    /** Swords with sockets and a rarity: sold and bought with everything on them, and never the wrong one. */
    private static void apotheosis(Scene scene) {
        Bot bot = scene.bot();
        for (int sockets = 1; sockets <= 3; sockets++) {
            String command = "item replace entity @s inventory." + (sockets + 5) + " with diamond_sword[apotheosis:sockets=" + sockets + ",apotheosis:rarity=\"apotheosis:" + List.of("common", "epic", "mythic").get(sockets - 1) + "\"]";
            bot.player().getServer().getCommands().performPrefixedCommand(bot.player().createCommandSourceStack().withPermission(4), command);
            check(bot.item(sockets + 14).getComponentsPatch().size() == 2, "sword with sockets: " + bot.item(sockets + 14).getComponentsPatch());
        }
        ItemStack[] swords = {bot.item(15).copy(), bot.item(16).copy(), bot.item(17).copy()};
        scene.villager("minecraft:farmer", 1, of(offer(Items.DIAMOND_SWORD, 1, new ItemStack(Items.EMERALD, 5)), offer(Items.EMERALD, 5, swords[2].copy())));
        scene.open(bot);
        var second = bot.request(List.of(line(bot, 0, 1, use(bot, 16, 1))));
        bot.set(16, swords[2].copy()).set(17, swords[1].copy());
        scene.expect("the sword with three sockets is in its slot now", bot, second, TradeReason.ITEMS_MOVED);
        scene.trade("sell the one with two sockets", bot, TradeReason.OK, line(bot, 0, 1, use(bot, 17, 1)));
        check(ItemStack.matches(bot.item(15), swords[0]) && ItemStack.matches(bot.item(16), swords[2]), "the others are unchanged");
        scene.trade("buy one with three sockets", bot, TradeReason.OK, line(bot, 1, 1));
        same((int) bot.player().getInventory().items.stream().filter(stack -> ItemStack.matches(stack, swords[2])).count(), 2, "swords with three sockets");
    }

    /** Scene checks this after every step; here once more by changing every single stack. */
    private static void noSharedStacks(Scene scene) {
        Bot bot = scene.customer();
        scene.trade("everything at once", bot, TradeReason.OK, line(bot, SELL_WHEAT, 3, use(bot, 9, 60)), line(bot, BUY_SWORDS, 1), line(bot, BUY_NAMED, 3), line(bot, BUY_BOX, 2), line(bot, BUY_BREAD, 11), line(bot, BLOCK_TO_EMERALDS, 1, use(bot, 12, 1)));
        String offers = bot.offers().stream().map(Deals::text).toList().toString();
        for (int i = 0; i < 36; i++) {
            if (bot.item(i).isEmpty()) continue;
            ItemStack[] others = new ItemStack[36];
            for (int j = 0; j < 36; j++) others[j] = bot.item(j).copy();
            bot.item(i).set(DataComponents.CUSTOM_NAME, Component.literal("changed"));
            bot.item(i).grow(1);
            for (int j = 0; j < 36; j++) if (j != i) check(ItemStack.matches(others[j], bot.item(j)), "slot " + j + " changed with slot " + i);
            bot.set(i, others[i]);
        }
        same(bot.offers().stream().map(Deals::text).toList().toString(), offers, "offers");
        // The preview works on copies too: throwing it away leaves the inventory alone.
        String before = Ledger.of(bot.player()).toString();
        InventoryDraft draft = TradePlan.create(Currency.current(), bot.offers(), java.util.Set.of(), bot.player().getInventory().items, List.of(line(bot, BUY_BREAD, 1))).slots();
        for (int i = 0; i < draft.size(); i++) draft.get(i).setCount(1);
        same(Ledger.of(bot.player()).toString(), before, "inventory after changing a draft");
    }

    /** Every price from 1 to 64 with every mix of emeralds and blocks. */
    private static void change(Scene scene) {
        Bot bot = scene.bot();
        for (int price = 1; price <= 64; price += price < 20 ? 1 : 11) {
            scene.villager("minecraft:farmer", 1, of(new MerchantOffer(new ItemCost(Items.EMERALD, price), new ItemStack(Items.APPLE), 1000, 0, 0)));
            bot.player().getInventory().clearContent();
            scene.open(bot);
            for (int emeralds = 0; emeralds <= 20; emeralds++) for (int blocks = 0; blocks <= 8; blocks++) {
                bot.player().getInventory().clearContent();
                bot.set(3, new ItemStack(Items.EMERALD, emeralds)).set(17, new ItemStack(Items.EMERALD_BLOCK, blocks));
                boolean enough = emeralds + 9 * blocks >= price;
                scene.trade(price + " paid with " + emeralds + " emeralds and " + blocks + " blocks", bot, enough ? TradeReason.OK : TradeReason.NOT_ENOUGH_MONEY, line(bot, 0, 1));
                if (enough) same(Ledger.of(bot.player()).money(), (long) emeralds + 9 * blocks - price, "money left");
            }
            scene.step("close", bot::close);
            scene.removeMerchants();
        }
    }

    private static void changeDoesNotFit(Scene scene) {
        Bot bot = scene.customer();
        bot.player().getInventory().clearContent();
        bot.set(9, new ItemStack(Items.EMERALD_BLOCK, 2)).set(10, new ItemStack(Items.CAKE)).set(11, new ItemStack(Items.BREAD, 50));
        bot.fill(new ItemStack(Items.DIRT));
        scene.trade("the bread fits, the change does not", bot, TradeReason.INVENTORY_FULL, line(bot, BUY_BREAD, 1));
        bot.set(9, new ItemStack(Items.EMERALD_BLOCK, 1));
        scene.trade("the last block makes room for the change", bot, TradeReason.OK, line(bot, BUY_BREAD, 1));
        scene.trade("the payout does not fit", bot, TradeReason.OK, line(bot, SELL_BREAD, 1, use(bot, 11, 12)));
        bot.set(9, new ItemStack(Items.EMERALD, 64));
        scene.trade("the payout really does not fit", bot, TradeReason.INVENTORY_FULL, line(bot, SELL_BREAD, 1, use(bot, 11, 12)));
    }

    private static void keepsakes(Scene scene) {
        Bot bot = scene.customer();
        ItemStack named = new ItemStack(Items.EMERALD, 64);
        named.set(DataComponents.CUSTOM_NAME, Component.literal("From grandpa"));
        bot.player().getInventory().clearContent();
        bot.set(9, named).set(10, new ItemStack(Items.EMERALD, 3));
        scene.trade("not enough without the keepsake", bot, TradeReason.NOT_ENOUGH_MONEY, line(bot, BUY_CAKE, 1));
        scene.trade("enough", bot, TradeReason.OK, line(bot, BUY_BREAD, 3));
        check(ItemStack.matches(bot.item(9), named), "the keepsake is still there");
    }

    private static void circles(Scene scene) {
        Bot bot = scene.customer();
        bot.player().getInventory().clearContent();
        bot.set(9, new ItemStack(Items.EMERALD, 60)).set(10, new ItemStack(Items.EMERALD_BLOCK, 7));
        for (int i = 0; i < 1000; i++) {
            bot.offers().forEach(MerchantOffer::resetUses);
            int[] used = new int[36];
            boolean toBlock = i % 2 == 0;
            var there = picked(bot, toBlock ? EMERALDS_TO_BLOCK : BLOCK_TO_EMERALDS, 1 + i % 3, used);
            scene.trade("change " + i, bot, TradeReason.OK, there);
        }
        for (int i = 0; i < 200; i++) {
            bot.offers().forEach(MerchantOffer::resetUses);
            int[] used = new int[36];
            var a = picked(bot, EMERALDS_TO_BLOCK, 2, used);
            var b = picked(bot, BLOCK_TO_EMERALDS, 2, used);
            if (a != null && b != null) scene.trade("both ways in one trade " + i, bot, TradeReason.OK, a, b);
        }
        same(Ledger.of(bot.player()).money(), 60L + 63, "money after 1200 trades");
    }

    /** Buying and selling bread in one trade: only bread the player had before can be sold. */
    private static void sameGoods(Scene scene) {
        Bot bot = scene.customer();
        bot.player().getInventory().clearContent();
        bot.set(9, new ItemStack(Items.BREAD, 12));
        scene.trade("the sold bread pays for new bread", bot, TradeReason.OK, line(bot, SELL_BREAD, 1, use(bot, 9, 12)), line(bot, BUY_BREAD, 1));
        same(Ledger.of(bot.player()).toString(), "{minecraft:bread=6}", "left");
        scene.trade("sell bread that is only bought in the same trade", bot, TradeReason.ITEMS_MISSING, line(bot, BUY_BREAD, 1), line(bot, SELL_BREAD, 1, use(bot, 9, 12)));
    }

    private static void prices(Scene scene) {
        Bot bot = scene.customer();
        for (int difference = -10; difference <= 10; difference++) for (int demand : new int[] {0, 20, 200}) {
            Scene.stock(bot);
            bot.set(25, new ItemStack(Items.EMERALD_BLOCK, 64)).set(26, new ItemStack(Items.WHEAT, 64));
            scene.merchants.clear();
            bot.close();
            scene.level.getEntitiesOfClass(net.minecraft.world.entity.npc.Villager.class, bot.player().getBoundingBox().inflate(6)).forEach(net.minecraft.world.entity.Entity::discard);
            var wheat = new MerchantOffer(new ItemCost(Items.WHEAT, 20), java.util.Optional.empty(), new ItemStack(Items.EMERALD), 0, 16, 2, 0.05F, demand);
            var cake = new MerchantOffer(new ItemCost(Items.EMERALD, 4), java.util.Optional.empty(), new ItemStack(Items.CAKE), 0, 16, 2, 0.2F, demand);
            scene.villager("minecraft:farmer", 1, of(wheat, cake));
            scene.open(bot);
            wheat.setSpecialPriceDiff(difference);
            cake.setSpecialPriceDiff(difference);
            scene.trade("difference " + difference + ", demand " + demand, bot, TradeReason.OK, picked(bot, 0, 1, new int[36]), line(bot, 1, 2));
        }
    }
}

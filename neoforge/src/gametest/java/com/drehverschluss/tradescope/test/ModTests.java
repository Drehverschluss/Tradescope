package com.drehverschluss.tradescope.test;

import static com.drehverschluss.tradescope.test.Deals.*;
import static com.drehverschluss.tradescope.test.Scene.check;
import static com.drehverschluss.tradescope.test.Scene.same;

import com.drehverschluss.tradescope.network.TradeRequest;
import com.drehverschluss.tradescope.trade.TradeReason;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.level.GameRules;
import net.neoforged.neoforge.event.entity.player.TradeWithVillagerEvent;

/** H and the server side of K: other mods interfere with a trade. */
final class ModTests {
    private ModTests() {}

    static void register() {
        TestList.add("h1_gives_items", scene -> { scene.foreign(new ItemStack(Items.DIAMOND), 5); interfering(scene, false, event -> event.getEntity().getInventory().add(new ItemStack(Items.DIAMOND))); });
        TestList.add("h1_takes_items", scene -> { scene.foreign(new ItemStack(Items.COBBLESTONE), -5); interfering(scene, false, event -> event.getEntity().getInventory().getItem(14).shrink(1)); });
        TestList.add("h1_closes_the_menu", scene -> interfering(scene, true, event -> event.getEntity().closeContainer()));
        TestList.add("h1_opens_another_menu", scene -> interfering(scene, true, event -> event.getEntity().openMenu(new SimpleMenuProvider((id, inventory, player) -> ChestMenu.threeRows(id, inventory), Component.literal("Chest")))));
        TestList.add("h1_throws_an_exception", scene -> interfering(scene, false, event -> { throw new IllegalStateException("on purpose"); }));
        TestList.add("h1_kills_the_player", scene -> {
            scene.level.getGameRules().getRule(GameRules.RULE_KEEPINVENTORY).set(Mods.loaded("tombstone") || Mods.loaded("quark"), null);
            interfering(scene, true, event -> {
                event.getEntity().kill();
                Mods.removeGifts(event.getEntity());
            });
        });
        TestList.add("h1_removes_the_merchant", scene -> interfering(scene, true, event -> ((Villager) event.getAbstractVillager()).discard()));
        TestList.add("h1_empties_the_offers", ModTests::emptiesOffers);
        TestList.add("h1_sends_the_same_request_again", ModTests::again);
        TestList.add("h1_disconnects_the_player", ModTests::disconnects);
        TestList.addWith("reliquified_artifacts", "h1_villager_hat", ModTests::villagerHat);
        TestList.addWith("tombstone", "h1_grave_guardian_levels_up", ModTests::graveGuardian);
        TestList.addWith("inventorysorter", "k3_inventory_sorter", ModTests::sorter);
        TestList.addWith("inventorysorter", "k7_inventory_sorter_invalid_slots", ModTests::sorterInvalid);
        TestList.addWith("trashslot", "k3_trash_slot", ModTests::trashSlot);
        TestList.addWith("quark", "k3_quark_sorting", ModTests::quark);
        TestList.addWith("sophisticatedbackpacks", "k3_backpack_opened", ModTests::backpackOpened);
    }

    /** Five bundles, and another mod does something at each one. The player has paid, so everything must be booked. */
    private static void interfering(Scene scene, boolean ends, Consumer<TradeWithVillagerEvent> what) {
        Bot bot = scene.customer();
        TradeRequest request = bot.request(List.of(line(bot, SELL_WHEAT, 3, use(bot, 9, 60)), line(bot, BUY_BREAD, 2)));
        List<MerchantOffer> offers = List.copyOf(bot.offers());
        TestMod.onTrade = what;
        scene.step("trade", () -> bot.send(request));
        TestMod.onTrade = event -> {};
        same(offers.get(SELL_WHEAT).getUses() + " " + offers.get(BUY_BREAD).getUses(), "3 2", "booked");
        check(bot.client.answers.getLast().reason().ok(), "answered");
        scene.step("the request again", () -> bot.send(request));
        same(offers.get(SELL_WHEAT).getUses(), 3, "booked once");
        if (!ends) scene.trade("the next trade works", bot, TradeReason.OK, line(bot, BUY_CAKE, 1));
    }

    private static void emptiesOffers(Scene scene) {
        Bot bot = scene.customer();
        MerchantOffer wheat = bot.offers().get(SELL_WHEAT);
        TestMod.onTrade = event -> event.getAbstractVillager().getOffers().clear();
        Ledger before = scene.count(false);
        bot.send(bot.request(List.of(line(bot, SELL_WHEAT, 3, use(bot, 9, 60)))));
        same(wheat.getUses(), 3, "booked");
        String wrong = Ledger.compare(before, scene.count(false), List.of(new Ledger.Booked(wheat.getCostA(), wheat.getCostB(), wheat.getResult(), 3)), null);
        check(wrong == null, "offers emptied: " + wrong);
    }

    private static void again(Scene scene) {
        Bot bot = scene.customer();
        TradeRequest request = bot.request(List.of(line(bot, SELL_WHEAT, 1, use(bot, 9, 20)), line(bot, BUY_BREAD, 1)));
        TestMod.onTrade = event -> bot.send(request);
        scene.step("trade", () -> bot.send(request));
        same(bot.offers().get(SELL_WHEAT).getUses() + " " + bot.offers().get(BUY_BREAD).getUses(), "1 1", "booked");
    }

    private static void disconnects(Scene scene) {
        Bot bot = scene.customer();
        TradeRequest request = bot.request(List.of(line(bot, SELL_WHEAT, 3, use(bot, 9, 60)), line(bot, BUY_CAKE, 1)));
        TestMod.onTrade = event -> { if (bot.online()) bot.disconnect(); };
        scene.step("the player is thrown out in the middle, then comes back", () -> { bot.send(request); bot.join(); });
        same(Ledger.of(bot.player()).count(Items.CAKE), 1L, "cakes");
    }

    /** Rank 5, everything unlocked: half of the trades use no stock, and up to 3 results more. */
    static ItemStack hat(Bot bot, double discount) {
        ItemStack hat = new ItemStack(Mods.item("artifacts:villager_hat"));
        Object data = Mods.call(hat.getItem(), "getRelicData", bot.player(), hat);
        Mods.call(Mods.call(data, "getLevelingData"), "setRank", 5);
        Mods.call(Mods.call(data, "getLevelingData"), "setLevel", 10);
        Object ability = Mods.call(Mods.call(data, "getAbilitiesData"), "getAbilityData", "trade_surge");
        Mods.call(Mods.call(ability, "getResearchData"), "setLockOpen", true);
        Mods.call(Mods.call(ability, "getResearchData"), "setResearched", true);
        for (String part : new String[] {"preserve", "multicast"}) Mods.call(Mods.call(ability, "getRankModifierData", part), "setEnabled", true);
        Mods.call(Mods.call(ability, "getStatData", "discount"), "setOverrideValue", discount);
        Mods.call(Mods.call(ability, "getStatData", "preserve_chance"), "setOverrideValue", 0.5);
        Mods.call(Mods.call(ability, "getStatData", "multicast"), "setOverrideValue", 3.0);
        return hat;
    }

    /** Discount, saved stock and bonus items from the hat of Reliquified Artifacts, all of them turned up. */
    private static void villagerHat(Scene scene) {
        Bot bot = scene.bot();
        ItemStack hat = hat(bot, 0.5);
        Object curios = ((java.util.Optional<?>) Mods.call(Mods.type("top.theillusivec4.curios.api.CuriosApi"), "getCuriosInventory", bot.player())).orElseThrow();
        Mods.call(curios, "setEquippedCurio", "head", 0, hat);
        int saved = 0;
        long bonus = 0;
        for (int i = 0; i < 40; i++) {
            Villager villager = scene.villager();
            Scene.stock(bot);
            bot.open(villager);
            var offers = bot.offers();
            long price = offers.get(BUY_CAKE).getCostA().getCount(), wheat = offers.get(SELL_WHEAT).getCostA().getCount();
            Ledger before = Ledger.of(bot.player());
            same(bot.trade(line(bot, BUY_CAKE, 3), line(bot, SELL_WHEAT, 2, use(bot, 9, (int) wheat * 2))), TradeReason.OK, "trade with the hat");
            Ledger after = Ledger.of(bot.player());
            same(before.count(Items.WHEAT) - after.count(Items.WHEAT), 2 * wheat, "wheat paid");
            long extraMoney = after.money() - (before.money() - 3 * price + 2), extraCakes = after.count(Items.CAKE) - 3;
            check(extraMoney >= 0 && extraCakes >= 0, "the hat took something: " + extraMoney + " emeralds, " + extraCakes + " cakes");
            bonus += extraMoney + extraCakes;
            saved += 5 - offers.get(BUY_CAKE).getUses() - offers.get(SELL_WHEAT).getUses();
            bot.close();
            scene.removeMerchants();
            scene.clearGround();
        }
        TestMod.LOG.info("[INFO] villager hat: {} bundles saved, {} bonus items", saved, bonus);
        check(saved > 0, "the hat did nothing");
        Mods.call(curios, "setEquippedCurio", "head", 0, ItemStack.EMPTY);
    }

    /** It levels up in the middle of a trade, gets new offers and sorts them. */
    private static void graveGuardian(Scene scene) {
        Bot bot = scene.bot();
        scene.mob("tombstone:grave_guardian");
        scene.open(bot);
        int before = bot.offers().size(), trades = 0;
        for (int round = 0; round < 60 && bot.offers().size() == before; round++) {
            for (int i = 0; i < bot.offers().size() && bot.offers().size() == before; i++) {
                MerchantOffer offer = bot.offers().get(i);
                int bundles = Math.min(3, offer.getMaxUses() - offer.getUses());
                if (bundles <= 0) { offer.resetUses(); continue; }
                bot.player().getInventory().clearContent();
                int slot = 9;
                for (ItemStack cost : new ItemStack[] {offer.getCostA(), offer.getCostB()}) for (int left = cost.getCount() * bundles; left > 0; left -= cost.getMaxStackSize()) bot.set(slot++, cost.copyWithCount(Math.min(left, cost.getMaxStackSize())));
                bot.tick();
                same(scene.trade(text(offer), bot, bot.request(List.of(picked(bot, i, bundles, new int[36])))), TradeReason.OK, text(offer));
                trades++;
            }
        }
        TestMod.LOG.info("[INFO] grave guardian: {} trades, offers {} -> {}", trades, before, bot.offers().size());
    }

    // ---------------------------------------------------------------- sorting and deleting

    private static void sorter(Scene scene) {
        Bot bot = scene.customer();
        bot.set(20, InventoryTests.named("A")).set(25, InventoryTests.named("B"));
        for (int slot : new int[] {3, 15, 35}) {
            TradeRequest request = bot.request(List.of(line(bot, SWORD_TO_BOW, 1, use(bot, 20, 1)), line(bot, COBBLE_TO_CLAY, 1, picked(bot, COBBLE_TO_CLAY, 1, new int[36]).slots().toArray(com.drehverschluss.tradescope.trade.SlotUse[]::new))));
            scene.step("sorted at slot " + slot, () -> Mods.sort(bot, slot));
            TradeReason reason = scene.trade("trade in the tick of the sorting", bot, request);
            check(reason.ok() || reason == TradeReason.ITEMS_MOVED || reason == TradeReason.ITEMS_MISSING, "refused with " + reason);
            for (int i = 9; i < 36; i++) if (i != 20 && i != 25 && bot.item(i).is(Items.DIAMOND_SWORD)) { ItemStack sword = bot.item(i); bot.set(i, bot.item(20)); bot.set(20, sword); }
            if (!bot.item(20).is(Items.DIAMOND_SWORD)) bot.set(20, InventoryTests.named("C" + slot));
        }
        scene.step("vanilla fills the payment slots", () -> bot.selectOffer(COBBLE_TO_CLAY));
        for (int slot : new int[] {0, 1, 2}) scene.step("sorted at the hidden slot " + slot, () -> Mods.sort(bot, slot));
        scene.trade("then a trade", bot, TradeReason.OK, line(bot, BUY_CAKE, 1));
        scene.step("close", bot::close);
    }

    private static void sorterInvalid(Scene scene) {
        Bot bot = scene.customer();
        for (int slot : new int[] {-1, 39, 40, 9999}) scene.step("slot " + slot, () -> {
            try {
                Mods.sort(bot, slot);
            } catch (RuntimeException e) {
                TestMod.LOG.info("[FOREIGN] Inventory Sorter, slot {}: {}", slot, e.toString());
            }
        });
        scene.trade("the menu still works", bot, TradeReason.OK, line(bot, BUY_CAKE, 1));
    }

    private static void trashSlot(Scene scene) {
        Bot bot = scene.customer();
        TradeRequest request = bot.request(List.of(line(bot, SELL_WHEAT, 1, use(bot, 9, 20))));
        scene.foreign(new ItemStack(Items.WHEAT), -64);
        scene.step("delete the wheat on the table", () -> Mods.delete(bot, 3, false));
        same(Mods.trash(bot).getCount(), 64, "in the trash");
        scene.expect("sell what is in the trash", bot, request, TradeReason.ITEMS_MOVED);
        scene.foreign(new ItemStack(Items.WHEAT), -50);
        scene.step("delete all the other wheat", () -> Mods.delete(bot, 4, true));
        // the hidden slots, only reachable with forged packets
        scene.step("vanilla picks an offer", () -> bot.selectOffer(COBBLE_TO_CLAY));
        scene.foreign(new ItemStack(Items.CLAY_BALL, 5), -1);
        scene.step("delete the result: it counts as taken and paid", () -> Mods.delete(bot, 2, false));
        scene.trade("then a trade", bot, TradeReason.OK, line(bot, BUY_CAKE, 1));
        scene.step("invalid slot", () -> Mods.delete(bot, 99, false));
    }

    private static void quark(Scene scene) {
        Bot bot = scene.customer();
        bot.set(30, new ItemStack(Items.WHEAT, 30)).set(20, InventoryTests.named("A")).set(25, InventoryTests.named("B"));
        for (boolean player : new boolean[] {true, false}) {
            TradeRequest request = bot.request(List.of(line(bot, SELL_WHEAT, 1, picked(bot, SELL_WHEAT, 1, new int[36]).slots().toArray(com.drehverschluss.tradescope.trade.SlotUse[]::new))));
            scene.step("sorted by Quark", () -> Mods.call(Mods.type("org.violetmoon.quark.base.handler.SortingHandler"), "sortContainer", bot.player(), player));
            scene.trade("trade in the tick of the sorting", bot, request);
        }
    }

    /** The key of Sophisticated Backpacks opens the backpack in the slot and so ends the trade. */
    private static void backpackOpened(Scene scene) {
        Bot bot = scene.customer();
        bot.set(20, new ItemStack(Mods.item("sophisticatedbackpacks:backpack")));
        TradeRequest request = bot.request(List.of(line(bot, SELL_WHEAT, 1, use(bot, 9, 20))));
        bot.send((net.minecraft.network.protocol.common.custom.CustomPacketPayload) Mods.create("net.p3pp3rf1y.sophisticatedbackpacks.network.BackpackOpenPayload", 20, "", "main"));
        check(!(bot.player().containerMenu instanceof net.minecraft.world.inventory.MerchantMenu), "the backpack is open");
        int answers = bot.client.answers.size();
        bot.send(request);
        bot.read();
        same(bot.client.answers.get(answers).reason(), TradeReason.MENU_CLOSED, "trade behind the open backpack");
        same(scene.merchants.getFirst().getOffers().get(SELL_WHEAT).getUses(), 0, "booked");
        check(scene.merchants.getFirst().getTradingPlayer() == null, "the merchant is free again");
    }
}

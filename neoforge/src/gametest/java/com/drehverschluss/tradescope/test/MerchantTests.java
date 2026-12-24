package com.drehverschluss.tradescope.test;

import static com.drehverschluss.tradescope.test.Deals.*;
import static com.drehverschluss.tradescope.test.Scene.check;
import static com.drehverschluss.tradescope.test.Scene.same;

import com.drehverschluss.tradescope.network.TradeRequest;
import com.drehverschluss.tradescope.trade.TradeReason;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.npc.VillagerProfession;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;

/** E: the merchant disappears, changes or is shared. An old merchant in an open menu must never be usable. */
final class MerchantTests {
    private MerchantTests() {}

    static void register() {
        TestList.add("e1_killed", scene -> gone(scene, Villager::kill));
        TestList.add("e1_removed", scene -> gone(scene, Entity::discard));
        TestList.add("e1_unloaded", scene -> gone(scene, villager -> villager.remove(Entity.RemovalReason.UNLOADED_TO_CHUNK)));
        TestList.add("e1_turned_into_a_zombie", scene -> gone(scene, villager -> villager.convertTo(EntityType.ZOMBIE_VILLAGER, false).discard()));
        TestList.add("e1_other_profession", MerchantTests::profession);
        TestList.add("e2_block_without_cleaning_up", MerchantTests::carelessBlock);
        TestList.addWith("easy_villagers", "e2_trader_block_broken", scene -> blockGone(scene, (block, pos) -> scene.level.destroyBlock(pos, false)));
        TestList.addWith("easy_villagers", "e2_villager_taken_out", scene -> blockGone(scene, (block, pos) -> Mods.call(block, "removeVillager")));
        TestList.addWith("easy_villagers", "e2_villager_exchanged", scene -> blockGone(scene, (block, pos) -> Mods.call(block, "setVillager", Mods.call(block, "removeVillager"))));
        TestList.addWith("easy_villagers", "e3_trader_block_replaced_by_the_same", scene -> blockGone(scene, (block, pos) -> {
            var data = block.saveWithFullMetadata(scene.level.registryAccess());
            var state = block.getBlockState();
            scene.level.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
            scene.level.setBlock(pos, state, 3);
            scene.level.getBlockEntity(pos).loadWithComponents(data, scene.level.registryAccess());
        }));
        TestList.addWith("easy_villagers", "e2_villager_picked_up", MerchantTests::pickedUp);
        TestList.addWith("easy_villagers", "e2_trader_block_works", MerchantTests::traderBlock);
        TestList.addWith("easy_villagers", "e4_two_players_at_the_block", MerchantTests::twoAtTheBlock);
        TestList.add("e4_two_players", MerchantTests::twoPlayers);
        TestList.add("e5_reroll_around_a_trade", MerchantTests::reroll);
        TestList.add("e5_reroll_with_offers_without_experience", MerchantTests::rerollWithoutExperience);
        TestList.add("e6_restock_during_a_trade", MerchantTests::restock);
        TestList.add("e6_vanilla_gives_the_result_for_free", MerchantTests::vanillaRestock);
        TestList.add("b5_vanilla_loses_goods_without_room", MerchantTests::vanillaWithoutRoom);
        TestList.add("e_client_without_tradescope", MerchantTests::withoutTradescope);
        TestList.add("e_like_vanilla", MerchantTests::likeVanilla);
        for (String type : new String[] {"minecraft:wandering_trader", "goblintraders:goblin_trader", "goblintraders:vein_goblin_trader", "tombstone:grave_guardian"}) {
            TestList.addWith(type.substring(0, type.indexOf(':')), "e_all_offers_of_" + type.replace(':', '_'), scene -> { scene.mob(type); allOffers(scene); });
        }
        for (String profession : new String[] {"minecraft:farmer", "minecraft:librarian", "minecraft:armorer", "minecraft:fletcher", "morevillagers:hunter", "morevillagers:miner", "morevillagers:engineer"}) {
            TestList.addWith(profession.substring(0, profession.indexOf(':')), "e_all_offers_of_" + profession.replace(':', '_'), scene -> { scene.villager(profession, 5, null); allOffers(scene); });
        }
    }

    private static void refusedNow(Scene scene, Bot bot, TradeRequest request, Villager old) {
        int uses = old.getOffers().stream().mapToInt(MerchantOffer::getUses).sum();
        TradeReason reason = scene.trade("trade with the old merchant", bot, request);
        check(!reason.ok(), "the old merchant still trades");
        check(!bot.reroll().ok(), "the old merchant still rolls new offers");
        same(old.getOffers().stream().mapToInt(MerchantOffer::getUses).sum(), uses, "stock of the old merchant");
        bot.tick();
        check(!scene.trade("a tick later", bot, request).ok(), "the old merchant trades a tick later");
    }

    private static void gone(Scene scene, Consumer<Villager> how) {
        Bot bot = scene.customer();
        Villager villager = (Villager) scene.merchants.getFirst();
        TradeRequest request = bot.request(List.of(line(bot, SELL_WHEAT, 1, use(bot, 9, 20))));
        how.accept(villager);
        scene.clearGround();
        refusedNow(scene, bot, request, villager);
    }

    private static void profession(Scene scene) {
        Bot bot = scene.customer();
        Villager villager = (Villager) scene.merchants.getFirst();
        TradeRequest request = bot.request(List.of(line(bot, SELL_WHEAT, 1, use(bot, 9, 20))));
        villager.setVillagerData(villager.getVillagerData().setProfession(VillagerProfession.CLERIC));
        check(!scene.trade("offers of the old profession", bot, request).ok(), "the old offers still count");
    }

    /** A mod that keeps a villager in its block and forgets to end the trade when the block goes away. */
    private static void carelessBlock(Scene scene) {
        Bot bot = scene.bot();
        Scene.stock(bot);
        BlockPos pos = scene.origin.offset(0, 0, 2);
        for (boolean replaced : new boolean[] {false, true}) {
            scene.level.setBlock(pos, Blocks.BARREL.defaultBlockState(), 3);
            Villager villager = EntityType.VILLAGER.create(scene.level);
            villager.setVillagerData(villager.getVillagerData().setProfession(VillagerProfession.FARMER));
            villager.setOffers(Deals.all());
            villager.setPos(pos.getX() + 0.5, pos.getY() + 1, pos.getZ() + 0.5);
            scene.merchants.add(villager);
            check(bot.open(villager), "opened");
            bot.tick();
            scene.trade("while the block is there", bot, TradeReason.OK, line(bot, BUY_BREAD, 1));
            TradeRequest request = bot.request(List.of(line(bot, BUY_BREAD, 1)));
            scene.level.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
            if (replaced) scene.level.setBlock(pos, Blocks.BARREL.defaultBlockState(), 3);
            refusedNow(scene, bot, request, villager);
            scene.level.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
            bot.close();
            scene.merchants.clear();
        }
    }

    private interface BlockChange {
        void apply(BlockEntity block, BlockPos pos);
    }

    private static void blockGone(Scene scene, BlockChange change) {
        Bot bot = scene.bot();
        Scene.stock(bot);
        BlockPos pos = scene.origin.offset(0, 0, 2);
        BlockEntity block = Mods.traderBlock(scene, pos, scene.villager());
        Villager old = Mods.inside(block);
        check(Mods.open(block, bot), "the trader block did not open");
        bot.tick();
        scene.trade("while it is there", bot, TradeReason.OK, line(bot, SELL_WHEAT, 1, use(bot, 9, 20)));
        TradeRequest request = bot.request(List.of(line(bot, SELL_WHEAT, 1, use(bot, 9, 20))));
        change.apply(block, pos);
        scene.clearGround();
        refusedNow(scene, bot, request, old);
        scene.level.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
        scene.clearGround();
    }

    private static void pickedUp(Scene scene) {
        Bot bot = scene.customer(), thief = scene.bot();
        Villager villager = (Villager) scene.merchants.getFirst();
        TradeRequest request = bot.request(List.of(line(bot, SELL_WHEAT, 1, use(bot, 9, 20))));
        Mods.call(Mods.type("de.maxhenkel.easyvillagers.events.VillagerEvents"), "pickUp", villager, thief.player());
        check(!thief.player().getMainHandItem().isEmpty() && villager.isRemoved(), "the other player has the villager");
        // Only for the report: what the vanilla window does with the old villager. Tradescope has no part in this.
        bot.selectOffer(COBBLE_TO_CLAY);
        bot.click(2, 0, ClickType.QUICK_MOVE);
        TestMod.LOG.info("[FOREIGN] vanilla menu, villager picked up in the same tick: {} trades with the old villager", villager.getOffers().get(COBBLE_TO_CLAY).getUses());
        bot.tick();
        bot.selectOffer(BUY_BREAD);
        bot.click(2, 0, ClickType.PICKUP);
        TestMod.LOG.info("[FOREIGN] vanilla menu, villager picked up a tick ago: {} trades with the old villager", villager.getOffers().get(BUY_BREAD).getUses());
        bot.player().containerMenu.setCarried(ItemStack.EMPTY);
        bot.tick();
        refusedNow(scene, bot, request, villager);
    }

    private static void traderBlock(Scene scene) {
        Bot bot = scene.bot();
        Scene.stock(bot);
        BlockPos pos = scene.origin.offset(0, 0, 2);
        BlockEntity block = Mods.traderBlock(scene, pos, scene.villager());
        for (int i = 0; i < 3; i++) {
            check(Mods.open(block, bot), "opened");
            bot.tick();
            scene.trade("sell", bot, TradeReason.OK, line(bot, SELL_WHEAT, 1, use(bot, 9, 20)));
            scene.trade("buy", bot, TradeReason.OK, line(bot, BUY_BREAD, 1));
            bot.player().teleportTo(scene.level, scene.origin.getX() + 0.5, scene.origin.getY(), scene.origin.getZ() - 8, 0, 0);
            scene.trade("too far", bot, TradeReason.TOO_FAR, line(bot, BUY_BREAD, 1));
            bot.goHome();
            scene.step("close", bot::close);
        }
        scene.level.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
        scene.clearGround();
    }

    private static void twoAtTheBlock(Scene scene) {
        Bot first = scene.bot(), second = scene.bot();
        Scene.stock(first);
        Scene.stock(second);
        BlockPos pos = scene.origin.offset(0, 0, 2);
        BlockEntity block = Mods.traderBlock(scene, pos, scene.villager());
        check(Mods.open(block, first), "opened");
        check(!Mods.open(block, second), "the second player got the merchant too");
        TradeRequest request = first.request(List.of(line(first, SELL_WHEAT, 1, use(first, 9, 20))));
        scene.expect("second player with the request of the first", second, request, TradeReason.MENU_CLOSED);
        scene.expect("first player", first, request, TradeReason.OK);
        scene.step("close", first::close);
        check(Mods.open(block, second), "now the second one");
        second.tick();
        check(!scene.trade("the first one again", first, request).ok(), "the first player still trades");
        scene.trade("the second one", second, TradeReason.OK, line(second, SELL_WHEAT, 1, use(second, 9, 20)));
        scene.level.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
        scene.clearGround();
    }

    private static void twoPlayers(Scene scene) {
        Bot first = scene.customer(), second = scene.bot();
        Scene.stock(second);
        Villager villager = (Villager) scene.merchants.getFirst();
        check(!second.open(villager), "the second player got the merchant too");
        TradeRequest request = first.request(List.of(line(first, BUY_CAKE, 1)));
        scene.step("change of players in one tick", () -> { first.send(request); first.close(); second.open(villager); first.send(request); });
        same(villager.getOffers().get(BUY_CAKE).getUses(), 1, "cakes sold");
        villager.getOffers().get(BUY_CAKE).setToOutOfStock();
        scene.trade("sold out for the second one", second, TradeReason.SOLD_OUT, line(second, BUY_CAKE, 1));
    }

    private static void reroll(Scene scene) {
        Bot bot = scene.bot();
        Scene.stock(bot);
        bot.set(20, new ItemStack(Items.EMERALD, 64));
        Villager villager = scene.villager("minecraft:fletcher", 1, null);
        scene.open(bot);
        int buy = goods(villager);
        for (int i = 0; i < 100 && buy < 0; i++, buy = goods(villager)) scene.step("roll until there are goods", () -> same(bot.reroll(), TradeReason.OK, "reroll"));
        int number = bot.revision();
        TradeRequest old = bot.request(List.of(line(bot, buy, 1)));
        scene.step("rolled three times in one tick, the client knows one number", () -> { for (int i = 0; i < 3; i++) bot.send(new com.drehverschluss.tradescope.network.RerollRequest(bot.containerId(), number)); });
        same(bot.revision(), number + 1, "rolled once");
        check(!scene.trade("offers from before", bot, old).ok(), "the old offers still count");
        for (int i = 0; i < 20; i++) scene.step("roll", () -> same(bot.reroll(), TradeReason.OK, "reroll"));
        for (buy = goods(villager); buy < 0; buy = goods(villager)) same(bot.reroll(), TradeReason.OK, "reroll");
        TradeRequest trade = bot.request(List.of(line(bot, buy, 1)));
        scene.step("trade and roll in one tick", () -> { bot.send(trade); bot.send(new com.drehverschluss.tradescope.network.RerollRequest(bot.containerId(), bot.revision())); });
        same(bot.client.answers.getLast().reason(), TradeReason.REROLL_HAS_EXPERIENCE, "roll after the trade");
    }

    /** Only the server has Tradescope: the vanilla window works as always, and no packet goes to a client that does not know it. */
    private static void withoutTradescope(Scene scene) {
        Bot bot = scene.bot();
        Scene.stock(bot);
        bot.withoutTradescope();
        scene.villager();
        check(bot.open((Entity) scene.merchants.getFirst()), "the merchant menu did not open");
        scene.step("vanilla picks", () -> bot.selectOffer(COBBLE_TO_CLAY));
        scene.step("vanilla takes", () -> bot.click(2, 0, ClickType.QUICK_MOVE));
        same(bot.offers().get(COBBLE_TO_CLAY).getUses(), 6, "trades");
        scene.step("close", bot::close);
        check(bot.client.answers.isEmpty(), "a packet went to a client without Tradescope");
    }

    /** An offer that sells something for emeralds only, -1 if there is none. */
    private static int goods(Villager villager) {
        for (int i = 0; i < villager.getOffers().size(); i++) {
            MerchantOffer offer = villager.getOffers().get(i);
            if (offer.getCostA().is(Items.EMERALD) && offer.getCostB().isEmpty()) return i;
        }
        return -1;
    }

    private static void rerollWithoutExperience(Scene scene) {
        Bot bot = scene.customer();
        scene.trade("offer without experience", bot, TradeReason.OK, line(bot, FREE_OF_EXPERIENCE, 1));
        same(((Villager) scene.merchants.getFirst()).getVillagerXp(), 0, "experience");
        same(bot.reroll(), TradeReason.REROLL_OFFER_USED, "roll after such a trade");
    }

    /** Another mod restocks in the middle of a trade with several bundles. */
    private static void restock(Scene scene) {
        Bot bot = scene.customer();
        Villager villager = (Villager) scene.merchants.getFirst();
        int[] booked = new int[1];
        TestMod.onTrade = event -> { if (++booked[0] == 5) villager.restock(); };
        Ledger before = scene.count(false);
        same(bot.trade(line(bot, BUY_BREAD, 14)), TradeReason.OK, "trade");
        same(booked[0], 14, "booked bundles");
        MerchantOffer bread = villager.getOffers().get(BUY_BREAD);
        same(bread.getUses(), 9, "stock after the restock");
        String wrong = Ledger.compare(before, scene.count(false), List.of(new Ledger.Booked(bread.getCostA(), bread.getCostB(), bread.getResult(), 14)), null);
        check(wrong == null, "restock: " + wrong);
        bot.tick();
        villager.restock();
        scene.trade("after the restock", bot, TradeReason.OK, line(bot, BUY_BREAD, 1));
    }

    /**
     * A bug of vanilla: the merchant restocks and the price goes up while the result lies in the vanilla slot. The payment is too
     * small now, but the result can still be taken, without paying. Tradescope must ask for the new price in the same situation.
     */
    private static void vanillaRestock(Scene scene) {
        Bot bot = scene.customer();
        Villager villager = (Villager) scene.merchants.getFirst();
        MerchantOffer swords = bot.offers().get(BUY_SWORDS);
        bot.player().getInventory().clearContent();
        bot.set(9, new ItemStack(Items.EMERALD, 40));
        while (swords.getUses() < swords.getMaxUses() - 1) swords.increaseUses();
        TradeRequest oldPrice = bot.request(List.of(line(bot, BUY_SWORDS, 1)));
        villager.restock();
        check(swords.getCostA().getCount() > 40, "the price went up");
        check(!scene.trade("trade with the old price", bot, oldPrice).ok(), "the old price still counts");
        scene.trade("trade with the new price", bot, TradeReason.NOT_ENOUGH_MONEY, line(bot, BUY_SWORDS, 1));
        villager.getOffers().set(BUY_SWORDS, Deals.all().get(BUY_SWORDS));
        MerchantOffer again = villager.getOffers().get(BUY_SWORDS);
        while (again.getUses() < again.getMaxUses() - 1) again.increaseUses();
        bot.selectOffer(BUY_SWORDS);
        villager.restock();
        bot.click(2, 0, ClickType.QUICK_MOVE);
        long left = Ledger.of(bot.player()).money(), got = Ledger.of(bot.player()).count(Items.DIAMOND_SWORD);
        TestMod.LOG.info("[FOREIGN] vanilla menu, price went up before the result was taken: {} sword for {} emeralds", got, 40 - left);
        bot.close();
    }

    /** Is there room for a part of the goods, but not for everything the payment in the vanilla menu is enough for? */
    static boolean vanillaLosesGoods(Bot bot) {
        if (!(bot.player().containerMenu instanceof net.minecraft.world.inventory.MerchantMenu menu)) return false;
        ItemStack goods = menu.getSlot(2).getItem();
        int room = 0;
        for (int i = 0; i < 36; i++) {
            ItemStack stack = bot.item(i);
            room += stack.isEmpty() ? goods.getMaxStackSize() : ItemStack.isSameItemSameComponents(stack, goods) ? Math.max(0, stack.getMaxStackSize() - stack.getCount()) : 0;
        }
        return goods.getCount() > 1 && room > 0 && room < goods.getCount() * Math.max(menu.getSlot(0).getItem().getCount(), menu.getSlot(1).getItem().getCount());
    }

    /**
     * A bug of vanilla: a shift click on the result with room for only a part of it. The rest stays in the slot, is overwritten by
     * the next result and is lost. Tradescope refuses the trade in the same situation.
     */
    private static void vanillaWithoutRoom(Scene scene) {
        Bot bot = scene.customer();
        bot.player().getInventory().clearContent();
        bot.set(9, new ItemStack(Items.EMERALD, 2)).set(10, new ItemStack(Items.BREAD, 62));
        bot.fill(new ItemStack(Items.DIRT));
        bot.tick();
        scene.trade("no room", bot, TradeReason.INVENTORY_FULL, line(bot, BUY_BREAD, 1));
        bot.selectOffer(BUY_BREAD);
        bot.set(9, new ItemStack(Items.DIRT, 64));
        check(vanillaLosesGoods(bot), "the situation is recognized");
        bot.click(2, 0, ClickType.QUICK_MOVE);
        long bread = Ledger.of(bot.player()).count(Items.BREAD) - 62;
        TestMod.LOG.info("[FOREIGN] vanilla menu, shift click with room for 2: paid for {}, got {} bread", bot.offers().get(BUY_BREAD).getUses() * 6, bread);
        bot.close();
    }

    /** The same trade once in the vanilla menu and once with Tradescope: same statistics, experience, stock and events. */
    private static void likeVanilla(Scene scene) {
        for (int offer : new int[] {SELL_WHEAT, BUY_CAKE, PICKAXE_TO_DIAMONDS, COBBLE_TO_CLAY, BLOCK_TO_EMERALDS}) {
            String[] results = new String[2];
            for (int way = 0; way < 2; way++) {
                Bot bot = scene.customer();
                int[] events = new int[1];
                TestMod.onTrade = event -> events[0]++;
                var statistic = net.minecraft.stats.Stats.CUSTOM.get(net.minecraft.stats.Stats.TRADED_WITH_VILLAGER);
                int traded = bot.player().getStats().getValue(statistic);
                if (way == 0) {
                    scene.step("vanilla picks", () -> bot.selectOffer(offer));
                    scene.step("vanilla takes", () -> bot.click(2, 0, ClickType.PICKUP));
                    bot.player().containerMenu.setCarried(ItemStack.EMPTY);
                } else scene.trade("trade", bot, TradeReason.OK, picked(bot, offer, 1, new int[36]));
                Villager villager = (Villager) scene.merchants.getFirst();
                int orbs = scene.level.getEntitiesOfClass(net.minecraft.world.entity.ExperienceOrb.class, villager.getBoundingBox().inflate(4)).size();
                results[way] = "uses " + bot.offers().get(offer).getUses() + ", experience " + villager.getVillagerXp() + ", statistic " + (bot.player().getStats().getValue(statistic) - traded)
                    + ", events " + events[0] + ", orbs " + orbs;
                scene.level.getEntitiesOfClass(net.minecraft.world.entity.ExperienceOrb.class, villager.getBoundingBox().inflate(4)).forEach(Entity::discard);
                bot.disconnect();
                scene.removeMerchants();
            }
            same(results[1], results[0], "offer " + offer);
        }
    }

    /** Every offer once with exactly the items it asks for, then again without them. */
    private static void allOffers(Scene scene) {
        Bot bot = scene.bot();
        scene.open(bot);
        int count = bot.offers().size(), traded = 0;
        for (int i = 0; i < count; i++) {
            MerchantOffer offer = bot.offers().get(i);
            if (offer.isOutOfStock()) continue;
            bot.player().getInventory().clearContent();
            bot.set(12, offer.getItemCostA().itemStack().copyWithCount(offer.getCostA().getCount()));
            if (!offer.getCostB().isEmpty()) bot.set(13, offer.getCostB().copy());
            bot.tick();
            var line = picked(bot, i, 1, new int[36]);
            check(line != null, "items for " + text(offer));
            TradeRequest request = bot.request(List.of(line));
            same(scene.trade(text(offer), bot, request), TradeReason.OK, text(offer));
            check(!scene.trade(text(offer) + " again", bot, request).ok(), "twice: " + text(offer));
            traded++;
            if (bot.offers().get(i) != offer) break; // sorted by the merchant, the rest is another test
        }
        check(traded > 0, "no offer was traded");
    }
}

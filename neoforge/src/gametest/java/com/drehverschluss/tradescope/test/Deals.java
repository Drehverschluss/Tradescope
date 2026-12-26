package com.drehverschluss.tradescope.test;

import com.drehverschluss.tradescope.trade.SlotUse;
import com.drehverschluss.tradescope.trade.TradeLine;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.item.trading.ItemCost;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.item.trading.MerchantOffers;
import net.minecraft.world.level.ItemLike;

/** Offers for the tests, and requests written by hand: nothing here uses the calculation of Tradescope. */
final class Deals {
    static final int SELL_WHEAT = 0, BUY_BREAD = 1, BUY_CAKE = 2, PICKAXE_TO_DIAMONDS = 3, COBBLE_TO_CLAY = 4, EMERALDS_TO_BLOCK = 5, BLOCK_TO_EMERALDS = 6, SELL_BOX = 7,
        SELL_BREAD = 8, BUY_SWORDS = 9, BLOCKS_AND_BOOK = 10, BUY_NAMED = 11, BUY_BOX = 12, SWORD_TO_BOW = 13, TWO_ITEMS = 14, FREE_OF_EXPERIENCE = 15;

    private Deals() {}

    static MerchantOffers all() {
        ItemStack named = new ItemStack(Items.APPLE, 2);
        named.set(DataComponents.CUSTOM_NAME, Component.literal("Named"));
        MerchantOffers offers = new MerchantOffers();
        offers.add(offer(Items.WHEAT, 20, new ItemStack(Items.EMERALD)));
        offers.add(offer(Items.EMERALD, 1, new ItemStack(Items.BREAD, 6)));
        offers.add(offer(Items.EMERALD, 4, new ItemStack(Items.CAKE)));
        offers.add(offer(new ItemCost(Items.EMERALD, 3), new ItemCost(Items.IRON_PICKAXE), new ItemStack(Items.DIAMOND, 2), 12, 10));
        offers.add(offer(Items.COBBLESTONE, 10, new ItemStack(Items.CLAY_BALL, 5)));
        offers.add(offer(Items.EMERALD, 9, new ItemStack(Items.EMERALD_BLOCK)));
        offers.add(offer(Items.EMERALD_BLOCK, 1, new ItemStack(Items.EMERALD, 9)));
        offers.add(offer(Items.SHULKER_BOX, 1, new ItemStack(Items.EMERALD, 5)));
        offers.add(offer(Items.BREAD, 12, new ItemStack(Items.EMERALD)));
        offers.add(offer(Items.EMERALD, 30, new ItemStack(Items.DIAMOND_SWORD, 3)));
        offers.add(offer(new ItemCost(Items.EMERALD_BLOCK, 2), new ItemCost(Items.BOOK), new ItemStack(Items.BOOKSHELF, 2), 16, 3));
        offers.add(offer(Items.EMERALD, 1, named));
        offers.add(offer(Items.EMERALD, 2, box(new ItemStack(Items.DIAMOND, 7))));
        offers.add(offer(Items.DIAMOND_SWORD, 1, new ItemStack(Items.BOW)));
        offers.add(offer(new ItemCost(Items.WHEAT, 5), new ItemCost(Items.COBBLESTONE, 3), new ItemStack(Items.HAY_BLOCK), 16, 1));
        offers.add(offer(new ItemCost(Items.EMERALD, 2), null, new ItemStack(Items.CARROT, 7), 16, 0));
        return offers;
    }

    static ItemStack box(ItemStack content) {
        ItemStack box = new ItemStack(Items.SHULKER_BOX);
        box.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(List.of(content)));
        return box;
    }

    static MerchantOffer offer(ItemLike cost, int count, ItemStack result) {
        return offer(new ItemCost(cost, count), null, result, 16, 2);
    }

    static MerchantOffer offer(ItemCost a, ItemCost b, ItemStack result, int stock, int experience) {
        return new MerchantOffer(a, Optional.ofNullable(b), result, 0, stock, experience, 0.05F);
    }

    static MerchantOffers of(MerchantOffer... offers) {
        MerchantOffers list = new MerchantOffers();
        list.addAll(List.of(offers));
        return list;
    }

    /** Trades until an offer for everything with certain properties is used up, -1 for all others. Written down once more for the check: nobody else can use such an offer. */
    static int matching(MerchantOffer offer) {
        var data = offer.getItemCostA().itemStack().get(DataComponents.CUSTOM_DATA);
        return data == null || !data.contains("tradescope_wanted") ? -1 : data.copyTag().getCompound("tradescope_wanted").getInt("limit");
    }

    private static boolean money(ItemStack stack) {
        return Ledger.worth(stack) > 0;
    }

    /** Everything is money: then the items are swapped, not settled. */
    private static boolean change(MerchantOffer offer) {
        return money(offer.getResult()) && money(offer.getCostA()) && (offer.getCostB().isEmpty() || money(offer.getCostB()));
    }

    /** Pieces of one bundle: handed over items if the merchant pays, otherwise goods. */
    static int bundle(MerchantOffer offer) {
        if (!money(offer.getResult()) || change(offer)) return offer.getResult().getCount();
        return money(offer.getCostA()) ? offer.getCostB().getCount() : matching(offer) >= 0 ? offer.getBaseCostA().getCount() : offer.getCostA().getCount();
    }

    static SlotUse use(Bot bot, int slot, int count) {
        return new SlotUse(slot, count, bot.item(slot).copyWithCount(1));
    }

    static TradeLine line(Bot bot, int index, int bundles, SlotUse... slots) {
        MerchantOffer offer = bot.offers().get(index);
        return new TradeLine(index, bundles * bundle(offer), matching(offer) >= 0 ? offer.getBaseCostA() : offer.getCostA(), offer.getCostB().copy(), offer.getResult().copy(), List.of(slots));
    }

    /** Takes the items from the first slots that have them; null if there are not enough. */
    static TradeLine picked(Bot bot, int index, int bundles, int[] used) {
        MerchantOffer offer = bot.offers().get(index);
        List<SlotUse> uses = new ArrayList<>();
        for (int c = 0; c < 2; c++) {
            ItemCost cost = c == 0 ? offer.getItemCostA() : offer.getItemCostB().orElse(null);
            ItemStack asked = c == 0 ? offer.getCostA() : offer.getCostB();
            if (cost == null || money(asked) && !change(offer)) continue;
            int needed = asked.getCount() * bundles;
            for (int slot = money(asked) ? 0 : 9; slot < 36 && needed > 0; slot++) {
                int count = Math.min(needed, bot.item(slot).getCount() - used[slot]);
                if (count <= 0 || !cost.test(bot.item(slot))) continue;
                uses.add(use(bot, slot, count));
                used[slot] += count;
                needed -= count;
            }
            if (needed > 0) return null;
        }
        return line(bot, index, bundles, uses.toArray(SlotUse[]::new));
    }

    static String text(MerchantOffer offer) {
        return offer.getCostA() + (offer.getCostB().isEmpty() ? "" : " + " + offer.getCostB()) + " -> " + offer.getResult();
    }
}

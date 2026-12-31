package com.drehverschluss.tradescope.test;

import com.drehverschluss.tradescope.config.ServerConfig;
import com.drehverschluss.tradescope.config.ServerConfig.Extra;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.trading.Merchant;
import net.minecraft.world.item.trading.MerchantOffer;

/** What every player has traded since the last sunrise, written down once more without anything of Tradescope. All merchants of a test stand in one village. */
final class DayLedger {
    private static final class Entry {
        private final UUID player;
        private final String place;
        private final ItemStack goods;
        private final boolean sold;
        private final String wants;
        private long pieces;

        private Entry(UUID player, String place, ItemStack goods, boolean sold, String wants) {
            this.player = player;
            this.place = place;
            this.goods = goods;
            this.sold = sold;
            this.wants = wants;
        }
    }

    private final List<Entry> entries = new ArrayList<>();

    /** Emeralds that were paid out, by player and place. */
    private final Map<String, Long> paid = new HashMap<>();
    /** What a trader file says about the money of farmers, -1 for nothing. */
    int fileFunds = -1;

    static boolean hasFunds() {
        return ServerConfig.FUNDS.get().isOn(ServerConfig.PRESET.getRaw());
    }

    static boolean hasSales() {
        return ServerConfig.SALES.get() == Extra.ON;
    }

    private static String place(Merchant merchant) {
        return !(merchant instanceof Villager villager) ? "visitor " + ((Entity) merchant).getUUID() : BuiltInRegistries.VILLAGER_PROFESSION.getKey(villager.getVillagerData().getProfession()).toString();
    }

    private long funds(Merchant merchant) {
        if (!(merchant instanceof Villager villager)) return ServerConfig.FUNDS_WITHOUT_LEVEL.get();
        return fileFunds >= 0 && place(merchant).endsWith("farmer") ? fileFunds : ServerConfig.FUNDS_BY_LEVEL.get().get(villager.getVillagerData().getLevel() - 1);
    }

    /** Emeralds this merchant can still pay the player. */
    long left(UUID player, Merchant merchant) {
        return !hasFunds() ? Long.MAX_VALUE : Math.max(0, funds(merchant) - paid.getOrDefault(player + " " + place(merchant), 0L));
    }

    /** Books money and fails if it was more than there is. */
    void pay(String what, UUID player, Merchant merchant, long emeralds) {
        if (!hasFunds() || emeralds <= 0) return;
        long left = left(player, merchant);
        if (emeralds > left) Scene.fail(what + ": " + emeralds + " emeralds paid, the funds had " + left + " at " + place(merchant));
        paid.merge(player + " " + place(merchant), emeralds, Long::sum);
    }

    static boolean isOn() {
        return ServerConfig.DAILY_LIMIT.get() == Extra.ON;
    }

    void sunrise() {
        entries.removeIf(entry -> !entry.place.startsWith("visitor "));
        paid.keySet().removeIf(key -> !key.contains(" visitor "));
    }

    void clear() {
        entries.clear();
        paid.clear();
        fileFunds = -1;
    }

    private static boolean money(ItemStack stack) {
        return Ledger.worth(stack) > 0;
    }

    /** Books the trades and fails if they were more than one player can have. */
    void book(String what, UUID player, Merchant merchant, MerchantOffer offer, int trades) {
        if (!isOn()) return;
        ItemStack a = offer.getBaseCostA(), b = offer.getItemCostB().map(cost -> cost.itemStack()).orElse(ItemStack.EMPTY), result = offer.getResult();
        boolean swapped = money(result) && money(a) && (b.isEmpty() || money(b)), sold = money(result) && !swapped;
        int matching = Deals.matching(offer);
        ItemStack goods = !sold ? result : money(a) ? b : a;
        String wants = matching < 0 ? "" : a.get(net.minecraft.core.component.DataComponents.CUSTOM_DATA).copyTag().getCompound("tradescope_wanted").getString("wants");
        boolean visitor = !(merchant instanceof Villager);
        String place = place(merchant);
        Entry entry = entries.stream().filter(one -> one.player.equals(player) && one.place.equals(place) && one.sold == sold && one.wants.equals(wants) && (matching >= 0 || ItemStack.isSameItemSameComponents(one.goods, goods))).findFirst().orElse(null);
        if (entry == null) entries.add(entry = new Entry(player, place, goods.copy(), sold, wants));
        entry.pieces += (long) trades * goods.getCount();
        int stock = matching >= 0 ? matching : offer.getMaxUses();
        long most = (visitor ? stock : Math.max(1, Math.round(stock * (sold ? ServerConfig.SELL_PER_DAY : ServerConfig.BUY_PER_DAY).get()))) * goods.getCount();
        if (entry.pieces > most) Scene.fail(what + ": " + entry.pieces + " pieces of " + goods + " in a day, possible are " + most + " at " + place);
    }
}

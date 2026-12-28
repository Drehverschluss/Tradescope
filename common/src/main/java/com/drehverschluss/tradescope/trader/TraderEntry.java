package com.drehverschluss.tradescope.trader;

import java.util.Objects;
import com.google.gson.JsonParser;
import com.drehverschluss.tradescope.trade.Fraction;
import com.drehverschluss.tradescope.trade.Currency;
import com.drehverschluss.tradescope.Constants;
import com.drehverschluss.tradescope.mystery.Mystery;
import com.drehverschluss.tradescope.mystery.MysteryFiles;
import com.drehverschluss.tradescope.mystery.MysteryGoods;
import com.drehverschluss.tradescope.mystery.Thing;
import com.drehverschluss.tradescope.trade.WantedIcon;
import com.drehverschluss.tradescope.wanted.Wanted;
import com.drehverschluss.tradescope.wanted.WantedOffers;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import javax.annotation.Nullable;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.core.component.DataComponentPredicate;
import net.minecraft.core.component.PatchedDataComponentMap;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.trading.ItemCost;
import net.minecraft.world.item.trading.Merchant;
import net.minecraft.world.item.trading.MerchantOffer;

/**
 * One line of a trader file: something the trader sells or wants.
 *
 * @param id           lasting name of the entry within the file, see {@link TraderFileReader}
 * @param buys         the trader wants it (otherwise sells it)
 * @param count        pieces per trade; for {@link Goods.Original} not used
 * @param price        emeralds, also parts of one (they only count with coins), null if there are none or an original entry keeps its price
 * @param extra        what the player gives besides the emeralds
 * @param limit        trades until the stock is used up, null keeps the one of an original entry; the same for the next two
 * @param perDay       trades of one player a day if they are limited, null for the usual number
 * @param sale         false: it is never on sale
 * @param weight       how often it is drawn compared to others
 * @param kinds        which villagers offer it
 * @param name         own line below the item tooltip in the trade window, text or translation key
 * @param tooltip      more such lines
 * @param requires     advancement a player needs
 * @param requiresText own reason why it is locked
 * @param icon         the picture of something that is wanted because of its properties
 * @param standing     it is never drawn: everybody of this level has it for as long as it stands here, also those who are there already
 * @param raw          the entry as it was written
 */
public record TraderEntry(String id, boolean buys, Goods goods, int count, @Nullable Fraction price, List<ItemCost> extra, @Nullable Integer limit, @Nullable Integer xp,
                          @Nullable Float priceMultiplier, @Nullable Integer perDay, boolean sale, int weight, VillagerKinds kinds, @Nullable String name, List<String> tooltip, @Nullable ResourceLocation requires, @Nullable String requiresText, Icon icon, boolean standing, JsonObject raw) {
    /** @param item empty: one of those that are wanted, @param style null: the usual one */
    public record Icon(ItemStack item, @Nullable WantedIcon.Style style) {
        public static final Icon USUAL = new Icon(ItemStack.EMPTY, null);
    }

    /** More items of a tag are not bought, the list of the trader would become endless. */
    public static final int MAX_TAG_ITEMS = 16;

    public sealed interface Goods {
        record Single(Holder<Item> item, DataComponentPatch data) implements Goods {}
        /** Wanted: every item, each in its own offer. Sold: one of them at random. */
        record Tag(TagKey<Item> tag, DataComponentPatch data) implements Goods {}
        /** An offer the game or a mod makes, with everything random about it. */
        record Original(String key) implements Goods {}
        /** Wanted: everything with certain properties, all of it in one offer. */
        record Matching(Wanted wanted) implements Goods {}
        /**
         * Sold: something nobody knows before it is bought.
         *
         * @param template the template it is, null if the file has changed anything about its content
         * @param goods    null if the reader does not know that template, like a client that edits the file of a server
         */
        record Hidden(@Nullable ResourceLocation template, @Nullable MysteryGoods goods) implements Goods {}
    }

    OfferMark mark(@Nullable String pool) {
        return new OfferMark(id, requires != null, pool, price == null || price.denominator() == 1 ? null : price);
    }

    /** What stands in the offer: rounded in favor of the merchant. */
    private int emeralds() {
        return Math.toIntExact(buys ? price.floor() : price.ceil());
    }

    /** The game cannot buy this: it brings less than an emerald, or it is one. */
    private boolean isBeyondTheGame(Holder<Item> item) {
        return buys && price != null && (price.compareTo(Fraction.of(1)) < 0 || Currency.current().hasPurse() && Currency.current().isMoney(new ItemStack(item)));
    }

    static ItemCost cost(Holder<Item> item, int count, DataComponentPatch data) {
        DataComponentMap map = PatchedDataComponentMap.fromPatch(DataComponentMap.EMPTY, data);
        return new ItemCost(item, count, data.isEmpty() ? DataComponentPredicate.EMPTY : DataComponentPredicate.allOf(map));
    }

    /** The items of a tag that can be traded with this count, in the order of the tag. Empty if the tag does not exist (any more). */
    static List<Holder<Item>> items(TagKey<Item> tag, int count) {
        return BuiltInRegistries.ITEM.getTag(tag).stream().flatMap(HolderSet::stream).filter(item -> item.value() != Items.AIR && item.value().getDefaultMaxStackSize() >= count).toList();
    }

    /** New offers for this entry; none if there is nothing to offer at the moment. */
    List<MerchantOffer> roll(ResourceLocation trader, Merchant merchant, RandomSource random) {
        List<MerchantOffer> offers = new ArrayList<>();
        switch (goods) {
            case Goods.Single single -> offers.add(offer(single.item(), single.data(), 0, 0));
            case Goods.Tag tag -> {
                List<Holder<Item>> items = items(tag.tag(), count);
                if (buys) items.stream().limit(MAX_TAG_ITEMS).forEach(item -> offers.add(offer(item, tag.data(), 0, 0)));
                else if (!items.isEmpty()) offers.add(offer(items.get(random.nextInt(items.size())), tag.data(), 0, 0));
            }
            case Goods.Original original -> {
                MerchantOffer offer = null;
                try {
                    offer = OriginalOffers.find(trader, merchant, original.key()).map(found -> found.create(merchant, random)).orElse(null);
                } catch (RuntimeException | LinkageError e) {
                    Constants.LOG.warn("The original offer {} of {} failed: {}", original.key(), trader, e.toString());
                }
                if (offer != null) offers.add(changed(offer, 0, offer.getDemand()));
            }
            case Goods.Matching matching -> offers.add(offer(matching, 0));
            case Goods.Hidden hidden -> {
                if (hidden.goods() != null && !hidden.goods().isEmpty()) offers.add(offer(hidden, trader, 0));
            }
        }
        for (MerchantOffer offer : offers) OfferMark.set(offer, mark(null));
        return offers;
    }

    /** Every offer that can come out of this entry, not only the one that is drawn. Not for {@link Goods.Original} and not for what {@link #asked} has. */
    List<MerchantOffer> possible() {
        List<MerchantOffer> offers = all().stream().filter(offer -> WantedOffers.data(offer) == null).toList();
        offers.forEach(offer -> OfferMark.set(offer, mark(null)));
        return offers;
    }

    /** Everything that is wanted and that no offer of the game can say. */
    List<Wanted> asked() {
        if (goods instanceof Goods.Matching matching) return List.of(matching.wanted());
        return all().stream().map(WantedOffers::data).filter(Objects::nonNull).map(WantedOffers::wanted).filter(Objects::nonNull).toList();
    }

    private List<MerchantOffer> all() {
        return switch (goods) {
            case Goods.Single single -> List.of(offer(single.item(), single.data(), 0, 0));
            case Goods.Tag tag -> items(tag.tag(), count).stream().limit(buys ? MAX_TAG_ITEMS : Long.MAX_VALUE).map(item -> offer(item, tag.data(), 0, 0)).toList();
            case Goods.Original original -> List.of();
            case Goods.Matching matching -> List.of();
            case Goods.Hidden hidden -> List.of(); // nobody buys any of it back
        };
    }

    /** What the closed item is called in {@link com.drehverschluss.tradescope.mystery.MysteryFiles#find}. */
    String mysteryId(ResourceLocation trader) {
        return ((Goods.Hidden) goods).template() != null ? ((Goods.Hidden) goods).template().toString() : MysteryFiles.idOf(trader, id);
    }

    /** How it looks in the editor. */
    public ItemStack closed(ResourceLocation trader) {
        return goods instanceof Goods.Hidden hidden && hidden.goods() != null ? hidden.goods().closed(mysteryId(trader), List.of()) : new ItemStack(Mystery.item);
    }

    /** An offer of the original entry with the values that are written here. */
    MerchantOffer asWritten(MerchantOffer original) {
        return changed(original, 0, 0);
    }

    /** What the player gives besides the goods. */
    private List<ItemCost> costs() {
        List<ItemCost> costs = new ArrayList<>();
        if (price != null) for (int open = emeralds(); open > 0; open -= 64) costs.add(new ItemCost(Items.EMERALD, Math.min(64, open)));
        costs.addAll(extra);
        return costs;
    }

    /** The closed item knows what it has cost, and that never changes: no discount, no demand. */
    private MerchantOffer offer(Goods.Hidden hidden, ResourceLocation trader, int uses) {
        List<ItemCost> costs = costs();
        return new MerchantOffer(costs.getFirst(), costs.size() > 1 ? Optional.of(costs.get(1)) : Optional.empty(), hidden.goods().closed(mysteryId(trader), costs.stream().map(Thing::of).toList()), uses, limit, xp, 0, 0);
    }

    private MerchantOffer offer(Holder<Item> item, DataComponentPatch data, int uses, int demand) {
        if (isBeyondTheGame(item)) return beyond(WantedOffers.plain(item.value()), true, uses);
        ItemStack goods = new ItemStack(item, count, data);
        List<ItemCost> costs = buys ? new ArrayList<>(List.of(cost(item, count, data))) : costs();
        if (buys) costs.addAll(extra);
        return new MerchantOffer(costs.getFirst(), costs.size() > 1 ? Optional.of(costs.get(1)) : Optional.empty(), buys ? new ItemStack(Items.EMERALD, emeralds()) : goods,
            uses, limit, xp, priceMultiplier, demand);
    }

    /** Nobody but Tradescope can use it. */
    private MerchantOffer offer(Goods.Matching matching, int uses) {
        return beyond(matching.wanted().text(), false, uses);
    }

    private MerchantOffer beyond(String wants, boolean plain, int uses) {
        return WantedOffers.create(new WantedOffers.Data(id, requires != null, wants, limit, price.denominator() == 1 ? null : price, plain), count, extra.stream().findFirst(), new ItemStack(Items.EMERALD, Math.max(1, emeralds())), uses, xp);
    }

    /** An original offer with the values this entry sets itself. */
    private MerchantOffer changed(MerchantOffer offer, int uses, int demand) {
        if (price == null && limit == null && xp == null && priceMultiplier == null) return offer;
        ItemCost first = offer.getItemCostA();
        Optional<ItemCost> second = offer.getItemCostB();
        ItemStack result = offer.getResult();
        if (price != null && buys) result = new ItemStack(Items.EMERALD, emeralds());
        else if (price != null) {
            Optional<ItemCost> item = first.itemStack().is(Items.EMERALD) ? second.filter(cost -> !cost.itemStack().is(Items.EMERALD)) : Optional.of(first);
            first = new ItemCost(Items.EMERALD, Math.min(64, emeralds()));
            second = emeralds() > 64 ? Optional.of(new ItemCost(Items.EMERALD, emeralds() - 64)) : item;
        }
        return new MerchantOffer(first, second, result, uses, limit == null ? offer.getMaxUses() : limit, xp == null ? offer.getXp() : xp,
            priceMultiplier == null ? offer.getPriceMultiplier() : priceMultiplier, demand);
    }

    /**
     * An offer that was rolled from this entry earlier, with the price and the limit the entry has now. The used stock, the demand
     * and the share of a discount stay.
     *
     * @return null if nothing changes, also if the entry is about another item now: new goods only come with the next roll. Other conditions count at once.
     */
    @Nullable
    MerchantOffer renewed(MerchantOffer old, Merchant merchant) {
        OfferMark before = OfferMark.of(old), mark = mark(before == null ? null : before.pool());
        int demand = merchant instanceof Villager ? old.getDemand() : 0; // nobody else has one, Goblin Traders mixes it up with the experience when it loads
        MerchantOffer now = switch (goods) {
            case Goods.Single single when same(old, single.item(), single.data()) -> offer(single.item(), single.data(), old.getUses(), demand);
            case Goods.Tag tag when buys && plainItem(old) instanceof Holder<Item> item && item.is(tag.tag()) -> offer(item, tag.data(), old.getUses(), demand);
            case Goods.Tag tag when buys && WantedOffers.data(old) == null && same(old, old.getItemCostA().item(), tag.data()) && old.getBaseCostA().is(tag.tag())
                || !buys && same(old, old.getResult().getItemHolder(), tag.data()) && old.getResult().is(tag.tag()) ->
                offer(buys ? old.getItemCostA().item() : old.getResult().getItemHolder(), tag.data(), old.getUses(), demand);
            case Goods.Original original when buys == old.getResult().is(Items.EMERALD) -> changed(old, old.getUses(), demand);
            case Goods.Matching matching when WantedOffers.data(old) instanceof WantedOffers.Data data && !data.plain() -> offer(matching, old.getUses());
            case Goods.Hidden hidden when hidden.goods() != null && Mystery.isSoldBy(old) -> offer(hidden, Traders.idOf(merchant), old.getUses());
            default -> old;
        };
        if (now == old || sameTerms(now, old)) {
            if (!mark.equals(before)) OfferMark.set(old, mark);
            return null;
        }
        now.setSpecialPriceDiff(Math.round((float) old.getSpecialPriceDiff() * now.getBaseCostA().getCount() / old.getBaseCostA().getCount()));
        OfferMark.set(now, mark);
        return now;
    }

    /** What an offer is about that the game cannot do, null for every other one. */
    @Nullable
    private static Holder<Item> plainItem(MerchantOffer old) {
        WantedOffers.Data data = WantedOffers.data(old);
        if (data == null || !data.plain()) return null;
        ResourceLocation id = ResourceLocation.tryParse(JsonParser.parseString(data.wants()).getAsJsonObject().get("match").getAsString());
        return id == null ? null : BuiltInRegistries.ITEM.getHolder(id).orElse(null);
    }

    private boolean same(MerchantOffer old, Holder<Item> item, DataComponentPatch data) {
        if (WantedOffers.data(old) != null) return buys && item.equals(plainItem(old));
        return ItemStack.isSameItemSameComponents(buys ? old.getBaseCostA() : old.getResult(), buys ? cost(item, 1, data).itemStack() : new ItemStack(item, 1, data));
    }

    static boolean sameTerms(MerchantOffer a, MerchantOffer b) {
        return sameCost(Optional.of(a.getItemCostA()), Optional.of(b.getItemCostA())) && sameCost(a.getItemCostB(), b.getItemCostB()) && ItemStack.matches(a.getResult(), b.getResult())
            && a.getMaxUses() == b.getMaxUses() && a.getXp() == b.getXp() && a.getPriceMultiplier() == b.getPriceMultiplier();
    }

    private static boolean sameCost(Optional<ItemCost> a, Optional<ItemCost> b) {
        return a.isPresent() == b.isPresent() && (a.isEmpty() || a.get().item().equals(b.get().item()) && a.get().count() == b.get().count() && a.get().components().equals(b.get().components()));
    }
}

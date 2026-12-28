package com.drehverschluss.tradescope.value;

import com.drehverschluss.tradescope.Constants;
import com.drehverschluss.tradescope.mystery.Mystery;
import com.drehverschluss.tradescope.server.Boxes;
import com.drehverschluss.tradescope.trade.Currency;
import com.drehverschluss.tradescope.trade.Fraction;
import com.drehverschluss.tradescope.value.ValueFile.Entry;
import java.util.List;
import java.util.stream.Stream;
import javax.annotation.Nullable;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * Some merchants buy gear the player has found. What they pay depends on the material, the rarity and the wear, and on nothing else: no enchantment, no gem, no name, no
 * level of the item, no discount. The server works it out for every trade, clients never send a value.
 */
public final class FoundItems {
    private static final TagKey<Item> NEVER = tag("never");
    /** Stands for everything a merchant buys, the first one that fits. */
    private static final List<Item> PICTURES = List.of(Items.IRON_SWORD, Items.IRON_CHESTPLATE, Items.IRON_PICKAXE, Items.BOW);
    /** What anybody can buy brings less than it can ever cost. */
    private static final Fraction LESS = new Fraction(9, 10);

    private FoundItems() {}

    private static TagKey<Item> tag(String name) {
        return TagKey.create(Registries.ITEM, ResourceLocation.fromNamespaceAndPath(Constants.MOD_ID, "found/" + name));
    }

    /**
     * How a price comes about.
     *
     * @param value     for one piece, at most three decimals, always more than 0
     * @param base      the material
     * @param surcharge for the rarity
     * @param limit     the material counts less because the item can be bought for so little, null if that is not the case
     * @param more      on top of that today, because the merchant looks for this kind
     * @param marked    it came from a merchant, so the rarity does not count
     */
    record Price(Fraction value, Entry entry, Fraction base, Fraction surcharge, Fraction more, @Nullable Fraction limit, boolean marked) {}

    /** What a merchant pays for one piece on a usual day, null if it does not buy it. */
    @Nullable
    public static Fraction value(@Nullable ResourceLocation trader, ItemStack stack) {
        return value(trader, stack, null);
    }

    /** The same on a day on which it looks for something, null for nothing. */
    @Nullable
    public static Fraction value(@Nullable ResourceLocation trader, ItemStack stack, @Nullable Demand demand) {
        if (trader == null || !Values.isReady() || Values.kinds(trader).stream().noneMatch(stack::is)) return null;
        Price price = price(stack, demand);
        return price == null ? null : price.value;
    }

    /** Is it really worth more today? */
    public static boolean isInDemand(ItemStack stack, @Nullable Demand demand) {
        return demand != null && price(stack, demand) instanceof Price price && price.more.signum() > 0;
    }

    /** A picture for the found items of this merchant, empty if it does not buy any. */
    public static ItemStack picture(@Nullable ResourceLocation trader) {
        return trader == null || !Values.isReady() ? ItemStack.EMPTY : Values.picture(trader, () -> {
            List<TagKey<Item>> kinds = Values.kinds(trader);
            return Stream.concat(PICTURES.stream(), kinds.stream().flatMap(kind -> BuiltInRegistries.ITEM.getOrCreateTag(kind).stream()).map(Holder::value))
                .map(ItemStack::new).filter(stack -> kinds.stream().anyMatch(stack::is) && price(stack) != null).findFirst().orElse(ItemStack.EMPTY);
        });
    }

    /** Would the player regret selling it by mistake? Legendary items and better ones, parts of a set, and what a pack says. */
    public static boolean isSpecial(ItemStack stack) {
        return Values.asksAbout(stack);
    }

    /** The same for every merchant, null if none of them buys it. */
    @Nullable
    static Price price(ItemStack stack) {
        return price(stack, null);
    }

    @Nullable
    private static Price price(ItemStack stack, @Nullable Demand demand) {
        if (!canBeSold(stack)) return null;
        Entry entry = Values.entry(stack.getItem());
        if (entry == null || !entry.isBought()) return null;
        boolean marked = Values.isFromMerchant(stack);
        Fraction surcharge = marked ? Fraction.ZERO : Values.surcharge(stack), base = entry.value(), limit = marked ? LESS : null;
        // The material never brings more than it can cost, also with a rarity: otherwise a cheap item with the lowest rarity on it would pay off.
        limit = least(limit, Values.cheapest(stack.getItem(), Fraction.ZERO));
        if (limit != null && limit.compareTo(base) < 0) base = limit;
        else limit = null;
        // A merchant sells exactly this rarity without a mark on it: all of it together counts as bought.
        Fraction whole = surcharge.signum() == 0 ? null : least(null, Values.cheapest(stack.getItem(), surcharge));
        if (whole != null && whole.compareTo(base.plus(surcharge)) < 0) {
            limit = base = whole;
            surcharge = Fraction.ZERO;
        }
        Fraction more = demand == null || surcharge.signum() == 0 || !demand.isAbout(stack) ? Fraction.ZERO : surcharge.times(demand.percent()).dividedBy(100);
        if (more.signum() > 0 && whole != null) more = Values.less(more, whole.minus(base).minus(surcharge)); // bought with this rarity and sold on such a day
        Fraction value = sum(stack, base, surcharge, more);
        return value.signum() <= 0 ? null : new Price(value, entry, base, surcharge, more, limit, marked);
    }

    /** Nine tenths of what it can cost, or what is known already. */
    @Nullable
    private static Fraction least(@Nullable Fraction known, @Nullable Fraction cost) {
        if (cost == null) return known;
        Fraction most = cost.times(LESS.numerator()).dividedBy(LESS.denominator());
        return known == null ? most : Values.less(known, most);
    }

    /** The only place where the parts come together. More for a kind that is in demand today belongs to the surcharge alone, otherwise crafting would pay off. */
    private static Fraction sum(ItemStack stack, Fraction base, Fraction surcharge, Fraction more) {
        Fraction whole = base.plus(surcharge).plus(more);
        if (stack.isDamageableItem() && stack.getMaxDamage() > 0) whole = whole.times(Math.max(0, stack.getMaxDamage() - stack.getDamageValue())).dividedBy(stack.getMaxDamage());
        return new Fraction(whole.times(1000).floor(), 1000); // the sum of many pieces stays exact this way
    }

    /** Nobody gives away money or what is in a box, not even an empty one: backpacks keep their content somewhere else. */
    static boolean canBeSold(ItemStack stack) {
        return !stack.isEmpty() && !Mystery.isRefused(stack) && !stack.is(NEVER) && !Currency.current().isMoney(stack) && !Boxes.isBox(stack);
    }

    /** Does any merchant buy this kind of item? */
    static boolean isWanted(ItemStack stack) {
        return canBeSold(stack) && Values.buyers().stream().anyMatch(trader -> Values.kinds(trader).stream().anyMatch(stack::is));
    }

    static boolean isWanted(ValueFile rules, ItemStack stack) {
        return canBeSold(stack) && rules.buyers().values().stream().flatMap(List::stream).anyMatch(stack::is);
    }

    static List<ResourceLocation> buyers(ItemStack stack) {
        return Values.buyers().stream().filter(trader -> Values.kinds(trader).stream().anyMatch(stack::is)).toList();
    }
}

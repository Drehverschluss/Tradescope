package com.drehverschluss.tradescope.value;

import com.drehverschluss.tradescope.trader.AllOffers;
import com.drehverschluss.tradescope.trade.ExactPrice;
import com.drehverschluss.tradescope.trade.Currency;
import com.drehverschluss.tradescope.trade.Fraction;
import com.drehverschluss.tradescope.trader.AllOffers.Known;
import com.drehverschluss.tradescope.value.Materials.Need;
import com.drehverschluss.tradescope.value.Materials.Way;
import com.drehverschluss.tradescope.value.ValueFile.Entry;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.IntToDoubleFunction;
import java.util.function.ToDoubleFunction;
import javax.annotation.Nullable;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.tags.ItemTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.trading.MerchantOffer;

/**
 * Works out what every item is worth: what merchants pay for it, otherwise its cheapest material, otherwise a guess from damage, armor and the level of RarityCore.
 *
 * @param entries   what goes into the generated file
 * @param materials what things cost to make, not yet reduced
 */
record ValueList(Map<Item, Entry> entries, Materials materials) {
    /** Stands for an emerald in the price of an offer while players pay with coins: the item is something else then. */
    static final Item MONEY = Items.AIR;
    /** Crafted things are worth less than their material, only once and not for each step. */
    private static final Fraction CRAFTED = new Fraction(4, 5);
    /** Axes hit harder than swords and are not worth more. */
    private static final Map<TagKey<Item>, List<Item>> TOOLS = Map.of(ItemTags.AXES, List.of(Items.IRON_AXE, Items.DIAMOND_AXE), ItemTags.PICKAXES, List.of(Items.IRON_PICKAXE, Items.DIAMOND_PICKAXE),
        ItemTags.SHOVELS, List.of(Items.IRON_SHOVEL, Items.DIAMOND_SHOVEL), ItemTags.HOES, List.of(Items.IRON_HOE, Items.DIAMOND_HOE));
    private static final Map<EquipmentSlot, List<Item>> ARMOR = Map.of(EquipmentSlot.HEAD, List.of(Items.IRON_HELMET, Items.DIAMOND_HELMET), EquipmentSlot.CHEST, List.of(Items.IRON_CHESTPLATE, Items.DIAMOND_CHESTPLATE),
        EquipmentSlot.LEGS, List.of(Items.IRON_LEGGINGS, Items.DIAMOND_LEGGINGS), EquipmentSlot.FEET, List.of(Items.IRON_BOOTS, Items.DIAMOND_BOOTS));

    /** @param emeralds for one piece, millionths */
    private record Price(long emeralds, String trader) {}

    /**
     * @param own    values somebody has written, they count for everything made of these items as well
     * @param coins  emeralds are only material. Never for the file: that one is the same whatever players pay with
     * @param wanted could somebody buy this as a found item? Only then a level of RarityCore alone is enough for a value
     */
    static ValueList create(List<Known> offers, List<Way> recipes, ValueFile own, boolean coins, java.util.function.Predicate<Item> wanted) {
        Currency currency = Currency.current();
        Map<Item, Price> buys = new HashMap<>(), sells = new HashMap<>();
        for (Known known : offers) {
            MerchantOffer offer = known.offer();
            ItemStack cost = offer.getBaseCostA(), result = offer.getResult();
            if (!offer.getCostB().isEmpty() || currency.isMoney(cost) == currency.isMoney(result)) continue;
            boolean wants = currency.isMoney(result);
            ItemStack item = wants ? cost : result;
            if (!item.getComponentsPatch().isEmpty()) continue;
            Fraction emeralds = wants ? ExactPrice.paid(offer) : ExactPrice.of(offer) instanceof ExactPrice exact ? exact.base() : currency.worth(cost);
            Price price = new Price(emeralds.times(Materials.EMERALD).dividedBy(item.getCount()).floor(), known.trader().toString());
            (wants ? buys : sells).merge(item.getItem(), price, (a, b) -> a.emeralds <= b.emeralds ? a : b);
        }

        Materials materials = new Materials();
        fixMoney(materials, coins);
        Set<Item> written = new HashSet<>();
        for (Item item : BuiltInRegistries.ITEM) {
            Entry entry = own.entry(item);
            if (entry == null || entry.value().signum() == 0) continue;
            materials.fix(item, Materials.of(entry.value()));
            written.add(item);
        }
        buys.forEach((item, price) -> { if (!written.contains(item)) materials.fix(item, price.emeralds); });
        List<Way> plain = recipes.stream().filter(Way::plain).toList();
        materials.settle(plain);
        Set<Item> sure = Set.copyOf(materials.known());
        sells.forEach((item, price) -> { if (!sure.contains(item)) materials.fix(item, price.emeralds / 2); });
        materials.settle(plain);

        Set<Item> made = recipes.stream().map(Way::out).collect(java.util.stream.Collectors.toSet());
        Map<Item, Entry> entries = new LinkedHashMap<>();
        for (Item item : BuiltInRegistries.ITEM) {
            if (written.contains(item) || item == MONEY) continue;
            Long cost = materials.cost(item);
            Way way = materials.way(item);
            Entry entry = null;
            if (coins ? cost != null && currency.isMoney(new ItemStack(item)) : item == Items.EMERALD || item == Items.EMERALD_BLOCK) entry = new Entry(Materials.emeralds(cost), "money", "", false);
            else if (buys.containsKey(item)) entry = new Entry(Materials.emeralds(cost), "trader buys", buys.get(item).trader, false);
            else if (way != null) entry = new Entry(Materials.emeralds(new Fraction(cost, 1).times(CRAFTED.numerator()).dividedBy(CRAFTED.denominator()).floor()), "recipe", way.name(), !sure.contains(item));
            else {
                entry = guess(item, wanted.test(item), level -> least(own, level, made.contains(item)), base -> value(entries, materials, base));
                // Its material is worth nothing here, so nobody knows how quickly it can be made again and again.
                if (entry != null && made.contains(item)) entry = new Entry(entry.value(), entry.source(), entry.from() + ", has a recipe", true);
                if (entry == null && cost != null) entry = new Entry(Materials.emeralds(cost), Entry.SOLD, sells.get(item).trader, true);
            }
            if (entry != null && entry.value().signum() > 0) entries.put(item, entry);
        }
        return new ValueList(entries, materials);
    }

    /** With coins an emerald is material: what somebody pays for it, otherwise half of what it stands for. */
    private static Fraction emerald() {
        ItemStack emerald = new ItemStack(Items.EMERALD);
        return AllOffers.asked().stream().filter(asked -> asked.wanted().isOneItem() && asked.wanted().isBought(emerald)).map(asked -> asked.price().dividedBy(asked.count())).max(Fraction::compareTo).orElse(new Fraction(1, 2));
    }

    static void fixMoney(Materials materials) {
        fixMoney(materials, Currency.current().hasPurse());
    }

    private static void fixMoney(Materials materials, boolean coins) {
        if (coins) {
            materials.money(MONEY, Materials.EMERALD);
            for (Currency.Coin coin : Currency.current().coins()) materials.money(coin.item(), Materials.of(Currency.current().inEmeralds(coin.value()))); // a pack can use items that are material as well
            long emerald = Materials.of(emerald());
            materials.fix(Items.EMERALD, emerald);
            materials.fix(Items.EMERALD_BLOCK, 9 * emerald);
        } else for (Item item : List.of(Items.EMERALD, Items.EMERALD_BLOCK)) materials.money(item, Materials.of(Currency.current().worth(new ItemStack(item))));
    }

    /** Of iron and diamond gear, in emeralds. Only used for guesses, never for an amount of a trade. */
    private static double value(Map<Item, Entry> entries, Materials materials, Item item) {
        Entry entry = entries.get(item);
        if (entry != null) return (double) entry.value().numerator() / entry.value().denominator();
        Long cost = materials.cost(item);
        return cost == null ? 0 : (double) cost * CRAFTED.numerator() / CRAFTED.denominator() / Materials.EMERALD;
    }

    /** What a level of RarityCore is worth at least. What can be made again and again can count less. */
    private static double least(ValueFile rules, int level, boolean crafted) {
        Fraction least = crafted && rules.crafted().containsKey(level) ? rules.crafted().get(level) : rules.levels().getOrDefault(level, Fraction.ZERO);
        return (double) least.numerator() / least.denominator();
    }

    @Nullable
    private static Entry guess(Item item, boolean wanted, IntToDoubleFunction levels, ToDoubleFunction<Item> value) {
        double best = 0;
        String from = "";
        double damage = sum(item, EquipmentSlot.MAINHAND, Set.of(Attributes.ATTACK_DAMAGE));
        if (damage > 0) {
            List<Item> like = TOOLS.entrySet().stream().filter(tool -> new ItemStack(item).is(tool.getKey())).map(Map.Entry::getValue).findFirst().orElse(List.of(Items.IRON_SWORD, Items.DIAMOND_SWORD));
            best = between(damage, like.getFirst(), like.getLast(), value, base -> sum(base, EquipmentSlot.MAINHAND, Set.of(Attributes.ATTACK_DAMAGE)));
            from = "attack damage " + number(damage + 1);
        }
        for (Map.Entry<EquipmentSlot, List<Item>> slot : ARMOR.entrySet()) {
            ToDoubleFunction<Item> armor = base -> sum(base, slot.getKey(), Set.of(Attributes.ARMOR, Attributes.ARMOR_TOUGHNESS));
            double points = armor.applyAsDouble(item);
            if (points <= 0) continue;
            double guess = between(points, slot.getValue().getFirst(), slot.getValue().getLast(), value, armor);
            if (guess <= best) continue;
            best = guess;
            from = "armor and toughness " + number(points);
        }
        int level = wanted || best > 0 ? Rarity.of(item) : 0;
        double least = levels.applyAsDouble(level);
        if (least > best) {
            best = least;
            from = "RarityCore level " + level;
        }
        return best <= 0 ? null : new Entry(new Fraction((long) Math.floor(best * 1000), 1000), "estimated", from, true);
    }

    /** A straight line through iron and diamond, from half of iron to one and a half times diamond. */
    private static double between(double points, Item iron, Item diamond, ToDoubleFunction<Item> value, ToDoubleFunction<Item> strength) {
        double low = strength.applyAsDouble(iron), high = strength.applyAsDouble(diamond), cheap = value.applyAsDouble(iron), dear = value.applyAsDouble(diamond);
        if (high <= low || dear <= cheap) return points < low ? cheap / 2 : cheap; // iron and diamond axes hit equally hard
        return Math.clamp(cheap + (points - low) / (high - low) * (dear - cheap), cheap / 2, dear * 1.5);
    }

    private static double sum(Item item, EquipmentSlot slot, Set<Holder<Attribute>> attributes) {
        double[] sum = new double[1];
        new ItemStack(item).forEachModifier(slot, (attribute, modifier) -> {
            if (modifier.operation() == net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation.ADD_VALUE && attributes.stream().anyMatch(attribute::is)) sum[0] += modifier.amount();
        });
        return sum[0];
    }

    private static String number(double number) {
        return java.math.BigDecimal.valueOf(number).setScale(1, java.math.RoundingMode.HALF_UP).stripTrailingZeros().toPlainString();
    }

    /**
     * What a merchant sells or barters, as a way to get it.
     *
     * @param discount the first price is as low as it can ever get
     */
    @Nullable
    static Way way(Known known, boolean discount) {
        return way(known.trader().toString(), known.offer(), discount ? known.least() : Fraction.of(known.offer().getBaseCostA().getCount()));
    }

    /** @param price pieces of the first price */
    @Nullable
    static Way way(String merchant, MerchantOffer offer, Fraction price) {
        ItemStack result = offer.getResult(), first = offer.getBaseCostA(), second = offer.getCostB();
        if (result.isEmpty() || Currency.current().isMoney(result)) return null;
        int pieces = Math.toIntExact(price.ceil());
        if (Currency.current().hasPurse() && (Currency.current().isMoney(first) || Currency.current().isMoney(second))) return paid(merchant, offer, price);
        List<Need> needs = new ArrayList<>(List.of(new Need(List.of(first.getItem()), pieces)));
        if (!second.isEmpty()) needs.add(new Need(List.of(second.getItem()), second.getCount()));
        return new Way(merchant, needs, result.getItem(), result.getCount(), result.getComponentsPatch().isEmpty(), true);
    }

    /** With coins: the exact amount of money, and what has to be given besides. */
    private static Way paid(String merchant, MerchantOffer offer, Fraction price) {
        Currency currency = Currency.current();
        ItemStack first = offer.getBaseCostA(), second = offer.getCostB(), result = offer.getResult();
        Fraction money = currency.worth(first.copyWithCount(1)).times(price).plus(currency.worth(second)).minus(ExactPrice.rounded(offer));
        int whole = Math.max(1, Math.toIntExact(money.ceil()));
        List<Need> needs = new ArrayList<>(List.of(new Need(List.of(MONEY), whole)));
        if (!currency.isMoney(first)) needs.add(new Need(List.of(first.getItem()), Math.toIntExact(price.ceil())));
        if (!second.isEmpty() && !currency.isMoney(second)) needs.add(new Need(List.of(second.getItem()), second.getCount()));
        return new Way(merchant, needs, result.getItem(), result.getCount(), result.getComponentsPatch().isEmpty(), true, Materials.of(Fraction.of(whole).minus(money)));
    }
}

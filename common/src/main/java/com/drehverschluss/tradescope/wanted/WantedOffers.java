package com.drehverschluss.tradescope.wanted;

import net.minecraft.world.item.Item;
import net.minecraft.core.registries.BuiltInRegistries;
import com.drehverschluss.tradescope.trade.Fraction;
import com.drehverschluss.tradescope.trade.Currency;
import com.drehverschluss.tradescope.trade.WantedOffer;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import javax.annotation.Nullable;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponentPredicate;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.trading.ItemCost;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.item.trading.MerchantOffers;

/**
 * An offer of the game cannot say "any sword with power level 4 to 7". So a merchant has an offer nobody else can ever use, whatever happens to Tradescope: it asks for a
 * barrier with data only this offer knows, and it never has any stock. Everything about it stands in that data, so it survives whatever keeps offers, also a time without
 * Tradescope. The game still counts how often it was used and forgets that when the villager restocks. Only Tradescope reads it, see {@link WantedOffer}.
 */
public final class WantedOffers {
    private static final String KEY = "tradescope_wanted", ENTRY = "entry", GATED = "gated", WANTS = "wants", LIMIT = "limit", PRICE = "price", PLAIN = "plain";

    /**
     * What stands in such an offer.
     *
     * @param entry id of the entry in the trader file
     * @param gated the entry needs an advancement
     * @param wants see {@link Wanted#text}
     * @param limit trades until the stock is used up
     * @param price emeralds if that is no whole number, then only with coins
     * @param plain it is about a single item without any conditions, but the game could not do it: the price is less than an emerald, or the item is one
     */
    public record Data(String entry, boolean gated, String wants, int limit, @Nullable Fraction price, boolean plain) {
        /** Nobody can use it as long as players pay with emeralds. */
        boolean needsCoins() {
            return plain || price != null;
        }
    }

    /** With the properties they were read with. Empty: cannot be read, for example because its mod is gone. */
    private record Known(int version, Optional<Wanted> wanted) {}

    private static final ConcurrentHashMap<String, Known> READ = new ConcurrentHashMap<>();
    private static final int MOST_READ = 1000;

    private WantedOffers() {}

    /** @param second something else that has to be given as well */
    public static MerchantOffer create(Data data, int count, Optional<ItemCost> second, ItemStack pays, int uses, int xp) {
        CompoundTag inside = new CompoundTag(), tag = new CompoundTag();
        inside.putString(ENTRY, data.entry);
        if (data.gated) inside.putBoolean(GATED, true);
        inside.putString(WANTS, data.wants);
        inside.putInt(LIMIT, data.limit);
        if (data.price != null) inside.putString(PRICE, data.price.toString());
        if (data.plain) inside.putBoolean(PLAIN, true);
        tag.put(KEY, inside);
        DataComponentMap components = DataComponentMap.builder().set(DataComponents.CUSTOM_DATA, CustomData.of(tag))
            .set(DataComponents.CUSTOM_NAME, Component.translatableWithFallback("tradescope.wanted.vanilla", "Only in the trade window of Tradescope")).build();
        return new MerchantOffer(new ItemCost(Items.BARRIER.builtInRegistryHolder(), count, DataComponentPredicate.allOf(components)), second, pays, uses, 0, xp, 0);
    }

    /** Null for every usual offer. */
    @Nullable
    public static Data data(MerchantOffer offer) {
        ItemStack cost = offer.getItemCostA().itemStack();
        if (!cost.is(Items.BARRIER)) return null;
        CustomData custom = cost.get(DataComponents.CUSTOM_DATA);
        if (custom == null || !custom.contains(KEY)) return null;
        CompoundTag inside = custom.copyTag().getCompound(KEY);
        return inside.contains(ENTRY, Tag.TAG_STRING) ? new Data(inside.getString(ENTRY), inside.getBoolean(GATED), inside.getString(WANTS), inside.getInt(LIMIT), inside.contains(PRICE) ? Fraction.parse(inside.getString(PRICE)) : null, inside.getBoolean(PLAIN)) : null;
    }

    /** What is wanted, null if it cannot be read at the moment: then nobody can sell anything here. */
    @Nullable
    public static Wanted wanted(Data data) {
        if (data.needsCoins() && !Currency.current().hasPurse()) return null;
        int version = PropertyFiles.version();
        Known known = READ.get(data.wants);
        if (known == null || known.version != version) {
            if (READ.size() >= MOST_READ) READ.clear();
            READ.put(data.wants, known = new Known(version, read(data.wants)));
        }
        return known.wanted.orElse(null);
    }

    /** What stands in the offer for a single item. */
    public static String plain(Item item) {
        JsonObject json = new JsonObject();
        json.addProperty("match", BuiltInRegistries.ITEM.getKey(item).toString());
        return json.toString();
    }

    private static Optional<Wanted> read(String wants) {
        try {
            return JsonParser.parseString(wants) instanceof JsonObject json ? Optional.of(Wanted.read(json, PropertyFiles.current())) : Optional.empty();
        } catch (WantedException | RuntimeException e) {
            return Optional.empty();
        }
    }

    /** The offers as Tradescope trades with them, at the same positions. The very same list if none of them is special. */
    public static MerchantOffers view(MerchantOffers offers) {
        MerchantOffers view = null;
        for (int i = 0; i < offers.size(); i++) {
            Data data = data(offers.get(i));
            if (data == null) continue;
            if (view == null) (view = new MerchantOffers()).addAll(List.copyOf(offers));
            Wanted wanted = wanted(data);
            view.set(i, new WantedOffer(offers.get(i), wanted == null ? 0 : Math.max(0, data.limit - offers.get(i).getUses()), stack -> wanted != null && wanted.isBought(stack), data.plain && wanted != null ? new ItemStack(wanted.items().findFirst().orElseThrow()) : ItemStack.EMPTY));
        }
        return view == null ? offers : view;
    }
}

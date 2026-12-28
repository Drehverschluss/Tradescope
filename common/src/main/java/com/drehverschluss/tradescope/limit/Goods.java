package com.drehverschluss.tradescope.limit;

import com.google.gson.JsonParser;
import com.drehverschluss.tradescope.mystery.Mystery;
import com.drehverschluss.tradescope.mystery.MysteryData;
import com.drehverschluss.tradescope.trade.Currency;
import com.drehverschluss.tradescope.trade.OfferTerms;
import com.drehverschluss.tradescope.trade.OfferTerms.Kind;
import com.drehverschluss.tradescope.wanted.WantedOffers;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.NbtOps;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.trading.MerchantOffer;

/**
 * What an offer is about, whatever it costs: bought or sold, the item and its data. Two books with different enchantments are different goods, two farmers with bundles of another size
 * have the same. For everything with certain properties the conditions count.
 *
 * @param sold   the player gets money for it
 * @param key    the same for the same goods, short enough to be saved
 * @param bundle pieces for one trade as the merchant usually asks for them: a discount does not make the limit larger or smaller
 */
public record Goods(boolean sold, String key, int bundle) {
    static final char SOLD = 's', BOUGHT = 'b';
    private static final char SEPARATOR = '|', MATCHING = '?';

    /** @param offer as the merchant has it */
    public static Goods of(MerchantOffer offer, HolderLookup.Provider registries) {
        WantedOffers.Data wanted = WantedOffers.data(offer);
        if (wanted != null && wanted.plain()) return new Goods(true, "" + SOLD + SEPARATOR + JsonParser.parseString(wanted.wants()).getAsJsonObject().get("match").getAsString(), offer.getItemCostA().count());
        if (wanted != null) return new Goods(true, "" + SOLD + SEPARATOR + MATCHING + sum(wanted.wants()), offer.getItemCostA().count());
        OfferTerms terms = OfferTerms.of(Currency.current(), offer);
        boolean sold = terms.kind() == Kind.SELL;
        ItemStack item = !sold ? offer.getResult() : terms.itemsA() > 0 ? offer.getBaseCostA() : offer.getCostB();
        return new Goods(sold, "" + (sold ? SOLD : BOUGHT) + SEPARATOR + BuiltInRegistries.ITEM.getKey(item.getItem()) + data(item, registries), Math.max(1, item.getCount()));
    }

    private static String data(ItemStack item, HolderLookup.Provider registries) {
        // Another price, name or picture makes no other goods out of it.
        if (item.get(Mystery.DATA) instanceof MysteryData mystery) return SEPARATOR + sum(mystery.goods());
        DataComponentPatch patch = item.getComponentsPatch();
        if (patch.isEmpty()) return "";
        // The game writes the names inside in a lasting order.
        return SEPARATOR + sum(DataComponentPatch.CODEC.encodeStart(registries.createSerializationContext(NbtOps.INSTANCE), patch).result().map(Object::toString).orElseGet(patch::toString));
    }

    private static String sum(String text) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-1").digest(text.getBytes(StandardCharsets.UTF_8)), 0, 8);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    /** The item in a key, empty if it stands for conditions. */
    static String item(String key) {
        String rest = key.substring(2);
        int end = rest.indexOf(SEPARATOR);
        return rest.isEmpty() || rest.charAt(0) == MATCHING ? "" : end < 0 ? rest : rest.substring(0, end);
    }
}

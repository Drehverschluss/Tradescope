package com.drehverschluss.tradescope.trade;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.item.trading.MerchantOffers;

/**
 * What a trader file says about an offer that is not in the offer itself.
 *
 * @param lock  why this player cannot trade it yet, empty if it is open
 * @param lines own lines below the item tooltip in the trade window
 * @param wanted the offer is for everything with certain properties
 */
public record OfferInfo(Optional<Component> lock, List<Component> lines, Optional<WantedInfo> wanted) {
    public static final OfferInfo NONE = new OfferInfo(Optional.empty(), List.of());
    public static final StreamCodec<RegistryFriendlyByteBuf, OfferInfo> STREAM_CODEC = StreamCodec.composite(
        ByteBufCodecs.optional(ComponentSerialization.STREAM_CODEC), OfferInfo::lock, ComponentSerialization.STREAM_CODEC.apply(ByteBufCodecs.list()), OfferInfo::lines,
        ByteBufCodecs.optional(WantedInfo.STREAM_CODEC), OfferInfo::wanted, OfferInfo::new);

    public OfferInfo(Optional<Component> lock, List<Component> lines) {
        this(lock, lines, Optional.empty());
    }

    public boolean isLocked() {
        return lock.isPresent();
    }

    /**
     * The offers for the vanilla window, which knows no locks: a locked offer looks used up, and its goods name the reason. Only
     * copies to look at, the merchant never hands them out.
     */
    public static MerchantOffers forVanilla(MerchantOffers offers, Map<Integer, OfferInfo> infos) {
        if (infos.values().stream().noneMatch(OfferInfo::isLocked)) return offers;
        MerchantOffers shown = new MerchantOffers();
        for (int i = 0; i < offers.size(); i++) {
            OfferInfo info = infos.getOrDefault(i, NONE);
            MerchantOffer offer = offers.get(i);
            if (info.isLocked()) {
                ItemStack goods = offer.getResult().copy();
                List<Component> lore = new ArrayList<>(goods.getOrDefault(DataComponents.LORE, ItemLore.EMPTY).lines());
                if (lore.size() < ItemLore.MAX_LINES) lore.add(info.lock().get().copy().withStyle(style -> style.withColor(0xFF5555).withItalic(false)));
                goods.set(DataComponents.LORE, new ItemLore(lore));
                MerchantOffer locked = new MerchantOffer(offer.getItemCostA(), offer.getItemCostB(), goods, offer.getUses(), offer.getMaxUses(), offer.getXp(), offer.getPriceMultiplier(), offer.getDemand());
                locked.setSpecialPriceDiff(offer.getSpecialPriceDiff());
                locked.setToOutOfStock();
                offer = locked;
            }
            shown.add(offer);
        }
        return shown;
    }
}

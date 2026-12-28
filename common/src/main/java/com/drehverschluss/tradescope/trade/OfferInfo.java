package com.drehverschluss.tradescope.trade;

import com.drehverschluss.tradescope.limit.Funds;
import com.drehverschluss.tradescope.limit.Limit;
import com.drehverschluss.tradescope.limit.MerchantFunds;
import com.drehverschluss.tradescope.limit.Refill;
import com.drehverschluss.tradescope.sale.SaleInfo;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import javax.annotation.Nullable;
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
 * @param limit  how much this player can still trade, empty if nothing is limited
 * @param sale    the goods cost less today
 * @param gone    there is nothing left of it: the window does not show it at all
 * @param started what has been traded of the next bundle already, only with coins, see {@link Started}
 * @param exact   the price if it is something between whole emeralds, null if the offer says it
 * @param stopped the discount would be even larger without the limit of so many percent, 0 if it is as large as it should be
 */
public record OfferInfo(Optional<Component> lock, List<Component> lines, Optional<WantedInfo> wanted, Optional<Limit> limit, int stopped, Optional<SaleInfo> sale, boolean gone, Fraction started, @Nullable ExactPrice exact) {
    public static final OfferInfo NONE = new OfferInfo(Optional.empty(), List.of());
    private static final StreamCodec<RegistryFriendlyByteBuf, OfferInfo> USUAL = StreamCodec.composite(
        ByteBufCodecs.optional(ComponentSerialization.STREAM_CODEC), OfferInfo::lock, ComponentSerialization.STREAM_CODEC.apply(ByteBufCodecs.list()), OfferInfo::lines,
        ByteBufCodecs.optional(WantedInfo.STREAM_CODEC), OfferInfo::wanted, ByteBufCodecs.optional(Limit.STREAM_CODEC), OfferInfo::limit, ByteBufCodecs.VAR_INT, OfferInfo::stopped, ByteBufCodecs.optional(SaleInfo.STREAM_CODEC), OfferInfo::sale, OfferInfo::new);
    public static final StreamCodec<RegistryFriendlyByteBuf, OfferInfo> STREAM_CODEC = StreamCodec.of((buffer, info) -> {
        buffer.writeBoolean(info.gone);
        buffer.writeVarLong(info.started.numerator()).writeVarLong(info.started.denominator());
        ExactPrice.write(buffer, info.exact);
        USUAL.encode(buffer, info);
    }, buffer -> {
        boolean gone = buffer.readBoolean();
        Fraction started = new Fraction(buffer.readVarLong(), buffer.readVarLong());
        ExactPrice exact = ExactPrice.read(buffer);
        OfferInfo info = USUAL.decode(buffer);
        return gone ? gone(info.lock.orElseThrow()) : info.with(started, exact);
    });

    public OfferInfo(Optional<Component> lock, List<Component> lines, Optional<WantedInfo> wanted, Optional<Limit> limit, int stopped, Optional<SaleInfo> sale) {
        this(lock, lines, wanted, limit, stopped, sale, false, Fraction.ZERO, null);
    }

    public OfferInfo with(Fraction started, @Nullable ExactPrice exact) {
        return new OfferInfo(lock, lines, wanted, limit, stopped, sale, gone, started, exact);
    }

    /** @param why for the window of the game, which shows every offer */
    public static OfferInfo gone(Component why) {
        return new OfferInfo(Optional.of(why), List.of(), Optional.empty(), Optional.empty(), 0, Optional.empty(), true, Fraction.ZERO, null);
    }

    public OfferInfo(Optional<Component> lock, List<Component> lines) {
        this(lock, lines, Optional.empty());
    }

    /** Without limits. */
    public OfferInfo(Optional<Component> lock, List<Component> lines, Optional<WantedInfo> wanted) {
        this(lock, lines, wanted, Optional.empty(), 0, Optional.empty());
    }

    public boolean isLocked() {
        return lock.isPresent();
    }

    /** The player has had enough of it for now. */
    public boolean isUsedUp() {
        return limit.isPresent() && limit.get().left() == 0;
    }

    /**
     * The offers for the vanilla window, which knows no locks: a locked offer looks used up, and its goods name the reason. The same for what the player has had enough of and for
     * what the merchant has too little money for. Only
     * copies to look at, the merchant never hands them out.
     *
     * @param refill when there is more, null if nothing is limited
     * @param funds   the money of the merchant, null if there is no end to it
     */
    public static MerchantOffers forVanilla(MerchantOffers offers, Map<Integer, OfferInfo> infos, @Nullable Refill refill, @Nullable Funds funds) {
        if (funds == null && infos.values().stream().noneMatch(info -> info.isLocked() || refill != null && info.isUsedUp())) return offers;
        MerchantOffers shown = new MerchantOffers();
        for (int i = 0; i < offers.size(); i++) {
            OfferInfo info = infos.getOrDefault(i, NONE);
            MerchantOffer offer = offers.get(i);
            Fraction payout = funds == null ? Fraction.ZERO : MerchantFunds.payout(offer);
            long payable = payout.signum() == 0 ? Long.MAX_VALUE : funds.money().dividedBy(payout).floor();
            if (info.isLocked() || refill != null && info.isUsedUp() && info.wanted().isEmpty() || payable == 0) {
                Component why = info.isLocked() ? info.lock().get() : payable == 0 ? funds.message() : refill.message();
                ItemStack goods = offer.getResult().copy();
                List<Component> lore = new ArrayList<>(goods.getOrDefault(DataComponents.LORE, ItemLore.EMPTY).lines());
                if (lore.size() < ItemLore.MAX_LINES) lore.add(why.copy().withStyle(style -> style.withColor(0xFF5555).withItalic(false)));
                goods.set(DataComponents.LORE, new ItemLore(lore));
                MerchantOffer locked = new MerchantOffer(offer.getItemCostA(), offer.getItemCostB(), goods, offer.getUses(), offer.getMaxUses(), offer.getXp(), offer.getPriceMultiplier(), offer.getDemand());
                locked.setSpecialPriceDiff(offer.getSpecialPriceDiff());
                locked.setToOutOfStock();
                offer = locked;
            } else if (payable < offer.getMaxUses() - offer.getUses()) { // so the client knows as well when the money is gone
                MerchantOffer fewer = new MerchantOffer(offer.getItemCostA(), offer.getItemCostB(), offer.getResult(), offer.getUses(), offer.getUses() + (int) payable, offer.getXp(), offer.getPriceMultiplier(), offer.getDemand());
                fewer.setSpecialPriceDiff(offer.getSpecialPriceDiff());
                offer = fewer;
            }
            shown.add(offer);
        }
        return shown;
    }
}

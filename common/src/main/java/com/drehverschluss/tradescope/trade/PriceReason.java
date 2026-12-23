package com.drehverschluss.tradescope.trade;

import java.util.EnumSet;
import java.util.Set;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.trading.Merchant;
import net.minecraft.world.item.trading.MerchantOffer;

/** Why a merchant gives this player special prices. Only the server knows. */
public enum PriceReason {
    HERO_OF_THE_VILLAGE,
    GOOD_REPUTATION,
    BAD_REPUTATION,
    /** The prices differ from what vanilla would set: another mod. */
    OTHER;

    /** Compares the special prices with what vanilla calculates ({@code Villager.updateSpecialPrices}). */
    public static Set<PriceReason> find(Player player, Merchant trader) {
        Set<PriceReason> reasons = EnumSet.noneOf(PriceReason.class);
        int reputation = trader instanceof Villager villager ? villager.getPlayerReputation(player) : 0;
        MobEffectInstance hero = trader instanceof Villager ? player.getEffect(MobEffects.HERO_OF_THE_VILLAGE) : null;
        for (MerchantOffer offer : trader.getOffers()) {
            int byReputation = -Mth.floor(reputation * offer.getPriceMultiplier());
            int byHero = hero == null ? 0 : -Math.max(1, Mth.floor((0.3 + 0.0625 * hero.getAmplifier()) * offer.getBaseCostA().getCount()));
            if (byHero != 0) reasons.add(HERO_OF_THE_VILLAGE);
            if (byReputation != 0) reasons.add(byReputation < 0 ? GOOD_REPUTATION : BAD_REPUTATION);
            if (offer.getSpecialPriceDiff() != byReputation + byHero) reasons.add(OTHER);
        }
        return reasons;
    }
}

package com.drehverschluss.tradescope.mixin;

import com.drehverschluss.tradescope.trade.Currency;
import com.drehverschluss.tradescope.trade.CoinOffer;
import com.drehverschluss.tradescope.limit.Limits;
import com.drehverschluss.tradescope.limit.MerchantFunds;
import com.drehverschluss.tradescope.mystery.Mystery;
import com.drehverschluss.tradescope.sale.Sales;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import java.util.Map;
import com.drehverschluss.tradescope.trade.Fraction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.MerchantResultSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.trading.Merchant;
import net.minecraft.world.item.trading.MerchantOffer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

/** A trade in the window of the game counts for the limit of the player and the funds of the merchant as well. */
@Mixin(MerchantResultSlot.class)
abstract class MerchantResultSlotMixin {
    @WrapOperation(method = "onTake", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/item/trading/Merchant;notifyTrade(Lnet/minecraft/world/item/trading/MerchantOffer;)V"))
    private void tradescope$count(Merchant merchant, MerchantOffer offer, Operation<Void> notifyTrade, Player player, ItemStack stack) {
        Mystery.whileBuying(player, offer, () -> {
            tradescope$countNow(merchant, offer, notifyTrade, player);
            return true;
        });
    }

    @WrapOperation(method = "onTake", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/item/trading/MerchantOffer;take(Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/item/ItemStack;)Z"))
    private boolean tradescope$takeCoins(MerchantOffer offer, ItemStack a, ItemStack b, Operation<Boolean> take) {
        return CoinOffer.isNeeded() ? CoinOffer.of(offer).take(a, b) : take.call(offer, a, b);
    }

    @Unique
    private static void tradescope$countNow(Merchant merchant, MerchantOffer offer, Operation<Void> notifyTrade, Player player) {
        if (Limits.isBooking() || !(player instanceof ServerPlayer customer) || !Currency.current().hasPurse() && !Limits.applies(merchant) && !MerchantFunds.applies(merchant) && !Sales.applies(merchant)) {
            notifyTrade.call(merchant, offer);
            return;
        }
        Limits.count(customer, merchant, offer, Fraction.of(1));
        if (MerchantFunds.inGame(customer, merchant, offer, () -> notifyTrade.call(merchant, offer))) Sales.traded(customer, merchant, Map.of(offer, 1));
        Limits.booked(merchant, offer);
        Limits.countedInGame(customer, merchant, offer);
    }
}

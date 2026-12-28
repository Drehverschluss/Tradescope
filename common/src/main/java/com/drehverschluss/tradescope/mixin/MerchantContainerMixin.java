package com.drehverschluss.tradescope.mixin;

import net.minecraft.world.item.trading.MerchantOffers;
import net.minecraft.world.item.ItemStack;
import com.drehverschluss.tradescope.trade.CoinOffer;
import com.drehverschluss.tradescope.limit.Limits;
import com.drehverschluss.tradescope.trader.OfferLocks;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.world.inventory.MerchantContainer;
import net.minecraft.world.item.trading.Merchant;
import net.minecraft.world.item.trading.MerchantOffer;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

/** The vanilla menu treats a locked offer like one that is used up: there is never a result to take. The same for what the player has had enough of. */
@Mixin(MerchantContainer.class)
abstract class MerchantContainerMixin {
    /** With coins the emeralds in the offers stand for the price, nobody can pay with them. */
    @WrapOperation(method = "updateSellItem", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/item/trading/MerchantOffers;getRecipeFor(Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/item/ItemStack;I)Lnet/minecraft/world/item/trading/MerchantOffer;"))
    private MerchantOffer tradescope$paidWithCoins(MerchantOffers offers, ItemStack a, ItemStack b, int chosen, Operation<MerchantOffer> find) {
        return CoinOffer.isNeeded() ? CoinOffer.find(offers, a, b, chosen) : find.call(offers, a, b, chosen);
    }

    @WrapOperation(method = "updateSellItem", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/item/trading/MerchantOffer;assemble()Lnet/minecraft/world/item/ItemStack;"))
    private ItemStack tradescope$payWithCoins(MerchantOffer offer, Operation<ItemStack> assemble) {
        return CoinOffer.isNeeded() ? CoinOffer.of(offer).assemble() : assemble.call(offer);
    }

    @Shadow
    @Final
    private Merchant merchant;

    @WrapOperation(method = "updateSellItem", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/item/trading/MerchantOffer;isOutOfStock()Z"))
    private boolean tradescope$isLocked(MerchantOffer offer, Operation<Boolean> outOfStock) {
        return Limits.isUsedUp(merchant, offer, () -> outOfStock.call(offer)) || OfferLocks.isLocked(merchant, offer);
    }
}

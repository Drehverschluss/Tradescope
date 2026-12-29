package com.drehverschluss.tradescope.mixin;

import com.drehverschluss.tradescope.inventory.Collecting;
import com.drehverschluss.tradescope.trade.CoinOffer;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.world.inventory.MerchantMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.item.trading.MerchantOffers;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(MerchantMenu.class)
abstract class MerchantMenuMixin {
    /** See {@link Collecting}. */
    @ModifyReturnValue(method = "canTakeItemForPickAll", at = @At("RETURN"))
    private boolean tradescope$collects(boolean usual, ItemStack stack, Slot slot) {
        MerchantMenu menu = (MerchantMenu) (Object) this;
        return usual || Collecting.isPossible(menu, menu.trader.isClientSide(), slot);
    }

    /** A click on an offer in the window of the game gets the coins out of the inventory instead of emeralds. */
    @WrapOperation(method = "tryMoveItems", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/item/trading/MerchantOffers;get(I)Ljava/lang/Object;"))
    private Object tradescope$inCoins(MerchantOffers offers, int index, Operation<Object> get) {
        return CoinOffer.of((MerchantOffer) get.call(offers, index));
    }
}

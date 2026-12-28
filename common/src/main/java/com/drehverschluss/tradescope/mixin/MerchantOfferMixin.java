package com.drehverschluss.tradescope.mixin;

import com.drehverschluss.tradescope.limit.PriceRules;
import com.drehverschluss.tradescope.mystery.Mystery;
import com.drehverschluss.tradescope.sale.OfferSale;
import com.drehverschluss.tradescope.trader.OfferMark;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.mojang.serialization.Codec;
import javax.annotation.Nullable;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.trading.ItemCost;
import net.minecraft.world.item.trading.MerchantOffer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** An offer remembers the entry of the trader file it came from. */
@Mixin(MerchantOffer.class)
abstract class MerchantOfferMixin implements OfferMark.Holder, OfferSale.Holder {
    @Unique
    @Nullable
    private OfferMark tradescope$mark;

    @Override
    @Nullable
    public OfferMark tradescope$mark() {
        return tradescope$mark;
    }

    @Override
    public void tradescope$mark(@Nullable OfferMark mark) {
        tradescope$mark = mark;
    }

    /** Never copied and never saved: it belongs to this very offer for as long as somebody trades. */
    @Unique
    @Nullable
    private OfferSale tradescope$sale;

    @Override
    @Nullable
    public OfferSale tradescope$sale() {
        return tradescope$sale;
    }

    @Override
    public void tradescope$sale(@Nullable OfferSale sale) {
        tradescope$sale = sale;
    }

    @Inject(method = "<init>(Lnet/minecraft/world/item/trading/MerchantOffer;)V", at = @At("RETURN"))
    private void tradescope$copyMark(MerchantOffer other, CallbackInfo info) {
        tradescope$mark = OfferMark.of(other);
    }

    /** Everything that is about the first price asks this method, for both windows. */
    @WrapMethod(method = "getModifiedCostCount")
    private int tradescope$priceRules(ItemCost cost, Operation<Integer> normal) {
        if (Mystery.isSoldBy((MerchantOffer) (Object) this)) return cost.count();
        int price = normal.call(cost);
        return PriceRules.current() == null && tradescope$sale == null ? price : PriceRules.count((MerchantOffer) (Object) this, cost, price);
    }

    /** Mystery goods have one price for everybody: no reputation, no hero, no hat of another mod, and no demand. */
    @Inject(method = {"addToSpecialPriceDiff", "setSpecialPriceDiff", "updateDemand"}, at = @At("HEAD"), cancellable = true)
    private void tradescope$samePrice(CallbackInfo info) {
        if (Mystery.isSoldBy((MerchantOffer) (Object) this)) info.cancel();
    }

    /** What came out of mystery goods is not sold to traders, in the window of the game as well. */
    @Inject(method = "satisfiedBy", at = @At("HEAD"), cancellable = true)
    private void tradescope$refuse(ItemStack a, ItemStack b, CallbackInfoReturnable<Boolean> info) {
        if (Mystery.isRefused(a) || Mystery.isRefused(b)) info.setReturnValue(false);
    }

    @ModifyExpressionValue(method = "<clinit>", at = @At(value = "INVOKE",
        target = "Lcom/mojang/serialization/codecs/RecordCodecBuilder;create(Ljava/util/function/Function;)Lcom/mojang/serialization/Codec;", remap = false))
    private static Codec<MerchantOffer> tradescope$saveMark(Codec<MerchantOffer> plain) {
        return OfferMark.saved(plain);
    }
}

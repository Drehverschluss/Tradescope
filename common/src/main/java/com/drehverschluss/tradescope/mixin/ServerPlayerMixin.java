package com.drehverschluss.tradescope.mixin;

import com.drehverschluss.tradescope.coin.Purse;
import com.drehverschluss.tradescope.limit.Bought;
import com.drehverschluss.tradescope.limit.Funds;
import com.drehverschluss.tradescope.limit.Limit;
import com.drehverschluss.tradescope.limit.Limits;
import com.drehverschluss.tradescope.limit.MerchantFunds;
import com.drehverschluss.tradescope.mystery.Mystery;
import com.drehverschluss.tradescope.mystery.Opened;
import com.drehverschluss.tradescope.network.TradeNetwork;
import com.drehverschluss.tradescope.sale.Sales;
import com.drehverschluss.tradescope.stall.Handed;
import com.drehverschluss.tradescope.stall.StallMenu;
import com.drehverschluss.tradescope.trade.OfferInfo;
import com.drehverschluss.tradescope.trader.OfferLocks;
import com.drehverschluss.tradescope.trader.OfferMark;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import java.util.Map;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.inventory.MerchantMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.trading.Merchant;
import net.minecraft.world.item.trading.MerchantOffers;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ServerPlayer.class)
abstract class ServerPlayerMixin implements Handed, Bought.Holder, Opened.Holder, Purse.Holder {
    @Unique
    private Mark tradescope$handed;
    @Unique
    private final Bought tradescope$bought = new Bought();
    @Unique
    private final Opened tradescope$opened = new Opened();
    @Unique
    private final Purse tradescope$purse = new Purse();

    @Inject(method = "addAdditionalSaveData", at = @At("TAIL"))
    private void tradescope$save(CompoundTag tag, CallbackInfo info) {
        Mark.save(tradescope$handed, tag);
        tradescope$bought.write(tag);
        tradescope$opened.write(tag);
        tradescope$purse.write(tag);
    }

    @Inject(method = "readAdditionalSaveData", at = @At("TAIL"))
    private void tradescope$load(CompoundTag tag, CallbackInfo info) {
        tradescope$handed = Mark.load(tag);
        tradescope$bought.load(tag.getCompound(Bought.KEY));
        tradescope$opened.load(tag);
        tradescope$purse.load(tag);
    }

    /** After dying the player is another object. */
    @Inject(method = "restoreFrom", at = @At("TAIL"))
    private void tradescope$keep(ServerPlayer old, boolean everything, CallbackInfo info) {
        tradescope$handed = ((Handed) old).tradescope$handed();
        tradescope$bought.take(((Bought.Holder) old).tradescope$bought());
        tradescope$opened.take(((Opened.Holder) old).tradescope$opened());
        tradescope$purse.take(((Purse.Holder) old).tradescope$purse());
    }

    /** Money another mod gives for a trade that is just being booked, see {@link MerchantFunds#withExtra}. */
    @WrapMethod(method = "drop(Lnet/minecraft/world/item/ItemStack;ZZ)Lnet/minecraft/world/entity/item/ItemEntity;")
    private ItemEntity tradescope$dropFromFunds(ItemStack stack, boolean around, boolean trace, Operation<ItemEntity> drop) {
        if (Mystery.isDoubled((ServerPlayer) (Object) this, stack)) return null;
        if (MerchantFunds.isPaidInCoins((ServerPlayer) (Object) this, stack)) return null;
        int payable = MerchantFunds.payable((ServerPlayer) (Object) this, stack);
        if (payable < 0) return drop.call(stack, around, trace);
        ItemEntity dropped = payable == 0 ? null : drop.call(stack.copyWithCount(payable), around, trace);
        if (dropped != null) MerchantFunds.added(stack, payable);
        return dropped;
    }

    @Override
    public Purse tradescope$purse() {
        return tradescope$purse;
    }

    @Override
    public Opened tradescope$opened() {
        return tradescope$opened;
    }

    @Override
    public Bought tradescope$bought() {
        return tradescope$bought;
    }

    @Override
    public Mark tradescope$handed() {
        return tradescope$handed;
    }

    @Override
    public void tradescope$handed(Mark mark) {
        tradescope$handed = mark;
    }

    /** The vanilla window gets locked offers as used up ones, and those the player has had enough of or the merchant cannot pay for. A client with Tradescope gets the real ones and the reasons right behind. */
    @WrapMethod(method = "sendMerchantOffers")
    private void tradescope$showLocks(int containerId, MerchantOffers offers, int level, int xp, boolean showProgress, boolean canRestock, Operation<Void> send) {
        ServerPlayer self = (ServerPlayer) (Object) this;
        Merchant merchant = self.containerMenu instanceof MerchantMenu menu && !(menu instanceof StallMenu) && menu.containerId == containerId ? menu.trader : null;
        if (merchant != null) Sales.apply(self, merchant); // before anybody looks at a price
        Map<Integer, Limit> limits = merchant == null ? Map.of() : Limits.of(self, merchant, offers);
        Map<Integer, OfferInfo> infos = merchant == null ? Map.of() : OfferLocks.infos(self, merchant, offers, limits);
        Funds funds = merchant == null ? null : MerchantFunds.of(self, merchant);
        send.call(containerId, OfferInfo.forVanilla(Limits.shown(offers, limits), infos, merchant == null ? null : Limits.refill(self.server, merchant), funds), level, xp, showProgress, canRestock);
        if (merchant != null && Limits.isShown(merchant) || offers.stream().anyMatch(offer -> OfferMark.of(offer) != null) || infos.values().stream().anyMatch(info -> info.started().signum() > 0)) TradeNetwork.sendUpdate(self); // also if the last lock is gone
    }
}

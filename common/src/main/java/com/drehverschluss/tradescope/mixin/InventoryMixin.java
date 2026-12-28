package com.drehverschluss.tradescope.mixin;

import com.drehverschluss.tradescope.limit.MerchantFunds;
import com.drehverschluss.tradescope.mystery.Mystery;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(Inventory.class)
abstract class InventoryMixin {
    @Shadow
    @Final
    public Player player;

    /** Money another mod gives for a trade that is just being booked, see {@link MerchantFunds#withExtra}. What the merchant cannot pay is gone, so nobody drops it either. */
    @WrapMethod(method = "add(ILnet/minecraft/world/item/ItemStack;)Z")
    private boolean tradescope$addFromFunds(int slot, ItemStack stack, Operation<Boolean> add) {
        if (Mystery.isDoubled(player, stack)) { // one trade, one of them: whoever wants more has to pay for it
            stack.setCount(0);
            return true;
        }
        if (MerchantFunds.isPaidInCoins(player, stack)) return true;
        int payable = MerchantFunds.payable(player, stack);
        if (payable < 0) return add.call(slot, stack);
        ItemStack kind = stack.copy();
        stack.setCount(payable);
        if (payable == 0) return true;
        boolean added = add.call(slot, stack);
        MerchantFunds.added(kind, payable - stack.getCount());
        return added;
    }
}

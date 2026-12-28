package com.drehverschluss.tradescope.mixin.client;

import com.drehverschluss.tradescope.trade.CoinOffer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.MerchantScreen;
import net.minecraft.world.entity.npc.ClientSideMerchant;
import net.minecraft.world.inventory.MerchantMenu;
import net.minecraft.world.item.trading.MerchantOffers;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** The window of the game and those of other mods show coins where the offers have emeralds. The one of Tradescope knows the prices itself. */
@Mixin(ClientSideMerchant.class)
abstract class ClientSideMerchantMixin {
    @ModifyVariable(method = "overrideOffers", at = @At("HEAD"), argsOnly = true)
    private MerchantOffers tradescope$inCoins(MerchantOffers offers) {
        Minecraft minecraft = Minecraft.getInstance();
        boolean own = minecraft.player != null && minecraft.player.containerMenu instanceof MerchantMenu && !(minecraft.screen instanceof MerchantScreen);
        return own ? offers : CoinOffer.all(offers);
    }
}

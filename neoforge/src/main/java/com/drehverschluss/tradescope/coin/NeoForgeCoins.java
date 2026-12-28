package com.drehverschluss.tradescope.coin;

import java.util.List;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Item;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

/** Registers the coins. Runs on both sides. */
public final class NeoForgeCoins {
    private NeoForgeCoins() {}

    public static void register(IEventBus modEventBus) {
        modEventBus.addListener(RegisterEvent.class, event -> {
            for (ResourceLocation id : List.of(Coins.BRONZE, Coins.SILVER, Coins.GOLD)) event.register(Registries.ITEM, id, () -> new Item(new Item.Properties()));
        });
        // For the coins of every mod a pack uses, so it is no matter of the item.
        NeoForge.EVENT_BUS.addListener(PlayerInteractEvent.RightClickItem.class, event -> {
            if (!Purses.isCoin(event.getItemStack()) || event.getEntity().isSpectator()) return;
            if (event.getEntity() instanceof ServerPlayer player) Purses.clicked(player, event.getHand());
            event.setCancellationResult(InteractionResult.sidedSuccess(event.getLevel().isClientSide));
            event.setCanceled(true);
        });
    }
}

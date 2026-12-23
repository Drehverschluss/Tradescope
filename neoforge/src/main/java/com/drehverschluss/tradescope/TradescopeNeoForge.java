package com.drehverschluss.tradescope;

import com.drehverschluss.tradescope.config.ServerConfig;
import com.drehverschluss.tradescope.network.NeoForgeNetwork;
import com.drehverschluss.tradescope.network.TradeNetwork;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.inventory.MerchantMenu;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerContainerEvent;

/**
 * NeoForge entry point for both sides. It also runs on a dedicated server, so it must never touch client classes;
 * everything client-side belongs in {@link TradescopeNeoForgeClient}.
 */
@Mod(Constants.MOD_ID)
public class TradescopeNeoForge {
    public TradescopeNeoForge(IEventBus modEventBus, ModContainer modContainer) {
        modContainer.registerConfig(ModConfig.Type.SERVER, ServerConfig.SPEC);
        modEventBus.addListener(NeoForgeNetwork::register);
        NeoForge.EVENT_BUS.addListener(TradescopeNeoForge::onMenuOpened);
        NeoForge.EVENT_BUS.addListener(TradescopeNeoForge::onMenuClosed);
    }

    private static void onMenuOpened(PlayerContainerEvent.Open event) {
        if (event.getEntity() instanceof ServerPlayer player && event.getContainer() instanceof MerchantMenu menu) TradeNetwork.onOpened(player, menu);
    }

    private static void onMenuClosed(PlayerContainerEvent.Close event) {
        if (event.getEntity() instanceof ServerPlayer player && event.getContainer() instanceof MerchantMenu menu) TradeNetwork.onClosed(player, menu);
    }
}

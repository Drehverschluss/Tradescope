package com.drehverschluss.tradescope;

import com.drehverschluss.tradescope.config.ServerConfig;
import com.drehverschluss.tradescope.network.NeoForgeNetwork;
import com.drehverschluss.tradescope.network.TradeNetwork;
import com.drehverschluss.tradescope.server.TradescopeCommand;
import com.drehverschluss.tradescope.trader.OfferLocks;
import com.drehverschluss.tradescope.trader.TraderFiles;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.inventory.MerchantMenu;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.OnDatapackSyncEvent;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.player.AdvancementEvent;
import net.neoforged.neoforge.event.entity.player.PlayerContainerEvent;
import net.neoforged.neoforge.event.server.ServerAboutToStartEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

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
        // Trader files: before the first merchant of the world loads, and again when /reload is done.
        NeoForge.EVENT_BUS.addListener(ServerAboutToStartEvent.class, event -> TraderFiles.apply(event.getServer()));
        NeoForge.EVENT_BUS.addListener(ServerStoppedEvent.class, event -> TraderFiles.clear());
        NeoForge.EVENT_BUS.addListener(OnDatapackSyncEvent.class, event -> {
            MinecraftServer server = event.getPlayerList().getServer();
            if (event.getPlayer() == null) TraderFiles.tell(server, TraderFiles.apply(server));
        });
        NeoForge.EVENT_BUS.addListener(RegisterCommandsEvent.class, event -> TradescopeCommand.register(event.getDispatcher()));
        NeoForge.EVENT_BUS.addListener(ServerTickEvent.Post.class, event -> OfferLocks.tick(event.getServer()));
        NeoForge.EVENT_BUS.addListener(AdvancementEvent.AdvancementProgressEvent.class, event -> {
            if (event.getEntity() instanceof ServerPlayer player) OfferLocks.advancementChanged(player);
        });
    }

    private static void onMenuOpened(PlayerContainerEvent.Open event) {
        if (event.getEntity() instanceof ServerPlayer player && event.getContainer() instanceof MerchantMenu menu) TradeNetwork.onOpened(player, menu);
    }

    private static void onMenuClosed(PlayerContainerEvent.Close event) {
        if (event.getEntity() instanceof ServerPlayer player && event.getContainer() instanceof MerchantMenu menu) TradeNetwork.onClosed(player, menu);
    }
}

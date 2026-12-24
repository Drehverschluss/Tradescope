package com.drehverschluss.tradescope;

import com.drehverschluss.tradescope.client.ClientEditing;
import com.drehverschluss.tradescope.client.ClientTrading;
import com.drehverschluss.tradescope.client.TradeScreens;
import com.drehverschluss.tradescope.client.screen.SettingsScreen;
import com.drehverschluss.tradescope.client.style.StyleLoader;
import com.drehverschluss.tradescope.config.ClientConfig;
import com.drehverschluss.tradescope.network.NeoForgeNetwork;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;
import net.neoforged.neoforge.common.NeoForge;

/** NeoForge client entry point (trade window, settings, styles). This class is never loaded on a dedicated server. */
@Mod(value = Constants.MOD_ID, dist = Dist.CLIENT)
public class TradescopeNeoForgeClient {
    public TradescopeNeoForgeClient(IEventBus modEventBus, ModContainer modContainer) {
        modContainer.registerConfig(ModConfig.Type.CLIENT, ClientConfig.SPEC);
        modContainer.registerExtensionPoint(IConfigScreenFactory.class, (container, parent) -> new SettingsScreen(parent));
        NeoForgeNetwork.setClientReceivers(ClientTrading::receive, ClientEditing::receive);
        modEventBus.addListener(RegisterClientReloadListenersEvent.class, event -> event.registerReloadListener(new StyleLoader()));
        // Low priority: another mod may swap or cancel the window first.
        NeoForge.EVENT_BUS.addListener(EventPriority.LOW, ScreenEvent.Opening.class, event -> {
            var screen = TradeScreens.replace(event.getNewScreen());
            if (screen != event.getNewScreen()) event.setNewScreen(screen);
        });
    }
}

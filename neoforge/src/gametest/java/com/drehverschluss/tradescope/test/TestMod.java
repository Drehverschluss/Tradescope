package com.drehverschluss.tradescope.test;

import java.util.function.Consumer;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.event.entity.player.TradeWithVillagerEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Tests against made and lost items. A mod of its own that only exists in the dev runs, see neoforge/build.gradle. */
@Mod(TestMod.ID)
public final class TestMod {
    static final String ID = "tradescope_tests";
    public static final Logger LOG = LoggerFactory.getLogger("Tradescope Tests");

    /** Plays another mod that does something on every booked bundle. */
    static Consumer<TradeWithVillagerEvent> onTrade = event -> {};

    public TestMod(IEventBus modBus) {
        BoxTests.registerCapability(modBus);
        modBus.addListener(RegisterGameTestsEvent.class, event -> event.register(TestList.class));
        NeoForge.EVENT_BUS.addListener(TradeWithVillagerEvent.class, event -> onTrade.accept(event));
        if (System.getProperty("tradescope.test", "").equals("server")) NeoForge.EVENT_BUS.addListener(ServerTickEvent.Post.class, event -> WireServer.tick(event.getServer()));
        if (System.getProperty("tradescope.test", "").equals("stallserver")) NeoForge.EVENT_BUS.addListener(ServerTickEvent.Post.class, event -> StallWireServer.tick(event.getServer()));
        if (System.getProperty("tradescope.test", "").equals("saves")) NeoForge.EVENT_BUS.addListener(ServerTickEvent.Post.class, event -> { if (System.getProperty("tradescope.only", "").equals("staff")) StaffSaves.tick(event.getServer()); else if (System.getProperty("tradescope.only", "").equals("clearing")) ClearingSaves.tick(event.getServer()); else StallSaves.tick(event.getServer()); });
        if (System.getProperty("tradescope.test", "").equals("marketserver")) NeoForge.EVENT_BUS.addListener(ServerTickEvent.Post.class, event -> MarketWireServer.tick(event.getServer()));
        if (System.getProperty("tradescope.test", "").equals("swapserver")) NeoForge.EVENT_BUS.addListener(ServerTickEvent.Post.class, event -> SwapWireServer.tick(event.getServer()));
    }
}

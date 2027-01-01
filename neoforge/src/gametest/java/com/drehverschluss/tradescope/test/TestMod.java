package com.drehverschluss.tradescope.test;

import java.util.List;
import java.util.function.Consumer;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.repository.Pack;
import net.minecraft.server.packs.repository.PackSource;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.AddPackFindersEvent;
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
    /** Trades for everything with certain properties, over all random sequences. */
    static int matched;
    /** Trades in which the merchant had too little money and the player has agreed to that. */
    static int shortOnes;
    /** Trades with a lower price because of a sale, and found items somebody has paid more for. */
    static int onSale, inDemand, mysteries;

    /** For tests about the settings in the file: nobody changes them when a world starts. */
    static final boolean FLIPS = Boolean.getBoolean("tradescope.flips");
    static boolean keepsMoney = FLIPS || System.getProperty("tradescope.test", "").equals("startserver");

    /** Plays another mod that does something on every booked bundle. */
    static Consumer<TradeWithVillagerEvent> onTrade = event -> {};

    public TestMod(IEventBus modBus) {
        BoxTests.registerCapability(modBus);
        TestValues.register(modBus);
        TestStatistics.register(modBus);
        modBus.addListener(RegisterGameTestsEvent.class, event -> event.register(TestList.class));
        // Looks of every kind, also wrong ones. Only without a window, in the pictures they would be in the way.
        if (System.getProperty("neoforge.enabledGameTestNamespaces") != null || System.getProperty("tradescope.test", "").equals("stallserver")) modBus.addListener(AddPackFindersEvent.class, event -> {
            if (event.getPackType() == PackType.SERVER_DATA) event.addPackFinders(ResourceLocation.fromNamespaceAndPath(ID, "skin_pack"), PackType.SERVER_DATA, Component.literal("Skins for tests"), PackSource.BUILT_IN, true, Pack.Position.TOP);
        });
        // Everything that is older than the coins is about emeralds, also with the preset for packs.
        NeoForge.EVENT_BUS.addListener(net.neoforged.neoforge.event.server.ServerStartingEvent.class, event -> { if (!keepsMoney) CoinTests.off(event.getServer()); });
        NeoForge.EVENT_BUS.addListener(TradeWithVillagerEvent.class, event -> onTrade.accept(event));
        if (System.getProperty("tradescope.test", "").equals("server")) NeoForge.EVENT_BUS.addListener(ServerTickEvent.Post.class, event -> WireServer.tick(event.getServer()));
        if (System.getProperty("tradescope.test", "").equals("stallserver")) NeoForge.EVENT_BUS.addListener(ServerTickEvent.Post.class, event -> StallWireServer.tick(event.getServer()));
        if (System.getProperty("tradescope.test", "").equals("saves")) NeoForge.EVENT_BUS.addListener(ServerTickEvent.Post.class, event -> { if (List.of("staff", "release", "gamblers", "gamblers_release").contains(System.getProperty("tradescope.only", ""))) StaffSaves.tick(event.getServer()); else if (System.getProperty("tradescope.only", "").equals("endurance")) EnduranceSaves.tick(event.getServer()); else if (System.getProperty("tradescope.only", "").equals("statistics")) StatisticSaves.tick(event.getServer()); else if (System.getProperty("tradescope.only", "").equals("purse")) PurseSaves.tick(event.getServer()); else if (System.getProperty("tradescope.only", "").equals("money")) MoneySaves.tick(event.getServer()); else if (System.getProperty("tradescope.only", "").equals("hand")) HandSaves.tick(event.getServer()); else if (System.getProperty("tradescope.only", "").equals("note")) NoteSaves.tick(event.getServer()); else if (System.getProperty("tradescope.only", "").equals("swaps")) SwapSaves.tick(event.getServer()); else if (System.getProperty("tradescope.only", "").equals("mystery")) MysterySaves.tick(event.getServer()); else if (System.getProperty("tradescope.only", "").equals("clearing")) ClearingSaves.tick(event.getServer()); else StallSaves.tick(event.getServer()); });
        if (System.getProperty("tradescope.test", "").equals("startserver")) NeoForge.EVENT_BUS.addListener(ServerTickEvent.Post.class, event -> StartWireServer.tick(event.getServer()));
        if (System.getProperty("tradescope.test", "").equals("marketserver")) NeoForge.EVENT_BUS.addListener(ServerTickEvent.Post.class, event -> MarketWireServer.tick(event.getServer()));
        if (System.getProperty("tradescope.test", "").equals("skinserver")) NeoForge.EVENT_BUS.addListener(ServerTickEvent.Post.class, event -> SkinWireServer.tick(event.getServer()));
        if (System.getProperty("tradescope.test", "").equals("mysteryserver")) NeoForge.EVENT_BUS.addListener(ServerTickEvent.Post.class, event -> MysteryWireServer.tick(event.getServer()));
        if (System.getProperty("tradescope.test", "").equals("gearscopeserver")) NeoForge.EVENT_BUS.addListener(ServerTickEvent.Post.class, event -> GearscopeWireServer.tick(event.getServer()));
        if (System.getProperty("tradescope.test", "").equals("swapserver")) NeoForge.EVENT_BUS.addListener(ServerTickEvent.Post.class, event -> { if (System.getProperty("tradescope.only", "").equals("money")) MoneyWireServer.tick(event.getServer()); else if (System.getProperty("tradescope.only", "").equals("together")) TogetherWireServer.tick(event.getServer()); else SwapWireServer.tick(event.getServer()); });
    }
}

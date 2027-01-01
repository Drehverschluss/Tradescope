package com.drehverschluss.tradescope;

import com.drehverschluss.tradescope.coin.CurrencyFile;
import com.drehverschluss.tradescope.coin.NeoForgeCoins;
import com.drehverschluss.tradescope.coin.Purses;
import com.drehverschluss.tradescope.compat.create.CreateCannon;
import com.drehverschluss.tradescope.compat.gearscope.GearscopeCompat;
import com.drehverschluss.tradescope.config.ServerConfig;
import com.drehverschluss.tradescope.gambler.GamblerSpawner;
import com.drehverschluss.tradescope.gambler.NeoForgeGambler;
import com.drehverschluss.tradescope.gambler.OwnTraders;
import com.drehverschluss.tradescope.gambler.ShopRecipe;
import com.drehverschluss.tradescope.limit.PriceRules;
import com.drehverschluss.tradescope.limit.TradeDay;
import com.drehverschluss.tradescope.limit.Villages;
import com.drehverschluss.tradescope.mystery.MysteryEditing;
import com.drehverschluss.tradescope.mystery.MysteryFiles;
import com.drehverschluss.tradescope.mystery.Reveals;
import com.drehverschluss.tradescope.skin.Helpers;
import com.drehverschluss.tradescope.skin.SkinUnlocks;
import com.drehverschluss.tradescope.skin.Skins;
import com.drehverschluss.tradescope.market.MarketWatch;
import com.drehverschluss.tradescope.network.NeoForgeNetwork;
import com.drehverschluss.tradescope.network.TradeNetwork;
import com.drehverschluss.tradescope.platform.Services;
import com.drehverschluss.tradescope.sale.SaleWatch;
import com.drehverschluss.tradescope.sale.Sales;
import com.drehverschluss.tradescope.server.Brake;
import com.drehverschluss.tradescope.server.BusyMerchants;
import com.drehverschluss.tradescope.server.ChatNotes;
import com.drehverschluss.tradescope.server.MerchantSession;
import com.drehverschluss.tradescope.server.TradescopeCommand;
import com.drehverschluss.tradescope.stall.Clearing;
import com.drehverschluss.tradescope.stall.NeoForgeStalls;
import com.drehverschluss.tradescope.stall.OwnStallMenu;
import com.drehverschluss.tradescope.stall.StallNews;
import com.drehverschluss.tradescope.stall.StallRelease;
import com.drehverschluss.tradescope.stall.StallStaff;
import com.drehverschluss.tradescope.stall.StallStatistics;
import com.drehverschluss.tradescope.stall.StallTotals;
import com.drehverschluss.tradescope.swap.Swaps;
import com.drehverschluss.tradescope.trader.OfferLocks;
import com.drehverschluss.tradescope.trader.RollOrders;
import com.drehverschluss.tradescope.trader.TraderBlocks;
import com.drehverschluss.tradescope.trader.TraderFiles;
import com.drehverschluss.tradescope.value.Resale;
import com.drehverschluss.tradescope.value.Values;
import com.drehverschluss.tradescope.wanted.PropertyFiles;
import com.drehverschluss.tradescope.wanted.TemplateFiles;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.StatFormatter;
import net.minecraft.stats.Stats;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.inventory.MerchantMenu;
import net.minecraft.world.item.trading.Merchant;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.OnDatapackSyncEvent;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.StatAwardEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingConversionEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.player.AdvancementEvent;
import net.neoforged.neoforge.event.entity.player.PlayerContainerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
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
        NeoForgeStalls.register(modEventBus);
        NeoForgeCoins.register(modEventBus);
        NeoForgeGambler.register(modEventBus);
        if (Services.PLATFORM.isModLoaded("gearscope")) GearscopeCompat.init();
        modEventBus.addListener(FMLCommonSetupEvent.class, event -> event.enqueueWork(() -> {
            for (ResourceLocation what : StallStatistics.ALL) Stats.CUSTOM.get(what, what.equals(StallStatistics.EMERALDS) ? StallStatistics.MONEY : StatFormatter.DEFAULT); // only those somebody has asked for are in the list of the game
            if (Services.PLATFORM.isModLoaded("create")) CreateCannon.leaveOutStalls();
        }));
        NeoForge.EVENT_BUS.addListener(TradescopeNeoForge::onMenuOpened);
        NeoForge.EVENT_BUS.addListener(TradescopeNeoForge::onMenuClosed);
        addPlayers();
        // Trader files: before the first merchant of the world loads, and again when /reload is done.
        NeoForge.EVENT_BUS.addListener(ServerAboutToStartEvent.class, event -> {
            CurrencyFile.start(event.getServer());
            PriceRules.update();
            PropertyFiles.apply(event.getServer());
            TemplateFiles.apply();
            MysteryFiles.apply(event.getServer());
            OwnTraders.apply(event.getServer());
            TraderFiles.apply(event.getServer());
            Skins.apply(event.getServer());
            ShopRecipe.reloaded(event.getServer());
        });
        NeoForge.EVENT_BUS.addListener(LevelEvent.Load.class, event -> { if (event.getLevel() instanceof ServerLevel level && level.dimension() == Level.OVERWORLD) RollOrders.ready(level.getServer()); });
        NeoForge.EVENT_BUS.addListener(ServerStoppedEvent.class, event -> {
            TraderFiles.clear();
            CurrencyFile.stopped();
            Purses.stopped();
            OwnTraders.clear();
            ShopRecipe.stopped();
            RollOrders.stopped();
            TradeDay.stopped();
            PriceRules.stopped();
            Sales.stopped();
            SaleWatch.stopped();
            Resale.stopped();
            PropertyFiles.clear();
            TemplateFiles.clear();
            MysteryFiles.clear();
            Reveals.clear();
            BusyMerchants.clear();
            ChatNotes.clear();
            Brake.clear();
            Swaps.clear();
            MarketWatch.clear();
            Clearing.stopped();
            StallRelease.stopped();
            SkinUnlocks.clear();
            Skins.stopped();
            StallTotals.stopped();
            Values.clear();
        });
        NeoForge.EVENT_BUS.addListener(OnDatapackSyncEvent.class, event -> {
            MinecraftServer server = event.getPlayerList().getServer();
            if (event.getPlayer() != null) { // before the recipes: lists of all items are made with them
                MysteryEditing.tell(event.getPlayer());
                return;
            }
            CurrencyFile.tell(server, CurrencyFile.check(server));
            PropertyFiles.tell(server, PropertyFiles.apply(server));
            TemplateFiles.apply();
            MysteryFiles.tell(server, MysteryFiles.apply(server));
            OwnTraders.tell(server, OwnTraders.apply(server));
            TraderFiles.tell(server, TraderFiles.apply(server));
            ShopRecipe.reloaded(server);
            MysteryEditing.refreshLooks(server);
            Skins.apply(server);
            SkinUnlocks.applied(server);
            Values.reload(server);
            Resale.clear();
        });
        NeoForge.EVENT_BUS.addListener(RegisterCommandsEvent.class, event -> TradescopeCommand.register(event.getDispatcher()));
        NeoForge.EVENT_BUS.addListener(ServerTickEvent.Post.class, event -> {
            PriceRules.update();
            CurrencyFile.tick(event.getServer());
            TradeDay.tick(event.getServer());
            Values.tick(event.getServer());
            Resale.tick(event.getServer());
            Sales.tick(event.getServer());
            if (MysteryFiles.tick(event.getServer())) OfferLocks.refreshOpenMenus(event.getServer());
            Reveals.tick(event.getServer());
            MysteryEditing.tick(event.getServer());
            MerchantSession.tick(event.getServer());
            Purses.tick(event.getServer());
            OfferLocks.tick(event.getServer());
            BusyMerchants.tick();
            ChatNotes.tick();
            Swaps.tick();
            StallStaff.tick();
            Clearing.tick();
            StallNews.tick(event.getServer());
            StallRelease.tick();
            MarketWatch.tick(event.getServer());
            Skins.tick(event.getServer());
            SkinUnlocks.tick(event.getServer());
            StallTotals.tick(event.getServer());
            SaleWatch.tick(event.getServer());
            GamblerSpawner.tick(event.getServer());
            ShopRecipe.tick(event.getServer());
        });
        NeoForge.EVENT_BUS.addListener(LivingConversionEvent.Post.class, event -> {
            if (event.getEntity().level().isClientSide) return;
            RollOrders.converted(event.getEntity(), event.getOutcome());
            Villages.converted(event.getEntity(), event.getOutcome());
            Helpers.converted(event.getEntity(), event.getOutcome());
        });
        addHelpers();
        NeoForge.EVENT_BUS.addListener(AdvancementEvent.AdvancementProgressEvent.class, event -> {
            if (!(event.getEntity() instanceof ServerPlayer player)) return;
            OfferLocks.advancementChanged(player);
            SkinUnlocks.advancementChanged(player);
        });
    }

    /** Who has helped to defeat something, for skins. Last of all: another mod may still say that nothing has died. */
    private static void addHelpers() {
        NeoForge.EVENT_BUS.addListener(LivingDamageEvent.Post.class, event -> { if (event.getNewDamage() > 0 && !event.getEntity().level().isClientSide) Helpers.hurt(event.getEntity(), event.getSource()); });
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, LivingDeathEvent.class, event -> { if (!event.getEntity().level().isClientSide) Helpers.died(event.getEntity()); });
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, StatAwardEvent.class, event -> { if (event.getEntity() instanceof ServerPlayer player) Helpers.counted(player, event.getStat(), event.getValue()); });
        NeoForge.EVENT_BUS.addListener(EntityLeaveLevelEvent.class, event -> {
            Entity entity = event.getEntity();
            if (event.getLevel().isClientSide || entity.getRemovalReason() == null || !entity.getRemovalReason().shouldDestroy()) return;
            Helpers.gone(entity, entity.getRemovalReason() == Entity.RemovalReason.KILLED || entity instanceof LivingEntity living && living.isDeadOrDying());
        });
    }

    /** Low priority: another mod may want the click first. */
    private static void addPlayers() {
        NeoForge.EVENT_BUS.addListener(EventPriority.LOW, PlayerInteractEvent.EntityInteract.class, event -> {
            // Both sides: otherwise the client would use the item in the hand as well.
            if (Swaps.isRequest(event.getEntity(), event.getTarget(), event.getHand()) && (event.getEntity() instanceof ServerPlayer || event.getLevel().isClientSide && Services.NETWORK.serverHasTradescope())) {
                if (event.getEntity() instanceof ServerPlayer player && event.getTarget() instanceof ServerPlayer target) Swaps.clicked(player, target);
                event.setCancellationResult(InteractionResult.SUCCESS);
                event.setCanceled(true);
            } else if (event.getEntity() instanceof ServerPlayer player && event.getHand() == InteractionHand.MAIN_HAND && event.getTarget() instanceof Merchant merchant) BusyMerchants.clicked(player, merchant);
        });
        NeoForge.EVENT_BUS.addListener(EventPriority.LOW, PlayerInteractEvent.RightClickBlock.class, event -> {
            if (!(event.getEntity() instanceof ServerPlayer player) || event.getHand() != InteractionHand.MAIN_HAND) return;
            Merchant merchant = TraderBlocks.merchantIn(event.getLevel().getBlockEntity(event.getPos()));
            if (merchant != null) BusyMerchants.clicked(player, merchant);
        });
        NeoForge.EVENT_BUS.addListener(PlayerEvent.PlayerLoggedOutEvent.class, event -> {
            if (!(event.getEntity() instanceof ServerPlayer player)) return;
            Swaps.left(player);
            Reveals.left(player);
        });
        NeoForge.EVENT_BUS.addListener(LivingDamageEvent.Post.class, event -> {
            if (event.getNewDamage() > 0 && event.getEntity() instanceof ServerPlayer player) Swaps.hurt(player);
        });
    }

    private static void onMenuOpened(PlayerContainerEvent.Open event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            Swaps.menuOpened(player);
            MysteryEditing.menuOpened(player);
        }
        if (event.getEntity() instanceof ServerPlayer player && event.getContainer() instanceof MerchantMenu menu) TradeNetwork.onOpened(player, menu);
    }

    private static void onMenuClosed(PlayerContainerEvent.Close event) {
        if (event.getEntity() instanceof ServerPlayer player && event.getContainer() instanceof MerchantMenu menu) TradeNetwork.onClosed(player, menu);
        if (event.getEntity() instanceof ServerPlayer player && event.getContainer() instanceof OwnStallMenu menu) TradeNetwork.onClosed(player, menu);
        if (event.getEntity() instanceof ServerPlayer player) MysteryEditing.closed(player);
    }
}

package com.drehverschluss.tradescope.stall;

import com.drehverschluss.tradescope.Constants;
import com.drehverschluss.tradescope.config.ServerConfig;
import com.drehverschluss.tradescope.coin.Coins;
import com.drehverschluss.tradescope.gambler.GamblerShop;
import com.drehverschluss.tradescope.gambler.NeoForgeGambler;
import com.drehverschluss.tradescope.gambler.ShopRecipe;
import com.drehverschluss.tradescope.mystery.Mystery;
import com.drehverschluss.tradescope.mystery.MysteryItem;
import com.drehverschluss.tradescope.skin.SkinUnlocks;
import com.drehverschluss.tradescope.market.MarketWatch;
import com.drehverschluss.tradescope.market.Marking;
import java.util.List;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.npc.AbstractVillager;
import net.minecraft.world.flag.FeatureFlags;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.registries.DataPackRegistryEvent;
import net.neoforged.neoforge.registries.RegisterEvent;
import net.neoforged.neoforge.server.permission.PermissionAPI;
import net.neoforged.neoforge.server.permission.events.PermissionGatherEvent;
import net.neoforged.neoforge.server.permission.nodes.PermissionNode;
import net.neoforged.neoforge.server.permission.nodes.PermissionTypes;

/** Registers what the stalls and the mystery goods need. Runs on both sides. */
public final class NeoForgeStalls {
    /** Says to shaders which lamp burns in a part. Only its upper side does, see StallModel.LAMPS. */
    private static final class ShinyStallBlock extends StallBlock {
        ShinyStallBlock(Properties properties) {
            super(properties);
        }

        @Override
        public BlockState getAppearance(BlockState state, BlockAndTintGetter level, BlockPos pos, Direction side, @Nullable BlockState asking, @Nullable BlockPos askingPos) {
            return side == Direction.UP ? Stalls.burningLamp.apply(pos, state) : state;
        }
    }

    /** tradescope.shops.max, a number. Whoever has none gets the setting of the server. */
    private static final PermissionNode<Integer> MOST = new PermissionNode<>(Constants.MOD_ID, "shops.max", PermissionTypes.INTEGER, (player, id, context) -> ServerConfig.STALL_MOST.get());

    /** Client only: can the shop of the gambler be crafted on this server? Otherwise nobody needs to see it. */
    public static BooleanSupplier hasGamblerShop = () -> false, doesGamblerCome = () -> false;
    /** Client only: does this player mark areas right now? */
    public static BooleanSupplier isMarking = () -> false;

    private NeoForgeStalls() {}

    public static int mostStalls(MinecraftServer server, UUID id) {
        ServerPlayer player = server.getPlayerList().getPlayer(id);
        try {
            Integer most = player != null ? PermissionAPI.getPermission(player, MOST) : PermissionAPI.getOfflinePermission(id, MOST);
            if (most != null) return most;
        } catch (RuntimeException e) { // a permission mod that cannot answer for somebody who is offline
            Constants.LOG.debug("No permission for {}", id, e);
        }
        return ServerConfig.STALL_MOST.get();
    }

    private static void wasCalled(RegisterEvent event, ResourceKey<? extends Registry<?>> registry, String before, String now) {
        if (event.getRegistryKey().equals(registry)) event.getRegistry().addAlias(ResourceLocation.fromNamespaceAndPath(Constants.MOD_ID, before), ResourceLocation.fromNamespaceAndPath(Constants.MOD_ID, now));
    }

    public static void register(IEventBus modEventBus) {
        ResourceLocation id = ResourceLocation.fromNamespaceAndPath(Constants.MOD_ID, Stalls.NAME);
        modEventBus.addListener(RegisterEvent.class, event -> {
            // Hardness -1 like bedrock: nothing without a player breaks or moves it, see StallBlock.getDestroyProgress
            // The names from before the first release, so worlds from then go on
            for (var registry : List.of(Registries.BLOCK, Registries.ITEM, Registries.BLOCK_ENTITY_TYPE)) wasCalled(event, registry, "market_stall", Stalls.NAME);
            wasCalled(event, Registries.DATA_COMPONENT_TYPE, "stall", "shop");
            wasCalled(event, Registries.DATA_COMPONENT_TYPE, "stall_progress", "shop_progress");
            for (String what : new String[] {"sales", "emeralds", "purchases"}) wasCalled(event, Registries.CUSTOM_STAT, "stall_" + what, "shop_" + what);
            event.register(Registries.BLOCK, id, () -> Stalls.block = new ShinyStallBlock(BlockBehaviour.Properties.of().mapColor(MapColor.WOOD).sound(SoundType.WOOD)
                .strength(-1, 3_600_000).noLootTable().noOcclusion().dynamicShape().forceSolidOn().pushReaction(PushReaction.BLOCK).lightLevel(state -> state.getValue(StallBlock.LIGHT))
                .isSuffocating((state, level, pos) -> false).isViewBlocking((state, level, pos) -> false).isValidSpawn((state, level, pos, type) -> false).isRedstoneConductor((state, level, pos) -> false)));
            event.register(Registries.ITEM, id, () -> Stalls.item = new StallItem(Stalls.block, new Item.Properties().stacksTo(1)));
            event.register(Registries.ITEM, Mystery.ITEM_ID, () -> Mystery.item = new MysteryItem(new Item.Properties().stacksTo(1)));
            event.register(Registries.BLOCK_ENTITY_TYPE, id, () -> Stalls.entityType = BlockEntityType.Builder.of(StallEntity::new, Stalls.block).build(null));
            event.register(Registries.DATA_COMPONENT_TYPE, ResourceLocation.fromNamespaceAndPath(Constants.MOD_ID, "shop"), () -> StallData.COMPONENT);
            event.register(Registries.DATA_COMPONENT_TYPE, ResourceLocation.fromNamespaceAndPath(Constants.MOD_ID, "shop_progress"), () -> StallProgress.COMPONENT);
            event.register(Registries.DATA_COMPONENT_TYPE, Mystery.DATA_ID, () -> Mystery.DATA);
            event.register(Registries.DATA_COMPONENT_TYPE, Mystery.LUCKY_ID, () -> Mystery.LUCKY);
            event.register(Registries.CREATIVE_MODE_TAB, ResourceLocation.fromNamespaceAndPath(Constants.MOD_ID, Constants.MOD_ID), () -> CreativeModeTab.builder().title(Component.literal("Tradescope")).icon(() -> new ItemStack(Stalls.item)).displayItems((parameters, output) -> {
                output.accept(Stalls.item);
                if (hasGamblerShop.getAsBoolean()) output.accept(GamblerShop.item());
                if (doesGamblerCome.getAsBoolean()) output.accept(NeoForgeGambler.egg);
                Coins.toList().forEach(output::accept);
            }).build());
            for (ResourceLocation what : StallStatistics.ALL) event.register(Registries.CUSTOM_STAT, what, () -> what);
            event.register(Registries.MENU, id, () -> StallMenu.type = new MenuType<>(StallMenu::new, FeatureFlags.VANILLA_SET));
            event.register(Registries.MENU, ResourceLocation.fromNamespaceAndPath(Constants.MOD_ID, "own_shop"), () -> OwnStallMenu.type = new MenuType<>(OwnStallMenu::new, FeatureFlags.VANILLA_SET));
        });
        // Also sent to the clients: they need to know the lamps
        modEventBus.addListener(DataPackRegistryEvent.NewRegistry.class, event -> event.dataPackRegistry(StallForm.REGISTRY, StallForm.CODEC, StallForm.CODEC));
        MOST.setInformation(Component.translatable("tradescope.permission.shops"), Component.translatable("tradescope.permission.shops.description"));
        NeoForge.EVENT_BUS.addListener(PermissionGatherEvent.Nodes.class, event -> event.addNodes(MOST));
        // Hitting a stall does nothing. In creative mode the client breaks blocks at once without waiting for an answer, so it is stopped there as well.
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, PlayerInteractEvent.LeftClickBlock.class, event -> {
            Level level = event.getLevel();
            BlockState state = level.getBlockState(event.getPos());
            if (!state.is(Stalls.block) || Stalls.isLeftover(level, event.getPos(), state) || level.isClientSide && !event.getEntity().isCreative()) return;
            StallEntity stall = Stalls.find(level, event.getPos(), state);
            if (event.getEntity() instanceof ServerPlayer player && stall != null && event.getAction() == PlayerInteractEvent.LeftClickBlock.Action.START) Stalls.tellHitter(player, stall);
            event.setCanceled(true);
        });
        // Tools of other mods that break many blocks at once ask only here.
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, BlockEvent.BreakEvent.class, event -> {
            if (event.getState().is(Stalls.block) && !Stalls.isLeftover(event.getLevel(), event.getPos(), event.getState())) event.setCanceled(true);
        });
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, PlayerInteractEvent.RightClickBlock.class, event -> {
            if (event.getEntity() instanceof ServerPlayer player ? Marking.isMarking(player) : event.getLevel().isClientSide && isMarking.getAsBoolean()) {
                if (event.getEntity() instanceof ServerPlayer player && event.getHand() == InteractionHand.MAIN_HAND) Marking.clicked(player, event.getPos());
                event.setCancellationResult(InteractionResult.sidedSuccess(event.getLevel().isClientSide));
                event.setCanceled(true);
                return;
            }
            // Only the server: the client asks it anyway, and shows nothing before the answer.
            if (event.getEntity() instanceof ServerPlayer player && Stalls.takesPlacing(player, event.getLevel(), event.getHand(), event.getHitVec())) {
                event.setCancellationResult(Stalls.placeDirectly(player, event.getHand(), event.getHitVec()));
                event.setCanceled(true);
                return;
            }
            if (!Stalls.takesClick(event.getEntity(), event.getLevel(), event.getPos())) return;
            event.setCancellationResult(Stalls.clicked(event.getEntity(), event.getHand(), event.getHitVec()));
            event.setCanceled(true);
        });
        // Out of the files of the world, but it stands at a stall: see StallWorker.isAtStall and Clearing
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, EntityJoinLevelEvent.class, event -> {
            if (!event.loadedFromDisk() || !(event.getEntity() instanceof AbstractVillager villager) || !(villager instanceof Handed) || !(event.getLevel() instanceof ServerLevel level) || !StallWorker.isAtStall(level, villager.getUUID()) && !Clearing.isStale(level, villager)) return;
            Constants.LOG.warn("{} stands at a shop or lies ready for its owner as well, the one outside is left out", villager);
            event.setCanceled(true);
        });
        NeoForge.EVENT_BUS.addListener(PlayerEvent.PlayerLoggedOutEvent.class, event -> {
            Stalls.forget(event.getEntity().getUUID());
            if (event.getEntity() instanceof ServerPlayer player) MarketWatch.left(player);
        });
        NeoForge.EVENT_BUS.addListener(PlayerEvent.PlayerLoggedInEvent.class, event -> {
            if (!(event.getEntity() instanceof ServerPlayer player)) return;
            StallTotals.joined(player); // a skin may need it
            SkinUnlocks.joined(player);
            MarketWatch.joined(player);
            Clearing.joined(player);
            StallNews.joined(player);
            ShopRecipe.joined(player);
        });
        modEventBus.addListener(BuildCreativeModeTabContentsEvent.class, event -> {
            if (event.getTabKey() == CreativeModeTabs.FUNCTIONAL_BLOCKS) event.accept(Stalls.item);
        });
    }
}

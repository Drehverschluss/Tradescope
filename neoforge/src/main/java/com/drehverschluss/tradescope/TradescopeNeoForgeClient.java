package com.drehverschluss.tradescope;

import com.drehverschluss.tradescope.client.ClientPurse;
import com.drehverschluss.tradescope.client.screen.InventoryPurse;
import com.drehverschluss.tradescope.coin.Coins;
import com.drehverschluss.tradescope.coin.Purses;
import com.drehverschluss.tradescope.client.ClientGamblerShop;
import com.drehverschluss.tradescope.client.ClientMysteries;
import com.drehverschluss.tradescope.client.ClientMystery;
import com.drehverschluss.tradescope.client.ClientSkins;
import com.drehverschluss.tradescope.client.ClientMarkets;
import com.drehverschluss.tradescope.client.ClientPackets;
import com.drehverschluss.tradescope.client.ClientSales;
import com.drehverschluss.tradescope.client.ClientSwap;
import com.drehverschluss.tradescope.client.MysteryItemModel;
import com.drehverschluss.tradescope.client.TagNames;
import com.drehverschluss.tradescope.client.TradeScreens;
import com.drehverschluss.tradescope.client.editor.ClientEyes;
import com.drehverschluss.tradescope.client.editor.MatchDraft;
import com.drehverschluss.tradescope.client.gambler.Dice;
import com.drehverschluss.tradescope.client.gambler.GamblerRenderer;
import com.drehverschluss.tradescope.client.items.ItemLists;
import com.drehverschluss.tradescope.client.screen.EditorScreen;
import com.drehverschluss.tradescope.client.screen.ItemWindow;
import com.drehverschluss.tradescope.client.screen.MysteryScreen;
import com.drehverschluss.tradescope.client.screen.SettingsScreen;
import com.drehverschluss.tradescope.client.screen.StallScreen;
import com.drehverschluss.tradescope.client.screen.StallToasts;
import com.drehverschluss.tradescope.client.screen.SwapScreen;
import com.drehverschluss.tradescope.client.screen.TradeScreen;
import com.drehverschluss.tradescope.client.screen.Veil;
import com.drehverschluss.tradescope.client.stall.GamePicture;
import com.drehverschluss.tradescope.client.stall.SkinPictures;
import com.drehverschluss.tradescope.client.stall.MovingLayers;
import com.drehverschluss.tradescope.client.stall.SaleSign;
import com.drehverschluss.tradescope.client.stall.StallBuilding;
import com.drehverschluss.tradescope.client.stall.StallIcon;
import com.drehverschluss.tradescope.client.stall.StallLooks;
import com.drehverschluss.tradescope.client.stall.StallModel;
import com.drehverschluss.tradescope.client.stall.StallMotions;
import com.drehverschluss.tradescope.client.stall.StallPreview;
import com.drehverschluss.tradescope.client.stall.StallRenderer;
import com.drehverschluss.tradescope.client.stall.StallSmoke;
import com.drehverschluss.tradescope.client.stall.StallSparks;
import com.drehverschluss.tradescope.client.stall.StallVillagers;
import com.drehverschluss.tradescope.client.stall.VillagerFigures;
import com.drehverschluss.tradescope.client.style.StyleLoader;
import com.drehverschluss.tradescope.compat.gearscope.GearscopeCompat;
import com.drehverschluss.tradescope.compat.gearscope.GearscopePurse;
import com.drehverschluss.tradescope.compat.quark.QuarkButtons;
import com.drehverschluss.tradescope.config.ClientConfig;
import com.drehverschluss.tradescope.gambler.Gambler;
import com.drehverschluss.tradescope.inventory.Collecting;
import com.drehverschluss.tradescope.mystery.Mystery;
import com.drehverschluss.tradescope.mystery.MysteryEditing;
import com.drehverschluss.tradescope.skin.model.SkinImport;
import com.drehverschluss.tradescope.market.MarketRules;
import com.drehverschluss.tradescope.network.NeoForgeNetwork;
import com.drehverschluss.tradescope.platform.Services;
import com.drehverschluss.tradescope.stall.NeoForgeStalls;
import com.drehverschluss.tradescope.stall.OwnStallMenu;
import com.drehverschluss.tradescope.stall.StallMenu;
import com.drehverschluss.tradescope.stall.Stalls;
import com.drehverschluss.tradescope.swap.Swaps;
import com.drehverschluss.tradescope.wanted.ClientProperties;
import com.mojang.blaze3d.platform.InputConstants;
import java.util.List;
import java.util.Optional;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.client.renderer.item.ItemProperties;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.MerchantMenu;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.ContainerScreenEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.RecipesUpdatedEvent;
import net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.event.RegisterMenuScreensEvent;
import net.neoforged.neoforge.client.event.RegisterSpriteSourceTypesEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.event.entity.player.ItemTooltipEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import org.lwjgl.glfw.GLFW;

/** NeoForge client entry point (trade window, settings, styles). This class is never loaded on a dedicated server. */
@Mod(value = Constants.MOD_ID, dist = Dist.CLIENT)
public class TradescopeNeoForgeClient {
    public TradescopeNeoForgeClient(IEventBus modEventBus, ModContainer modContainer) {
        modContainer.registerConfig(ModConfig.Type.CLIENT, ClientConfig.SPEC);
        modContainer.registerExtensionPoint(IConfigScreenFactory.class, (container, parent) -> new SettingsScreen(parent));
        NeoForgeNetwork.setClientReceiver(ClientPackets::receive);
        Collecting.inOwnWindow = menu -> Minecraft.getInstance().screen instanceof ItemWindow<?> window && window.hasInventory() && window.getMenu() == menu;
        Swaps.onClient = () -> Minecraft.getInstance().screen instanceof SwapScreen;
        MysteryEditing.onClient = () -> Minecraft.getInstance().screen instanceof MysteryScreen;
        NeoForge.EVENT_BUS.addListener(ClientTickEvent.Post.class, event -> ClientSwap.tick());
        stalls(modEventBus);
        toasts(modEventBus);
        mysteries(modEventBus);
        purse(modEventBus);
        Gambler.onClientTick = Dice::tick;
        modEventBus.addListener(EntityRenderersEvent.RegisterRenderers.class, event -> event.registerEntityRenderer(Gambler.type, GamblerRenderer::new));
        modEventBus.addListener(RegisterClientReloadListenersEvent.class, event -> {
            event.registerReloadListener(new StyleLoader());
            event.registerReloadListener(new TagNames());
            event.registerReloadListener((ResourceManagerReloadListener) manager -> {
                Veil.clear();
                InventoryPurse.closed();
                MysteryItemModel.clear();
                StallIcon.clear();
                StallLooks.refresh(); // somebody may have the pictures of a skin now
            });
        });
        // Low priority: another mod may swap or cancel the window first.
        NeoForge.EVENT_BUS.addListener(EventPriority.LOW, ScreenEvent.Opening.class, event -> {
            var screen = TradeScreens.replace(event.getNewScreen());
            if (screen != event.getNewScreen()) event.setNewScreen(screen);
        });
        // This event comes before everything else that reacts to a click, also before the mixins of EMI.
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, InputEvent.MouseButton.Pre.class, event -> {
            ItemLists.mouseDone(); // if the event after the last one never came
            if (event.getAction() == GLFW.GLFW_PRESS && Minecraft.getInstance().screen instanceof AbstractContainerScreen<?> screen && StallToasts.click(screen, area(screen), ItemLists.mouseX(), ItemLists.mouseY(), event.getButton())
                || event.getAction() == GLFW.GLFW_RELEASE && StallToasts.release()) {
                event.setCanceled(true);
                return;
            }
            if (event.getAction() == GLFW.GLFW_PRESS && event.getButton() == GLFW.GLFW_MOUSE_BUTTON_RIGHT && Minecraft.getInstance().screen instanceof ItemWindow<?> window) window.hideBox();
            boolean caught = event.getAction() == GLFW.GLFW_PRESS ? ItemLists.mousePressed(event.getButton()) : event.getAction() == GLFW.GLFW_RELEASE && ItemLists.mouseReleased(event.getButton());
            if (caught) event.setCanceled(true);
        });
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, InputEvent.MouseButton.Post.class, event -> ItemLists.mouseDone());
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, ScreenEvent.KeyPressed.Pre.class, event -> {
            // While somebody writes, every key is a letter: no other mod gets to see it.
            if (event.getScreen() instanceof SwapScreen window && window.isWriting()) {
                window.keyPressed(event.getKeyCode(), event.getScanCode(), event.getModifiers());
                event.setCanceled(true);
            } else if (event.getScreen() instanceof StallScreen window && window.isWriting()) {
                window.keyPressed(event.getKeyCode(), event.getScanCode(), event.getModifiers());
                event.setCanceled(true);
            } else if (event.getScreen() instanceof EditorScreen window && window.isWriting()) {
                window.keyPressed(event.getKeyCode(), event.getScanCode(), event.getModifiers());
                event.setCanceled(true);
            } else if (event.getScreen() instanceof MysteryScreen window && window.isWriting()) {
                window.keyPressed(event.getKeyCode(), event.getScanCode(), event.getModifiers());
                event.setCanceled(true);
            } else if (ItemLists.keyPressed(event.getKeyCode(), event.getScanCode(), event.getModifiers())) event.setCanceled(true);
            else if (event.getScreen() instanceof ItemWindow<?> window && ItemWindow.opensBox(event.getKeyCode(), event.getScanCode())) {
                window.keyPressed(event.getKeyCode(), event.getScanCode(), event.getModifiers()); // the letter still belongs to a search field
                event.setCanceled(true);
            }
        });
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, ScreenEvent.MouseButtonPressed.Pre.class, event -> {
            if (!(event.getScreen() instanceof ItemWindow<?> window) || !ItemWindow.opensBoxWithMouse(event.getButton())) return;
            window.mouseClicked(event.getMouseX(), event.getMouseY(), event.getButton());
            event.setCanceled(true);
        });
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, ScreenEvent.MouseScrolled.Pre.class, event -> {
            if (event.getScreen() instanceof ItemWindow<?> window) window.hideBox();
        });
    }

    /** A stall always has the window of Tradescope: the one of the game shows neither two payments nor who sells there. */
    @SuppressWarnings("unchecked")
    private static void stallWindows(RegisterMenuScreensEvent event) {
        event.<MerchantMenu, TradeScreen>register((MenuType<MerchantMenu>) (MenuType<?>) StallMenu.type, TradeScreen::new);
        event.register(OwnStallMenu.type, StallScreen::new);
    }

    /** The window without what other mods add to it. */
    public static Rect2i area(AbstractContainerScreen<?> screen) {
        return new Rect2i(screen.getGuiLeft(), screen.getGuiTop(), screen.getXSize(), screen.getYSize());
    }

    /** Where a message about the own stalls is right now, for the lists of items beside a window. */
    public static Optional<Rect2i> message(Screen screen) {
        return screen instanceof AbstractContainerScreen<?> window ? StallToasts.area(window, area(window)) : Optional.empty();
    }

    private static boolean hasPurse(Screen screen) {
        return screen instanceof InventoryScreen || InventoryPurse.isHosted(screen);
    }

    private static void purse(IEventBus modEventBus) {
        Purses.onClient = () -> ClientPurse.wallet().money();
        modEventBus.addListener(FMLClientSetupEvent.class, event -> event.enqueueWork(() -> {
            for (ResourceLocation coin : List.of(Coins.BRONZE, Coins.SILVER, Coins.GOLD)) {
                ItemProperties.register(BuiltInRegistries.ITEM.get(coin), ResourceLocation.fromNamespaceAndPath(Constants.MOD_ID, "pile"), (stack, level, entity, seed) -> stack.getCount() <= 1 ? 0 : (float) stack.getCount() / stack.getMaxStackSize());
            }
        }));
        NeoForge.EVENT_BUS.addListener(ClientPlayerNetworkEvent.LoggingOut.class, event -> {
            ClientPurse.clear();
            ClientGamblerShop.clear();
        });
        // First of all: whatever lies below the small window is out of reach for every other mod.
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, ScreenEvent.MouseButtonPressed.Pre.class, event -> {
            if (event.getScreen() instanceof AbstractContainerScreen<?> screen && hasPurse(screen) && InventoryPurse.clicked(screen, area(screen), event.getMouseX(), event.getMouseY(), event.getButton())) event.setCanceled(true);
        });
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, ScreenEvent.MouseButtonReleased.Pre.class, event -> { if (hasPurse(event.getScreen()) && InventoryPurse.released()) event.setCanceled(true); });
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, ScreenEvent.MouseDragged.Pre.class, event -> { if (hasPurse(event.getScreen()) && InventoryPurse.isPressed()) event.setCanceled(true); });
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, ScreenEvent.MouseScrolled.Pre.class, event -> {
            if (InventoryPurse.scrolled(event.getScreen(), event.getMouseX(), event.getMouseY(), event.getScrollDeltaY())) event.setCanceled(true);
        });
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, ScreenEvent.KeyPressed.Pre.class, event -> { if (InventoryPurse.key(event.getScreen(), event.getKeyCode())) event.setCanceled(true); });
        NeoForge.EVENT_BUS.addListener(ScreenEvent.Closing.class, event -> { if (event.getScreen() instanceof InventoryScreen) InventoryPurse.closed(); });
        NeoForge.EVENT_BUS.addListener(ScreenEvent.Render.Post.class, event -> {
            if (event.getScreen() instanceof InventoryScreen screen) InventoryPurse.render(event.getGuiGraphics(), screen, area(screen), event.getMouseX(), event.getMouseY(), event.getPartialTick());
        });
        if (Services.PLATFORM.isModLoaded("quark")) QuarkButtons.init();
        if (Services.PLATFORM.isModLoaded("gearscope") && GearscopeCompat.isSupported()) GearscopePurse.init();
    }

    private static void toasts(IEventBus modEventBus) {
        // Not as a layer: each of them lies 200 in front of the last one, and in a large pack the top ones are so close that the game cuts items off.
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, RenderGuiEvent.Post.class, event -> StallToasts.hud(event.getGuiGraphics()));
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, ScreenEvent.Render.Post.class, event -> {
            if (event.getScreen() instanceof AbstractContainerScreen<?> screen) StallToasts.window(event.getGuiGraphics(), screen, area(screen), event.getMouseX(), event.getMouseY());
        });
        NeoForge.EVENT_BUS.addListener(ClientPlayerNetworkEvent.LoggingOut.class, event -> StallToasts.clear());
    }

    private static void mysteries(IEventBus modEventBus) {
        modEventBus.addListener(MysteryItemModel::bake);
        NeoForge.EVENT_BUS.addListener(RenderFrameEvent.Pre.class, event -> Veil.prepare());
        NeoForge.EVENT_BUS.addListener(ContainerScreenEvent.Render.Foreground.class, event -> ClientMystery.draw(event.getGuiGraphics(), event.getContainerScreen().getMenu()));
        NeoForge.EVENT_BUS.addListener(ClientPlayerNetworkEvent.LoggingOut.class, event -> {
            ClientMystery.clear();
            ClientMysteries.clear();
        });
        modEventBus.addListener(BuildCreativeModeTabContentsEvent.class, event -> { if (event.getTabKey() == ClientMysteries.TAB) event.acceptAll(ClientMysteries.items()); });
        // The one line about items out of mystery goods, wherever they are shown. After everything else, so it stands at the end.
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, ItemTooltipEvent.class, event -> {
            if (event.getItemStack().has(Mystery.LUCKY)) event.getToolTip().add(Component.translatable("tradescope.tooltip.lucky").withColor(0xA98AE0));
        });
    }

    private static void stalls(IEventBus modEventBus) {
        Stalls.onShown = StallLooks::changed;
        SkinImport.pictures = picture -> Minecraft.getInstance().getResourceManager().getResource(picture.withPath(path -> "textures/" + path + ".png")).isPresent();
        SkinImport.original = GamePicture::isOriginal;
        Stalls.onGone = StallLooks::gone;
        Stalls.burningLamp = StallLooks::burningLamp;
        Stalls.isBeingBuilt = StallLooks::isHidden;
        NeoForge.EVENT_BUS.addListener(RenderFrameEvent.Pre.class, event -> StallBuilding.frame(event.getPartialTick().getGameTimeDeltaPartialTick(false)));
        MatchDraft.eyes = ClientEyes::new;
        MarketRules.onClient = () -> ClientMarkets.known(Minecraft.getInstance().level == null ? null : Minecraft.getInstance().level.dimension());
        NeoForgeStalls.hasGamblerShop = ClientGamblerShop::isThere;
        NeoForgeStalls.doesGamblerCome = ClientGamblerShop::comes;
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, RecipesUpdatedEvent.class, event -> ClientGamblerShop.updated());
        NeoForgeStalls.isMarking = () -> ClientMarkets.view().marking().isPresent();
        NeoForge.EVENT_BUS.addListener(LevelEvent.Unload.class, event -> {
            if (!event.getLevel().isClientSide()) return;
            StallLooks.clear();
            VillagerFigures.clear();
            ClientMarkets.forget();
            ClientSkins.forget();
            ClientSales.clear();
            ClientProperties.clear();
        });
        modEventBus.addListener(RegisterMenuScreensEvent.class, TradescopeNeoForgeClient::stallWindows);
        modEventBus.addListener(StallModel::bake);
        modEventBus.addListener(RegisterSpriteSourceTypesEvent.class, event -> {
            event.register(GamePicture.ID, GamePicture.TYPE);
            event.register(SkinPictures.ID, SkinPictures.TYPE);
        });
        modEventBus.addListener(EntityRenderersEvent.RegisterRenderers.class, event -> event.registerBlockEntityRenderer(Stalls.entityType, StallRenderer::new));
        modEventBus.addListener(RegisterKeyMappingsEvent.class, event -> event.register(StallPreview.TURN));
        modEventBus.addListener(RegisterGuiLayersEvent.class, event -> event.registerAbove(VanillaGuiLayers.CROSSHAIR, ResourceLocation.fromNamespaceAndPath(Constants.MOD_ID, "shop_hints"), StallPreview::hints));
        NeoForge.EVENT_BUS.addListener(ClientTickEvent.Post.class, event -> StallPreview.tick());
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, InputEvent.Key.class, event -> { if (event.getAction() != GLFW.GLFW_RELEASE) StallPreview.onKey(InputConstants.getKey(event.getKey(), event.getScanCode())); });
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, InputEvent.MouseButton.Post.class, event -> { if (event.getAction() != GLFW.GLFW_RELEASE) StallPreview.onKey(InputConstants.Type.MOUSE.getOrCreate(event.getButton())); });
        NeoForge.EVENT_BUS.addListener(ClientTickEvent.Post.class, event -> {
            StallSmoke.tick();
            StallSparks.tick();
            StallMotions.tick();
            StallBuilding.tick();
        });
        NeoForge.EVENT_BUS.addListener(ClientTickEvent.Post.class, event -> StallVillagers.tick());
        NeoForge.EVENT_BUS.addListener(StallPreview::draw);
        NeoForge.EVENT_BUS.addListener(RenderLevelStageEvent.class, event -> {
            if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_BLOCK_ENTITIES) SaleSign.drawAll(event.getCamera().getPosition(), event.getFrustum(), event.getPartialTick().getGameTimeDeltaPartialTick(false), Minecraft.getInstance().renderBuffers().bufferSource());
        });
        modEventBus.addListener(MovingLayers::register);
        NeoForge.EVENT_BUS.addListener(MovingLayers::drawAll);
        NeoForge.EVENT_BUS.addListener(StallPreview::highlight);
    }
}

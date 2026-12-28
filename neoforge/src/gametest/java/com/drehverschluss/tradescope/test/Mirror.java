package com.drehverschluss.tradescope.test;

import com.drehverschluss.tradescope.network.EditorAnswer;
import com.drehverschluss.tradescope.network.SomebodyWaits;
import com.drehverschluss.tradescope.network.TraderState;
import com.drehverschluss.tradescope.network.market.MarketView;
import com.drehverschluss.tradescope.network.market.PlaceAnswer;
import com.drehverschluss.tradescope.network.stall.StallGoods;
import com.drehverschluss.tradescope.network.stall.StallItem;
import com.drehverschluss.tradescope.network.stall.StallView;
import com.drehverschluss.tradescope.trade.TradeReason;
import java.util.HashMap;
import java.util.Map;
import com.drehverschluss.tradescope.network.swap.SwapEnded;
import com.drehverschluss.tradescope.network.swap.SwapInventory;
import com.drehverschluss.tradescope.network.swap.SwapOpened;
import com.drehverschluss.tradescope.network.swap.SwapTalk;
import com.drehverschluss.tradescope.network.swap.SwapView;
import com.drehverschluss.tradescope.trader.EditorFiles;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.BundlePacket;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.ClientboundDisconnectPacket;
import net.minecraft.network.protocol.game.ClientboundContainerClosePacket;
import net.minecraft.network.protocol.game.ClientboundContainerSetContentPacket;
import net.minecraft.network.protocol.game.ClientboundContainerSetSlotPacket;
import net.minecraft.network.protocol.game.ClientboundMerchantOffersPacket;
import net.minecraft.network.protocol.game.ClientboundOpenScreenPacket;
import net.minecraft.network.protocol.game.ClientboundRespawnPacket;
import net.minecraft.network.protocol.game.ClientboundSystemChatPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.MerchantMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.trading.MerchantOffers;
import net.neoforged.neoforge.network.payload.AdvancedOpenScreenPayload;

/** What the client of an artificial player shows: built only from the packets the server sent. Finds ghost items. */
final class Mirror {
    private static final int SIZE = 41;

    private final ItemStack[] inventory = new ItemStack[SIZE];
    private final ItemStack[] payment = new ItemStack[2];
    /** The cursor of the inventory and of the open menu: every menu has its own. */
    private ItemStack ownCarried = ItemStack.EMPTY, menuCarried = ItemStack.EMPTY;
    private int menu;
    private boolean merchant;
    /** Which slot of the inventory each slot of another window shows, -1 for the others: clicks can open windows of other mods (a box with Quark). */
    private int[] other = {};
    /** Answers of Tradescope, oldest first. */
    final List<TraderState> answers = new ArrayList<>();
    /** The merchant as Tradescope sees it now, also from messages nobody asked for. */
    TraderState state;
    int updates;
    /** The own money and what players pay with, the last message about it. */
    com.drehverschluss.tradescope.network.PurseNews purse;
    com.drehverschluss.tradescope.network.CurrencyNews currency;
    /** Answers about mystery goods, oldest first, and the list of all of them. */
    final List<com.drehverschluss.tradescope.network.MysteryAnswer> mysteries = new ArrayList<>();
    com.drehverschluss.tradescope.network.MysteryShelf shelf;
    /** Answers of the editor, oldest first. */
    final List<EditorFiles.Result> editor = new ArrayList<>();
    /** Lists the editors share. */
    List<com.drehverschluss.tradescope.wanted.Template> templates = List.of();
    com.drehverschluss.tradescope.network.PropertyList properties;
    /** What the vanilla window shows. */
    MerchantOffers vanilla = new MerchantOffers();
    final List<String> chat = new ArrayList<>();
    /** The same with everything that can be clicked. */
    final List<Component> messages = new ArrayList<>();
    /** Texts above the hotbar: there must never be one. */
    final List<String> aboveHotbar = new ArrayList<>();
    final List<String> waiting = new ArrayList<>();
    /** The trade with another player, as this client knows it. */
    SwapOpened swap;
    SwapView view;
    SwapEnded ended;
    final List<SwapTalk> talk = new ArrayList<>();
    final ItemStack[] theirs = new ItemStack[36];
    int inventoryPackets, swapViews;
    /** What the merchant of the open window pays for the own items, every message about it. */
    final List<com.drehverschluss.tradescope.network.FoundValues> found = new ArrayList<>();
    /** Which own items fit the offers for everything with certain properties, every message about it. */
    final List<com.drehverschluss.tradescope.network.WantedItems> wanted = new ArrayList<>();
    /** The window of a stall: the items by their mark, what a customer sees, and what the owner sees. */
    final Map<Long, ItemStack> stallItems = new HashMap<>();
    StallGoods goods;
    StallView stall;
    /** What the owner of a stall reads about it, every packet. */
    final List<com.drehverschluss.tradescope.network.stall.StallSale> sales = new ArrayList<>();
    final List<com.drehverschluss.tradescope.network.stall.StallMessages> stallNews = new ArrayList<>();
    /** Every answer to a trade at a stall, oldest first. */
    final List<TradeReason> stallAnswers = new ArrayList<>();
    /** What the preview of a stall in the hand has got to know. */
    final List<PlaceAnswer> placeAnswers = new ArrayList<>();
    MarketView markets = MarketView.NOTHING;
    com.drehverschluss.tradescope.network.stall.SkinList looks;
    com.drehverschluss.tradescope.network.stall.SkinProgress progress;
    /** Merchants with a sale. */
    final List<com.drehverschluss.tradescope.network.SaleSigns> signs = new ArrayList<>();
    /** Parts of stalls somebody has clicked. */
    final List<com.drehverschluss.tradescope.network.stall.ControlMoved> moved = new ArrayList<>();
    String disconnected;

    Mirror() {
        Arrays.fill(inventory, ItemStack.EMPTY);
        Arrays.fill(payment, ItemStack.EMPTY);
    }

    ItemStack carried() {
        return menu == 0 ? ownCarried : menuCarried;
    }

    /** The client changes this slot itself before the server does. */
    void predict(int slot, ItemStack stack) {
        inventory[slot] = stack.copy();
    }

    void learn(AbstractContainerMenu open, ServerPlayer player) {
        if (open == player.inventoryMenu || open instanceof MerchantMenu) return;
        other = open.slots.stream().mapToInt(slot -> slot.container == player.getInventory() && slot.getContainerSlot() < SIZE ? slot.getContainerSlot() : -1).toArray();
    }

    void closed() {
        menu = 0;
        merchant = false;
        menuCarried = ItemStack.EMPTY;
        Arrays.fill(payment, ItemStack.EMPTY);
    }

    void receive(Object packet) {
        switch (packet) {
            case BundlePacket<?> bundle -> bundle.subPackets().forEach(this::receive);
            case ClientboundOpenScreenPacket open -> {
                closed();
                menu = open.getContainerId();
                answers.clear(); // menu numbers are used again
                stallItems.clear();
                stallAnswers.clear();
                goods = null;
                stall = null;
            }
            case ClientboundContainerClosePacket close -> closed();
            case ClientboundRespawnPacket respawn -> { // a new player object on the client
                closed();
                ownCarried = ItemStack.EMPTY;
                Arrays.fill(inventory, ItemStack.EMPTY);
            }
            case ClientboundContainerSetContentPacket content -> {
                if (content.getContainerId() != menu && content.getContainerId() != 0) return;
                if (content.getContainerId() == menu && menu != 0) merchant = content.getItems().size() == 39; // some mods have a menu type of their own
                for (int i = 0; i < content.getItems().size(); i++) set(content.getContainerId(), i, content.getItems().get(i));
                if (content.getContainerId() == 0) ownCarried = content.getCarriedItem();
                else menuCarried = content.getCarriedItem();
            }
            case ClientboundContainerSetSlotPacket slot -> {
                if (slot.getContainerId() == -1 && menu == 0) ownCarried = slot.getItem();
                else if (slot.getContainerId() == -1) menuCarried = slot.getItem();
                else if (slot.getContainerId() == -2) inventory[slot.getSlot()] = slot.getItem();
                else if (slot.getContainerId() == 0 || slot.getContainerId() == menu) set(slot.getContainerId(), slot.getSlot(), slot.getItem());
            }
            case ClientboundCustomPayloadPacket payload when payload.payload() instanceof TraderState now -> {
                if (state == null || now.containerId() == menu || state.containerId() != menu) state = now; // like the client: a message about another menu changes nothing
                if (now.update()) updates++;
                else answers.add(now);
            }
            case ClientboundCustomPayloadPacket payload when payload.payload() instanceof com.drehverschluss.tradescope.network.FoundValues now -> found.add(now);
            case ClientboundCustomPayloadPacket payload when payload.payload() instanceof com.drehverschluss.tradescope.network.PurseNews now -> purse = now;
            case ClientboundCustomPayloadPacket payload when payload.payload() instanceof com.drehverschluss.tradescope.network.CurrencyNews now -> currency = now;
            case ClientboundCustomPayloadPacket payload when payload.payload() instanceof com.drehverschluss.tradescope.network.SaleSigns now -> signs.add(now);
            case ClientboundCustomPayloadPacket payload when payload.payload() instanceof com.drehverschluss.tradescope.network.WantedItems now -> wanted.add(now);
            case ClientboundCustomPayloadPacket payload when payload.payload() instanceof com.drehverschluss.tradescope.network.MysteryAnswer answer -> mysteries.add(answer);
            case ClientboundCustomPayloadPacket payload when payload.payload() instanceof com.drehverschluss.tradescope.network.MysteryShelf now -> shelf = now;
            case ClientboundCustomPayloadPacket payload when payload.payload() instanceof EditorAnswer answer -> editor.add(answer.result());
            case ClientboundCustomPayloadPacket payload when payload.payload() instanceof com.drehverschluss.tradescope.network.TemplateList list -> templates = list.templates();
            case ClientboundCustomPayloadPacket payload when payload.payload() instanceof com.drehverschluss.tradescope.network.PropertyList list -> properties = list;
            case ClientboundCustomPayloadPacket payload when payload.payload() instanceof StallItem now -> stallItems.put(now.mark(), now.item());
            case ClientboundCustomPayloadPacket payload when payload.payload() instanceof StallGoods now -> {
                if (now.containerId() == menu) goods = now;
                if (!now.update()) stallAnswers.add(now.reason());
            }
            case ClientboundCustomPayloadPacket payload when payload.payload() instanceof StallView now -> stall = now;
            case ClientboundCustomPayloadPacket payload when payload.payload() instanceof com.drehverschluss.tradescope.network.stall.StallSale now -> sales.add(now);
            case ClientboundCustomPayloadPacket payload when payload.payload() instanceof com.drehverschluss.tradescope.network.stall.StallMessages now -> stallNews.add(now);
            case ClientboundCustomPayloadPacket payload when payload.payload() instanceof PlaceAnswer answer -> placeAnswers.add(answer);
            case ClientboundCustomPayloadPacket payload when payload.payload() instanceof MarketView now -> markets = now;
            case ClientboundCustomPayloadPacket payload when payload.payload() instanceof com.drehverschluss.tradescope.network.stall.SkinProgress now -> progress = now;
            case ClientboundCustomPayloadPacket payload when payload.payload() instanceof com.drehverschluss.tradescope.network.stall.ControlMoved now -> moved.add(now);
            case ClientboundCustomPayloadPacket payload when payload.payload() instanceof com.drehverschluss.tradescope.network.stall.SkinList now -> looks = now;
            case ClientboundMerchantOffersPacket offers -> vanilla = offers.getOffers();
            case ClientboundSystemChatPacket message when message.overlay() -> aboveHotbar.add(message.content().getString());
            case ClientboundSystemChatPacket message -> {
                chat.add(message.content().getString());
                messages.add(message.content());
            }
            case ClientboundCustomPayloadPacket payload when payload.payload() instanceof SomebodyWaits one -> waiting.add(one.name());
            case ClientboundCustomPayloadPacket payload when payload.payload() instanceof SwapOpened now -> {
                swap = now;
                view = null;
                ended = null;
                talk.clear();
                Arrays.fill(theirs, ItemStack.EMPTY);
            }
            case ClientboundCustomPayloadPacket payload when payload.payload() instanceof SwapView now -> {
                view = now;
                swapViews++;
            }
            case ClientboundCustomPayloadPacket payload when payload.payload() instanceof SwapTalk line -> talk.add(line);
            case ClientboundCustomPayloadPacket payload when payload.payload() instanceof SwapInventory news -> {
                inventoryPackets++;
                news.slots().forEach((slot, stack) -> theirs[slot] = stack);
            }
            case ClientboundCustomPayloadPacket payload when payload.payload() instanceof SwapEnded now -> {
                ended = now;
                swap = null;
            }
            case ClientboundCustomPayloadPacket payload when payload.payload() instanceof AdvancedOpenScreenPayload open -> { // windows of other mods
                closed();
                menu = open.windowId();
            }
            case ClientboundDisconnectPacket reason -> disconnected = reason.reason().getString();
            default -> {}
        }
    }

    private void set(int containerId, int slot, ItemStack stack) {
        ItemStack copy = stack.copy();
        if (containerId == 0) {
            if (slot >= 5 && slot <= 8) inventory[44 - slot] = copy;
            else if (slot >= 9 && slot <= 35) inventory[slot] = copy;
            else if (slot >= 36 && slot <= 44) inventory[slot - 36] = copy;
            else if (slot == 45) inventory[40] = copy;
        } else if (merchant) {
            if (slot < 2) payment[slot] = copy;
            else if (slot >= 3 && slot < 30) inventory[slot + 6] = copy;
            else if (slot >= 30) inventory[slot - 30] = copy;
        } else if (slot >= 0 && slot < other.length && other[slot] >= 0) inventory[other[slot]] = copy;
    }

    /** The first difference to the server, null if the client shows what the server has. */
    String difference(ServerPlayer player) {
        AbstractContainerMenu open = player.containerMenu;
        boolean own = open == player.inventoryMenu;
        if (!own && !(open instanceof MerchantMenu)) return null; // a window this mirror does not know
        if (own ? menu != 0 : menu != open.containerId) return "client has menu " + menu + ", server " + open.containerId;
        for (int i = 0; i < (own ? SIZE : 36); i++) {
            if (!ItemStack.matches(inventory[i], player.getInventory().getItem(i))) return "slot " + i + ": client " + inventory[i] + ", server " + player.getInventory().getItem(i);
        }
        if (!own) for (int i = 0; i < 2; i++) {
            if (!ItemStack.matches(payment[i], open.getSlot(i).getItem())) return "payment " + i + ": client " + payment[i] + ", server " + open.getSlot(i).getItem();
        }
        return ItemStack.matches(carried(), open.getCarried()) ? null : "cursor: client " + carried() + ", server " + open.getCarried();
    }
}

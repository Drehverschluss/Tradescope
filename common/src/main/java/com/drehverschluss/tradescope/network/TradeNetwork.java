package com.drehverschluss.tradescope.network;

import com.drehverschluss.tradescope.coin.Purses;
import com.drehverschluss.tradescope.platform.Services;
import com.drehverschluss.tradescope.server.MerchantSession;
import com.drehverschluss.tradescope.server.Reroll;
import com.drehverschluss.tradescope.server.TradeExecutor;
import com.drehverschluss.tradescope.server.TraderEditing;
import com.drehverschluss.tradescope.stall.OwnStallMenu;
import com.drehverschluss.tradescope.stall.StallMenu;
import com.drehverschluss.tradescope.trade.TradeReason;
import com.drehverschluss.tradescope.trader.EditorFiles.Kind;
import com.drehverschluss.tradescope.trader.EditorFiles.Result;
import com.drehverschluss.tradescope.value.Resale;
import com.drehverschluss.tradescope.value.Values;
import com.drehverschluss.tradescope.wanted.PropertyFiles;
import com.drehverschluss.tradescope.wanted.TemplateFiles;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import javax.annotation.Nullable;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.inventory.MerchantMenu;
import net.minecraft.world.item.trading.Merchant;

/** Requests of the clients, handled on the server thread one after the other. Every request gets an answer. */
public final class TradeNetwork {
    /** Raise it when a packet changes. */
    public static final String VERSION = "33";

    /** Which properties a client has got, by {@link PropertyFiles#version}. */
    private static final Map<ServerPlayer, Integer> TOLD = new WeakHashMap<>();

    private TradeNetwork() {}

    public static void onTrade(ServerPlayer player, TradeRequest request) {
        answer(player, request.containerId(), TradeExecutor.execute(player, request));
    }

    public static void onReroll(ServerPlayer player, RerollRequest request) {
        answer(player, request.containerId(), Reroll.execute(player, request));
    }

    public static void onEditor(ServerPlayer player, EditorRequest request) {
        if (request.action() == EditorRequest.Action.OPEN) {
            sendProperties(player);
            Services.NETWORK.sendToPlayer(player, new TemplateList(TraderEditing.isPossible(player) ? TemplateFiles.all() : List.of()));
        }
        EditorAnswer answer = new EditorAnswer(request.containerId(), TraderEditing.execute(player, request));
        if (answer.result().kind() == Kind.ROLLED) sendUpdate(player);
        Services.NETWORK.sendToPlayer(player, answer);
    }

    /** Before a window in which this player can choose properties of items. */
    static void sendProperties(ServerPlayer player) {
        TOLD.put(player, PropertyFiles.version());
        Services.NETWORK.sendToPlayer(player, PropertyList.of(PropertyFiles.current()));
    }

    /** The same if this player does not know them already: a stall is opened far more often than an editor. */
    public static void sendNewProperties(ServerPlayer player) {
        if (!Integer.valueOf(PropertyFiles.version()).equals(TOLD.get(player))) sendProperties(player);
    }

    public static void onTemplate(ServerPlayer player, TemplateRequest request) {
        changed(player, request.containerId(), TraderEditing.template(player, request), new TemplateList(TemplateFiles.all()));
    }

    public static void onProperty(ServerPlayer player, PropertyRequest request) {
        changed(player, request.containerId(), TraderEditing.property(player, request), PropertyList.of(PropertyFiles.current()));
    }

    /** Something all editors share: everybody who has one open sees it at once. */
    private static void changed(ServerPlayer player, int containerId, @Nullable Component refusal, CustomPacketPayload news) {
        if (refusal != null) Services.NETWORK.sendToPlayer(player, new EditorAnswer(containerId, Result.refused(refusal)));
        else for (ServerPlayer one : player.server.getPlayerList().getPlayers()) if (TraderEditing.isPossible(one)) Services.NETWORK.sendToPlayer(one, news);
    }

    /** Large drafts come in parts, only the last one is answered. */
    public static void onDraft(ServerPlayer player, EditorDraft part) {
        TraderEditing.receive(player, part).ifPresent(result -> Services.NETWORK.sendToPlayer(player, new EditorAnswer(part.containerId(), result)));
    }

    /** A merchant menu just opened: prices, their reasons and whether rolling new offers is allowed. */
    public static void onOpened(ServerPlayer player, MerchantMenu menu) {
        if (menu instanceof StallMenu) return; // it sends its own goods
        MerchantSession.opened(player, menu);
        answer(player, menu.containerId, TradeReason.OK);
        MerchantSession.of(player, menu).showItems(player, menu); // right now, or the row would appear a moment later than the others
    }

    /**
     * The menu was closed. If the player closes it before the slots of the last trade have arrived, the client throws them away
     * and would show items that are gone. So it gets its whole inventory again.
     */
    public static void onClosed(ServerPlayer player, MerchantMenu menu) {
        TraderEditing.closed(menu);
        if (MerchantSession.closed(menu) || menu instanceof StallMenu stall && stall.revision() > 0) player.inventoryMenu.sendAllDataToRemote();
    }

    /** The same for the owner of a shop, who has put something in or taken something out. */
    public static void onClosed(ServerPlayer player, OwnStallMenu menu) {
        if (menu.answered() > 0) player.inventoryMenu.sendAllDataToRemote();
    }

    /** Something about the offers has changed without a request of the player. */
    public static void sendUpdate(ServerPlayer player) {
        Services.NETWORK.sendToPlayer(player, TraderState.of(player, player.containerMenu.containerId, TradeReason.OK, true));
    }

    private static void noticed(Merchant merchant) {
        Values.noticed(merchant);
        Resale.noticed(merchant);
    }

    private static void answer(ServerPlayer player, int containerId, TradeReason reason) {
        if (player.containerMenu instanceof MerchantMenu menu && !(menu instanceof StallMenu)) noticed(menu.trader);
        Purses.tell(player, null);
        Services.NETWORK.sendToPlayer(player, TraderState.of(player, containerId, reason, false));
    }
}

package com.drehverschluss.tradescope.network.stall;

import com.drehverschluss.tradescope.coin.Purses;
import com.drehverschluss.tradescope.network.TemplateList;
import com.drehverschluss.tradescope.network.TradeNetwork;
import com.drehverschluss.tradescope.platform.Services;
import com.drehverschluss.tradescope.stall.OwnStallMenu;
import com.drehverschluss.tradescope.stall.StallKeeping;
import com.drehverschluss.tradescope.stall.StallMenu;
import com.drehverschluss.tradescope.stall.StallShop.Row;
import com.drehverschluss.tradescope.stall.StallTemplates;
import com.drehverschluss.tradescope.stall.StallTrading;
import com.drehverschluss.tradescope.trade.TradeReason;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;
import javax.annotation.Nullable;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

/** The windows of the market stalls. Goods, prices and earnings only ever go to somebody who has one open, and the earnings only to whoever looks after the stall. */
public final class StallNetwork {
    private StallNetwork() {}

    // ---------------------------------------------------------------- requests, every one gets an answer

    public static void onTrade(ServerPlayer player, StallTrade request) {
        TradeReason reason = StallTrading.execute(player, request);
        Purses.tell(player, null); // the window never shows the old money with the new goods
        if (player.containerMenu instanceof StallMenu menu && menu.containerId == request.containerId()) send(player, menu, reason, false);
        else Services.NETWORK.sendToPlayer(player, new StallGoods(request.containerId(), 0, reason, List.of(), false, false, Optional.empty()));
    }

    public static void onRequest(ServerPlayer player, StallRequest request) {
        answer(player, request.containerId(), request.number(), StallKeeping.execute(player, request));
    }

    public static void onSave(ServerPlayer player, StallSave request) {
        answer(player, request.containerId(), request.number(), StallKeeping.save(player, request));
    }

    /** The answer comes with the list as it is now. */
    public static void onTemplate(ServerPlayer player, StallTemplate request) {
        Component problem = StallKeeping.template(player, request);
        if (problem == null) sendTemplates(player);
        answer(player, request.containerId(), request.number(), problem);
    }

    /** Only the own ones, nobody else gets to know them. */
    private static void sendTemplates(ServerPlayer player) {
        Services.NETWORK.sendToPlayer(player, new TemplateList(StallTemplates.all(player.server, player.getUUID())));
    }

    public static void onLook(ServerPlayer player, SkinChoice request) {
        answer(player, request.containerId(), request.number(), StallKeeping.chooseSkin(player, request));
    }

    /** The text filter of the server may take a while. */
    public static void onWriting(ServerPlayer player, StallWriting request) {
        StallKeeping.write(player, request, problem -> answer(player, request.containerId(), request.number(), problem));
    }

    private static void answer(ServerPlayer player, int containerId, int number, @Nullable Component problem) {
        Purses.tell(player, null);
        if (player.containerMenu instanceof OwnStallMenu menu && menu.containerId == containerId) send(player, menu, number, problem);
    }

    // ---------------------------------------------------------------- what the windows show

    /** Something has changed that this player has not asked for. */
    public static void update(ServerPlayer player, StallMenu menu) {
        send(player, menu, TradeReason.OK, true);
    }

    public static void update(ServerPlayer player, OwnStallMenu menu) {
        send(player, menu, menu.answered(), null);
    }

    private static void send(ServerPlayer player, StallMenu menu, TradeReason reason, boolean update) {
        items(player, menu.containerId, menu.known, StallTrading.shown(menu.stall()));
        menu.sent();
        Services.NETWORK.sendToPlayer(player, StallTrading.goods(player, menu, reason, update));
    }

    private static void send(ServerPlayer player, OwnStallMenu menu, int number, @Nullable Component problem) {
        if (menu.isNew()) sendTemplates(player);
        TradeNetwork.sendNewProperties(player);
        items(player, menu.containerId, menu.known, menu.stall().shop().rows());
        StallKeeping.Around around = StallKeeping.around(player, menu);
        menu.sent(around);
        menu.answer(number);
        Services.NETWORK.sendToPlayer(player, StallKeeping.view(player, menu, around, number, problem));
    }

    /** Copies: in singleplayer the client gets these very objects. */
    private static void items(ServerPlayer player, int containerId, Map<Long, ItemStack> known, List<Row> rows) {
        known.keySet().retainAll(rows.stream().map(Row::mark).collect(Collectors.toSet()));
        for (Row row : rows) if (known.putIfAbsent(row.mark(), ItemStack.EMPTY) == null) Services.NETWORK.sendToPlayer(player, new StallItem(containerId, row.mark(), row.item().copy()));
    }
}

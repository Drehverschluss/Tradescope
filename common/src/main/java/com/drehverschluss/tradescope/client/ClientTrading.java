package com.drehverschluss.tradescope.client;

import com.drehverschluss.tradescope.trade.ExactPrice;
import com.drehverschluss.tradescope.network.RerollRequest;
import com.drehverschluss.tradescope.network.TradeRequest;
import com.drehverschluss.tradescope.network.TraderState;
import com.drehverschluss.tradescope.platform.Services;
import com.drehverschluss.tradescope.stall.StallMenu;
import com.drehverschluss.tradescope.trade.Started;
import com.drehverschluss.tradescope.trade.OfferInfo;
import com.drehverschluss.tradescope.trade.SlotUse;
import com.drehverschluss.tradescope.trade.TradeLine;
import com.drehverschluss.tradescope.trade.TradeReason;
import java.lang.ref.WeakReference;
import java.util.List;
import java.util.Optional;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.MerchantScreen;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.inventory.MerchantMenu;

/** The client side of a trade: sends requests and keeps the open menu up to date with the answers. */
public final class ClientTrading {
    private static WeakReference<MerchantMenu> menu = new WeakReference<>(null);
    private static TraderState state;
    private static WeakReference<MerchantMenu> asked = new WeakReference<>(null);

    private ClientTrading() {}

    /** The last answer for this menu. */
    public static Optional<TraderState> state(MerchantMenu of) {
        return menu.get() == of ? Optional.of(state) : Optional.empty();
    }

    /** True until the server has answered: right after opening and after every request. */
    public static boolean isWaiting(MerchantMenu of) {
        return menu.get() != of || asked.get() == of;
    }

    private static boolean send(MerchantMenu with, CustomPacketPayload request) {
        if (!Services.NETWORK.sendToServer(request)) return false;
        asked = new WeakReference<>(with);
        return true;
    }

    private static int revision(MerchantMenu of) {
        return state(of).map(TraderState::revision).orElse(0);
    }

    /** Asks the server to settle the table. @param agreed see {@link TradeRequest#agreed}, @param worth see {@link TradeRequest#worth}. False if the server does not have Tradescope. */
    public static boolean trade(MerchantMenu with, List<TradeLine> lines, List<SlotUse> found, long agreed, long worth) {
        if (with instanceof StallMenu) return send(with, ClientStall.trade(with, revision(with), lines));
        return send(with, new TradeRequest(with.containerId, revision(with), List.copyOf(lines), List.copyOf(found), agreed, worth));
    }

    /** Asks the server for new offers. False if the server does not have Tradescope. */
    public static boolean reroll(MerchantMenu with) {
        return send(with, new RerollRequest(with.containerId, revision(with)));
    }

    public static void receive(TraderState answer) {
        var player = Minecraft.getInstance().player;
        if (player == null || !(player.containerMenu instanceof MerchantMenu open) || open.containerId != answer.containerId()) return;
        menu = new WeakReference<>(open);
        state = answer;
        answer.infos().forEach((offer, info) -> {
            if (offer >= answer.offers().size()) return;
            Started.set(answer.offers().get(offer), info.started());
            ExactPrice.set(answer.offers().get(offer), info.exact());
        });
        if (!answer.update()) asked = new WeakReference<>(null);
        if (answer.reroll() == TradeReason.MENU_CLOSED) return; // no offers at all is something else: a goblin can roll none
        // The vanilla window is in use if the player has turned ours off. It knows no locks.
        open.setOffers(Minecraft.getInstance().screen instanceof MerchantScreen ? OfferInfo.forVanilla(answer.offers(), answer.infos(), answer.refill().orElse(null), answer.funds().orElse(null)) : answer.offers());
        open.setXp(answer.experience());
        if (answer.level() > 0) open.setMerchantLevel(answer.level());
    }
}

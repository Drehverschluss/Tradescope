package com.drehverschluss.tradescope.client;

import com.drehverschluss.tradescope.client.screen.StallToasts;
import com.drehverschluss.tradescope.client.stall.StallMotions;
import com.drehverschluss.tradescope.network.EditorAnswer;
import com.drehverschluss.tradescope.network.FoundValues;
import com.drehverschluss.tradescope.network.LockedSlots;
import com.drehverschluss.tradescope.network.PropertyList;
import com.drehverschluss.tradescope.network.TemplateList;
import com.drehverschluss.tradescope.network.SaleSigns;
import com.drehverschluss.tradescope.network.SomebodyWaits;
import com.drehverschluss.tradescope.network.TraderState;
import com.drehverschluss.tradescope.network.WantedItems;
import com.drehverschluss.tradescope.network.stall.ControlMoved;
import com.drehverschluss.tradescope.network.stall.LookList;
import com.drehverschluss.tradescope.network.stall.LookProgress;
import com.drehverschluss.tradescope.network.stall.StallGoods;
import com.drehverschluss.tradescope.network.market.MarketView;
import com.drehverschluss.tradescope.network.market.PlaceAnswer;
import com.drehverschluss.tradescope.network.stall.StallItem;
import com.drehverschluss.tradescope.network.stall.StallMessages;
import com.drehverschluss.tradescope.network.stall.StallSale;
import com.drehverschluss.tradescope.network.stall.StallView;
import com.drehverschluss.tradescope.network.swap.SwapEnded;
import com.drehverschluss.tradescope.network.swap.SwapInventory;
import com.drehverschluss.tradescope.network.swap.SwapOpened;
import com.drehverschluss.tradescope.network.swap.SwapTalk;
import com.drehverschluss.tradescope.network.swap.SwapView;
import com.drehverschluss.tradescope.wanted.ClientProperties;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Everything the server sends. */
public final class ClientPackets {
    private ClientPackets() {}

    public static void receive(CustomPacketPayload packet) {
        switch (packet) {
            case TraderState state -> ClientTrading.receive(state);
            case EditorAnswer answer -> ClientEditing.receive(answer);
            case LookList looks -> ClientLooks.receive(looks);
            case LookProgress progress -> ClientLooks.receive(progress);
            case StallItem item -> ClientStall.receive(item);
            case StallGoods goods -> ClientStall.receive(goods);
            case StallView view -> ClientStall.receive(view);
            case StallSale sale -> StallToasts.receive(sale);
            case StallMessages messages -> StallToasts.receive(messages);
            case ControlMoved moved -> StallMotions.receive(moved);
            case LockedSlots locked -> ClientBoxes.receive(locked);
            case FoundValues values -> ClientFound.receive(values);
            case SaleSigns signs -> ClientSales.receive(signs);
            case PropertyList list -> {
                ClientProperties.receive(list, net.minecraft.client.Minecraft.getInstance().level.registryAccess());
                ClientEditing.propertiesChanged();
                ClientStall.propertiesChanged();
            }
            case TemplateList list -> ClientProperties.receive(list.templates());
            case WantedItems items -> ClientWanted.receive(items);
            case MarketView view -> ClientMarkets.receive(view);
            case PlaceAnswer answer -> ClientMarkets.receive(answer);
            case SomebodyWaits waiting -> ClientSwap.receive(waiting);
            case SwapOpened opened -> ClientSwap.receive(opened);
            case SwapView view -> ClientSwap.receive(view);
            case SwapInventory news -> ClientSwap.receive(news);
            case SwapTalk line -> ClientSwap.receive(line);
            case SwapEnded ended -> ClientSwap.receive(ended);
            default -> throw new IllegalArgumentException("" + packet.type());
        }
    }
}

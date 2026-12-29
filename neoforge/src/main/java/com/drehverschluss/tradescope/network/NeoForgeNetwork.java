package com.drehverschluss.tradescope.network;

import com.drehverschluss.tradescope.mystery.MysteryEditing;
import com.drehverschluss.tradescope.network.LockedSlots;
import com.drehverschluss.tradescope.coin.Purses;
import com.drehverschluss.tradescope.market.MarketWatch;
import com.drehverschluss.tradescope.network.market.MarketView;
import com.drehverschluss.tradescope.network.market.PlaceAnswer;
import com.drehverschluss.tradescope.network.market.PlaceQuestion;
import com.drehverschluss.tradescope.network.stall.ControlMoved;
import com.drehverschluss.tradescope.network.stall.SkinChoice;
import com.drehverschluss.tradescope.network.stall.SkinList;
import com.drehverschluss.tradescope.network.stall.SkinProgress;
import com.drehverschluss.tradescope.network.stall.StallGoods;
import com.drehverschluss.tradescope.network.stall.StallItem;
import com.drehverschluss.tradescope.network.stall.StallNetwork;
import com.drehverschluss.tradescope.network.stall.StallRequest;
import com.drehverschluss.tradescope.network.stall.StallSave;
import com.drehverschluss.tradescope.network.stall.StallTemplate;
import com.drehverschluss.tradescope.network.stall.StallTrade;
import com.drehverschluss.tradescope.network.stall.StallMessages;
import com.drehverschluss.tradescope.network.stall.StallMessagesSeen;
import com.drehverschluss.tradescope.network.stall.StallSale;
import com.drehverschluss.tradescope.network.stall.StallView;
import com.drehverschluss.tradescope.stall.StallNews;
import com.drehverschluss.tradescope.network.stall.StallWriting;
import com.drehverschluss.tradescope.network.swap.SwapChoice;
import com.drehverschluss.tradescope.network.swap.SwapConfirm;
import com.drehverschluss.tradescope.network.swap.SwapEnded;
import com.drehverschluss.tradescope.network.swap.SwapInventory;
import com.drehverschluss.tradescope.network.swap.SwapLeave;
import com.drehverschluss.tradescope.network.swap.SwapOffer;
import com.drehverschluss.tradescope.network.swap.SwapOpened;
import com.drehverschluss.tradescope.network.swap.SwapPoint;
import com.drehverschluss.tradescope.network.swap.SwapSay;
import com.drehverschluss.tradescope.network.swap.SwapShow;
import com.drehverschluss.tradescope.network.swap.SwapTalk;
import com.drehverschluss.tradescope.network.swap.SwapView;
import com.drehverschluss.tradescope.swap.Swaps;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

/** Registers the packets. The channel is optional: joining works if only one side has Tradescope. */
public final class NeoForgeNetwork {
    private static Consumer<CustomPacketPayload> clientReceiver = packet -> {};

    private NeoForgeNetwork() {}

    /** Set by the client entry point, so this class never touches client classes. */
    public static void setClientReceiver(Consumer<CustomPacketPayload> receiver) {
        clientReceiver = receiver;
    }

    public static void register(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar registrar = event.registrar(TradeNetwork.VERSION).optional();
        toServer(registrar, TradeRequest.TYPE, TradeRequest.STREAM_CODEC, TradeNetwork::onTrade);
        toServer(registrar, RerollRequest.TYPE, RerollRequest.STREAM_CODEC, TradeNetwork::onReroll);
        toServer(registrar, EditorRequest.TYPE, EditorRequest.STREAM_CODEC, TradeNetwork::onEditor);
        toServer(registrar, EditorDraft.TYPE, EditorDraft.STREAM_CODEC, TradeNetwork::onDraft);
        toServer(registrar, TemplateRequest.TYPE, TemplateRequest.STREAM_CODEC, TradeNetwork::onTemplate);
        toServer(registrar, PropertyRequest.TYPE, PropertyRequest.STREAM_CODEC, TradeNetwork::onProperty);
        toClient(registrar, TemplateList.TYPE, TemplateList.STREAM_CODEC);
        toClient(registrar, TraderState.TYPE, TraderState.STREAM_CODEC);
        toClient(registrar, EditorAnswer.TYPE, EditorAnswer.STREAM_CODEC);
        toClient(registrar, SomebodyWaits.TYPE, SomebodyWaits.STREAM_CODEC);
        toClient(registrar, LockedSlots.TYPE, LockedSlots.STREAM_CODEC);
        toClient(registrar, FoundValues.TYPE, FoundValues.STREAM_CODEC);
        toClient(registrar, CurrencyNews.TYPE, CurrencyNews.STREAM_CODEC);
        toClient(registrar, PurseNews.TYPE, PurseNews.STREAM_CODEC);
        toClient(registrar, GamblerNews.TYPE, GamblerNews.STREAM_CODEC.cast());
        toServer(registrar, PurseRequest.TYPE, PurseRequest.STREAM_CODEC, Purses::onRequest);
        toClient(registrar, SaleSigns.TYPE, SaleSigns.STREAM_CODEC);
        toClient(registrar, com.drehverschluss.tradescope.network.WantedItems.TYPE, com.drehverschluss.tradescope.network.WantedItems.STREAM_CODEC);
        toClient(registrar, com.drehverschluss.tradescope.network.PropertyList.TYPE, com.drehverschluss.tradescope.network.PropertyList.STREAM_CODEC);
        toClient(registrar, com.drehverschluss.tradescope.network.MysteryRevealed.TYPE, com.drehverschluss.tradescope.network.MysteryRevealed.STREAM_CODEC);
        toClient(registrar, com.drehverschluss.tradescope.network.MysteryNews.TYPE, com.drehverschluss.tradescope.network.MysteryNews.STREAM_CODEC);
        toClient(registrar, MysteryAnswer.TYPE, MysteryAnswer.STREAM_CODEC);
        toClient(registrar, MysteryShelf.TYPE, MysteryShelf.STREAM_CODEC);
        toServer(registrar, MysteryRequest.TYPE, MysteryRequest.STREAM_CODEC, MysteryEditing::onRequest);
        // market stalls
        toServer(registrar, StallTurn.TYPE, StallTurn.STREAM_CODEC.cast(), StallTurn::receive);
        toServer(registrar, StallTrade.TYPE, StallTrade.STREAM_CODEC, StallNetwork::onTrade);
        toServer(registrar, StallRequest.TYPE, StallRequest.STREAM_CODEC, StallNetwork::onRequest);
        toServer(registrar, StallSave.TYPE, StallSave.STREAM_CODEC, StallNetwork::onSave);
        toServer(registrar, StallTemplate.TYPE, StallTemplate.STREAM_CODEC, StallNetwork::onTemplate);
        toServer(registrar, StallWriting.TYPE, StallWriting.STREAM_CODEC, StallNetwork::onWriting);
        toServer(registrar, SkinChoice.TYPE, SkinChoice.STREAM_CODEC, StallNetwork::onLook);
        toClient(registrar, SkinList.TYPE, SkinList.STREAM_CODEC);
        toClient(registrar, StallItem.TYPE, StallItem.STREAM_CODEC);
        toClient(registrar, StallGoods.TYPE, StallGoods.STREAM_CODEC);
        toClient(registrar, StallView.TYPE, StallView.STREAM_CODEC);
        toClient(registrar, StallSale.TYPE, StallSale.STREAM_CODEC);
        toClient(registrar, StallMessages.TYPE, StallMessages.STREAM_CODEC);
        toServer(registrar, StallMessagesSeen.TYPE, StallMessagesSeen.STREAM_CODEC, StallNews::onSeen);
        toClient(registrar, SkinProgress.TYPE, SkinProgress.STREAM_CODEC.cast());
        toClient(registrar, ControlMoved.TYPE, ControlMoved.STREAM_CODEC.cast());
        // marketplaces
        toServer(registrar, PlaceQuestion.TYPE, PlaceQuestion.STREAM_CODEC, MarketWatch::onQuestion);
        toClient(registrar, PlaceAnswer.TYPE, PlaceAnswer.STREAM_CODEC);
        toClient(registrar, MarketView.TYPE, MarketView.STREAM_CODEC);
        // trading between players
        toServer(registrar, SwapOffer.TYPE, SwapOffer.STREAM_CODEC, Swaps::onOffer);
        toServer(registrar, SwapConfirm.TYPE, SwapConfirm.STREAM_CODEC, Swaps::onConfirm);
        toServer(registrar, SwapSay.TYPE, SwapSay.STREAM_CODEC, Swaps::onSay);
        toServer(registrar, SwapShow.TYPE, SwapShow.STREAM_CODEC, Swaps::onShow);
        toServer(registrar, SwapPoint.TYPE, SwapPoint.STREAM_CODEC, Swaps::onPoint);
        toServer(registrar, SwapLeave.TYPE, SwapLeave.STREAM_CODEC, Swaps::onLeave);
        toServer(registrar, SwapChoice.TYPE, SwapChoice.STREAM_CODEC, Swaps::onSettings);
        toClient(registrar, SwapOpened.TYPE, SwapOpened.STREAM_CODEC);
        toClient(registrar, SwapView.TYPE, SwapView.STREAM_CODEC);
        toClient(registrar, SwapInventory.TYPE, SwapInventory.STREAM_CODEC);
        toClient(registrar, SwapTalk.TYPE, SwapTalk.STREAM_CODEC);
        toClient(registrar, SwapEnded.TYPE, SwapEnded.STREAM_CODEC);
    }

    private static <T extends CustomPacketPayload> void toServer(PayloadRegistrar registrar, CustomPacketPayload.Type<T> type, StreamCodec<RegistryFriendlyByteBuf, T> codec, BiConsumer<ServerPlayer, T> use) {
        registrar.playToServer(type, codec, (packet, context) -> use.accept((ServerPlayer) context.player(), packet));
    }

    private static <T extends CustomPacketPayload> void toClient(PayloadRegistrar registrar, CustomPacketPayload.Type<T> type, StreamCodec<RegistryFriendlyByteBuf, T> codec) {
        registrar.playToClient(type, codec, (packet, context) -> clientReceiver.accept(packet));
    }
}

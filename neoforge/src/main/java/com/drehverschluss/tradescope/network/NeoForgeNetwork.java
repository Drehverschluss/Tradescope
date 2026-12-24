package com.drehverschluss.tradescope.network;

import java.util.function.Consumer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

/** Registers the packets. The channel is optional: joining works if only one side has Tradescope. */
public final class NeoForgeNetwork {
    private static Consumer<TraderState> clientReceiver = state -> {};
    private static Consumer<EditorAnswer> editorReceiver = answer -> {};

    private NeoForgeNetwork() {}

    /** Set by the client entry point, so this class never touches client classes. */
    public static void setClientReceivers(Consumer<TraderState> trading, Consumer<EditorAnswer> editor) {
        clientReceiver = trading;
        editorReceiver = editor;
    }

    public static void register(RegisterPayloadHandlersEvent event) {
        event.registrar(TradeNetwork.VERSION).optional()
            .playToServer(TradeRequest.TYPE, TradeRequest.STREAM_CODEC, (request, context) -> TradeNetwork.onTrade((ServerPlayer) context.player(), request))
            .playToServer(RerollRequest.TYPE, RerollRequest.STREAM_CODEC, (request, context) -> TradeNetwork.onReroll((ServerPlayer) context.player(), request))
            .playToServer(EditorRequest.TYPE, EditorRequest.STREAM_CODEC, (request, context) -> TradeNetwork.onEditor((ServerPlayer) context.player(), request))
            .playToServer(EditorDraft.TYPE, EditorDraft.STREAM_CODEC, (part, context) -> TradeNetwork.onDraft((ServerPlayer) context.player(), part))
            .playToClient(TraderState.TYPE, TraderState.STREAM_CODEC, (state, context) -> clientReceiver.accept(state))
            .playToClient(EditorAnswer.TYPE, EditorAnswer.STREAM_CODEC, (answer, context) -> editorReceiver.accept(answer));
    }
}

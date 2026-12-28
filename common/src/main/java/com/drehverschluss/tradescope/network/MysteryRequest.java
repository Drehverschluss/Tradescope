package com.drehverschluss.tradescope.network;

import com.drehverschluss.tradescope.Constants;
import com.drehverschluss.tradescope.mystery.MysteryView;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * Client to server: somebody works on mystery goods in their window. The server checks every single one of these, whatever it has answered before.
 *
 * @param id   the goods, empty for new ones
 * @param hand the window was opened with the item in the hand, so it becomes the new one with {@link Action#SAVE_NEW}
 * @param name of new goods
 * @param json what shall stand in the file
 * @param odds the file with the odds for everybody, empty if nothing has changed there
 * @param base what the window was made from, see {@link MysteryView#base}
 */
public record MysteryRequest(Action action, String id, boolean hand, String name, String json, String odds, String base) implements CustomPacketPayload {
    public enum Action {
        OPEN,
        /** Opens many of them, nothing is saved. */
        TRY,
        SAVE,
        /** Makes other goods out of it, those it came from stay as they are. */
        SAVE_NEW,
        /** Own goods are gone then. What a mod has brought along is as it was. */
        DELETE
    }

    public static final Type<MysteryRequest> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Constants.MOD_ID, "mystery_request"));
    public static final StreamCodec<RegistryFriendlyByteBuf, MysteryRequest> STREAM_CODEC = StreamCodec.of((buffer, request) -> {
        buffer.writeEnum(request.action);
        buffer.writeUtf(request.id, MysteryView.MOST_ID);
        buffer.writeBoolean(request.hand);
        buffer.writeUtf(request.name, MysteryView.MOST_ID);
        buffer.writeUtf(request.json, MysteryView.MOST_LETTERS);
        buffer.writeUtf(request.odds, MysteryView.MOST_ODDS);
        buffer.writeUtf(request.base, MysteryView.MOST_ID);
    }, buffer -> new MysteryRequest(buffer.readEnum(Action.class), buffer.readUtf(MysteryView.MOST_ID), buffer.readBoolean(), buffer.readUtf(MysteryView.MOST_ID), buffer.readUtf(MysteryView.MOST_LETTERS), buffer.readUtf(MysteryView.MOST_ODDS), buffer.readUtf(MysteryView.MOST_ID)));

    public static MysteryRequest open(String id) {
        return new MysteryRequest(Action.OPEN, id, false, "", "", "", "");
    }

    @Override
    public Type<MysteryRequest> type() {
        return TYPE;
    }
}

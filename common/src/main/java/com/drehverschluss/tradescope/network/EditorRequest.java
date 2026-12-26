package com.drehverschluss.tradescope.network;

import com.drehverschluss.tradescope.Constants;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * Client to server: something the editor needs, for the merchant of the open menu.
 *
 * @param base the state of the files the player has seen, only for {@link Action#RESTORE}
 */
public record EditorRequest(int containerId, Action action, String base) implements CustomPacketPayload {
    public enum Action {
        /** Sends the file, or what the merchant offers without one. */
        OPEN,
        /** Takes the file away, the normal offers count again. */
        RESTORE,
        /** New offers for this merchant. */
        ROLL,
        /** The same, but only for what has changed. */
        ROLL_CHANGED,
        /** New offers for what has changed, for all merchants of this kind. Only for operators. */
        ROLL_EVERYBODY
    }

    static final int MAX_BASE = 64;
    public static final Type<EditorRequest> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Constants.MOD_ID, "editor"));
    public static final StreamCodec<RegistryFriendlyByteBuf, EditorRequest> STREAM_CODEC = StreamCodec.composite(
        ByteBufCodecs.VAR_INT, EditorRequest::containerId,
        ByteBufCodecs.idMapper(i -> Action.values()[Math.floorMod(i, Action.values().length)], Action::ordinal), EditorRequest::action,
        ByteBufCodecs.stringUtf8(MAX_BASE), EditorRequest::base, EditorRequest::new);

    @Override
    public Type<EditorRequest> type() {
        return TYPE;
    }
}

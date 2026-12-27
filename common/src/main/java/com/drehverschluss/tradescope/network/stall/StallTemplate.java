package com.drehverschluss.tradescope.network.stall;

import com.drehverschluss.tradescope.Constants;
import com.drehverschluss.tradescope.stall.Wish;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.ByIdMap;

/**
 * Client to server: changes the own templates for conditions, out of the window of an own stall.
 *
 * @param number counts the requests of this window, like in {@link StallRequest}
 * @param name   what it is called, or the id of the one to delete
 * @param with   the conditions as JSON, empty for {@link Action#DELETE}
 */
public record StallTemplate(int containerId, int number, Action action, String name, String with) implements CustomPacketPayload {
    public enum Action {
        SAVE,
        /** The player knows that there is one with this name. */
        OVERWRITE,
        DELETE
    }

    public static final Type<StallTemplate> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Constants.MOD_ID, "stall_template"));
    public static final StreamCodec<RegistryFriendlyByteBuf, StallTemplate> STREAM_CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, StallTemplate::containerId, ByteBufCodecs.VAR_INT, StallTemplate::number,
        ByteBufCodecs.idMapper(ByIdMap.continuous(Action::ordinal, Action.values(), ByIdMap.OutOfBoundsStrategy.CLAMP), Action::ordinal), StallTemplate::action,
        ByteBufCodecs.stringUtf8(256), StallTemplate::name, ByteBufCodecs.stringUtf8(Wish.MOST_LETTERS), StallTemplate::with, StallTemplate::new);

    @Override
    public Type<StallTemplate> type() {
        return TYPE;
    }
}

package com.drehverschluss.tradescope.network;

import com.drehverschluss.tradescope.Constants;
import com.drehverschluss.tradescope.mystery.MysteryTrial;
import com.drehverschluss.tradescope.mystery.MysteryView;
import java.util.Optional;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * Server to client: what became of a {@link MysteryRequest}, or of a right click with mystery goods in creative mode. Only somebody who may change them ever gets one with a view.
 *
 * @param hand the item in the hand has opened it
 */
public record MysteryAnswer(Kind kind, boolean hand, Optional<Component> message, Optional<MysteryView> view, Optional<MysteryTrial> trial) implements CustomPacketPayload {
    public enum Kind {
        OPENED, TRIED, SAVED,
        /** They are as a mod has brought them along. */
        RESTORED,
        DELETED,
        /** Somebody else has saved in the meantime. The view is the new state, nothing was saved. */
        CHANGED,
        REFUSED
    }

    public static final Type<MysteryAnswer> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Constants.MOD_ID, "mystery_answer"));
    public static final StreamCodec<RegistryFriendlyByteBuf, MysteryAnswer> STREAM_CODEC = StreamCodec.composite(ByteBufCodecs.idMapper(i -> Kind.values()[Math.floorMod(i, Kind.values().length)], Kind::ordinal), MysteryAnswer::kind,
        ByteBufCodecs.BOOL, MysteryAnswer::hand, ComponentSerialization.OPTIONAL_STREAM_CODEC, MysteryAnswer::message, ByteBufCodecs.optional(MysteryView.STREAM_CODEC), MysteryAnswer::view,
        ByteBufCodecs.optional(MysteryTrial.STREAM_CODEC), MysteryAnswer::trial, MysteryAnswer::new);

    public static MysteryAnswer refused(Component why) {
        return new MysteryAnswer(Kind.REFUSED, false, Optional.of(why), Optional.empty(), Optional.empty());
    }

    public static MysteryAnswer of(Kind kind, boolean hand, MysteryView view) {
        return new MysteryAnswer(kind, hand, Optional.empty(), Optional.of(view), Optional.empty());
    }

    @Override
    public Type<MysteryAnswer> type() {
        return TYPE;
    }
}

package com.drehverschluss.tradescope.trade;

import java.util.List;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/**
 * What a player sees of an offer for everything with certain properties.
 *
 * @param left       trades until it restocks: the offer itself never has any stock, see {@link WantedOffer}
 * @param group      what the items are called together
 * @param conditions what each one has to have
 * @param plain      only one item and no conditions, it is no special offer for the player
 */
public record WantedInfo(int left, Component group, List<Line> conditions, WantedIcon icon, boolean plain) {
    public WantedInfo(int left, Component group, List<Line> conditions, WantedIcon icon) {
        this(left, group, conditions, icon, false);
    }

    /**
     * One condition.
     *
     * @param brief the value in a few letters, for the row
     * @param more  what a filter says, one line for each part
     */
    public record Line(Component name, Component value, Component brief, List<Component> more) {
        private static final StreamCodec<RegistryFriendlyByteBuf, Line> STREAM_CODEC = StreamCodec.composite(ComponentSerialization.STREAM_CODEC, Line::name, ComponentSerialization.STREAM_CODEC, Line::value, ComponentSerialization.STREAM_CODEC, Line::brief,
            ComponentSerialization.STREAM_CODEC.apply(ByteBufCodecs.list()), Line::more, Line::new);
    }

    public static final StreamCodec<RegistryFriendlyByteBuf, WantedInfo> STREAM_CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, WantedInfo::left, ComponentSerialization.STREAM_CODEC, WantedInfo::group,
        Line.STREAM_CODEC.apply(ByteBufCodecs.list()), WantedInfo::conditions, WantedIcon.STREAM_CODEC, WantedInfo::icon, ByteBufCodecs.BOOL, WantedInfo::plain, WantedInfo::new);
}

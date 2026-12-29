package com.drehverschluss.tradescope.network;

import com.drehverschluss.tradescope.Constants;
import com.drehverschluss.tradescope.mystery.MysteryData;
import java.util.List;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * Server to client: all mystery goods there are, for the creative inventory, lists of items and the editor. Only for somebody who may change them: the names alone would spoil something for all others.
 *
 * @param open false: nothing for this player (any more)
 */
public record MysteryShelf(boolean open, List<Entry> entries) implements CustomPacketPayload {
    /**
     * @param item     what the closed item knows
     * @param price    what a file suggests for it, 0 for nothing
     * @param limit    and for the stock
     * @param examples a few ordinary things that can be inside, empty if nobody can say
     * @param sellers  the names of all traders whose file has them
     */
    public record Entry(MysteryData item, int price, int limit, List<Component> examples, List<Component> sellers) {
        private static final StreamCodec<RegistryFriendlyByteBuf, List<Component>> NAMES = ComponentSerialization.STREAM_CODEC.apply(ByteBufCodecs.list());
        static final StreamCodec<RegistryFriendlyByteBuf, Entry> STREAM_CODEC = StreamCodec.composite(MysteryData.STREAM_CODEC, Entry::item, ByteBufCodecs.VAR_INT, Entry::price, ByteBufCodecs.VAR_INT, Entry::limit, NAMES, Entry::examples, NAMES, Entry::sellers, Entry::new);
    }

    public static final MysteryShelf NOTHING = new MysteryShelf(false, List.of());
    public static final Type<MysteryShelf> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Constants.MOD_ID, "mystery_shelf"));
    public static final StreamCodec<RegistryFriendlyByteBuf, MysteryShelf> STREAM_CODEC = StreamCodec.composite(ByteBufCodecs.BOOL, MysteryShelf::open, Entry.STREAM_CODEC.apply(ByteBufCodecs.list()), MysteryShelf::entries, MysteryShelf::new);

    @Override
    public Type<MysteryShelf> type() {
        return TYPE;
    }
}

package com.drehverschluss.tradescope.mystery;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/**
 * What a mystery item knows about itself. Every client can read it, so nothing in here says what can come out of it or how likely that is, and nobody has decided yet what it will be.
 *
 * @param goods   which kind of mystery goods it is, see {@link MysteryFiles#find}
 * @param name    how it is called
 * @param pictures the item it looks like, dyed. Several take turns. None if they belong to a mod that is gone
 * @param text    own lines of the tooltip, empty for the usual one
 * @param price   what a trader got for it. It comes back if there is nothing left to find. Empty if nobody has paid
 */
public record MysteryData(String goods, Component name, List<Thing> pictures, List<Component> text, List<Thing> price) {
    private static final int MILLIS = 1500;

    /** A picture or a price of a mod that is gone never costs the item the rest of its data. */
    public static final Codec<MysteryData> CODEC = RecordCodecBuilder.create(data -> data.group(Codec.STRING.fieldOf("goods").forGetter(MysteryData::goods), ComponentSerialization.CODEC.fieldOf("name").forGetter(MysteryData::name),
        Thing.CODEC.listOf().lenientOptionalFieldOf("pictures", List.of()).forGetter(MysteryData::pictures), ComponentSerialization.CODEC.listOf().lenientOptionalFieldOf("text", List.of()).forGetter(MysteryData::text),
        Thing.CODEC.listOf().lenientOptionalFieldOf("price", List.of()).forGetter(MysteryData::price)).apply(data, MysteryData::new));
    public static final StreamCodec<RegistryFriendlyByteBuf, MysteryData> STREAM_CODEC = StreamCodec.composite(ByteBufCodecs.STRING_UTF8, MysteryData::goods, ComponentSerialization.STREAM_CODEC, MysteryData::name,
        Thing.STREAM_CODEC.apply(ByteBufCodecs.list()), MysteryData::pictures, ComponentSerialization.STREAM_CODEC.apply(ByteBufCodecs.list()), MysteryData::text, Thing.STREAM_CODEC.apply(ByteBufCodecs.list()), MysteryData::price, MysteryData::new);

    public MysteryData {
        pictures = List.copyOf(pictures);
        text = List.copyOf(text);
        price = List.copyOf(price);
    }

    /** What is seen at this moment, null if there is nothing to show. */
    @Nullable
    public Thing picture(long millis) {
        return pictures.isEmpty() ? null : pictures.get((int) (millis / MILLIS % pictures.size()));
    }
}

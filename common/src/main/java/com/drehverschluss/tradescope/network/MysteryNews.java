package com.drehverschluss.tradescope.network;

import com.drehverschluss.tradescope.Constants;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

/** Server to all clients: somebody has found something very rare. No usual chat message, so everybody can turn it off for themselves. @param perfect a book that could not be better */
public record MysteryNews(Component player, ItemStack item, boolean perfect) implements CustomPacketPayload {
    public static final Type<MysteryNews> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Constants.MOD_ID, "mystery_news"));
    public static final StreamCodec<RegistryFriendlyByteBuf, MysteryNews> STREAM_CODEC = StreamCodec.composite(ComponentSerialization.STREAM_CODEC, MysteryNews::player, ItemStack.STREAM_CODEC, MysteryNews::item, ByteBufCodecs.BOOL, MysteryNews::perfect, MysteryNews::new);

    /** The name of the item shows everything about it when somebody points at it. */
    public Component line() {
        return Component.translatable(perfect ? "tradescope.mystery.news.perfect" : "tradescope.mystery.news", player, item.getDisplayName()).withStyle(perfect ? net.minecraft.ChatFormatting.GOLD : net.minecraft.ChatFormatting.LIGHT_PURPLE);
    }

    @Override
    public Type<MysteryNews> type() {
        return TYPE;
    }
}

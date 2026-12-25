package com.drehverschluss.tradescope.network.stall;

import com.drehverschluss.tradescope.Constants;
import com.drehverschluss.tradescope.trade.TradeReason;
import java.util.List;
import java.util.Optional;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

/**
 * Server to client: what somebody can trade at the stall of another player.
 *
 * @param revision to be sent with the next trade
 * @param reason   answer to the last trade
 * @param mayKeep  the player may look after this stall, once in creative mode
 * @param update   not the answer to a trade, that one may still come
 * @param look     what its owner has chosen, as long as it is there
 */
public record StallGoods(int containerId, int revision, TradeReason reason, List<Shown> rows, boolean mayKeep, boolean update, Optional<ResourceLocation> look) implements CustomPacketPayload {
    /** The item came with {@link StallItem}. {@code closed}: why nobody can trade here right now, or OK. */
    public record Shown(long mark, boolean buys, int amount, List<ItemStack> price, int uses, TradeReason closed) {
        static final StreamCodec<RegistryFriendlyByteBuf, Shown> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_LONG, Shown::mark, ByteBufCodecs.BOOL, Shown::buys, ByteBufCodecs.VAR_INT, Shown::amount, ItemStack.LIST_STREAM_CODEC, Shown::price, ByteBufCodecs.VAR_INT, Shown::uses, TradeReason.STREAM_CODEC, Shown::closed, Shown::new);
    }

    public static final Type<StallGoods> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Constants.MOD_ID, "stall_goods"));
    private static final StreamCodec<RegistryFriendlyByteBuf, List<Shown>> ROWS = Shown.STREAM_CODEC.apply(ByteBufCodecs.list());
    public static final StreamCodec<RegistryFriendlyByteBuf, StallGoods> STREAM_CODEC = StreamCodec.of((buffer, goods) -> {
        buffer.writeVarInt(goods.containerId).writeVarInt(goods.revision);
        TradeReason.STREAM_CODEC.encode(buffer, goods.reason);
        ROWS.encode(buffer, goods.rows);
        buffer.writeBoolean(goods.mayKeep).writeBoolean(goods.update);
        buffer.writeOptional(goods.look, ResourceLocation.STREAM_CODEC);
    }, buffer -> new StallGoods(buffer.readVarInt(), buffer.readVarInt(), TradeReason.STREAM_CODEC.decode(buffer), ROWS.decode(buffer), buffer.readBoolean(), buffer.readBoolean(), buffer.readOptional(ResourceLocation.STREAM_CODEC)));

    @Override
    public Type<StallGoods> type() {
        return TYPE;
    }
}

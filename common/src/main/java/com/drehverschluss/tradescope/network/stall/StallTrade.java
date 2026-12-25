package com.drehverschluss.tradescope.network.stall;

import com.drehverschluss.tradescope.Constants;
import java.util.List;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Inventory;

/**
 * Client to server: the whole table at the stall of another player. A box full of books would not fit into a packet to the server, so nothing in here is an item: the
 * mark of a row stands for exactly the item, the amount and the price the player has seen, and a stall only takes the very same item it asks for.
 */
public record StallTrade(int containerId, int revision, List<Line> lines) implements CustomPacketPayload {
    private static final int MOST_LINES = 64;

    /** @param slots where the items come from, first those for the first thing asked for. Money is not listed. */
    public record Line(long mark, int bundles, List<Use> slots) {
        static final StreamCodec<RegistryFriendlyByteBuf, Line> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_LONG, Line::mark, ByteBufCodecs.VAR_INT, Line::bundles, Use.STREAM_CODEC.apply(ByteBufCodecs.list(Inventory.INVENTORY_SIZE * 2)), Line::slots, Line::new);
    }

    public record Use(int slot, int count) {
        static final StreamCodec<RegistryFriendlyByteBuf, Use> STREAM_CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Use::slot, ByteBufCodecs.VAR_INT, Use::count, Use::new);
    }

    public static final Type<StallTrade> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Constants.MOD_ID, "stall_trade"));
    public static final StreamCodec<RegistryFriendlyByteBuf, StallTrade> STREAM_CODEC = StreamCodec.composite(
        ByteBufCodecs.VAR_INT, StallTrade::containerId, ByteBufCodecs.VAR_INT, StallTrade::revision, Line.STREAM_CODEC.apply(ByteBufCodecs.list(MOST_LINES)), StallTrade::lines, StallTrade::new);

    @Override
    public Type<StallTrade> type() {
        return TYPE;
    }
}

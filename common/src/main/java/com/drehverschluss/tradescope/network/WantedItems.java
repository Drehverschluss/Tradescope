package com.drehverschluss.tradescope.network;

import com.drehverschluss.tradescope.Constants;
import java.util.List;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Inventory;

/**
 * Server to client: which items of the own inventory fit which offers for everything with certain properties. A client cannot know that itself, some of it only the server
 * knows. The slots are always sent before, so it belongs to what the client has in them right now. The server asks again for every trade.
 */
public record WantedItems(int containerId, List<Fitting> items) implements CustomPacketPayload {
    /**
     * @param offers  positions of the offers, at the stall of a player the marks of the rows
     * @param special the player is asked before selling it
     * @param gems    there are gems in it, which go away with it
     * @param box     there is something in it, so nobody can sell it like this
     */
    public record Fitting(int slot, List<Long> offers, boolean special, boolean gems, boolean box) {
        private static final StreamCodec<FriendlyByteBuf, Fitting> STREAM_CODEC = StreamCodec.of((buffer, one) -> {
            buffer.writeVarInt(one.slot).writeCollection(one.offers, FriendlyByteBuf::writeVarLong);
            buffer.writeBoolean(one.special).writeBoolean(one.gems).writeBoolean(one.box);
        }, buffer -> new Fitting(buffer.readVarInt(), buffer.readList(FriendlyByteBuf::readVarLong), buffer.readBoolean(), buffer.readBoolean(), buffer.readBoolean()));
    }

    public static final Type<WantedItems> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Constants.MOD_ID, "wanted_items"));
    public static final StreamCodec<RegistryFriendlyByteBuf, WantedItems> STREAM_CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, WantedItems::containerId,
        Fitting.STREAM_CODEC.<RegistryFriendlyByteBuf>cast().apply(ByteBufCodecs.list(Inventory.INVENTORY_SIZE)), WantedItems::items, WantedItems::new);

    @Override
    public Type<WantedItems> type() {
        return TYPE;
    }
}

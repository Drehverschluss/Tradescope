package com.drehverschluss.tradescope.network;

import com.drehverschluss.tradescope.Constants;
import com.drehverschluss.tradescope.trade.Fraction;
import java.util.List;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;

/**
 * Server to client: what the merchant of the open window pays for the items of the own inventory as found items. Only these, never the whole list of values. The slots
 * are always sent before, so every number belongs to what the client has in the slot right now.
 *
 * @param picture stands for all found items, empty: this merchant does not buy any
 */
public record FoundValues(int containerId, ItemStack picture, List<Worth> items) implements CustomPacketPayload {
    /**
     * One item somebody can sell here.
     *
     * @param thousandths of an emerald for one piece
     * @param special     the player is asked before selling it
     * @param gems        there are gems in it, which go away with it
     */
    public record Worth(int slot, long thousandths, boolean special, boolean gems) {
        private static final StreamCodec<FriendlyByteBuf, Worth> STREAM_CODEC = StreamCodec.of(
            (buffer, worth) -> buffer.writeVarInt(worth.slot).writeVarLong(worth.thousandths).writeBoolean(worth.special).writeBoolean(worth.gems),
            buffer -> new Worth(buffer.readVarInt(), buffer.readVarLong(), buffer.readBoolean(), buffer.readBoolean()));

        public Fraction value() {
            return new Fraction(thousandths, 1000);
        }
    }

    public static final Type<FoundValues> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Constants.MOD_ID, "found_values"));
    public static final StreamCodec<RegistryFriendlyByteBuf, FoundValues> STREAM_CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, FoundValues::containerId,
        ItemStack.OPTIONAL_STREAM_CODEC, FoundValues::picture, Worth.STREAM_CODEC.<RegistryFriendlyByteBuf>cast().apply(ByteBufCodecs.list(Inventory.INVENTORY_SIZE)), FoundValues::items, FoundValues::new);

    @Override
    public Type<FoundValues> type() {
        return TYPE;
    }
}

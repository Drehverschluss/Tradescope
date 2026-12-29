package com.drehverschluss.tradescope.network;

import com.drehverschluss.tradescope.Constants;
import com.drehverschluss.tradescope.limit.Refill;
import com.drehverschluss.tradescope.trade.Fraction;
import io.netty.buffer.ByteBuf;
import java.util.List;
import java.util.Optional;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;

/**
 * Server to client: what the merchant of the open window pays for the items of the own inventory as found items. Only these, never the whole list of values.
 *
 * @param picture stands for all found items, empty: this merchant does not buy any
 * @param wanted  the merchant pays more for one kind today
 */
public record FoundValues(int containerId, ItemStack picture, List<Worth> items, Optional<Wanted> wanted) implements CustomPacketPayload {
    /**
     * One item somebody can sell here.
     *
     * @param slot        of the inventory, the one behind the last is the item at the mouse
     * @param item        what the value belongs to. Not whatever lies in the slot when this arrives: the player may have moved it since then
     * @param thousandths of an emerald for one piece
     * @param special     the player is asked before selling it
     * @param gems        there are gems in it, which go away with it
     * @param more        it is worth more than usual today
     */
    public record Worth(int slot, ItemStack item, long thousandths, boolean special, boolean gems, boolean more) {
        private static final StreamCodec<RegistryFriendlyByteBuf, Worth> STREAM_CODEC = StreamCodec.of(
            (buffer, worth) -> {
                ItemStack.STREAM_CODEC.encode(buffer, worth.item);
                buffer.writeVarInt(worth.slot).writeVarLong(worth.thousandths).writeBoolean(worth.special).writeBoolean(worth.gems).writeBoolean(worth.more);
            },
            buffer -> of(ItemStack.STREAM_CODEC.decode(buffer), buffer.readVarInt(), buffer.readVarLong(), buffer.readBoolean(), buffer.readBoolean(), buffer.readBoolean()));

        private static Worth of(ItemStack item, int slot, long thousandths, boolean special, boolean gems, boolean more) {
            return new Worth(slot, item, thousandths, special, gems, more);
        }

        public Fraction value() {
            return new Fraction(thousandths, 1000);
        }
    }

    /**
     * What the merchant looks for today.
     *
     * @param kind    an item tag
     * @param percent so much more for the rarity
     */
    public record Wanted(ResourceLocation kind, int percent, Refill until) {
        private static final StreamCodec<ByteBuf, Wanted> STREAM_CODEC = StreamCodec.composite(ResourceLocation.STREAM_CODEC, Wanted::kind, ByteBufCodecs.VAR_INT, Wanted::percent, Refill.STREAM_CODEC, Wanted::until, Wanted::new);
    }

    public static final Type<FoundValues> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Constants.MOD_ID, "found_values"));
    public static final StreamCodec<RegistryFriendlyByteBuf, FoundValues> STREAM_CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, FoundValues::containerId,
        ItemStack.OPTIONAL_STREAM_CODEC, FoundValues::picture, Worth.STREAM_CODEC.apply(ByteBufCodecs.list(Inventory.INVENTORY_SIZE + 1)), FoundValues::items, ByteBufCodecs.optional(Wanted.STREAM_CODEC), FoundValues::wanted, FoundValues::new);

    @Override
    public Type<FoundValues> type() {
        return TYPE;
    }
}

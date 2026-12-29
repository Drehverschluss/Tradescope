package com.drehverschluss.tradescope.network.swap;

import com.drehverschluss.tradescope.Constants;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

/**
 * Server to client: one line between the two inventories, or a change that belongs there.
 *
 * @param own  the player who gets this has said or done it
 * @param text what was said, otherwise empty
 * @param item what it is about, otherwise empty
 * @param count how many of it
 * @param money an amount in the smallest coin that was added or removed, then there is no item, or {@link #ALL_MONEY}; otherwise 0
 * @param slot where it is, in the inventory of the one who did not point or of the one who shows it; -1 for none, or if this player must not know it
 */
public record SwapTalk(int swap, Kind kind, boolean own, String text, ItemStack item, int count, int slot, long money) implements CustomPacketPayload {
    /** All of it without an amount: there are other coins now, or none. */
    public static final long ALL_MONEY = Long.MAX_VALUE;

    public enum Kind {
        SAID,
        /** Somebody means an item in the inventory of the other one. */
        POINTED,
        /** Somebody shows an item of the own inventory. It is no offer. */
        SHOWN,
        ADDED, REMOVED, CHANGED, DONE,
        /** The other one has turned the chat off, or what was said is not allowed here. */
        NOT_HEARD,
        TOO_FAST
    }

    public SwapTalk(int swap, Kind kind, boolean own, String text, ItemStack item, int count, int slot) {
        this(swap, kind, own, text, item, count, slot, 0);
    }

    public static final Type<SwapTalk> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Constants.MOD_ID, "swap_talk"));
    public static final StreamCodec<RegistryFriendlyByteBuf, SwapTalk> STREAM_CODEC = StreamCodec.ofMember(SwapTalk::write, SwapTalk::read);

    private static SwapTalk read(RegistryFriendlyByteBuf buffer) {
        return new SwapTalk(buffer.readVarInt(), buffer.readEnum(Kind.class), buffer.readBoolean(), ByteBufCodecs.STRING_UTF8.decode(buffer), ItemStack.OPTIONAL_STREAM_CODEC.decode(buffer), buffer.readVarInt(), buffer.readVarInt(), buffer.readVarLong());
    }

    private void write(RegistryFriendlyByteBuf buffer) {
        buffer.writeVarInt(swap).writeEnum(kind).writeBoolean(own);
        ByteBufCodecs.STRING_UTF8.encode(buffer, text);
        ItemStack.OPTIONAL_STREAM_CODEC.encode(buffer, item);
        buffer.writeVarInt(count).writeVarInt(slot).writeVarLong(money);
    }

    @Override
    public Type<SwapTalk> type() {
        return TYPE;
    }

    /** Without the text: the game logs packets that fail, and what players say here must never get into a log. */
    @Override
    public String toString() {
        return "SwapTalk[swap=" + swap + ", kind=" + kind + "]";
    }
}

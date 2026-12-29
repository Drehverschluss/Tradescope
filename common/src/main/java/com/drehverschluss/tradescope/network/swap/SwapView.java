package com.drehverschluss.tradescope.network.swap;

import com.drehverschluss.tradescope.Constants;
import com.drehverschluss.tradescope.swap.SwapTrouble;
import com.drehverschluss.tradescope.trade.SlotUse;
import java.util.List;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * Server to client: both offers and who has agreed. What stands here is what counts.
 *
 * @param number     the last {@link SwapOffer#number} of this client the server knows
 * @param state      changes with every change of one of the offers; a confirmation names it
 * @param own        what this player gives
 * @param theirs     what the other one gives; only what it is and how much, with -1 for the slots, as long as the inventories are not shown
 * @param quiet      ticks until a confirmation is possible
 * @param running    is this time passing? It stands still while something is in the way
 * @param trouble    what is in the way on the side of this player
 * @param theirTrouble the same for the other one
 * @param restless   the own places with something that is changing by itself, one bit for each
 * @param theirRestless the same for the other one
 * @param locked     the own places with a box that is not empty, one bit for each
 * @param theirLocked the same for the other one
 * @param agreed     has this player ticked that both see the inventory of the other one?
 * @param theyAgreed the same for the other one
 * @param money      what this player offers in money, in the smallest coin
 * @param theirMoney the same for the other one. How much each of them has never leaves the server, except to the player it belongs to
 */
public record SwapView(int swap, int number, int state, List<SlotUse> own, List<SlotUse> theirs, boolean ready, boolean theyReady, int quiet, boolean running,
                       SwapTrouble trouble, SwapTrouble theirTrouble, int restless, int theirRestless, int locked, int theirLocked, boolean agreed, boolean theyAgreed, long money, long theirMoney) implements CustomPacketPayload {
    public static final Type<SwapView> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Constants.MOD_ID, "swap_view"));
    public static final StreamCodec<RegistryFriendlyByteBuf, SwapView> STREAM_CODEC = StreamCodec.ofMember(SwapView::write, SwapView::read);
    private static final StreamCodec<RegistryFriendlyByteBuf, List<SlotUse>> OFFER = SlotUse.STREAM_CODEC.apply(ByteBufCodecs.list());

    private static SwapView read(RegistryFriendlyByteBuf buffer) {
        return new SwapView(buffer.readVarInt(), buffer.readVarInt(), buffer.readVarInt(), OFFER.decode(buffer), OFFER.decode(buffer), buffer.readBoolean(), buffer.readBoolean(), buffer.readVarInt(),
            buffer.readBoolean(), SwapTrouble.STREAM_CODEC.decode(buffer), SwapTrouble.STREAM_CODEC.decode(buffer), buffer.readVarInt(), buffer.readVarInt(), buffer.readVarInt(), buffer.readVarInt(), buffer.readBoolean(), buffer.readBoolean(), buffer.readVarLong(), buffer.readVarLong());
    }

    private void write(RegistryFriendlyByteBuf buffer) {
        buffer.writeVarInt(swap).writeVarInt(number).writeVarInt(state);
        OFFER.encode(buffer, own);
        OFFER.encode(buffer, theirs);
        buffer.writeBoolean(ready).writeBoolean(theyReady);
        buffer.writeVarInt(quiet);
        buffer.writeBoolean(running);
        SwapTrouble.STREAM_CODEC.encode(buffer, trouble);
        SwapTrouble.STREAM_CODEC.encode(buffer, theirTrouble);
        buffer.writeVarInt(restless).writeVarInt(theirRestless).writeVarInt(locked).writeVarInt(theirLocked);
        buffer.writeBoolean(agreed).writeBoolean(theyAgreed);
        buffer.writeVarLong(money).writeVarLong(theirMoney);
    }

    /** Only if both want it, each of them sees the inventory of the other one. */
    public boolean shown() {
        return agreed && theyAgreed;
    }

    public boolean isEmpty() {
        return own.isEmpty() && theirs.isEmpty() && money == 0 && theirMoney == 0;
    }

    @Override
    public Type<SwapView> type() {
        return TYPE;
    }
}

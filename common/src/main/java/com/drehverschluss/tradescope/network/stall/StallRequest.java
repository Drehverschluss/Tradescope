package com.drehverschluss.tradescope.network.stall;

import com.drehverschluss.tradescope.Constants;
import com.drehverschluss.tradescope.network.PurseRequest.Chosen;
import com.drehverschluss.tradescope.network.swap.OfferedItem;
import java.util.List;
import java.util.Optional;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.ByIdMap;
import net.minecraft.world.entity.player.Inventory;

/**
 * Client to server: whoever looks after the stall wants something done right now.
 *
 * @param number counts the requests of this window, the answer names it
 * @param row    id of the row it is about, 0 for none
 * @param from   items out of a slot of the inventory, or those at the mouse ({@link #MOUSE}). What is really there only the server knows, this is what the player has seen
 * @param coins  an amount of money, named by the coins; empty: none, or as much as possible
 */
public record StallRequest(int containerId, int number, Action action, int row, Optional<OfferedItem> from, List<Chosen> coins) implements CustomPacketPayload {
    public enum Action {
        /** From the trade window: the owner, or an operator in creative mode, wants to look after the stall. */
        KEEP,
        SELL_MYSELF, LIGHT_AUTO, LIGHT_ON, LIGHT_OFF,
        /** Who may click the levers and cranks. */
        USE_EVERYBODY, USE_OWNER, TURN, TAKE_DOWN,
        /** Real items out of a slot or from the mouse: into a new row, or into a row that is empty. */
        PUT,
        /** More of the same: out of one slot or from the mouse, or out of the whole inventory without the hotbar. */
        FILL,
        /** Everything in a row into the inventory. */
        TAKE_OUT, REMOVE,
        /** The earnings into the inventory: all of them, or only the item in {@code from}. */
        COLLECT,
        /** A villager beside the stall comes behind the counter. {@code row} is its number in the world. */
        TAKE_IN,
        /** The villager behind the counter goes out again. */
        DISMISS,
        /** Back to the trade window. */
        TRADE,
        /** For operators in creative mode: a merchant out of nothing, another one, the form before or after this one, the level ({@code row}). */
        HIRE, ANOTHER, FORM_BEFORE, FORM_AFTER, TIER,
        /** Earnings of a mod that is not there: the owner does not want to wait for it any longer. */
        THROW_AWAY,
        /** Money for a row that buys something, into the stall and back into the purse. */
        PAY_IN, PAY_OUT,
        /** Shift and a click on a stack in the inventory: more for a row that sells it or, in the row in the middle ({@code row}), what it pays with. Otherwise new goods. */
        SEND,
        /** To the mouse like out of a chest, a stack or half of it: the goods of a row, or with row 0 the item of the earnings in {@code from}. */
        TAKE_UP, TAKE_HALF
    }

    /** Stands for the item at the mouse, in the place of a slot of the inventory. */
    public static final int MOUSE = Inventory.INVENTORY_SIZE;

    /** Without money. */
    public StallRequest(int containerId, int number, Action action, int row, Optional<OfferedItem> from) {
        this(containerId, number, action, row, from, List.of());
    }

    public static final Type<StallRequest> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Constants.MOD_ID, "stall_request"));
    public static final StreamCodec<RegistryFriendlyByteBuf, StallRequest> STREAM_CODEC = StreamCodec.composite(
        ByteBufCodecs.VAR_INT, StallRequest::containerId, ByteBufCodecs.VAR_INT, StallRequest::number,
        ByteBufCodecs.idMapper(ByIdMap.continuous(Action::ordinal, Action.values(), ByIdMap.OutOfBoundsStrategy.CLAMP), Action::ordinal), StallRequest::action,
        ByteBufCodecs.VAR_INT, StallRequest::row, ByteBufCodecs.optional(OfferedItem.STREAM_CODEC), StallRequest::from, Chosen.AMOUNT, StallRequest::coins, StallRequest::new);

    @Override
    public Type<StallRequest> type() {
        return TYPE;
    }
}

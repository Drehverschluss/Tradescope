package com.drehverschluss.tradescope.trade;

import io.netty.buffer.ByteBuf;
import java.util.Locale;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.util.ByIdMap;

/** Why something was refused, or {@link #OK}. Every refusal has its own text that says what is wrong and what helps. */
public enum TradeReason {
    OK,
    // the merchant
    MENU_CLOSED,
    PLAYER_UNABLE,
    TRADER_GONE,
    TOO_FAR,
    OUTDATED,
    // the table
    NOTHING_ON_TABLE,
    INVALID_REQUEST,
    OFFERS_CHANGED,
    BAD_AMOUNT,
    WHOLE_BUNDLES,
    AMOUNT_TOO_LARGE,
    LOCKED,
    SOLD_OUT,
    NOT_ENOUGH_STOCK,
    ITEMS_MISSING,
    ITEMS_MOVED,
    /** Whatever hangs at the mouse is in no slot, so nobody could say whether there is room for it afterwards. */
    ITEM_AT_MOUSE,
    WRONG_ITEM,
    SPECIAL_ITEM,
    /** It came out of mystery goods, or it is still closed. */
    LUCKY_ITEM,
    /** This merchant does not buy it as a found item. */
    FOUND_NOT_BOUGHT,
    /** Only found items on the table, and together they do not even bring the smallest coin. */
    FOUND_TOO_LITTLE,
    /** The same with coins and for all goods: not even the smallest coin. */
    TOO_LITTLE,
    ONLY_IN_HOTBAR,
    CLICK_IN_HOTBAR,
    NOT_ENOUGH_MONEY,
    INVENTORY_FULL,
    /** The money would have no room in the purse. */
    PURSE_FULL,
    // the money of the merchant
    FUNDS_EMPTY,
    /** Something can be taken back, and the player still gets the same money. */
    FUNDS_TOO_MUCH,
    /** The player has agreed to another amount than there is now, or to none. */
    FUNDS_CHANGED,
    // the stall of a player
    STALL_FULL,
    STALL_FAILED,
    /** The customer pays with a box that is not empty. */
    BOX_LOCKED,
    /** The stall has a box that is not empty any more. */
    STALL_BOX_LOCKED,
    /** The stall asks for something that is not possible at the moment. Its owner knows more. */
    STALL_HALTED,
    // rolling new offers: the button is only there if it works, so all of them share one text
    REROLL_DISABLED,
    REROLL_EXCLUDED,
    REROLL_NOT_VILLAGER,
    REROLL_NO_PROFESSION,
    REROLL_HAS_EXPERIENCE,
    REROLL_OFFER_USED;

    public static final StreamCodec<ByteBuf, TradeReason> STREAM_CODEC =
        ByteBufCodecs.idMapper(ByIdMap.continuous(TradeReason::ordinal, values(), ByIdMap.OutOfBoundsStrategy.ZERO), TradeReason::ordinal);

    public boolean ok() {
        return this == OK;
    }

    /** Players read "shop" for what is called stall in the code. */
    public String translationKey() {
        return "tradescope.reason." + (name().startsWith("REROLL_") ? "reroll" : name().toLowerCase(Locale.ROOT).replace("stall", "shop"));
    }

    public Component message() {
        return Component.translatable(translationKey());
    }

    /** At the stall of a player some things have another cause, and another way out. */
    public Component stallMessage() {
        return switch (this) {
            case MENU_CLOSED, TRADER_GONE, TOO_FAR, SOLD_OUT, NOT_ENOUGH_STOCK, LOCKED -> Component.translatable(translationKey() + ".shop");
            default -> message();
        };
    }
}

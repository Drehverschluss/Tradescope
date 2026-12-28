package com.drehverschluss.tradescope.coin;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;

/**
 * The money of a player: one number in the smallest unit of the currency. It stands in the file of the player beside the inventory, so both always go back together after a crash. It
 * stays when the coins are turned off for a while.
 */
public final class Purse {
    public static final String KEY = "tradescope_purse";

    /** Implemented by every player on the server. */
    public interface Holder {
        Purse tradescope$purse();
    }

    private long money;

    static Purse of(ServerPlayer player) {
        return ((Holder) player).tradescope$purse();
    }

    long money() {
        return money;
    }

    void set(long money) {
        if (money < 0) throw new IllegalArgumentException("a purse is never below 0: " + money);
        this.money = money;
    }

    /** After dying the player is another object. */
    public void take(Purse old) {
        money = old.money;
    }

    /** Nothing at all for somebody without money. */
    public void write(CompoundTag player) {
        if (money > 0) player.putLong(KEY, money);
    }

    public void load(CompoundTag player) {
        money = Math.max(0, player.getLong(KEY));
    }
}

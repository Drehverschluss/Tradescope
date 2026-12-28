package com.drehverschluss.tradescope.mystery;

import java.util.Map;
import java.util.TreeMap;
import net.minecraft.nbt.CompoundTag;

/**
 * How many items of each kind of mystery goods a player has opened. It stands in the file of the player beside the inventory, so both always go back together, see {@link MysteryDice#of}.
 */
public final class Opened {
    public static final String KEY = "tradescope_mystery";

    /** Implemented by every player on the server. */
    public interface Holder {
        Opened tradescope$opened();
    }

    private final Map<String, Integer> counts = new TreeMap<>();

    public static Opened of(net.minecraft.server.level.ServerPlayer player) {
        return ((Holder) player).tradescope$opened();
    }

    public int count(String goods) {
        return counts.getOrDefault(goods, 0);
    }

    void add(String goods) {
        counts.merge(goods, 1, Integer::sum);
    }

    /** After dying the player is another object. */
    public void take(Opened old) {
        counts.clear();
        counts.putAll(old.counts);
    }

    /** Nothing at all for somebody who has never opened anything. */
    public void write(CompoundTag player) {
        if (counts.isEmpty()) return;
        CompoundTag tag = new CompoundTag();
        counts.forEach(tag::putInt);
        player.put(KEY, tag);
    }

    public void load(CompoundTag player) {
        counts.clear();
        CompoundTag tag = player.getCompound(KEY);
        for (String goods : tag.getAllKeys()) counts.put(goods, tag.getInt(goods));
    }
}

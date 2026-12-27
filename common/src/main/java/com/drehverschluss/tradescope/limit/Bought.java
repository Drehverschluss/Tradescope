package com.drehverschluss.tradescope.limit;

import java.util.Collections;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;

/**
 * What a player has traded today, in pieces, for each village and profession, and with single merchants that leave again. It is saved with the player, in the same file as the items: so
 * both always belong together, also after a crash.
 */
public final class Bought {
    public static final String KEY = "tradescope_bought";
    /** Merchants that leave again. Nobody knows when they are gone for good, so the oldest are forgotten. */
    private static final int MOST_VISITORS = 50;

    /** Implemented by every player on the server. */
    public interface Holder {
        Bought tradescope$bought();
    }

    private int day, resets;
    private final Map<String, Map<String, Long>> today = new LinkedHashMap<>(), visitors = new LinkedHashMap<>(16, 0.75F, true);

    /** Forgets what is over. */
    void update(MinecraftServer server, UUID player) {
        TradeDay now = TradeDay.of(server);
        if (resets != now.resets(player)) {
            resets = now.resets(player);
            visitors.clear();
            today.clear();
        }
        if (Villages.isToday(day, now.number())) return;
        day = now.number();
        today.clear();
    }

    private Map<String, Map<String, Long>> places(boolean visitor) {
        return visitor ? visitors : today;
    }

    long count(boolean visitor, String place, String goods) {
        return places(visitor).getOrDefault(place, Map.of()).getOrDefault(goods, 0L);
    }

    void add(boolean visitor, String place, String goods, long pieces) {
        places(visitor).computeIfAbsent(place, name -> new LinkedHashMap<>()).merge(goods, pieces, Math::addExact);
        for (Iterator<String> oldest = visitors.keySet().iterator(); visitors.size() > MOST_VISITORS; ) {
            oldest.next();
            oldest.remove();
        }
    }

    /** By village and profession, or by merchant. */
    public Map<String, Map<String, Long>> all(boolean visitors) {
        return Collections.unmodifiableMap(places(visitors));
    }

    /** After dying the player is another object. */
    public void take(Bought old) {
        load(old.save());
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        if (today.isEmpty() && visitors.isEmpty()) return tag;
        tag.putInt("day", day);
        tag.putInt("resets", resets);
        if (!today.isEmpty()) tag.put("today", save(today));
        ListTag list = new ListTag(); // the order says which one is the oldest
        visitors.forEach((who, goods) -> {
            CompoundTag one = new CompoundTag();
            one.putString("who", who);
            one.put("goods", goods(goods));
            list.add(one);
        });
        if (!list.isEmpty()) tag.put("visitors", list);
        return tag;
    }

    /** For the file: without anything from yesterday, and nothing at all without limits. */
    public void write(CompoundTag player) {
        int now = TradeDay.current();
        if (now == 0) return;
        if (!Villages.isToday(day, now)) today.clear();
        CompoundTag tag = save();
        if (!tag.isEmpty()) player.put(KEY, tag);
    }

    public void load(CompoundTag tag) {
        day = tag.getInt("day");
        resets = tag.getInt("resets");
        today.clear();
        visitors.clear();
        CompoundTag places = tag.getCompound("today");
        for (String place : places.getAllKeys()) today.put(place, goods(places.getCompound(place)));
        for (Tag one : tag.getList("visitors", Tag.TAG_COMPOUND)) visitors.put(((CompoundTag) one).getString("who"), goods(((CompoundTag) one).getCompound("goods")));
    }

    private static CompoundTag save(Map<String, Map<String, Long>> places) {
        CompoundTag tag = new CompoundTag();
        places.forEach((place, goods) -> tag.put(place, goods(goods)));
        return tag;
    }

    private static CompoundTag goods(Map<String, Long> goods) {
        CompoundTag tag = new CompoundTag();
        goods.forEach(tag::putLong);
        return tag;
    }

    private static Map<String, Long> goods(CompoundTag tag) {
        Map<String, Long> goods = new LinkedHashMap<>();
        for (String name : tag.getAllKeys()) goods.put(name, tag.getLong(name));
        return goods;
    }
}

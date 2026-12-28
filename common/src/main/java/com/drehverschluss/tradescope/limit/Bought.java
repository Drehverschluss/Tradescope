package com.drehverschluss.tradescope.limit;

import com.drehverschluss.tradescope.trade.Fraction;
import com.drehverschluss.tradescope.sale.RegularDays;
import java.util.Collections;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import javax.annotation.Nullable;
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
    private static final String VISITOR = "visitor\n", RESTS = "rests";
    private static final long FINEST = 1_000_000_000;
    /** Merchants that leave again. Nobody knows when they are gone for good, so the oldest are forgotten. */
    private static final int MOST_VISITORS = 50;
    /** Professions in villages where a player is a regular customer. Those the player has not been at for the longest time are forgotten. */
    private static final int MOST_REGULAR = 100;

    /** Implemented by every player on the server. */
    public interface Holder {
        Bought tradescope$bought();
    }

    private int day, resets;
    private final Map<String, Map<String, Long>> today = new LinkedHashMap<>(), visitors = new LinkedHashMap<>(16, 0.75F, true);
    /** Parts of a piece on top of that, by place and goods. Only with coins, where a single piece can be more or less than one of a normal bundle. */
    private final Map<String, Fraction> rests = new LinkedHashMap<>();
    /** By village and profession, whoever was visited last stands at the end. */
    private final Map<String, RegularDays> regular = new LinkedHashMap<>();

    /** Forgets what is over. */
    void update(MinecraftServer server, UUID player) {
        TradeDay now = TradeDay.of(server);
        if (resets != now.resets(player)) {
            resets = now.resets(player);
            visitors.clear();
            today.clear();
            rests.clear();
        }
        if (Villages.isToday(day, now.number())) return;
        day = now.number();
        today.clear();
        rests.keySet().removeIf(key -> !key.startsWith(VISITOR));
    }

    private Map<String, Map<String, Long>> places(boolean visitor) {
        return visitor ? visitors : today;
    }

    long count(boolean visitor, String place, String goods) {
        return places(visitor).getOrDefault(place, Map.of()).getOrDefault(goods, 0L);
    }

    /** A place never has a line break in its name. */
    private static String rest(boolean visitor, String place, String goods) {
        return (visitor ? VISITOR : "") + place + "\n" + goods;
    }

    /** The same exactly. */
    Fraction exact(boolean visitor, String place, String goods) {
        Fraction rest = rests.isEmpty() ? null : rests.get(rest(visitor, place, goods)), whole = Fraction.of(count(visitor, place, goods));
        return rest == null ? whole : whole.plus(rest);
    }

    /** @param pieces also parts of one, the whole ones and the rest are counted on their own */
    void add(boolean visitor, String place, String goods, Fraction pieces) {
        String key = rest(visitor, place, goods);
        Fraction all = pieces.plus(rests.getOrDefault(key, Fraction.ZERO));
        if (all.denominator() > FINEST) all = new Fraction(all.times(FINEST).ceil(), FINEST); // never more for the player
        add(visitor, place, goods, all.floor());
        Fraction rest = all.minus(Fraction.of(all.floor()));
        if (rest.signum() == 0) rests.remove(key);
        else rests.put(key, rest);
    }

    void add(boolean visitor, String place, String goods, long pieces) {
        places(visitor).computeIfAbsent(place, name -> new LinkedHashMap<>()).merge(goods, pieces, Math::addExact);
        for (Iterator<String> oldest = visitors.keySet().iterator(); visitors.size() > MOST_VISITORS; ) {
            oldest.next();
            oldest.remove();
        }
    }

    /** Null if the player has not traded there, or not since the last own sale. */
    @Nullable
    public RegularDays regular(String place, int day) {
        RegularDays days = regular.get(place);
        if (days == null || !days.isOver(day)) return days;
        regular.remove(place);
        return null;
    }

    /** The same for somebody who trades there right now. */
    public RegularDays regularFrom(String place, int day) {
        RegularDays days = regular(place, day);
        regular.remove(place);
        regular.put(place, days == null ? days = new RegularDays() : days);
        for (Iterator<String> oldest = regular.keySet().iterator(); regular.size() > MOST_REGULAR; ) {
            oldest.next();
            oldest.remove();
        }
        return days;
    }

    public void forgetRegular(String place) {
        regular.remove(place);
    }

    /** Where the player is a regular customer, by village and profession. */
    public Map<String, RegularDays> regulars() {
        return Collections.unmodifiableMap(regular);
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
        if (today.isEmpty() && visitors.isEmpty() && regular.isEmpty()) return tag;
        tag.putInt("day", day);
        tag.putInt("resets", resets);
        if (!today.isEmpty()) tag.put("today", save(today));
        if (!rests.isEmpty()) {
            CompoundTag parts = new CompoundTag();
            rests.forEach((key, rest) -> parts.putLongArray(key, new long[] {rest.numerator(), rest.denominator()}));
            tag.put(RESTS, parts);
        }
        ListTag list = new ListTag(); // the order says which one is the oldest
        visitors.forEach((who, goods) -> {
            CompoundTag one = new CompoundTag();
            one.putString("who", who);
            one.put("goods", goods(goods));
            list.add(one);
        });
        if (!list.isEmpty()) tag.put("visitors", list);
        ListTag places = new ListTag(); // here as well
        regular.forEach((place, days) -> {
            CompoundTag one = days.save();
            one.putString("place", place);
            places.add(one);
        });
        if (!places.isEmpty()) tag.put("regular", places);
        return tag;
    }

    /** For the file: without anything from yesterday, and nothing at all without limits. */
    public void write(CompoundTag player) {
        int now = TradeDay.current();
        if (now == 0) return;
        if (!Villages.isToday(day, now)) {
            today.clear();
            rests.keySet().removeIf(key -> !key.startsWith(VISITOR));
        }
        regular.values().removeIf(days -> days.isOver(now));
        CompoundTag tag = save();
        if (!tag.isEmpty()) player.put(KEY, tag);
    }

    public void load(CompoundTag tag) {
        day = tag.getInt("day");
        resets = tag.getInt("resets");
        today.clear();
        visitors.clear();
        regular.clear();
        rests.clear();
        CompoundTag parts = tag.getCompound(RESTS);
        for (String key : parts.getAllKeys()) {
            long[] rest = parts.getLongArray(key);
            if (rest.length == 2 && rest[0] > 0 && rest[1] > rest[0]) rests.put(key, new Fraction(rest[0], rest[1]));
        }
        for (Tag one : tag.getList("regular", Tag.TAG_COMPOUND)) regular.put(((CompoundTag) one).getString("place"), RegularDays.load((CompoundTag) one));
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

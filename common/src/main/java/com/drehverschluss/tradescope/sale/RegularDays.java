package com.drehverschluss.tradescope.sale;

import com.drehverschluss.tradescope.limit.Villages;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.nbt.CompoundTag;

/**
 * On how many days a player has traded with one profession in one village since the last own sale there, and what they have bought. It stands beside the limits in the file of the
 * player, so it always fits the items, also after a crash.
 */
public final class RegularDays {
    /** Different goods that are remembered for each place. */
    private static final int MOST_GOODS = 40;

    /** @param times trades, @param last the higher, the later */
    record Purchase(int times, int last) {}

    private int days, counted, from, sequence;
    private final Map<String, Purchase> goods = new LinkedHashMap<>();

    public int days() {
        return days;
    }

    /** The last day that has counted. */
    int counted() {
        return counted;
    }

    /** The day of the own sale, 0 if it has not begun. */
    int from() {
        return from;
    }

    /** The own sale was on another day. */
    public boolean isOver(int today) {
        return from != 0 && !Villages.isToday(from, today);
    }

    void begin(int day) {
        from = day;
    }

    void count(int day) {
        days++;
        counted = day;
    }

    /** For operators. */
    void set(int days, int day) {
        this.days = days;
        counted = day;
        from = 0;
    }

    Purchase bought(String key) {
        return goods.getOrDefault(key, new Purchase(0, 0));
    }

    void buy(String key, int times) {
        goods.put(key, new Purchase((int) Math.min(Integer.MAX_VALUE, (long) bought(key).times + times), ++sequence));
        if (goods.size() <= MOST_GOODS) return;
        // Whatever was bought least, and of those the oldest. Not the one that came just now, or nothing new could ever get in.
        String least = null;
        for (Iterator<Map.Entry<String, Purchase>> all = goods.entrySet().iterator(); all.hasNext(); ) {
            Map.Entry<String, Purchase> one = all.next();
            Purchase worst = least == null ? null : goods.get(least), now = one.getValue();
            if (!one.getKey().equals(key) && (worst == null || now.times < worst.times || now.times == worst.times && now.last < worst.last)) least = one.getKey();
        }
        goods.remove(least);
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag(), all = new CompoundTag();
        tag.putInt("days", days);
        tag.putInt("counted", counted);
        if (from != 0) tag.putInt("from", from);
        goods.forEach((key, purchase) -> all.putIntArray(key, new int[] {purchase.times, purchase.last}));
        if (!all.isEmpty()) tag.put("goods", all);
        return tag;
    }

    public static RegularDays load(CompoundTag tag) {
        RegularDays read = new RegularDays();
        read.days = tag.getInt("days");
        read.counted = tag.getInt("counted");
        read.from = tag.getInt("from");
        CompoundTag all = tag.getCompound("goods");
        for (String key : all.getAllKeys()) {
            int[] purchase = all.getIntArray(key);
            if (purchase.length != 2) continue;
            read.goods.put(key, new Purchase(purchase[0], purchase[1]));
            read.sequence = Math.max(read.sequence, purchase[1]);
        }
        return read;
    }
}

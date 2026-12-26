package com.drehverschluss.tradescope.stall;

import com.drehverschluss.tradescope.Constants;
import com.drehverschluss.tradescope.inventory.InventoryDraft;
import com.drehverschluss.tradescope.trade.Currency;
import com.drehverschluss.tradescope.trade.ExactOffer;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import javax.annotation.Nullable;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.RegistryOps;
import net.minecraft.world.item.ItemStack;

/**
 * What lies in a stall: the goods, what was paid in for buying, and the earnings. Server only. All of it is real, prices and wanted items are only patterns, and
 * nothing in here ever makes an item out of a pattern. No container and no capability: no hopper and no pipe finds anything.
 */
public final class StallShop {
    /** Places for the earnings, a stack each. */
    public static final int EARNINGS = 27;
    /** Different things a price can have. */
    public static final int PRICES = 2;

    /**
     * One place of the stall. Never changed, only replaced; nobody changes the stacks in it either.
     *
     * @param id     stays the same as long as the row exists
     * @param mark   a new number whenever the item, the amount or the price change. Who names it has seen exactly these three.
     * @param buys   the stall wants the item and pays for it, otherwise it sells the item
     * @param item   a pattern of one piece
     * @param amount pieces for each trade
     * @param price  patterns, up to two different things; empty: not for sale yet
     * @param held   real items: the goods (at most one stack), or what was paid in for buying (at most one stack of each thing). One thing can be in several
     *               parts if other mods have written something into it, see {@link ExactOffer#fits}.
     */
    public record Row(int id, long mark, boolean buys, ItemStack item, int amount, List<ItemStack> price, List<ItemStack> held) {
        public int count() {
            return held.stream().mapToInt(ItemStack::getCount).sum();
        }

        /** How much of this thing is really there. */
        public int count(ItemStack like) {
            return held.stream().filter(stack -> ExactOffer.fits(stack, like)).mapToInt(ItemStack::getCount).sum();
        }

        /** How often somebody can trade with what is there. */
        public int uses() {
            if (price.isEmpty()) return 0;
            // Both parts of the price were different things once, until the config said that their data does not count.
            if (buys && price.size() == PRICES && ExactOffer.fits(price.get(0), price.get(1))) return count(price.getFirst()) / (price.get(0).getCount() + price.get(1).getCount());
            return buys ? price.stream().mapToInt(pay -> count(pay) / pay.getCount()).min().orElse(0) : count(item) / amount;
        }

        Row holding(List<ItemStack> now) {
            return new Row(id, mark, buys, item, amount, price, now.stream().filter(stack -> !stack.isEmpty()).toList());
        }

        public ExactOffer offer(int uses) {
            ItemStack bundle = item.copyWithCount(amount);
            return buys ? ExactOffer.wants(mark, bundle, price, uses) : ExactOffer.sells(mark, bundle, price, uses);
        }
    }

    /**
     * A row and how many times somebody trades there.
     *
     * @param handed the real items of the customer without money. Null: only a question whether there is room.
     */
    public record Sale(Row row, int bundles, @Nullable List<ItemStack> handed) {}

    private final Runnable changed;
    private List<Row> rows = List.of();
    private List<ItemStack> earnings = List.of();
    private int lastId;
    private long lastMark;

    /** @param changed after every change */
    StallShop(Runnable changed) {
        this.changed = changed;
    }

    public List<Row> rows() {
        return rows;
    }

    /** Real items, never more than fit into {@link #EARNINGS} places. */
    public List<ItemStack> earnings() {
        return earnings;
    }

    @Nullable
    public Row row(int id) {
        return rows.stream().filter(row -> row.id == id).findFirst().orElse(null);
    }

    /** Nothing in here that would be lost. A row without goods is only a note. */
    public boolean isEmpty() {
        return earnings.isEmpty() && rows.stream().allMatch(row -> row.held.isEmpty());
    }

    // ---------------------------------------------------------------- changes by the owner

    private void set(List<Row> now) {
        rows = List.copyOf(now);
        changed.run();
    }

    /** A new row at the end. */
    Row add(boolean buys, ItemStack item, int amount, List<ItemStack> price, List<ItemStack> held) {
        Row row = new Row(++lastId, ++lastMark, buys, item.copyWithCount(1), amount, copy(price), copy(held));
        List<Row> now = new ArrayList<>(rows);
        now.add(row);
        set(now);
        return row;
    }

    private void replace(Row row) {
        set(rows.stream().map(old -> old.id == row.id ? row : old).toList());
    }

    /** Other goods, another amount or another price: whoever has seen the old ones cannot trade with them any more. */
    void change(Row row, ItemStack item, int amount, List<ItemStack> price) {
        if (ItemStack.isSameItemSameComponents(row.item, item) && row.amount == amount && ItemStack.listMatches(row.price, price)) return;
        replace(new Row(row.id, ++lastMark, row.buys, item.copyWithCount(1), amount, copy(price), row.held));
    }

    void hold(Row row, List<ItemStack> held) {
        replace(row.holding(copy(held)));
    }

    /** Only a row with nothing in it. */
    boolean remove(Row row) {
        if (!row.held.isEmpty()) return false;
        set(rows.stream().filter(old -> old.id != row.id).toList());
        return true;
    }

    void setEarnings(List<ItemStack> now) {
        earnings = now.stream().filter(stack -> !stack.isEmpty()).map(ItemStack::copy).toList();
        changed.run();
    }

    private static List<ItemStack> copy(List<ItemStack> stacks) {
        return stacks.stream().map(ItemStack::copy).toList();
    }

    // ---------------------------------------------------------------- trading

    /** What the stall would have after some sales. */
    record After(List<Row> rows, List<ItemStack> earnings) {}

    /** Calculates without changing anything. Null if the earnings have no room. Every row at most once, and never more bundles than {@link Row#uses}. */
    @Nullable
    After after(List<Sale> sales) {
        List<Row> now = new ArrayList<>(rows);
        List<ItemStack> places = new ArrayList<>(earnings);
        while (places.size() < EARNINGS) places.add(ItemStack.EMPTY);
        InventoryDraft income = new InventoryDraft(places);
        for (Sale sale : sales) {
            Row row = sale.row;
            if (sale.bundles < 1 || sale.bundles > row.uses() || !now.contains(row)) throw new IllegalStateException("not in the stall: " + sale);
            List<ItemStack> held = new ArrayList<>(copy(row.held));
            if (row.buys) {
                for (ItemStack pay : row.price) take(held, pay, pay.getCount() * sale.bundles);
                if (sale.handed == null && !income.insert(row.item, (long) row.amount * sale.bundles)) return null;
            } else {
                take(held, row.item, row.amount * sale.bundles);
                for (ItemStack pay : row.price) {
                    boolean fits = Currency.STALL.isMoney(pay) ? Currency.STALL.give(income, Currency.STALL.worth(pay).times(sale.bundles), Map.of())
                        : sale.handed != null || income.insert(pay, (long) pay.getCount() * sale.bundles);
                    if (!fits) return null;
                }
            }
            if (sale.handed != null) for (ItemStack real : sale.handed) if (!income.insert(real, real.getCount())) return null;
            now.set(now.indexOf(row), row.holding(held));
        }
        return new After(now, income.contents());
    }

    /** What really leaves the stall, without money: always the items that lie there, never copies of a pattern. The same ones that {@link #after} takes out. */
    static List<ItemStack> goods(Row row, int bundles) {
        List<ItemStack> held = copy(row.held), goods = new ArrayList<>();
        if (!row.buys) return take(held, row.item, row.amount * bundles);
        for (ItemStack pay : row.price) {
            List<ItemStack> taken = take(held, pay, pay.getCount() * bundles);
            if (!Currency.STALL.isMoney(pay)) goods.addAll(taken);
        }
        return goods;
    }

    private static List<ItemStack> take(List<ItemStack> held, ItemStack like, int count) {
        List<ItemStack> all = new ArrayList<>();
        for (ItemStack stack : held) {
            int taken = Math.min(count, stack.getCount());
            if (taken == 0 || !ExactOffer.fits(stack, like)) continue;
            all.add(stack.split(taken));
            count -= taken;
        }
        if (count > 0) throw new IllegalStateException("not enough in the stall: " + like);
        return all;
    }

    void settle(After after) {
        rows = List.copyOf(after.rows);
        setEarnings(after.earnings);
    }

    // ---------------------------------------------------------------- leaving the world

    /** Everything moves over here, the other one has nothing any more. */
    void adopt(StallShop other) {
        rows = other.rows;
        earnings = other.earnings;
        lastId = other.lastId;
        lastMark = other.lastMark;
        other.rows = List.of();
        other.earnings = List.of();
        changed.run();
    }

    /** Everything that is real, each item exactly once. For reading only. */
    List<ItemStack> all() {
        List<ItemStack> all = new ArrayList<>(copy(earnings));
        for (Row row : rows) all.addAll(copy(row.held));
        return all;
    }

    /** The same, and afterwards nothing is in here any more. */
    List<ItemStack> takeAll() {
        List<ItemStack> all = all();
        rows = List.of();
        earnings = List.of();
        changed.run();
        return all;
    }

    // ---------------------------------------------------------------- saving

    CompoundTag save(HolderLookup.Provider registries) {
        RegistryOps<Tag> ops = registries.createSerializationContext(NbtOps.INSTANCE);
        CompoundTag tag = new CompoundTag();
        ListTag list = new ListTag();
        for (Row row : rows) {
            CompoundTag one = new CompoundTag();
            one.putInt("id", row.id);
            one.putBoolean("buys", row.buys);
            one.put("item", save(List.of(row.item), ops));
            one.putInt("amount", row.amount);
            one.put("price", save(row.price, ops));
            one.putInt("price_parts", row.price.size());
            one.put("held", save(row.held, ops));
            list.add(one);
        }
        tag.put("rows", list);
        tag.put("earnings", save(earnings, ops));
        tag.putInt("last_id", lastId);
        return tag;
    }

    private static ListTag save(List<ItemStack> stacks, RegistryOps<Tag> ops) {
        ListTag list = new ListTag();
        for (ItemStack stack : stacks) {
            try {
                ItemStack.CODEC.encodeStart(ops, stack).resultOrPartial(error -> Constants.LOG.error("An item in a stall cannot be saved: {} ({})", stack, error)).ifPresent(list::add);
            } catch (RuntimeException e) { // a component of another mod: everything else is saved
                Constants.LOG.error("An item in a stall cannot be saved: {}", stack.getItem(), e);
            }
        }
        return list;
    }

    /** An item of a mod that is gone is lost, like in a chest. The rest of the stall stays. */
    void load(CompoundTag tag, HolderLookup.Provider registries) {
        RegistryOps<Tag> ops = registries.createSerializationContext(NbtOps.INSTANCE);
        List<Row> read = new ArrayList<>();
        lastId = tag.getInt("last_id");
        for (Tag entry : tag.getList("rows", Tag.TAG_COMPOUND)) {
            CompoundTag one = (CompoundTag) entry;
            List<ItemStack> item = load(one, "item", ops), price = load(one, "price", ops), held = load(one, "held", ops);
            boolean buys = one.getBoolean("buys");
            int id = one.getInt("id"), amount = one.getInt("amount");
            // Never cheaper than the owner wanted: without one part of the price it has none.
            if (price.size() != one.getInt("price_parts") || price.size() > PRICES) price = List.of();
            if (item.isEmpty()) {
                if (held.isEmpty()) continue;
                item = List.of(held.getFirst().copyWithCount(1)); // what was paid in can still be taken out
                price = List.of();
            }
            amount = Math.clamp(amount, 1, Math.max(1, item.getFirst().getMaxStackSize()));
            lastId = Math.max(lastId, id);
            read.add(new Row(id, ++lastMark, buys, item.getFirst(), amount, price, held));
        }
        rows = List.copyOf(read);
        earnings = load(tag, "earnings", ops);
    }

    private static List<ItemStack> load(CompoundTag from, String key, RegistryOps<Tag> ops) {
        List<ItemStack> stacks = new ArrayList<>();
        for (Tag tag : from.getList(key, Tag.TAG_COMPOUND)) ItemStack.CODEC.parse(ops, tag).resultOrPartial(error -> Constants.LOG.error("An item in a stall cannot be read: {}", error)).ifPresent(stacks::add);
        return List.copyOf(stacks);
    }
}

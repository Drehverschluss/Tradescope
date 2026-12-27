package com.drehverschluss.tradescope.stall;

import com.drehverschluss.tradescope.Constants;
import com.drehverschluss.tradescope.inventory.InventoryDraft;
import com.drehverschluss.tradescope.trade.Currency;
import com.drehverschluss.tradescope.trade.ExactOffer;
import com.drehverschluss.tradescope.wanted.StallFilters;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Stream;
import javax.annotation.Nullable;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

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
     * @param wish   buys everything with certain properties, {@code item} is only an example then. Null: exactly this item
     * @param unread what cannot be read right now, null if there is nothing of that
     * @param held   real items: the goods (at most one stack), or what was paid in for buying (at most one stack of each thing). One thing can be in several
     *               parts if other mods have written something into it, see {@link ExactOffer#fits}.
     */
    public record Row(int id, long mark, boolean buys, ItemStack item, int amount, List<ItemStack> price, List<ItemStack> held, @Nullable Wish wish, @Nullable Unread unread) {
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
            return new Row(id, mark, buys, item, amount, price, now.stream().filter(stack -> !stack.isEmpty()).toList(), wish, unread);
        }

        /** Pieces somebody can ask for at once. */
        int most() {
            return most(item, wish);
        }

        /** Rings do not stack, but three of them for a gem are fine as long as the stall has places for them. */
        static int most(ItemStack item, @Nullable Wish wish) {
            return wish == null ? item.getMaxStackSize() : most(item, wish.isOneItem());
        }

        /** The same for conditions, on both sides. */
        public static int most(ItemStack item, boolean oneItem) {
            return oneItem ? Math.max(EARNINGS, item.getMaxStackSize()) : EARNINGS;
        }

        /** Why this row stands still, null if it works. Everything in it stays, and it goes on by itself. */
        @Nullable
        public Component trouble(StallFilters filters) {
            if (unread != null && unread.isRow()) return unread.why();
            return wish == null ? null : wish.trouble(filters);
        }

        /** Items in it that belong to a mod that is not there. The owner cannot take them out, only throw them away. */
        public int lost() {
            return unread == null ? 0 : unread.held.stream().mapToInt(StallShop::count).sum();
        }

        public boolean hasLost() {
            return lost() > 0;
        }

        public ExactOffer offer(int uses) {
            ItemStack bundle = item.copyWithCount(amount);
            if (!buys) return ExactOffer.sells(mark, bundle, price, uses);
            ExactOffer offer = ExactOffer.wants(mark, bundle, price, uses);
            return wish == null ? offer : offer.taking(wish.takes());
        }
    }

    /**
     * Parts of a row that cannot be read, because their mod is not there. They are written back just like this, so everything is right again when it comes back.
     *
     * @param item  the example or the goods, @param price all of the price; null if they are fine
     * @param parts of the price: one could have been lost before
     * @param held  what was paid in
     */
    public record Unread(@Nullable Tag item, @Nullable ListTag price, int parts, ListTag held) {
        boolean isRow() {
            return item != null || price != null;
        }

        /** What the owner has written anew counts, what lies in it stays. */
        @Nullable
        Unread withoutRow() {
            return held.isEmpty() ? null : new Unread(null, null, 0, held);
        }

        Component why() {
            ListTag all = new ListTag();
            if (item != null) all.add(item);
            if (price != null) all.addAll(price);
            for (Tag one : all) {
                ResourceLocation id = one instanceof CompoundTag stack ? ResourceLocation.tryParse(stack.getString("id")) : null;
                if (id != null && !BuiltInRegistries.ITEM.containsKey(id)) return Wish.text("missing_mod", id.getNamespace());
            }
            return Wish.text("missing_data");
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
    /** Earnings of a mod that is not there, as they were saved. They still need their places, or not everything would fit when it is back. */
    private ListTag lost = new ListTag();
    private int lastId;
    private long lastMark;

    /** @param changed after every change */
    StallShop(Runnable changed) {
        this.changed = changed;
    }

    public List<Row> rows() {
        return rows;
    }

    /** Places for earnings that are not taken by something that cannot be read. */
    int earningPlaces() {
        return Math.max(0, EARNINGS - lost.size());
    }

    /** Items in the earnings that belong to a mod that is not there. */
    int lostEarnings() {
        return lost.stream().mapToInt(StallShop::count).sum();
    }

    private static int count(Tag item) {
        return item instanceof CompoundTag stack && stack.contains("count") ? Math.max(1, stack.getInt("count")) : 1;
    }

    /** The owner does not want to wait for the mod any longer. */
    void throwLostEarningsAway() {
        lost = new ListTag();
        changed.run();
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
        return earnings.isEmpty() && lost.isEmpty() && rows.stream().allMatch(row -> row.held.isEmpty() && !row.hasLost());
    }

    // ---------------------------------------------------------------- changes by the owner

    private void set(List<Row> now) {
        rows = List.copyOf(now);
        changed.run();
    }

    /** Goods, or exactly this item. */
    Row add(boolean buys, ItemStack item, int amount, List<ItemStack> price, List<ItemStack> held) {
        return add(buys, item, amount, price, held, null);
    }

    /** A new row at the end. */
    Row add(boolean buys, ItemStack item, int amount, List<ItemStack> price, List<ItemStack> held, @Nullable Wish wish) {
        Row row = new Row(++lastId, ++lastMark, buys, item.copyWithCount(1), amount, copy(price), copy(held), wish, null);
        List<Row> now = new ArrayList<>(rows);
        now.add(row);
        set(now);
        return row;
    }

    private void replace(Row row) {
        set(rows.stream().map(old -> old.id == row.id ? row : old).toList());
    }

    /** The conditions stay as they are, if there are any. */
    void change(Row row, ItemStack item, int amount, List<ItemStack> price) {
        change(row, item, amount, price, row.wish);
    }

    /** Other goods, other conditions, another amount or another price: whoever has seen the old ones cannot trade with them any more. */
    void change(Row row, ItemStack item, int amount, List<ItemStack> price, @Nullable Wish wish) {
        boolean same = ItemStack.isSameItemSameComponents(row.item, item) && row.amount == amount && ItemStack.listMatches(row.price, price) && Objects.equals(row.wish, wish) && (row.unread == null || !row.unread.isRow());
        if (same && (wish == null || wish.isGranted() == row.wish.isGranted())) return;
        replace(new Row(row.id, same ? row.mark : ++lastMark, row.buys, item.copyWithCount(1), amount, copy(price), row.held, wish, row.unread == null ? null : row.unread.withoutRow()));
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
        while (places.size() < earningPlaces()) places.add(ItemStack.EMPTY);
        InventoryDraft income = new InventoryDraft(places);
        for (Sale sale : sales) {
            Row row = sale.row;
            if (sale.bundles < 1 || sale.bundles > row.uses() || !now.contains(row)) throw new IllegalStateException("not in the stall: " + sale);
            List<ItemStack> held = new ArrayList<>(copy(row.held));
            if (row.buys) {
                for (ItemStack pay : row.price) take(held, pay, pay.getCount() * sale.bundles);
                if (sale.handed == null && !(row.wish == null ? income.insert(row.item, (long) row.amount * sale.bundles) : hasRoom(income, row, row.amount * sale.bundles))) return null;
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

    /** Nobody knows what customers will bring: every piece needs a place of its own. Only those of a single kind usually lie together. */
    private static boolean hasRoom(InventoryDraft income, Row row, int pieces) {
        int free = 0;
        for (int i = 0; i < income.size(); i++) if (income.get(i).isEmpty()) free++;
        return free >= (row.wish.isOneItem() ? Math.ceilDiv(pieces, row.item.getMaxStackSize()) : pieces);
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
        lost = other.lost;
        lastId = other.lastId;
        lastMark = other.lastMark;
        other.rows = List.of();
        other.earnings = List.of();
        other.lost = new ListTag();
        changed.run();
    }

    /** Everything that is real, each item exactly once. For reading only. */
    List<ItemStack> all() {
        List<ItemStack> all = new ArrayList<>(copy(earnings));
        for (Row row : rows) all.addAll(copy(row.held));
        return all;
    }

    /** Everything that belongs to a mod that is not there, as it was saved. */
    List<CompoundTag> lost() {
        return Stream.concat(lost.stream(), rows.stream().filter(Row::hasLost).flatMap(row -> row.unread.held.stream())).map(one -> (CompoundTag) one.copy()).toList();
    }

    /** The same, and afterwards nothing is in here any more. */
    List<ItemStack> takeAll() {
        List<ItemStack> all = all();
        rows = List.of();
        earnings = List.of();
        lost = new ListTag();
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
            if (row.wish != null) {
                one.putString("wish", row.wish.text());
                if (row.wish.isGranted()) one.putBoolean("granted", true);
            }
            if (row.unread != null) putBack(one, row.unread);
            list.add(one);
        }
        tag.put("rows", list);
        ListTag income = save(earnings, ops);
        for (Tag one : lost) income.add(one.copy());
        tag.put("earnings", income);
        tag.putInt("last_id", lastId);
        return tag;
    }

    private static void putBack(CompoundTag row, Unread unread) {
        if (unread.item != null) {
            ListTag item = new ListTag();
            item.add(unread.item.copy());
            row.put("item", item);
        }
        if (unread.price != null) {
            row.put("price", unread.price.copy());
            row.putInt("price_parts", unread.parts);
        }
        ListTag held = row.getList("held", Tag.TAG_COMPOUND);
        for (Tag one : unread.held) held.add(one.copy());
        row.put("held", held);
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

    /**
     * What belongs to a mod that is not there is kept as it is, in every row and in the earnings, until the mod is back. Nothing takes its place meanwhile: without its data an
     * enchanted sword would be a plain one, for the price of the other.
     */
    void load(CompoundTag tag, HolderLookup.Provider registries) {
        RegistryOps<Tag> ops = registries.createSerializationContext(NbtOps.INSTANCE);
        List<Row> read = new ArrayList<>();
        lastId = tag.getInt("last_id");
        for (Tag entry : tag.getList("rows", Tag.TAG_COMPOUND)) {
            Row row = loadRow((CompoundTag) entry, ops);
            lastId = Math.max(lastId, row.id);
            read.add(row);
        }
        rows = List.copyOf(read);
        lost = new ListTag();
        earnings = load(tag.getList("earnings", Tag.TAG_COMPOUND), lost, ops);
        if (!lost.isEmpty()) Constants.LOG.warn("{} stacks in the earnings of a stall belong to a mod that is not there, they are kept", lost.size());
    }

    /** Never cheaper than the owner wanted, never without its conditions, never with another item, and never away: whatever is missing stops the row. */
    private Row loadRow(CompoundTag one, RegistryOps<Tag> ops) {
        ListTag item = one.getList("item", Tag.TAG_COMPOUND), price = one.getList("price", Tag.TAG_COMPOUND), kept = new ListTag();
        ItemStack sample = item.isEmpty() ? null : loadWhole(item.getFirst(), ops);
        ListTag missing = new ListTag();
        List<ItemStack> pays = load(price, missing, ops), held = load(one.getList("held", Tag.TAG_COMPOUND), kept, ops);
        boolean isPriceFine = missing.isEmpty() && price.size() == one.getInt("price_parts") && price.size() <= PRICES;
        boolean buys = one.getBoolean("buys");
        Wish wish = buys && one.contains("wish") ? Wish.saved(one.getString("wish"), one.getBoolean("granted")) : null;
        // An item that could not even be saved is not there either, whatever was the reason.
        boolean isItemFine = sample != null || wish != null && item.isEmpty();
        Unread unread = isItemFine && isPriceFine && kept.isEmpty() ? null : new Unread(isItemFine ? null : item.isEmpty() ? new CompoundTag() : item.getFirst().copy(), isPriceFine ? null : price.copy(), one.getInt("price_parts"), kept);
        if (unread != null) Constants.LOG.warn("Something in row {} of a stall belongs to a mod that is not there, it is kept", one.getInt("id"));
        if (sample == null) sample = new ItemStack(Items.BARRIER);
        int amount = one.getInt("amount");
        amount = unread == null && wish == null ? Math.clamp(amount, 1, sample.getMaxStackSize()) : Math.max(1, amount);
        return new Row(one.getInt("id"), ++lastMark, buys, sample, amount, isPriceFine ? pays : List.of(), held, wish, unread);
    }

    /** @param missing gets what cannot be read */
    private static List<ItemStack> load(ListTag from, ListTag missing, RegistryOps<Tag> ops) {
        List<ItemStack> stacks = new ArrayList<>();
        for (Tag tag : from) {
            ItemStack stack = loadWhole(tag, ops);
            if (stack != null) stacks.add(stack);
            else missing.add(tag.copy());
        }
        return List.copyOf(stacks);
    }

    /** Null if anything about it cannot be read. */
    @Nullable
    private static ItemStack loadWhole(Tag tag, RegistryOps<Tag> ops) {
        try {
            return ItemStack.CODEC.parse(ops, tag).result().orElse(null);
        } catch (RuntimeException e) { // a component of another mod
            return null;
        }
    }
}

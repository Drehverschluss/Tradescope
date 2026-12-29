package com.drehverschluss.tradescope.client;

import com.drehverschluss.tradescope.trade.WantedInfo;
import com.drehverschluss.tradescope.inventory.InventoryDraft;
import com.drehverschluss.tradescope.limit.Funds;
import com.drehverschluss.tradescope.limit.Limit;
import com.drehverschluss.tradescope.limit.Refill;
import com.drehverschluss.tradescope.network.FoundValues;
import com.drehverschluss.tradescope.network.FoundValues.Worth;
import com.drehverschluss.tradescope.network.TradeRequest;
import com.drehverschluss.tradescope.network.WantedItems.Fitting;
import com.drehverschluss.tradescope.sale.SaleState;
import com.drehverschluss.tradescope.trade.Currency;
import com.drehverschluss.tradescope.trade.ExactOffer;
import com.drehverschluss.tradescope.trade.Fraction;
import com.drehverschluss.tradescope.trade.ItemPicker;
import com.drehverschluss.tradescope.trade.ItemPicker.Clicked;
import com.drehverschluss.tradescope.trade.OfferInfo;
import com.drehverschluss.tradescope.trade.OfferTerms;
import com.drehverschluss.tradescope.trade.SlotUse;
import com.drehverschluss.tradescope.trade.Started;
import com.drehverschluss.tradescope.trade.TradeLine;
import com.drehverschluss.tradescope.trade.TradePlan;
import com.drehverschluss.tradescope.trade.TradeReason;
import com.drehverschluss.tradescope.trade.UsualAmounts;
import com.drehverschluss.tradescope.trade.Wallet;
import com.drehverschluss.tradescope.trade.WantedOffer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import javax.annotation.Nullable;
import net.minecraft.core.RegistryAccess;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.item.trading.MerchantOffers;

/**
 * What the player has put on the table. Only a note: all items stay in the inventory until the server settles the trade.
 * Every amount comes from {@link TradePlan}, the calculation the server uses as well.
 */
public final class TradeTable {
    /** More bundles than fit into an inventory are never offered at once. */
    private static final int MAX_BUNDLES = Inventory.INVENTORY_SIZE * 64;
    /** Up to here every amount is tried, above only by halving. */
    private static final int TRY_ALL = 128;

    /** Stands for all found items wherever the position of an offer is expected. */
    public static final int FOUND = -1;

    /** Items out of one slot, remembered with what was in it. */
    private record Part(SlotUse use, ItemStack stack) {}

    /**
     * What one click has put on the table: a whole bundle, or any number of pieces with coins.
     *
     * @param parts the items the player gives for it, empty if it is paid with money
     */
    private record Portion(int pieces, List<Part> parts) {
        private boolean has(ItemStack stack) {
            return parts.stream().anyMatch(part -> ItemStack.isSameItemSameComponents(part.stack(), stack));
        }

        /** One piece less. @param like one of these if something is given */
        private Portion less(@Nullable ItemStack like) {
            List<Part> rest = new ArrayList<>(parts);
            for (int i = rest.size() - 1; i >= 0; i--) {
                Part part = rest.get(i);
                if (like != null && !ItemStack.isSameItemSameComponents(part.stack(), like)) continue;
                rest.remove(i);
                if (part.use().count() > 1) rest.add(i, new Part(new SlotUse(part.use().slot(), part.use().count() - 1, part.use().item()), part.stack()));
                break;
            }
            return new Portion(pieces - 1, rest);
        }
    }

    /**
     * One place on the table.
     *
     * @param offer {@link #FOUND} for a found item
     * @param line  position of the offer among the lines of the trade, found items come after all lines
     * @param given an item the player gives (otherwise goods)
     */
    public record Entry(int offer, int line, ItemStack stack, long count, boolean given) {}

    /** What a click would put on the table; nothing if refused. */
    public record Attempt(int offer, TradeReason reason, List<Portion> portions, @Nullable Clicked clicked) {
        private static Attempt refused(int offer, TradeReason reason, @Nullable Clicked clicked) {
            return new Attempt(offer, reason, List.of(), clicked);
        }
    }

    /** How much a click on an offer takes: a single piece (only with coins), one bundle, or as much as possible. */
    public enum Amount { PIECE, ONE, MOST }

    /** Which items fit the offers for everything with certain properties. */
    private ClientWanted.Known fitting = ClientWanted.Known.NOTHING;
    /** The offers as the server sent them. {@link #offers} has the same ones, those for everything with certain properties as they are traded with here. */
    private MerchantOffers sent = new MerchantOffers();
    /** Something else that has to be given for such offers, chosen anew with every change. */
    private final Map<Integer, List<Part>> seconds = new HashMap<>();

    /** What an offer asks for and how many suitable items are left. */
    public record Need(ItemStack item, int needed, long left) {}

    /** At the stall of a player: only exactly the same items count, and rows are known by their mark. */
    private final boolean stall;
    private Currency currency;
    /** The purse of the player, empty without coins. */
    private Wallet wallet = Wallet.NONE;
    private final Map<Integer, List<Portion>> chosen = new LinkedHashMap<>();
    /** Found items, one piece each. They only get here by a click of the player on this very item. */
    private final List<Portion> foundChosen = new ArrayList<>();
    /** What those are worth, by the stack of their part: one that is on its way to another slot is not in the last answer of the server. */
    private final Map<ItemStack, Worth> foundWorth = new IdentityHashMap<>();
    private ClientFound.Known known = ClientFound.Known.NOTHING;
    private List<TradePlan.Found> found = List.of();
    private MerchantOffers offers = new MerchantOffers();
    private List<ItemStack> inventory = List.of();
    private List<TradeLine> lines = List.of();
    private InventoryDraft left = new InventoryDraft(List.of());
    private TradePlan plan;
    /** What a trader file says about single offers. */
    private Map<Integer, OfferInfo> infos = Map.of();
    /** When there is more of what is used up, null if nothing is limited here. */
    @Nullable
    private Refill refill;
    /** The money of the merchant, null if there is no end to it. */
    @Nullable
    private Funds funds;
    private boolean fundsChanged, moneyChanged;
    /** Null if there never are any sales here. */
    @Nullable
    private SaleState sales;
    /** The kind of merchant, empty if it has none. */
    private String trader = "";
    private UsualAmounts usual = new UsualAmounts(Fraction.ZERO, Fraction.ZERO);
    /** Items on the table that are in no slot any more. */
    private boolean incomplete;
    private int version;

    public TradeTable(boolean stall) {
        this.stall = stall;
        currency = stall ? Currency.atStall() : Currency.current();
        plan = TradePlan.create(currency, offers, Set.of(), inventory, lines);
    }

    public boolean isStall() {
        return stall;
    }

    /** What the merchant says about its limits. Call it before {@link #update}. */
    public void limitedBy(@Nullable Refill refill, @Nullable Funds funds, String trader) {
        this.refill = refill;
        fundsChanged |= !Objects.equals(this.funds, funds);
        this.funds = funds;
        this.trader = trader;
    }

    /** What the player pays with, and the own purse. With other money everything has to be chosen anew. Call it before {@link #update}. */
    public void paidWith(Currency currency, Wallet wallet) {
        if (stall) currency = Currency.atStall();
        if (currency.equals(this.currency) && wallet.equals(this.wallet)) return;
        if (!currency.equals(this.currency)) {
            chosen.clear();
            foundChosen.clear();
        }
        this.currency = currency;
        this.wallet = wallet;
        moneyChanged = true;
    }

    public Wallet wallet() {
        return wallet;
    }

    /** What the merchant says about its sales, besides the single offers. */
    public void sales(@Nullable SaleState sales) {
        this.sales = sales;
    }

    @Nullable
    public SaleState sales() {
        return sales;
    }

    /** Are any goods on the table on sale? */
    public boolean hasSale() {
        return lines.stream().anyMatch(line -> info(line.offer()).sale().isPresent());
    }

    @Nullable
    public Refill refill() {
        return refill;
    }

    @Nullable
    public Funds funds() {
        return funds;
    }

    public String trader() {
        return trader;
    }

    /**
     * Takes over the offers and the inventory as they are now. Items that were moved (sorted by another mod, for example) are
     * found again; see {@link #isComplete} for those that are gone. In the hotbar only what the player has clicked there is found.
     *
     * @return false if the offers on the table are no longer the ones the player chose; the table is empty then
     */
    public boolean update(MerchantOffers nowSent, Map<Integer, OfferInfo> newInfos, ClientFound.Known newKnown, ClientWanted.Known newFitting, List<ItemStack> newInventory, RegistryAccess registries) {
        boolean same = true, others = nowSent != sent || newInfos != infos && hasWanted(newInfos);
        MerchantOffers newOffers = others ? view(nowSent, newInfos) : offers;
        if (others) {
            same = stall ? follow(newOffers) : lines.stream().allMatch(line -> line.offer() < newOffers.size() && line.matches(newOffers.get(line.offer()), registries));
            if (!same && !stall) {
                chosen.clear();
                foundChosen.clear();
            }
        } else if (!fundsChanged && !moneyChanged && newKnown == known && newFitting == fitting && inventory.size() == newInventory.size() && IntStream.range(0, inventory.size()).allMatch(i -> ItemStack.matches(inventory.get(i), newInventory.get(i)))) {
            return true;
        }
        fundsChanged = moneyChanged = false;
        sent = nowSent;
        offers = newOffers;
        infos = newInfos;
        fitting = newFitting;
        inventory = newInventory.stream().map(ItemStack::copy).toList();
        if (known != newKnown) valuesChanged(newKnown);
        findAgain(false);
        calculate();
        return same;
    }

    private static boolean hasWanted(Map<Integer, OfferInfo> infos) {
        return infos.values().stream().anyMatch(info -> info.wanted().isPresent());
    }

    private MerchantOffers view(MerchantOffers from, Map<Integer, OfferInfo> infos) {
        if (!hasWanted(infos)) return from;
        MerchantOffers view = new MerchantOffers();
        for (int i = 0; i < from.size(); i++) {
            int offer = i;
            if (infos.getOrDefault(i, OfferInfo.NONE).wanted().isEmpty()) view.add(from.get(i));
            else if (from.get(i) instanceof ExactOffer exact) view.add(exact.taking(stack -> fits(exact.mark(), stack)));
            else {
                WantedInfo wanted = infos.get(i).wanted().get();
                view.add(new WantedOffer(from.get(i), wanted.left(), stack -> fits((long) offer, stack), wanted.plain() ? wanted.icon().now() : ItemStack.EMPTY));
            }
        }
        return view;
    }

    /** Only the server knows it for sure, it has said so for every item of the inventory. */
    private boolean fits(long offer, ItemStack stack) {
        Fitting one = fitting.find(stack);
        return one != null && !one.box() && one.offers().contains(offer);
    }

    /** Is this offer for everything with certain properties? Every piece is chosen by a click then, nothing goes on the table by itself. */
    public boolean isWanted(int offer) {
        return offer >= 0 && offer < offers.size() && (offers.get(offer) instanceof WantedOffer wanted && !wanted.isPlain() || offers.get(offer) instanceof ExactOffer exact && exact.isMatching());
    }

    private void valuesChanged(ClientFound.Known now) {
        known = now;
        foundChosen.removeIf(piece -> {
            ItemStack stack = piece.parts().getFirst().stack();
            Worth worth = known.worth(stack);
            if (worth != null) foundWorth.put(stack, worth);
            return worth == null && (known.picture().isEmpty() || inventory.stream().anyMatch(there -> ItemStack.isSameItemSameComponents(there, stack)));
        });
    }

    /** The owner works at the stall while others trade: what has not changed stays on the table, wherever its row is now. False if something is gone. */
    private boolean follow(MerchantOffers now) {
        Map<Long, Integer> places = new HashMap<>();
        for (int i = 0; i < now.size(); i++) places.put(((ExactOffer) now.get(i)).mark(), i);
        Map<Integer, List<Portion>> before = new LinkedHashMap<>(chosen);
        chosen.clear();
        before.forEach((offer, portions) -> {
            Integer place = places.get(((ExactOffer) offers.get(offer)).mark());
            if (place != null) chosen.put(place, portions);
        });
        return chosen.size() == before.size();
    }

    /** Are all items on the table still in the inventory? If not, they may be on their way: the slots arrive one by one. */
    public boolean isComplete() {
        return !incomplete;
    }

    /**
     * Takes everything off the table that is no longer in the inventory.
     *
     * @return the first missing item, empty if nothing was missing
     */
    public ItemStack dropMissing() {
        ItemStack missing = findAgain(true);
        calculate();
        return missing;
    }

    /**
     * The player has just moved something with a click or a key. Whatever does not lie any more where it was offered leaves the table at once, also if there is more of the same somewhere
     * else: whoever takes an item back into the hand does not want to sell it. What other mods move is followed instead, see {@link #update}.
     *
     * @param now the inventory after the click
     * @return the first item that left the table, empty if nothing did
     */
    public ItemStack release(List<ItemStack> now) {
        int[] free = now.stream().mapToInt(ItemStack::getCount).toArray();
        ItemStack gone = ItemStack.EMPTY;
        List<List<Portion>> all = new ArrayList<>(chosen.values());
        all.add(foundChosen);
        for (List<Portion> portions : all) for (int i = 0; i < portions.size(); i++) {
            int[] rest = free.clone();
            ItemStack missing = ItemStack.EMPTY;
            for (Part part : portions.get(i).parts()) {
                int slot = part.use().slot();
                if (!ItemStack.isSameItemSameComponents(now.get(slot), part.stack()) || (rest[slot] -= part.use().count()) < 0) missing = part.stack();
            }
            if (missing.isEmpty()) free = rest;
            else {
                if (gone.isEmpty()) gone = missing;
                portions.remove(i--);
            }
        }
        if (gone.isEmpty()) return gone;
        chosen.values().removeIf(List::isEmpty);
        incomplete = false;
        inventory = now.stream().map(ItemStack::copy).toList();
        calculate();
        return gone;
    }

    /**
     * Follows the chosen items to the slots they are in now: exactly the same item with the same data, first in its old slot. A
     * bundle that cannot be found completely keeps its old slots or is dropped.
     */
    private ItemStack findAgain(boolean drop) {
        int[] free = inventory.stream().mapToInt(ItemStack::getCount).toArray();
        Set<Part> settled = Collections.newSetFromMap(new IdentityHashMap<>());
        List<List<Portion>> all = new ArrayList<>(chosen.values());
        all.add(foundChosen);
        for (List<Portion> portions : all) for (Portion portion : portions) for (Part part : portion.parts()) {
            int slot = part.use().slot();
            if (!holds(slot, part) || free[slot] < part.use().count()) continue;
            free[slot] -= part.use().count();
            settled.add(part);
        }
        ItemStack missing = ItemStack.EMPTY;
        for (List<Portion> portions : all) for (int i = 0; i < portions.size(); i++) {
            List<Part> parts = portions.get(i).parts();
            if (settled.containsAll(parts)) continue;
            int[] rest = free.clone();
            List<Part> found = new ArrayList<>();
            ItemStack lost = ItemStack.EMPTY;
            for (Part part : parts) {
                if (settled.contains(part)) found.add(part);
                else if (!find(part, rest, found)) lost = part.stack();
            }
            if (lost.isEmpty()) {
                free = rest;
                portions.set(i, new Portion(portions.get(i).pieces(), found));
                continue;
            }
            if (missing.isEmpty()) missing = lost;
            if (!drop) continue;
            for (Part part : parts) if (settled.contains(part)) free[part.use().slot()] += part.use().count();
            portions.remove(i--);
        }
        chosen.values().removeIf(List::isEmpty);
        incomplete = !drop && !missing.isEmpty();
        return missing;
    }

    private static boolean isHotbar(int slot) {
        return slot < Inventory.getSelectionSize();
    }

    private boolean holds(int slot, Part part) {
        return slot < inventory.size() && ItemStack.isSameItemSameComponents(inventory.get(slot), part.stack());
    }

    private boolean find(Part part, int[] free, List<Part> found) {
        int open = part.use().count();
        for (int slot = 0; slot < free.length && open > 0; slot++) {
            if (free[slot] <= 0 || !holds(slot, part) || !isHotbar(part.use().slot()) && ItemPicker.isProtected(currency, slot, part.stack())) continue;
            int count = Math.min(open, free[slot]);
            free[slot] -= count;
            open -= count;
            found.add(new Part(new SlotUse(slot, count, part.use().item()), part.stack()));
        }
        return open == 0;
    }

    private void calculate() {
        lines = chosen.entrySet().stream().map(e -> line(e.getKey(), e.getValue())).toList();
        Map<Integer, TradePlan.Found> bySlot = new LinkedHashMap<>();
        for (Portion piece : foundChosen) {
            Part part = piece.parts().getFirst();
            bySlot.merge(part.use().slot(), new TradePlan.Found(part.use(), foundWorth.get(part.stack()).value()), (a, b) -> new TradePlan.Found(new SlotUse(a.use().slot(), a.use().count() + b.use().count(), a.use().item()), a.value()));
        }
        found = List.copyOf(bySlot.values());
        left = withoutTable();
        if (chosen.keySet().stream().anyMatch(offer -> isWanted(offer) && terms(offer).itemsB() > 0)) lines = withSeconds();
        else seconds.clear();
        plan = TradePlan.create(currency, offers, locked(), limits(), money(funds), inventory, wallet, lines, found);
        usual = UsualAmounts.of(currency, offers, lines, found, plan);
        version++;
    }

    private InventoryDraft withoutTable() {
        InventoryDraft rest = new InventoryDraft(inventory);
        Stream.concat(lines.stream().flatMap(line -> line.slots().stream()), foundUses().stream()).forEach(use -> {
            ItemStack stack = rest.get(use.slot());
            if (ItemStack.isSameItemSameComponents(stack, use.item())) rest.take(use.slot(), Math.min(use.count(), stack.getCount()));
        });
        return rest;
    }

    /** What the answer would be if the inventory were like this. Nothing on the table changes. */
    public <T> T ifItWere(List<ItemStack> other, Supplier<T> question) {
        List<ItemStack> before = inventory;
        InventoryDraft leftBefore = left;
        inventory = other;
        left = withoutTable();
        try {
            return question.get();
        } finally {
            inventory = before;
            left = leftBefore;
        }
    }

    /** Whatever else belongs to the chosen pieces, taken from what nothing else on the table needs. */
    private List<TradeLine> withSeconds() {
        seconds.clear();
        List<TradeLine> all = new ArrayList<>();
        for (TradeLine line : lines) {
            OfferTerms terms = terms(line.offer());
            int bundles = line.pieces() / terms.bundle();
            ItemPicker.Pick pick = !isWanted(line.offer()) || terms.itemsB() == 0 || bundles == 0 ? null : ItemPicker.second(currency, terms, bundles, left);
            if (pick == null || !pick.reason().ok()) {
                all.add(line);
                continue;
            }
            seconds.put(line.offer(), parts(pick));
            all.add(TradeLine.of(line.offer(), offers.get(line.offer()), line.pieces(), Stream.concat(line.slots().stream(), pick.uses().stream()).toList()));
        }
        return all;
    }

    /** Everything of one offer as one line: first all items for the first cost, then those for the second one. */
    private TradeLine line(int offer, List<Portion> portions) {
        OfferTerms terms = terms(offer);
        Map<Integer, SlotUse> first = new LinkedHashMap<>(), second = new LinkedHashMap<>();
        for (Portion portion : portions) {
            int open = isWanted(offer) || terms.single() ? portion.pieces() : terms.itemsA();
            for (Part part : portion.parts()) {
                SlotUse use = part.use();
                (open > 0 ? first : second).merge(use.slot(), use, (a, b) -> new SlotUse(a.slot(), a.count() + b.count(), a.item()));
                open -= use.count();
            }
        }
        return TradeLine.of(offer, offers.get(offer), portions.stream().mapToInt(Portion::pieces).sum(), Stream.concat(first.values().stream(), second.values().stream()).toList());
    }

    // ---------------------------------------------------------------- reading

    /** Changes with every change of the table, the offers or the inventory. */
    public int version() {
        return version;
    }

    public Currency currency() {
        return currency;
    }

    public MerchantOffers offers() {
        return offers;
    }

    public OfferTerms terms(int offer) {
        return OfferTerms.of(currency, offers.get(offer));
    }

    public OfferInfo info(int offer) {
        return infos.getOrDefault(offer, OfferInfo.NONE);
    }

    private Set<Integer> locked() {
        return infos.keySet().stream().filter(i -> infos.get(i).isLocked()).collect(Collectors.toSet());
    }

    private Map<Integer, Limit> limits() {
        Map<Integer, Limit> limits = new HashMap<>();
        infos.forEach((offer, info) -> info.limit().ifPresent(limit -> limits.put(offer, limit)));
        return limits;
    }

    /** Pieces the merchant still has for this player. */
    public long available(int offer) {
        return terms(offer).pieces(info(offer).limit().orElse(null));
    }

    /** Pieces that can still be added for this offer. Offers about the same goods share what is left. */
    private long room(int offer) {
        OfferTerms terms = terms(offer);
        Limit limit = info(offer).limit().orElse(null);
        if (limit == null) return terms.pieces() - pieces(offer);
        Fraction used = Fraction.ZERO;
        Fraction least = limit.exact();
        for (int other : chosen.keySet()) {
            Limit its = info(other).limit().orElse(limit);
            if (its.pool() != limit.pool()) continue;
            used = used.plus(new Fraction(pieces(other), terms(other).bundle()).times(its.bundle()));
            least = least.min(its.exact());
        }
        if (isWanted(offer) && !terms.single()) return least.floor() / terms.bundle() * terms.bundle() - used.ceil(); // a bundle may be half on the table
        Fraction trades = least.minus(used).dividedBy(limit.bundle());
        return terms.single() ? trades.times(terms.bundle()).floor() : trades.floor() * terms.bundle();
    }

    public List<TradeLine> lines() {
        return lines;
    }

    public TradePlan plan() {
        return plan;
    }

    /** The found items on the table, for the request. */
    public List<SlotUse> foundUses() {
        return found.stream().map(TradePlan.Found::use).toList();
    }

    /** What the player sees for all of them together. */
    public long foundWorth() {
        return TradeRequest.worth(found);
    }

    /** What the merchant pays more for today, null for nothing. */
    @Nullable
    public FoundValues.Wanted foundWanted() {
        return known.wanted().orElse(null);
    }

    /** Items on the table that were chosen one by one and that the player should know something about first. */
    public List<ItemStack> chosenWith(Predicate<Worth> found, Predicate<Fitting> wanted) {
        Stream<ItemStack> matching = chosen.entrySet().stream().filter(one -> isWanted(one.getKey())).flatMap(one -> one.getValue().stream()).map(piece -> piece.parts().getFirst().stack()).filter(stack -> {
            Fitting one = fitting.find(stack);
            return one != null && wanted.test(one);
        });
        return Stream.concat(this.found.stream().map(one -> one.use().item()).filter(stack -> found.test(foundWorth.get(stack))), matching).toList();
    }

    /** Is a single found item on the table worth more than this? */
    public boolean hasFoundAbove(Fraction money) {
        return found.stream().anyMatch(one -> one.value().compareTo(money) > 0);
    }

    /** What the server says about an item of the inventory and the offers for everything with certain properties, null if it fits none of them. */
    @Nullable
    public Fitting fitting(ItemStack stack) {
        return fitting.find(stack);
    }

    /** Pieces that are still missing before a whole trade of this offer is on the table. */
    public int missingPieces(int offer) {
        int bundle = terms(offer).bundle();
        return isWanted(offer) && !terms(offer).single() ? (bundle - pieces(offer) % bundle) % bundle : 0;
    }

    private int pieces(int offer) {
        return chosen.getOrDefault(offer, List.of()).stream().mapToInt(Portion::pieces).sum();
    }

    /** Stands for all found items, empty if this merchant does not buy any. */
    public ItemStack foundPicture() {
        return known.picture();
    }

    /** What the merchant pays for an item of the inventory as a found item, null if nothing. */
    @Nullable
    public Worth worth(ItemStack stack) {
        return known.worth(stack);
    }

    /** The amounts of the plan without special prices. */
    public UsualAmounts usual() {
        return usual;
    }

    public boolean isEmpty() {
        return chosen.isEmpty() && foundChosen.isEmpty();
    }

    /** The inventory without the items on the table. */
    public ItemStack left(int slot) {
        return left.get(slot);
    }

    /** All the money the player has. */
    public Fraction money() {
        return currency.owned(new InventoryDraft(inventory), wallet);
    }

    /** Only the coins in the inventory. */
    public Fraction coins() {
        return currency.owned(new InventoryDraft(inventory));
    }

    /** Experience the merchant gets for this trade. */
    public int experience() {
        return chosen.entrySet().stream().mapToInt(e -> offers.get(e.getKey()).getXp() * finished(e.getKey())).sum();
    }

    /** Items the player gives. The money is not listed, it is part of the settlement. */
    public List<Entry> given() {
        List<Entry> entries = new ArrayList<>();
        int line = 0;
        for (Map.Entry<Integer, List<Portion>> e : chosen.entrySet()) {
            int from = entries.size();
            for (List<Part> parts : Stream.concat(e.getValue().stream().map(Portion::parts), Stream.ofNullable(seconds.get(e.getKey()))).toList()) for (Part part : parts) {
                int i = from;
                while (i < entries.size() && !ItemStack.isSameItemSameComponents(entries.get(i).stack(), part.stack())) i++;
                if (i == entries.size()) entries.add(new Entry(e.getKey(), line, part.stack(), part.use().count(), true));
                else entries.set(i, new Entry(e.getKey(), line, part.stack(), entries.get(i).count() + part.use().count(), true));
            }
            line++;
        }
        for (TradePlan.Found one : found) entries.add(new Entry(FOUND, line++, one.use().item(), one.use().count(), true));
        return entries;
    }

    /** Goods the player gets. */
    public List<Entry> received() {
        List<Entry> entries = new ArrayList<>();
        int line = 0;
        for (int offer : chosen.keySet()) {
            OfferTerms terms = terms(offer);
            for (ItemStack goods : terms.goods()) entries.add(new Entry(offer, line, goods, terms.single() ? pieces(offer) : (long) goods.getCount() * trades(offer), false));
            line++;
        }
        return entries;
    }

    /** The first cost of an offer the player has too few items for. */
    @Nullable
    public Need need(int offer, @Nullable Clicked clicked) {
        OfferTerms terms = terms(offer);
        for (boolean first : new boolean[] {true, false}) {
            int needed = first ? terms.itemsA() : terms.itemsB();
            if (needed == 0) continue;
            if (terms.single()) needed = 1;
            long owned = IntStream.range(0, left.size())
                .filter(i -> !left.get(i).isEmpty() && (clicked != null && clicked.slot() == i || !ItemPicker.isProtected(currency, i, left.get(i))) && terms.accepts(first, left.get(i)))
                .mapToLong(i -> left.get(i).getCount()).sum();
            if (owned < needed) return new Need(first ? terms.offer().getCostA() : terms.offer().getCostB(), needed, owned);
        }
        return null;
    }

    // ---------------------------------------------------------------- putting something on the table

    /** Whole trades of an offer on the table. */
    private int trades(int offer) {
        return pieces(offer) / terms(offer).bundle();
    }

    /** Whole trades that would be done with it, also one that was started before. */
    private int finished(int offer) {
        return terms(offer).single() ? (int) Started.of(offers.get(offer)).plus(new Fraction(pieces(offer), terms(offer).bundle())).floor() : trades(offer);
    }

    @Nullable
    private TradeReason refusal(int offer, OfferTerms terms) {
        if (info(offer).isLocked()) return TradeReason.LOCKED;
        if (available(offer) <= 0) return TradeReason.SOLD_OUT;
        if (room(offer) <= 0) return TradeReason.NOT_ENOUGH_STOCK;
        return pieces(offer) == 0 && chosen.size() >= TradeRequest.MAX_LINES ? TradeReason.AMOUNT_TOO_LARGE : null;
    }

    private ItemPicker.Pick pick(OfferTerms terms, InventoryDraft from, @Nullable Clicked clicked) {
        return ItemPicker.pick(currency, terms, 1, from, clicked);
    }

    private List<Part> parts(ItemPicker.Pick pick) {
        return pick.uses().stream().map(use -> new Part(use, inventory.get(use.slot()).copyWithCount(1))).toList();
    }

    private InventoryDraft leftCopy() {
        return new InventoryDraft(IntStream.range(0, left.size()).mapToObj(left::get).toList());
    }

    /** One more bundle. Money is not checked: the player may sell something afterwards to pay for it. */
    public Attempt one(int offer, @Nullable Clicked clicked) {
        OfferTerms terms = terms(offer);
        TradeReason refusal = refusal(offer, terms);
        if (refusal != null) return Attempt.refused(offer, refusal, clicked);
        if (terms.single()) return pieces(offer, clicked, terms.bundle());
        ItemPicker.Pick pick = pick(terms, leftCopy(), clicked);
        return pick.reason().ok() ? new Attempt(offer, TradeReason.OK, List.of(new Portion(terms.bundle(), parts(pick))), clicked) : Attempt.refused(offer, pick.reason(), clicked);
    }

    /** Can this offer be traded piece by piece? */
    public boolean isSingle(int offer) {
        return offer >= 0 && offer < offers.size() && terms(offer).single();
    }

    /** So many pieces, or as many as there are. Money is not checked here either. */
    public Attempt pieces(int offer, @Nullable Clicked clicked, long wanted) {
        OfferTerms terms = terms(offer);
        TradeReason refusal = refusal(offer, terms);
        if (refusal != null) return Attempt.refused(offer, refusal, clicked);
        int most = (int) Math.min(Math.min(wanted, room(offer)), (long) MAX_BUNDLES * 64);
        if (terms.itemsA() + terms.itemsB() == 0) return new Attempt(offer, TradeReason.OK, List.of(new Portion(most, List.of())), clicked);
        ItemPicker.Pick pick = ItemPicker.pickPieces(currency, terms, most, leftCopy(), clicked);
        return pick.reason().ok() ? new Attempt(offer, TradeReason.OK, List.of(new Portion(pick.uses().stream().mapToInt(SlotUse::count).sum(), parts(pick))), clicked) : Attempt.refused(offer, pick.reason(), clicked);
    }

    /** As many single pieces as stock, items, money and room allow, but not more than this. */
    private Attempt mostPieces(int offer, @Nullable Clicked clicked, long atMost) {
        OfferTerms terms = terms(offer);
        Fraction each = terms.balanceFor(1);
        long wanted = Math.min(atMost, payable(each));
        if (wanted == 0 && refusal(offer, terms) == null) return Attempt.refused(offer, TradeReason.FUNDS_EMPTY, clicked);
        if (each.signum() < 0) {
            Fraction money = currency.owned(left, wallet).plus(plan.sold()).minus(plan.bought());
            wanted = money.signum() < 0 ? 0 : Math.min(atMost, money.dividedBy(each.negate()).floor());
            if (wanted == 0 && refusal(offer, terms) == null) return Attempt.refused(offer, TradeReason.NOT_ENOUGH_MONEY, clicked);
        }
        int high = 1, low = 0;
        Attempt all = pieces(offer, clicked, wanted), fits = null;
        if (!all.reason().ok() || improves(offer, all.portions())) return all;
        // Only the room in the inventory or in the purse can stop it now, and what fits with more pieces also fits with fewer.
        for (high = all.portions().getFirst().pieces(); high - low > 1; ) {
            int middle = (low + high) / 2;
            Attempt some = pieces(offer, clicked, middle);
            if (some.reason().ok() && improves(offer, some.portions())) {
                low = middle;
                fits = some;
            } else high = middle;
        }
        return fits != null ? fits : Attempt.refused(offer, planWith(offer, pieces(offer, clicked, 1).portions()).reason(), clicked);
    }

    /** As many bundles as stock, items, money and room allow. */
    public Attempt most(int offer, @Nullable Clicked clicked) {
        return terms(offer).single() ? mostPieces(offer, clicked, Long.MAX_VALUE) : most(offer, clicked, MAX_BUNDLES);
    }

    /** The same, but not more bundles than this. */
    private Attempt most(int offer, @Nullable Clicked clicked, int atMost) {
        OfferTerms terms = terms(offer);
        TradeReason refusal = refusal(offer, terms);
        if (refusal != null) return Attempt.refused(offer, refusal, clicked);
        long payable = payable(terms.balance());
        if (payable == 0) return Attempt.refused(offer, TradeReason.FUNDS_EMPTY, clicked);
        long limit = Math.min(Math.min(atMost, payable), room(offer) / terms.bundle());
        if (terms.balance().signum() < 0) {
            Fraction funds = currency.owned(left, wallet).plus(plan.balance());
            limit = funds.signum() < 0 ? 0 : Math.min(limit, funds.dividedBy(terms.balance().negate()).floor());
            if (limit == 0) return Attempt.refused(offer, TradeReason.NOT_ENOUGH_MONEY, clicked);
        }

        InventoryDraft rest = leftCopy();
        List<Portion> bundles = new ArrayList<>();
        TradeReason reason = TradeReason.OK;
        while (bundles.size() < limit) {
            ItemPicker.Pick pick = pick(terms, rest, clicked);
            reason = pick.reason();
            if (!reason.ok()) break;
            bundles.add(new Portion(terms.bundle(), parts(pick)));
        }
        if (bundles.isEmpty()) return Attempt.refused(offer, reason, clicked);

        int high = bundles.size();
        if (high > TRY_ALL && !improves(offer, bundles)) {
            int low = 0;
            while (high - low > 1) {
                int middle = (low + high) / 2;
                if (improves(offer, bundles.subList(0, middle))) low = middle;
                else high = middle;
            }
            high = Math.max(1, low);
        }
        for (int n = high; n > 0; n--) {
            if (improves(offer, bundles.subList(0, n))) return new Attempt(offer, TradeReason.OK, List.copyOf(bundles.subList(0, n)), clicked);
        }
        return Attempt.refused(offer, planWith(offer, bundles.subList(0, 1)).reason(), clicked);
    }

    private TradePlan planWith(int offer, List<Portion> more) {
        Map<Integer, List<Portion>> all = new LinkedHashMap<>(chosen);
        all.merge(offer, more, (a, b) -> Stream.concat(a.stream(), b.stream()).toList());
        return TradePlan.create(currency, offers, locked(), limits(), money(funds), inventory, wallet, all.entrySet().stream().map(e -> line(e.getKey(), e.getValue())).toList(), found);
    }

    @Nullable
    private static Fraction money(@Nullable Funds funds) {
        return funds == null ? null : funds.money();
    }

    /** How many things of this value the merchant can still pay for, with the goods on the table. */
    private long payable(Fraction value) {
        if (funds == null || value.signum() <= 0) return Long.MAX_VALUE;
        Fraction open = funds.money().minus(plan.sold().minus(plan.bought()));
        return open.signum() <= 0 ? 0 : open.dividedBy(value).floor();
    }

    /** The merchant has too little money. That is no reason to put nothing on the table: goods can follow. */
    private static boolean isAboutFunds(TradeReason reason) {
        return reason == TradeReason.FUNDS_EMPTY || reason == TradeReason.FUNDS_TOO_MUCH;
    }

    /** Can the table be settled like this? If money is missing already, it is enough not to need more. */
    private boolean improves(int offer, List<Portion> more) {
        TradePlan then = planWith(offer, more);
        return then.reason().ok() || isAboutFunds(then.reason()) || then.reason() == TradeReason.NOT_ENOUGH_MONEY && plan.reason() == TradeReason.NOT_ENOUGH_MONEY
            && then.missing().compareTo(plan.missing()) <= 0;
    }

    /**
     * What the merchant can use an item for. Only open offers with stock count.
     *
     * @param buys   offers that pay money for it, the best one first
     * @param swaps  offers that take it for goods, alone or together with money or another item
     * @param closed such offers that are locked or without stock
     * @param found  the merchant also buys it as a found item
     */
    public record Demand(List<Integer> buys, List<Integer> swaps, List<Integer> closed, boolean found) {
        private static final Demand NONE = new Demand(List.of(), List.of(), List.of(), false);

        public boolean isEmpty() {
            return buys.isEmpty() && swaps.isEmpty() && !found;
        }

        /** The offers to point at; closed ones only if there is no other. */
        public Set<Integer> offers() {
            return Stream.of(found ? List.of(FOUND) : List.<Integer>of(), buys, swaps, isEmpty() ? closed : List.<Integer>of()).flatMap(List::stream).collect(Collectors.toSet());
        }
    }

    public Demand demand(int slot) {
        return demand(left.get(slot));
    }

    /** The same for an item that is not in the inventory right now. */
    public Demand demand(ItemStack stack) {
        if (stack.isEmpty() || currency.pays(stack)) return Demand.NONE;
        List<Integer> fitting = IntStream.range(0, offers.size()).filter(i -> takes(i, stack) > 0).boxed().toList();
        List<Integer> buys = fitting.stream().filter(i -> isOpen(i) && paysMoney(i))
            .sorted(Comparator.<Integer, Fraction>comparing(i -> terms(i).balanceFor(1)).reversed()).toList();
        List<Integer> swaps = fitting.stream().filter(i -> isOpen(i) && !paysMoney(i)).toList();
        return new Demand(buys, swaps, fitting.stream().filter(i -> !isOpen(i)).toList(), worth(stack) != null);
    }

    /** Only money, so the one that pays the most is always the right one. For things the player has to choose. */
    private boolean paysMoney(int offer) {
        return terms(offer).goods().isEmpty();
    }

    private boolean isOpen(int offer) {
        return available(offer) > 0 && !info(offer).isLocked();
    }

    /** How many of this item one bundle of an offer takes, 0 if it does not take the item. */
    private int takes(int offer, ItemStack stack) {
        OfferTerms terms = terms(offer);
        if (terms.itemsA() > 0 && terms.accepts(true, stack)) return terms.itemsA();
        return terms.itemsB() > 0 && terms.accepts(false, stack) ? terms.itemsB() : 0;
    }

    /** Does this offer ask for such an item? */
    public boolean asksFor(int offer, ItemStack stack) {
        return offer == FOUND ? worth(stack) != null : !stack.isEmpty() && !currency.pays(stack) && takes(offer, stack) > 0;
    }

    /** Does this offer ask for anything but money? */
    public boolean asksForItems(int offer) {
        return offer == FOUND || isWanted(offer) || terms(offer).itemsA() + terms(offer).itemsB() > 0;
    }

    /**
     * Offers the items in this slot where they bring the most money, otherwise for goods. As a found item, and for its properties, only exactly this stack is offered.
     *
     * @param most    not more of them than this
     * @param step    only the smallest step: one bundle, or one piece where any number is possible
     * @param pinned  the offer whose items are shown, that is what the player means then; {@link #FOUND} or less for none
     * @param asFound the player looks at the values of found items, so that is what is meant
     * @return null if there is nothing to do or the player has to choose between several goods
     */
    @Nullable
    public Attempt use(int slot, int most, boolean step, boolean asFound, int pinned) {
        Demand demand = demand(slot);
        if (isWanted(pinned) && demand.offers().contains(pinned)) return use(slot, pinned, most, step);
        List<Integer> wanted = Stream.concat(demand.buys().stream(), demand.swaps().stream()).filter(this::isWanted).toList();
        // Every one of these pays something else for reasons of its own, so with more than one the player decides.
        if (!wanted.isEmpty() && !asFound) return demand.buys().size() + demand.swaps().size() + (demand.found() ? 1 : 0) > 1 ? null : use(slot, wanted.getFirst(), most, step);
        if (demand.found() && !demand.swaps().isEmpty() && demand.buys().isEmpty() && !asFound) return null;
        if (demand.found() && (asFound || demand.buys().isEmpty() || worth(left.get(slot)).value().compareTo(terms(demand.buys().getFirst()).balanceFor(1)) > 0)) return use(slot, FOUND, most, step);
        List<Integer> candidates = !demand.buys().isEmpty() ? demand.buys() : demand.swaps().size() == 1 ? demand.swaps() : List.of();
        Attempt refused = null;
        for (int offer : candidates) {
            Attempt attempt = use(slot, offer, most, step);
            if (attempt.reason().ok()) return attempt;
            if (refused == null) refused = attempt;
        }
        return refused;
    }

    /**
     * The same for exactly this offer. A bundle that was begun is filled up with identical items of other slots, but no further one begins with them: the other stacks are for other clicks.
     */
    public Attempt use(int slot, int offer, int most, boolean step) {
        if (offer == FOUND) return foundItem(slot, step ? 1 : most);
        if (isWanted(offer)) return piece(slot, offer, step ? 1 : most);
        Clicked clicked = new Clicked(slot, left.get(slot).copy());
        if (isSingle(offer)) return step ? pieces(offer, clicked, 1) : mostPieces(offer, clicked, most);
        return step ? one(offer, clicked) : most(offer, clicked, Math.max(1, most / Math.max(1, takes(offer, clicked.like()))));
    }

    /** So many pieces belong to the smallest step of an offer. */
    public int step(int offer, ItemStack stack) {
        return offer == FOUND || isWanted(offer) || isSingle(offer) ? 1 : Math.max(1, takes(offer, stack));
    }

    /** Exactly this item for an offer that takes everything with certain properties. More than one piece only as far as the merchant can pay for it. */
    private Attempt piece(int slot, int offer, int most) {
        ItemStack stack = left.get(slot).copyWithCount(1);
        Clicked clicked = new Clicked(slot, stack);
        OfferTerms terms = terms(offer);
        if (info(offer).isLocked()) return Attempt.refused(offer, TradeReason.LOCKED, clicked);
        if (available(offer) <= 0) return Attempt.refused(offer, TradeReason.SOLD_OUT, clicked);
        long room = room(offer);
        if (room <= 0) return Attempt.refused(offer, TradeReason.NOT_ENOUGH_STOCK, clicked);
        if (pieces(offer) == 0 && chosen.size() >= TradeRequest.MAX_LINES) return Attempt.refused(offer, TradeReason.AMOUNT_TOO_LARGE, clicked);
        if (most > 1 && payable(terms.balance()) < Long.MAX_VALUE) {
            room = Math.min(room, terms.single() ? payable(terms.balanceFor(1)) : payable(terms.balance()) * terms.bundle() - pieces(offer) % terms.bundle());
            if (room <= 0) return Attempt.refused(offer, TradeReason.FUNDS_EMPTY, clicked);
        }
        return new Attempt(offer, TradeReason.OK, Collections.nCopies((int) Math.min(room, Math.min(most, left.get(slot).getCount())), new Portion(1, List.of(new Part(new SlotUse(slot, 1, stack), stack)))), clicked);
    }

    /** Null if the merchant does not buy what is in this slot. */
    @Nullable
    private Attempt foundItem(int slot, int most) {
        ItemStack stack = left.get(slot).copyWithCount(1);
        Worth worth = worth(stack);
        if (worth == null) return null;
        foundWorth.put(stack, worth);
        long payable = most > 1 ? payable(worth.value()) : Long.MAX_VALUE;
        if (payable == 0) return Attempt.refused(FOUND, TradeReason.FUNDS_EMPTY, new Clicked(slot, stack));
        return new Attempt(FOUND, TradeReason.OK, Collections.nCopies((int) Math.min(payable, Math.min(most, left.get(slot).getCount())), new Portion(1, List.of(new Part(new SlotUse(slot, 1, stack), stack)))), new Clicked(slot, stack));
    }

    public void put(Attempt attempt) {
        if (attempt.portions().isEmpty()) return;
        if (attempt.offer() == FOUND) {
            foundChosen.addAll(attempt.portions());
            calculate();
            return;
        }
        chosen.computeIfAbsent(attempt.offer(), i -> new ArrayList<>()).addAll(attempt.portions());
        calculate();
    }

    // ---------------------------------------------------------------- taking back

    /** Takes back one bundle (the last one with this item), or everything of it. */
    public void takeBack(Entry entry, boolean all) {
        if (entry.offer() == FOUND) {
            int slot = found.get(entry.line() - lines.size()).use().slot();
            for (int i = foundChosen.size() - 1; i >= 0; i--) {
                if (foundChosen.get(i).parts().getFirst().use().slot() != slot) continue;
                foundChosen.remove(i);
                if (!all) break;
            }
            calculate();
            return;
        }
        List<Portion> portions = chosen.get(entry.offer());
        if (portions == null) return;
        int open = terms(entry.offer()).single() ? Math.min(terms(entry.offer()).bundle(), pieces(entry.offer())) : 0;
        if (open > 0 && !all) { // a click may have put any number there: always one bundle less, like it was put down
            while (open-- > 0 && takePiece(portions, entry)) {}
        } else for (int i = portions.size() - 1; i >= 0; i--) {
            if (entry.given() && !portions.get(i).has(entry.stack())) continue;
            portions.remove(i);
            if (!all) break;
        }
        if (portions.isEmpty()) chosen.remove(entry.offer());
        calculate();
    }

    /** Takes back a single piece, if this offer can be traded like that. */
    public void takePieceBack(Entry entry) {
        List<Portion> portions = chosen.get(entry.offer());
        if (entry.offer() == FOUND || portions == null || !isSingle(entry.offer())) {
            takeBack(entry, false);
            return;
        }
        takePiece(portions, entry);
        if (portions.isEmpty()) chosen.remove(entry.offer());
        calculate();
    }

    private static boolean takePiece(List<Portion> portions, Entry entry) {
        for (int i = portions.size() - 1; i >= 0; i--) {
            if (entry.given() && !portions.get(i).has(entry.stack())) continue;
            Portion less = portions.get(i).less(entry.given() ? entry.stack() : null);
            if (less.pieces() > 0) portions.set(i, less);
            else portions.remove(i);
            return true;
        }
        return false;
    }

    public void clear() {
        chosen.clear();
        foundChosen.clear();
        foundWorth.clear();
        incomplete = false;
        calculate();
    }
}

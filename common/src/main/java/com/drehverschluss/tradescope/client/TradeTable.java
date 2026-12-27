package com.drehverschluss.tradescope.client;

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
import com.drehverschluss.tradescope.trade.TradeLine;
import com.drehverschluss.tradescope.trade.TradePlan;
import com.drehverschluss.tradescope.trade.TradeReason;
import com.drehverschluss.tradescope.trade.UsualAmounts;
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

    /** Items of one bundle, remembered with what was in the slot. */
    private record Part(SlotUse use, ItemStack stack) {}

    /**
     * One place on the table.
     *
     * @param offer {@link #FOUND} for a found item
     * @param line  position of the offer among the lines of the trade, found items come after all lines
     * @param given an item the player gives (otherwise goods)
     */
    public record Entry(int offer, int line, ItemStack stack, long count, boolean given) {}

    /** What a click would put on the table; no bundles if refused. */
    public record Attempt(int offer, TradeReason reason, List<List<Part>> bundles, @Nullable Clicked clicked) {
        private static Attempt refused(int offer, TradeReason reason, @Nullable Clicked clicked) {
            return new Attempt(offer, reason, List.of(), clicked);
        }
    }

    /** How much one click takes: one bundle, half of the stack (at least one bundle), or as much as possible. */
    public enum Amount { ONE, HALF, MOST }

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
    private final Currency currency;
    private final Map<Integer, List<List<Part>>> chosen = new LinkedHashMap<>();
    /** Found items, one piece each. They only get here by a click of the player on this very item. */
    private final List<List<Part>> foundChosen = new ArrayList<>();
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
    private boolean fundsChanged;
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
        currency = stall ? Currency.STALL : Currency.current();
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
        } else if (!fundsChanged && newKnown == known && newFitting == fitting && inventory.size() == newInventory.size() && IntStream.range(0, inventory.size()).allMatch(i -> ItemStack.matches(inventory.get(i), newInventory.get(i)))) {
            return true;
        }
        fundsChanged = false;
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
            else view.add(new WantedOffer(from.get(i), infos.get(i).wanted().get().left(), stack -> fits((long) offer, stack)));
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
        return offer >= 0 && offer < offers.size() && (offers.get(offer) instanceof WantedOffer || offers.get(offer) instanceof ExactOffer exact && exact.isMatching());
    }

    private void valuesChanged(ClientFound.Known now) {
        known = now;
        foundChosen.removeIf(bundle -> {
            ItemStack stack = bundle.getFirst().stack();
            Worth worth = known.worth(stack);
            if (worth != null) foundWorth.put(stack, worth);
            return worth == null && (known.picture().isEmpty() || inventory.stream().anyMatch(there -> ItemStack.isSameItemSameComponents(there, stack)));
        });
    }

    /** The owner works at the stall while others trade: what has not changed stays on the table, wherever its row is now. False if something is gone. */
    private boolean follow(MerchantOffers now) {
        Map<Long, Integer> places = new HashMap<>();
        for (int i = 0; i < now.size(); i++) places.put(((ExactOffer) now.get(i)).mark(), i);
        Map<Integer, List<List<Part>>> before = new LinkedHashMap<>(chosen);
        chosen.clear();
        before.forEach((offer, bundles) -> {
            Integer place = places.get(((ExactOffer) offers.get(offer)).mark());
            if (place != null) chosen.put(place, bundles);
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
     * Follows the chosen items to the slots they are in now: exactly the same item with the same data, first in its old slot. A
     * bundle that cannot be found completely keeps its old slots or is dropped.
     */
    private ItemStack findAgain(boolean drop) {
        int[] free = inventory.stream().mapToInt(ItemStack::getCount).toArray();
        Set<Part> settled = Collections.newSetFromMap(new IdentityHashMap<>());
        List<List<List<Part>>> all = new ArrayList<>(chosen.values());
        all.add(foundChosen);
        for (List<List<Part>> bundles : all) for (List<Part> bundle : bundles) for (Part part : bundle) {
            int slot = part.use().slot();
            if (!holds(slot, part) || free[slot] < part.use().count()) continue;
            free[slot] -= part.use().count();
            settled.add(part);
        }
        ItemStack missing = ItemStack.EMPTY;
        for (List<List<Part>> bundles : all) for (int i = 0; i < bundles.size(); i++) {
            List<Part> bundle = bundles.get(i);
            if (settled.containsAll(bundle)) continue;
            int[] rest = free.clone();
            List<Part> found = new ArrayList<>();
            ItemStack lost = ItemStack.EMPTY;
            for (Part part : bundle) {
                if (settled.contains(part)) found.add(part);
                else if (!find(part, rest, found)) lost = part.stack();
            }
            if (lost.isEmpty()) {
                free = rest;
                bundles.set(i, found);
                continue;
            }
            if (missing.isEmpty()) missing = lost;
            if (!drop) continue;
            for (Part part : bundle) if (settled.contains(part)) free[part.use().slot()] += part.use().count();
            bundles.remove(i--);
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
        left = new InventoryDraft(inventory);
        Map<Integer, TradePlan.Found> bySlot = new LinkedHashMap<>();
        for (List<Part> bundle : foundChosen) {
            Part part = bundle.getFirst();
            bySlot.merge(part.use().slot(), new TradePlan.Found(part.use(), foundWorth.get(part.stack()).value()), (a, b) -> new TradePlan.Found(new SlotUse(a.use().slot(), a.use().count() + b.use().count(), a.use().item()), a.value()));
        }
        found = List.copyOf(bySlot.values());
        Stream.concat(lines.stream().flatMap(line -> line.slots().stream()), foundUses().stream()).forEach(use -> {
            ItemStack stack = left.get(use.slot());
            if (ItemStack.isSameItemSameComponents(stack, use.item())) left.take(use.slot(), Math.min(use.count(), stack.getCount()));
        });
        if (chosen.keySet().stream().anyMatch(offer -> isWanted(offer) && terms(offer).itemsB() > 0)) lines = withSeconds();
        else seconds.clear();
        plan = TradePlan.create(currency, offers, locked(), limits(), money(funds), inventory, lines, found);
        usual = UsualAmounts.of(currency, offers, lines, found, plan);
        version++;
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

    /** All bundles of one offer as one line: first all items for the first cost, then those for the second one. */
    private TradeLine line(int offer, List<List<Part>> bundles) {
        OfferTerms terms = terms(offer);
        Map<Integer, SlotUse> first = new LinkedHashMap<>(), second = new LinkedHashMap<>();
        for (List<Part> bundle : bundles) {
            int open = isWanted(offer) ? 1 : terms.itemsA();
            for (Part part : bundle) {
                SlotUse use = part.use();
                (open > 0 ? first : second).merge(use.slot(), use, (a, b) -> new SlotUse(a.slot(), a.count() + b.count(), a.item()));
                open -= use.count();
            }
        }
        return TradeLine.of(offer, offers.get(offer), isWanted(offer) ? bundles.size() : bundles.size() * terms.bundle(), Stream.concat(first.values().stream(), second.values().stream()).toList());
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

    /** Pieces that can still be added for this offer. Offers about the same goods share what is left. */
    private long room(int offer) {
        long bundle = isWanted(offer) ? terms(offer).bundle() : 1;
        Limit limit = info(offer).limit().orElse(null);
        if (limit == null) return terms(offer).stock() * bundle - bundles(offer);
        long used = 0, least = limit.pieces();
        for (int other : chosen.keySet()) {
            Limit its = info(other).limit().orElse(limit);
            if (its.pool() != limit.pool()) continue;
            used += (long) bundles(other) * (isWanted(other) ? 1 : its.bundle());
            least = Math.min(least, its.pieces());
        }
        return isWanted(offer) ? least / bundle * bundle - used : (least - used) / limit.bundle();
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
        Stream<ItemStack> matching = chosen.entrySet().stream().filter(one -> isWanted(one.getKey())).flatMap(one -> one.getValue().stream()).map(piece -> piece.getFirst().stack()).filter(stack -> {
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
        return isWanted(offer) ? (bundle - pieces(offer) % bundle) % bundle : 0;
    }

    private int pieces(int offer) {
        return chosen.getOrDefault(offer, List.of()).size();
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
        return currency.owned(new InventoryDraft(inventory));
    }

    /** Experience the merchant gets for this trade. */
    public int experience() {
        return chosen.entrySet().stream().mapToInt(e -> offers.get(e.getKey()).getXp() * trades(e.getKey())).sum();
    }

    /** Items the player gives. The money is not listed, it is part of the settlement. */
    public List<Entry> given() {
        List<Entry> entries = new ArrayList<>();
        int line = 0;
        for (Map.Entry<Integer, List<List<Part>>> e : chosen.entrySet()) {
            int from = entries.size();
            for (List<Part> bundle : Stream.concat(e.getValue().stream(), Stream.ofNullable(seconds.get(e.getKey()))).toList()) for (Part part : bundle) {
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
        for (Map.Entry<Integer, List<List<Part>>> e : chosen.entrySet()) {
            for (ItemStack goods : terms(e.getKey()).goods()) entries.add(new Entry(e.getKey(), line, goods, (long) goods.getCount() * trades(e.getKey()), false));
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
            long owned = IntStream.range(0, left.size())
                .filter(i -> !left.get(i).isEmpty() && (clicked != null && clicked.slot() == i || !ItemPicker.isProtected(currency, i, left.get(i))) && terms.accepts(first, left.get(i)))
                .mapToLong(i -> left.get(i).getCount()).sum();
            if (owned < needed) return new Need(first ? terms.offer().getCostA() : terms.offer().getCostB(), needed, owned);
        }
        return null;
    }

    // ---------------------------------------------------------------- putting something on the table

    private int bundles(int offer) {
        return chosen.getOrDefault(offer, List.of()).size();
    }

    /** Whole trades of an offer on the table. */
    private int trades(int offer) {
        return isWanted(offer) ? bundles(offer) / terms(offer).bundle() : bundles(offer);
    }

    @Nullable
    private TradeReason refusal(int offer, OfferTerms terms) {
        if (info(offer).isLocked()) return TradeReason.LOCKED;
        if (terms.stock() <= 0) return TradeReason.SOLD_OUT;
        if (room(offer) <= 0) return TradeReason.NOT_ENOUGH_STOCK;
        return bundles(offer) == 0 && chosen.size() >= TradeRequest.MAX_LINES ? TradeReason.AMOUNT_TOO_LARGE : null;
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
        ItemPicker.Pick pick = pick(terms, leftCopy(), clicked);
        return pick.reason().ok() ? new Attempt(offer, TradeReason.OK, List.of(parts(pick)), clicked) : Attempt.refused(offer, pick.reason(), clicked);
    }

    /** As many bundles as stock, items, money and room allow. */
    public Attempt most(int offer, @Nullable Clicked clicked) {
        long payable = payable(terms(offer).balance());
        TradeReason refusal = refusal(offer, terms(offer));
        return payable == 0 && refusal == null ? Attempt.refused(offer, TradeReason.FUNDS_EMPTY, clicked) : most(offer, clicked, (int) Math.min(MAX_BUNDLES, payable));
    }

    /** The same, but not more than this. */
    private Attempt most(int offer, @Nullable Clicked clicked, int atMost) {
        OfferTerms terms = terms(offer);
        TradeReason refusal = refusal(offer, terms);
        if (refusal != null) return Attempt.refused(offer, refusal, clicked);
        long limit = Math.min(atMost, room(offer));
        if (terms.balance().signum() < 0) {
            Fraction funds = currency.owned(left).plus(plan.balance());
            limit = funds.signum() < 0 ? 0 : Math.min(limit, funds.dividedBy(terms.balance().negate()).floor());
            if (limit == 0) return Attempt.refused(offer, TradeReason.NOT_ENOUGH_MONEY, clicked);
        }

        InventoryDraft rest = leftCopy();
        List<List<Part>> bundles = new ArrayList<>();
        TradeReason reason = TradeReason.OK;
        while (bundles.size() < limit) {
            ItemPicker.Pick pick = pick(terms, rest, clicked);
            reason = pick.reason();
            if (!reason.ok()) break;
            bundles.add(parts(pick));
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

    private TradePlan planWith(int offer, List<List<Part>> more) {
        Map<Integer, List<List<Part>>> all = new LinkedHashMap<>(chosen);
        all.merge(offer, more, (a, b) -> Stream.concat(a.stream(), b.stream()).toList());
        return TradePlan.create(currency, offers, locked(), limits(), money(funds), inventory, all.entrySet().stream().map(e -> line(e.getKey(), e.getValue())).toList(), found);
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
    private boolean improves(int offer, List<List<Part>> more) {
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
        ItemStack stack = left.get(slot);
        if (stack.isEmpty() || currency.isMoney(stack)) return Demand.NONE;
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
        return terms(offer).stock() > 0 && !info(offer).isLocked();
    }

    /** How many of this item one bundle of an offer takes, 0 if it does not take the item. */
    private int takes(int offer, ItemStack stack) {
        OfferTerms terms = terms(offer);
        if (terms.itemsA() > 0 && terms.accepts(true, stack)) return terms.itemsA();
        return terms.itemsB() > 0 && terms.accepts(false, stack) ? terms.itemsB() : 0;
    }

    /**
     * Uses the item in this slot first, then identical ones: sells it for as much money as possible, otherwise swaps it. As a found item, and for its properties, only the clicked
     * stack is sold.
     *
     * @param pinned  the offer whose items are shown, that is what a click means then; {@link #FOUND} or less for none
     * @param asFound the player looks at the values of found items, so that is what a click means
     * @return null if there is nothing to do or the player has to choose between several goods
     */
    @Nullable
    public Attempt use(int slot, Demand demand, Amount amount, boolean asFound, int pinned) {
        if (isWanted(pinned) && demand.offers().contains(pinned)) return piece(slot, pinned, amount);
        List<Integer> wanted = Stream.concat(demand.buys().stream(), demand.swaps().stream()).filter(this::isWanted).toList();
        // Every one of these pays something else for reasons of its own, so with more than one the player decides.
        if (!wanted.isEmpty() && !asFound) return demand.buys().size() + demand.swaps().size() + (demand.found() ? 1 : 0) > 1 ? null : piece(slot, wanted.getFirst(), amount);
        if (demand.found() && !demand.swaps().isEmpty() && demand.buys().isEmpty() && !asFound) return null;
        if (demand.found() && (asFound || demand.buys().isEmpty() || worth(left.get(slot)).value().compareTo(terms(demand.buys().getFirst()).balanceFor(1)) > 0)) return foundItem(slot, amount);
        List<Integer> candidates = !demand.buys().isEmpty() ? demand.buys() : demand.swaps().size() == 1 ? demand.swaps() : List.of();
        Clicked clicked = new Clicked(slot, left.get(slot).copy());
        Attempt refused = null;
        for (int offer : candidates) {
            Attempt attempt = switch (amount) {
                case ONE -> one(offer, clicked);
                case HALF -> most(offer, clicked, Math.max(1, Math.ceilDiv(clicked.like().getCount(), 2) / takes(offer, clicked.like())));
                case MOST -> most(offer, clicked);
            };
            if (attempt.reason().ok()) return attempt;
            if (refused == null) refused = attempt;
        }
        return refused;
    }

    /** Exactly this item for an offer that takes everything with certain properties. */
    public Attempt piece(int slot, int offer, Amount amount) {
        ItemStack stack = left.get(slot).copyWithCount(1);
        Clicked clicked = new Clicked(slot, stack);
        OfferTerms terms = terms(offer);
        if (info(offer).isLocked()) return Attempt.refused(offer, TradeReason.LOCKED, clicked);
        if (terms.stock() <= 0) return Attempt.refused(offer, TradeReason.SOLD_OUT, clicked);
        long room = room(offer);
        if (room <= 0) return Attempt.refused(offer, TradeReason.NOT_ENOUGH_STOCK, clicked);
        if (bundles(offer) == 0 && chosen.size() >= TradeRequest.MAX_LINES) return Attempt.refused(offer, TradeReason.AMOUNT_TOO_LARGE, clicked);
        if (amount == Amount.MOST && payable(terms.balance()) < Long.MAX_VALUE) {
            room = Math.min(room, payable(terms.balance()) * terms.bundle() - bundles(offer) % terms.bundle());
            if (room <= 0) return Attempt.refused(offer, TradeReason.FUNDS_EMPTY, clicked);
        }
        return new Attempt(offer, TradeReason.OK, Collections.nCopies((int) Math.min(room, count(slot, amount)), List.of(new Part(new SlotUse(slot, 1, stack), stack))), clicked);
    }

    private int count(int slot, Amount amount) {
        int count = left.get(slot).getCount();
        return switch (amount) {
            case ONE -> 1;
            case HALF -> Math.ceilDiv(count, 2);
            case MOST -> count;
        };
    }

    /** Null if the merchant does not buy what is in this slot. */
    @Nullable
    public Attempt foundItem(int slot, Amount amount) {
        ItemStack stack = left.get(slot).copyWithCount(1);
        Worth worth = worth(stack);
        if (worth == null) return null;
        foundWorth.put(stack, worth);
        long payable = amount == Amount.MOST ? payable(worth.value()) : Long.MAX_VALUE;
        if (payable == 0) return Attempt.refused(FOUND, TradeReason.FUNDS_EMPTY, new Clicked(slot, stack));
        return new Attempt(FOUND, TradeReason.OK, Collections.nCopies((int) Math.min(payable, count(slot, amount)), List.of(new Part(new SlotUse(slot, 1, stack), stack))), new Clicked(slot, stack));
    }

    public void put(Attempt attempt) {
        if (attempt.bundles().isEmpty()) return;
        if (attempt.offer() == FOUND) {
            foundChosen.addAll(attempt.bundles());
            calculate();
            return;
        }
        chosen.computeIfAbsent(attempt.offer(), i -> new ArrayList<>()).addAll(attempt.bundles());
        calculate();
    }

    // ---------------------------------------------------------------- taking back

    /** Takes back one bundle (the last one with this item), or everything of it. */
    public void takeBack(Entry entry, boolean all) {
        if (entry.offer() == FOUND) {
            int slot = found.get(entry.line() - lines.size()).use().slot();
            for (int i = foundChosen.size() - 1; i >= 0; i--) {
                if (foundChosen.get(i).getFirst().use().slot() != slot) continue;
                foundChosen.remove(i);
                if (!all) break;
            }
            calculate();
            return;
        }
        List<List<Part>> bundles = chosen.get(entry.offer());
        if (bundles == null) return;
        for (int i = bundles.size() - 1; i >= 0; i--) {
            if (entry.given() && bundles.get(i).stream().noneMatch(part -> ItemStack.isSameItemSameComponents(part.stack(), entry.stack()))) continue;
            bundles.remove(i);
            if (!all) break;
        }
        if (bundles.isEmpty()) chosen.remove(entry.offer());
        calculate();
    }

    public void clear() {
        chosen.clear();
        foundChosen.clear();
        foundWorth.clear();
        incomplete = false;
        calculate();
    }
}

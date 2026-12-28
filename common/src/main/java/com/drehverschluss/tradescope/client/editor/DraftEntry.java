package com.drehverschluss.tradescope.client.editor;

import java.math.RoundingMode;
import java.math.BigDecimal;
import com.drehverschluss.tradescope.trade.Fraction;
import com.drehverschluss.tradescope.trade.Currency;
import com.drehverschluss.tradescope.client.ClientMysteries;
import com.drehverschluss.tradescope.client.TagNames;
import com.drehverschluss.tradescope.mystery.Mystery;
import com.drehverschluss.tradescope.mystery.MysteryData;
import com.drehverschluss.tradescope.mystery.MysteryGoods;
import com.drehverschluss.tradescope.network.MysteryShelf;
import com.drehverschluss.tradescope.trader.DraftReader;
import com.drehverschluss.tradescope.trader.EditorFile.Sample;
import com.drehverschluss.tradescope.trader.TraderEntry;
import com.drehverschluss.tradescope.trader.TraderEntry.Goods;
import com.drehverschluss.tradescope.trade.WantedIcon;
import com.drehverschluss.tradescope.trader.VillagerKinds;
import com.drehverschluss.tradescope.wanted.Wanted;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import javax.annotation.Nullable;
import net.minecraft.Util;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.trading.ItemCost;

/**
 * One entry in the editor. It is the JSON of the file, every change changes just that one value, so nothing the editor does not know
 * gets lost. A value that is set back to what it was is written exactly as before.
 */
public final class DraftEntry {
    public enum Kind {
        ITEM,
        /** All or one of the items of a tag. The item stays, everything else can be changed. */
        TAG,
        /** A random offer of the game. The item stays. */
        ORIGINAL,
        /** Everything with certain properties. */
        MATCHING,
        /** Mystery goods. What is in them is said at the item itself, here they only get a price. */
        MYSTERY,
        /** Cannot be read. It stays in the file as it is, or goes as a whole. */
        BROKEN
    }

    public static final int MAX_PRICE = 64, MAX_LIMIT = 1_000_000;
    private static final int TAG_MILLIS = 1000;
    private static final List<String> CHANCES = List.of("rare", "normal", "often");

    private final Draft draft;
    private final boolean buys;
    private JsonElement json;
    /** As it stands in the file, null for something new. */
    @Nullable
    private final JsonElement saved;
    /** The name offers of this entry have now, null if there cannot be any. */
    @Nullable
    final String savedId;
    @Nullable
    private final Component rejected;
    /** The player has decided that it costs no emeralds. */
    private boolean swap;

    private Kind kind;
    @Nullable
    private TraderEntry read;
    @Nullable
    private Component problem;
    /** Every item without any condition: that is only unfinished. */
    private boolean everything;
    /** The example the conditions were made with. No file has it, it is only there as long as the window is open. */
    private ItemStack sample = ItemStack.EMPTY;

    DraftEntry(Draft draft, boolean buys, JsonElement json, boolean inFile, @Nullable String savedId, @Nullable Component rejected) {
        this.draft = draft;
        this.buys = buys;
        this.json = json;
        this.saved = inFile ? json.deepCopy() : null;
        this.savedId = savedId;
        this.rejected = rejected;
        refresh();
        swap = !buys && kind != Kind.ORIGINAL && read != null && !read.extra().isEmpty() && !object().has("price");
    }

    /** New goods: the item and its count, and no price yet. */
    static DraftEntry of(Draft draft, boolean buys, JsonObject item) {
        return new DraftEntry(draft, buys, item, false, null, null);
    }

    private JsonObject object() {
        return (JsonObject) json;
    }

    void refresh() {
        read = null;
        problem = null;
        everything = false;
        kind = Kind.BROKEN;
        JsonElement check = json;
        // Without a price it is unfinished, not wrong.
        if (json instanceof JsonObject object && !object.has("price") && !object.has("original") && !(object.get("mystery") instanceof JsonObject)) (check = object.deepCopy()).getAsJsonObject().addProperty("price", 1);
        DraftReader.Reading reading = DraftReader.readEntry(draft.registries, draft.file.trader(), check, buys);
        if (reading.entries().isEmpty() && check != json) reading = DraftReader.readEntry(draft.registries, draft.file.trader(), check = json, buys); // two things to give and no price
        read = reading.entries().get(check);
        if (read == null && check instanceof JsonObject object && object.has("match") && object.get("match").equals(new JsonPrimitive(Wanted.EVERYTHING))) {
            JsonObject other = object.deepCopy(), with = other.get("with") instanceof JsonObject before ? before : new JsonObject();
            with.add("minecraft:custom_data", new JsonPrimitive(true));
            other.add("with", with);
            if (!other.has("price")) other.addProperty("price", 1);
            read = DraftReader.readEntry(draft.registries, draft.file.trader(), other, buys).entries().get(other);
            everything = read != null;
        }
        if (read == null) problem = reading.rejected().get(check);
        else if (rejected != null && check == json && json.equals(saved)) problem = rejected;
        else kind = switch (read.goods()) {
            case Goods.Single single -> Kind.ITEM;
            case Goods.Tag tag -> Kind.TAG;
            case Goods.Original original -> Kind.ORIGINAL;
            case Goods.Matching matching -> Kind.MATCHING;
            case Goods.Hidden hidden -> hidden.template() != null ? Kind.MYSTERY : Kind.ORIGINAL; // with a content of its own in this file it stays as it is
        };
    }

    /** What it looks like in the list, null if it is a usual item. */
    @Nullable
    public WantedIcon icon() {
        return read != null && read.goods() instanceof Goods.Matching matching ? matching.wanted().icon(read.icon().item(), read.icon().style()) : null;
    }

    /** The conditions, null if there are none. */
    @Nullable
    public Wanted wanted() {
        return read != null && read.goods() instanceof Goods.Matching matching && !everything ? matching.wanted() : null;
    }

    /** Can it be bought because of its properties? */
    public boolean canMatch() {
        return buys && (kind == Kind.ITEM || kind == Kind.MATCHING);
    }

    /** The conditions to change. A usual item begins with itself and nothing else. */
    public MatchDraft match() {
        if (kind != Kind.MATCHING) return new MatchDraft(draft.registries, new JsonObject(), stack(), ItemStack.EMPTY, null);
        ItemStack picture = read.icon().item();
        ItemStack sample = !this.sample.isEmpty() ? this.sample : !picture.isEmpty() && read.goods() instanceof Goods.Matching matching && matching.wanted().items().anyMatch(picture::is) ? picture : matching(read).filter(stack -> !everything).orElse(ItemStack.EMPTY);
        return new MatchDraft(draft.registries, object(), sample, picture, read.icon().style());
    }

    private static java.util.Optional<ItemStack> matching(TraderEntry read) {
        return ((Goods.Matching) read.goods()).wanted().isEverything() ? java.util.Optional.empty() : ((Goods.Matching) read.goods()).wanted().items().findFirst().map(ItemStack::new);
    }

    /** Takes over what was chosen; count, price and stock stay. */
    public void setMatch(MatchDraft match) {
        JsonObject changed = object().deepCopy();
        match.write(changed);
        sample = match.sample();
        json = saved != null && changed.equals(saved) ? saved.deepCopy() : changed;
        refresh();
    }

    public Kind kind() {
        return kind;
    }

    public boolean buys() {
        return buys;
    }

    JsonElement json() {
        return json;
    }

    boolean hasSameGoods(DraftEntry other) {
        return read != null && other.read != null && buys == other.buys && read.goods().equals(other.read.goods());
    }

    /** Is this still about what it was in the file? A lock counts for the name whatever is behind it. */
    boolean keepsId() {
        return savedId != null && json instanceof JsonObject object && (object.has("requires") || saved instanceof JsonObject before
            && java.util.Objects.equals(object.get("item"), before.get("item")) && java.util.Objects.equals(object.get("components"), before.get("components"))
            && java.util.Objects.equals(object.get("tag"), before.get("tag")) && java.util.Objects.equals(object.get("original"), before.get("original")) && java.util.Objects.equals(object.get("mystery"), before.get("mystery")));
    }

    // ---------------------------------------------------------------- what it is

    /** The item to show, with its count; empty if it cannot be read. For a tag one after the other. */
    public ItemStack stack() {
        if (read == null) return ItemStack.EMPTY;
        return switch (read.goods()) {
            case Goods.Single single -> new ItemStack(single.item(), read.count(), single.data());
            case Goods.Tag tag -> {
                List<Holder<net.minecraft.world.item.Item>> items = BuiltInRegistries.ITEM.getTag(tag.tag()).stream().flatMap(HolderSet::stream).toList();
                yield items.isEmpty() ? ItemStack.EMPTY : new ItemStack(items.get((int) (Util.getMillis() / TAG_MILLIS % items.size())), read.count(), tag.data());
            }
            case Goods.Original original -> sample() == null ? ItemStack.EMPTY : sample().item();
            case Goods.Matching matching -> matching.wanted().icon(read.icon().item(), read.icon().style()).now().copyWithCount(read.count());
            case Goods.Hidden hidden -> shelf() != null ? ClientMysteries.item(shelf()) : read.closed(draft.file.trader());
        };
    }

    /** What the server says about these mystery goods, null if it does not know them (any more). */
    @Nullable
    private MysteryShelf.Entry shelf() {
        return mystery().isEmpty() ? null : ClientMysteries.find(mystery());
    }

    /** The id of the mystery goods, empty for anything else. */
    public String mystery() {
        return read != null && read.goods() instanceof Goods.Hidden hidden && hidden.template() != null ? hidden.template().toString() : "";
    }

    /** Other goods with the same price, for example a copy that was just made of them. */
    public void setMystery(String goods) {
        if (kind != Kind.MYSTERY) return;
        object().addProperty("mystery", goods);
        refresh();
    }

    /** Why this item cannot be put in as mystery goods, null if it can or if it is something else. */
    @Nullable
    public static Component refusal(ItemStack stack, boolean buys) {
        if (!Mystery.isMystery(stack)) return null;
        if (buys) return Component.translatable("tradescope.editor.notice.mystery_buys");
        return stack.has(Mystery.DATA) ? null : Component.translatable("tradescope.editor.notice.mystery_new");
    }

    /** Only the name of the goods stands in the file of the trader. False if this item is something else. */
    static boolean writeMystery(ItemStack stack, JsonObject into) {
        MysteryData data = stack.get(Mystery.DATA);
        if (!Mystery.isMystery(stack) || data == null || data.goods().indexOf(' ') >= 0) return false;
        for (String key : List.of("item", "components", "count")) into.remove(key);
        into.addProperty("mystery", data.goods());
        return true;
    }

    /** The name of the tag, empty for anything else. */
    public String tag() {
        return read != null && read.goods() instanceof Goods.Tag tag ? tag.tag().location().toString() : "";
    }

    @Nullable
    private Sample sample() {
        return read != null && read.goods() instanceof Goods.Original original ? draft.file.originals().get(original.key()) : null;
    }

    public Component name() {
        if (kind == Kind.TAG) return Component.literal("#" + tag());
        if (read != null && read.goods() instanceof Goods.Matching matching) return TagNames.of(matching.wanted().group());
        if (read != null && read.goods() instanceof Goods.Original original && stack().isEmpty()) return Component.literal(original.key()); // nothing to show, but it is still there
        ItemStack stack = stack();
        return stack.isEmpty() ? Component.translatable("tradescope.editor.entry") : stack.getHoverName();
    }

    public boolean isLocked() {
        return json instanceof JsonObject object && object.has("requires");
    }

    /** Why it cannot be read, null if it can. */
    @Nullable
    public Component problem() {
        return problem;
    }

    // ---------------------------------------------------------------- values

    public int count() {
        return read == null ? 1 : read.count();
    }

    public int maxCount() {
        return kind == Kind.ITEM ? stack().getMaxStackSize() : kind == Kind.MATCHING ? 64 : count();
    }

    public void setCount(int count) {
        if (kind != Kind.ITEM && kind != Kind.MATCHING) return;
        set("count", Math.clamp(count, 1, maxCount()), 1);
    }

    /** Emeralds. Null as long as nobody has decided it, or if a random offer keeps its own. */
    @Nullable
    public Fraction money() {
        if (json instanceof JsonObject object && object.has("price")) return read == null ? null : read.price();
        if (swap) return Fraction.ZERO;
        return kind == Kind.MYSTERY && shelf() != null && shelf().price() > 0 ? Fraction.of(shelf().price()) : null;
    }

    /** The same in whole emeralds, 0 only if it costs none at all. */
    @Nullable
    public Integer price() {
        return money() == null ? null : (Integer) (int) money().ceil();
    }

    public String priceText() {
        if (money() != null) return money().denominator() == 1 ? "" + price() : decimal(money(), RoundingMode.DOWN).toPlainString();
        if (kind != Kind.ORIGINAL) return "?";
        if (read != null && read.goods() instanceof Goods.Hidden hidden && hidden.goods() != null && read.price() != null) return "" + read.price().ceil();
        Sample sample = sample();
        return sample == null || sample.maxPrice() == 0 ? "..." : sample.minPrice() == sample.maxPrice() ? "" + sample.minPrice() : sample.minPrice() + "-" + sample.maxPrice();
    }

    /** With something else to give there is only room for one stack of emeralds. */
    public int maxPrice() {
        return buys || kind != Kind.ORIGINAL && !extras().isEmpty() ? MAX_PRICE : 2 * MAX_PRICE;
    }

    /** With coins the smallest one, wherever a trader file can say that. */
    private Fraction minPrice() {
        if (!buys && kind != Kind.ORIGINAL) return Fraction.ZERO;
        return buys && (kind == Kind.ORIGINAL || kind != Kind.MATCHING && !stack().getComponentsPatch().isEmpty()) ? Fraction.of(1) : step();
    }

    /** The smallest difference between two prices, in emeralds. The price of mystery goods is always whole. */
    private Fraction step() {
        Currency currency = Currency.current();
        return currency.hasPurse() && kind != Kind.MYSTERY ? currency.inEmeralds(currency.step()) : Fraction.of(1);
    }

    /** @param price null gives a random offer its own price back */
    public void setPrice(@Nullable Integer price) {
        setMoney(price == null ? null : Fraction.of(price));
    }

    /** @param price emeralds, null gives a random offer its own price back */
    public void setMoney(@Nullable Fraction price) {
        if (kind == Kind.BROKEN || price == null && kind != Kind.ORIGINAL) return;
        if (price != null) {
            if (kind == Kind.MYSTERY) price = Fraction.of(price.ceil());
            price = price.max(minPrice()).min(Fraction.of(maxPrice()));
        }
        swap = price != null && price.signum() == 0;
        if (price == null || swap) object().remove("price");
        else if (price.denominator() == 1) object().addProperty("price", price.numerator());
        else object().addProperty("price", decimal(price, buys ? RoundingMode.UP : RoundingMode.DOWN)); // so it is still the same number of coins if it has no end
        refresh();
    }

    private static BigDecimal decimal(Fraction price, RoundingMode rounding) {
        return BigDecimal.valueOf(price.numerator()).divide(BigDecimal.valueOf(price.denominator()), 6, rounding).stripTrailingZeros();
    }

    public void stepPrice(int by) {
        Fraction now = money(), step = step();
        if (now == null) now = Fraction.of(kind == Kind.ORIGINAL && sample() != null ? sample().minPrice() : 0);
        else if (now.plus(step.times(by)).compareTo(minPrice()) < 0 && kind == Kind.ORIGINAL) {
            setPrice(null);
            return;
        }
        Fraction steps = now.dividedBy(step);
        setMoney(step.times(Math.max(0, (by > 0 ? steps.floor() : steps.ceil()) + by)));
    }

    public int limit() {
        if (read == null) return 0;
        if (kind == Kind.MYSTERY && !object().has("limit")) return usualLimit();
        return read.limit() != null ? read.limit() : sample() == null ? 0 : sample().limit();
    }

    private int usualLimit() {
        return kind != Kind.MYSTERY ? DraftReader.defaultLimit(buys) : shelf() == null ? MysteryGoods.USUAL_LIMIT : shelf().limit();
    }

    public void setLimit(int limit) {
        if (kind == Kind.BROKEN) return;
        set("limit", Math.clamp(limit, 1, MAX_LIMIT), kind == Kind.ORIGINAL ? null : (Integer) usualLimit());
    }

    /** Back to the usual stock. */
    public void resetLimit() {
        if (kind == Kind.BROKEN) return;
        object().remove("limit");
        refresh();
    }

    /** Trades of one player a day, null if nothing is limited. */
    @Nullable
    public Integer perDay() {
        if (draft.file.daily().isEmpty() || read == null) return null;
        return read.perDay() != null ? read.perDay() : draft.file.daily().get().of(limit(), buys);
    }

    /** It follows from the stock, the file says nothing about it. */
    public boolean isUsualPerDay() {
        return read == null || read.perDay() == null;
    }

    /** One step below 1 is the usual number again. */
    public void setPerDay(int trades) {
        if (kind == Kind.BROKEN) return;
        if (trades < 1) object().remove("per_day");
        else object().addProperty("per_day", Math.min(trades, MAX_LIMIT));
        refresh();
    }

    /** "rare", "normal", "often" or a number. */
    public String chance() {
        return json instanceof JsonObject object ? DraftReader.chance(object) : "normal";
    }

    /** The next one of the three words. A number that stands in the file comes behind them, so it is not lost by a click. */
    public void nextChance() {
        List<String> all = new ArrayList<>(CHANCES);
        String before = saved instanceof JsonObject object ? DraftReader.chance(object) : "normal";
        if (!all.contains(before)) all.add(before);
        setChance(all.get((all.indexOf(chance()) + 1) % all.size()));
    }

    /** Is it a number and none of the words? */
    public boolean hasOwnChance() {
        return !CHANCES.contains(chance());
    }

    /** Only villagers of these types offer it, or all but these. Everybody offers it if both are empty. */
    public VillagerKinds kinds() {
        return read == null ? new VillagerKinds(Set.of(), Set.of()) : read.kinds();
    }

    public void setChance(String chance) {
        if (kind == Kind.BROKEN) return;
        if (saved instanceof JsonObject before && before.has("chance") && chance.equals(DraftReader.chance(before))) {
            object().add("chance", before.get("chance").deepCopy());
            refresh();
            return;
        }
        if (chance.equals("normal") && !(saved instanceof JsonObject before && before.has("chance"))) object().remove("chance");
        else object().addProperty("chance", chance);
        refresh();
    }

    /** A value that is the usual one is only written if it stood in the file before. */
    private void set(String key, int value, @Nullable Integer usual) {
        if (usual != null && value == usual && !(saved instanceof JsonObject before && before.has(key))) object().remove(key);
        else object().addProperty(key, value);
        refresh();
    }

    // ---------------------------------------------------------------- items

    /** Replaces item and count, price and stock stay. False if this item cannot be written down. */
    public boolean setItem(ItemStack stack) {
        JsonObject changed = object().deepCopy();
        if (writeMystery(stack, changed)) {
            json = saved != null && changed.equals(saved) ? saved.deepCopy() : changed;
            refresh();
            return true;
        }
        changed.remove("mystery");
        changed.remove("count");
        if (!DraftReader.writeItem(draft.registries, stack, changed)) return false;
        if (saved instanceof JsonObject before && before.has("item") && ItemStack.isSameItemSameComponents(stack, item(before))) {
            changed.remove("components");
            for (String key : List.of("item", "components")) if (before.has(key)) changed.add(key, before.get(key).deepCopy());
        }
        json = changed;
        refresh();
        setCount(stack.getCount());
        return true;
    }

    private ItemStack item(JsonObject written) {
        JsonObject one = new JsonObject();
        for (String key : List.of("item", "components")) if (written.has(key)) one.add(key, written.get(key));
        one.addProperty("price", 1);
        TraderEntry entry = DraftReader.readEntry(draft.registries, draft.file.trader(), one, true).entries().get(one);
        return entry != null && entry.goods() instanceof Goods.Single single ? new ItemStack(single.item(), 1, single.data()) : ItemStack.EMPTY;
    }

    /** What has to be given besides the emeralds. */
    public List<ItemStack> extras() {
        if (kind == Kind.ORIGINAL) return sample() == null || sample().extra().isEmpty() ? List.of() : List.of(sample().extra());
        return read == null ? List.of() : read.extra().stream().map(ItemCost::itemStack).toList();
    }

    /** Places for something extra: two if there are no emeralds. */
    public int extraPlaces() {
        return !buys && swap || extras().size() > 1 ? 2 : 1;
    }

    /** False if this item cannot be written down. */
    public boolean setExtras(List<ItemStack> extras) {
        JsonElement before = saved instanceof JsonObject object ? object.get("extra") : null;
        if (extras.isEmpty()) object().remove("extra");
        else if (before != null && matches(extras, before)) object().add("extra", before.deepCopy());
        else {
            JsonArray all = new JsonArray();
            for (ItemStack stack : extras) {
                JsonObject one = new JsonObject();
                if (!DraftReader.writeItem(draft.registries, stack, one)) return false;
                if (stack.getCount() != 1) one.addProperty("count", stack.getCount());
                all.add(one);
            }
            object().add("extra", all.size() == 1 ? all.get(0) : all);
        }
        refresh();
        return true;
    }

    private boolean matches(List<ItemStack> extras, JsonElement written) {
        JsonObject one = new JsonObject();
        one.addProperty("item", "minecraft:stone");
        one.add("extra", written);
        TraderEntry entry = DraftReader.readEntry(draft.registries, draft.file.trader(), one, false).entries().get(one);
        if (entry == null) entry = withPrice(one);
        if (entry == null || entry.extra().size() != extras.size()) return false;
        List<ItemStack> before = new ArrayList<>(entry.extra().stream().map(ItemCost::itemStack).toList());
        for (int i = 0; i < before.size(); i++) if (!ItemStack.matches(before.get(i), extras.get(i))) return false;
        return true;
    }

    @Nullable
    private TraderEntry withPrice(JsonObject one) {
        one.add("price", new JsonPrimitive(1));
        return DraftReader.readEntry(draft.registries, draft.file.trader(), one, false).entries().get(one);
    }

    // ---------------------------------------------------------------- is it finished?

    /** What is missing before it can be saved, null if nothing is. What the file had before does not stop anyone. */
    @Nullable
    public Component missing() {
        if (kind == Kind.BROKEN || kind == Kind.ORIGINAL || json.equals(saved)) return null;
        if (everything) return Component.translatable("tradescope.editor.match.everything");
        if (price() == null) return Component.translatable("tradescope.editor.missing.price", name());
        if (price() == 0 && extras().isEmpty()) return Component.translatable("tradescope.editor.missing.extra", name());
        return null;
    }
}

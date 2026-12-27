package com.drehverschluss.tradescope.stall;

import com.drehverschluss.tradescope.server.Boxes;
import com.drehverschluss.tradescope.trade.WantedInfo;
import com.drehverschluss.tradescope.trader.TraderEntry;
import com.drehverschluss.tradescope.trader.TraderFileReader;
import com.drehverschluss.tradescope.wanted.PlayerJson;
import com.drehverschluss.tradescope.wanted.Property;
import com.drehverschluss.tradescope.wanted.PropertyFiles;
import com.drehverschluss.tradescope.wanted.PropertySet;
import com.drehverschluss.tradescope.wanted.StallFilters;
import com.drehverschluss.tradescope.wanted.Wanted;
import com.drehverschluss.tradescope.wanted.WantedException;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import java.nio.charset.StandardCharsets;
import java.util.function.Predicate;
import javax.annotation.Nullable;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

/**
 * What a stall buys because of its properties: "match", "with" and "icon" as in a trader file, read by the same code. The text is all that is kept. What it means is worked out
 * again whenever the files of the server were read, so something that is missing or not allowed any more stops the row, and it goes on by itself once that is over.
 */
public final class Wish {
    /** Letters and bytes. Together with the example and the price it has to fit into one packet to the server. */
    public static final int MOST_LETTERS = 5_000;

    /** @param trouble why nobody can use it at the moment, whatever the level of the stall */
    private record Read(int version, @Nullable Wanted wanted, TraderEntry.Icon icon, @Nullable Component trouble) {}

    private final String text;
    private final boolean granted;
    @Nullable
    private Read read;

    private Wish(String text, boolean granted) {
        this.text = text;
        this.granted = granted;
    }

    /** What was saved with the world. It was checked when it came in, and it stays as it is even if it cannot be read now. */
    static Wish saved(String text, boolean granted) {
        return new Wish(text, granted);
    }

    /** From the client of a player, see {@link #refusal}. @param granted an operator in creative mode has made it, no level counts for it. */
    static Wish of(String text, boolean granted) {
        JsonObject json = PlayerJson.read(text, MOST_LETTERS);
        return new Wish(json == null ? text : write(json), granted);
    }

    /** The same conditions always give the same text, so both sides can see whether something has changed. */
    public static String write(JsonObject json) {
        JsonObject own = new JsonObject();
        for (String key : new String[] {"match", "with", "icon"}) if (json.has(key) && !(json.get(key) instanceof JsonObject empty && empty.isEmpty())) own.add(key, json.get(key));
        return Wanted.sorted(own).toString();
    }

    /** Would the server look at it at all? */
    public static boolean isSmall(String text) {
        return text.getBytes(StandardCharsets.UTF_8).length <= MOST_LETTERS && PlayerJson.read(text, MOST_LETTERS) != null;
    }

    String text() {
        return text;
    }

    boolean isGranted() {
        return granted;
    }

    Wish withGranted(boolean now) {
        return now == granted ? this : new Wish(text, now);
    }

    // ---------------------------------------------------------------- what it means

    static Component text(String key, Object... args) {
        return Component.translatable("tradescope.stall.wish." + key, args);
    }

    private Read read() {
        int version = PropertyFiles.version();
        Read now = read;
        if (now == null || now.version != version) read = now = read(version, PropertyFiles.current());
        return now;
    }

    private Read read(int version, PropertySet set) {
        try {
            JsonObject json = JsonParser.parseString(text).getAsJsonObject();
            Wanted wanted = Wanted.read(json, set);
            TraderEntry.Icon icon = TraderFileReader.icon(json.get("icon"), set.registries(), set);
            return new Read(version, wanted, icon, StallFilters.hidden(wanted, set));
        } catch (WantedException e) {
            return new Read(version, null, TraderEntry.Icon.USUAL, why(e));
        } catch (JsonParseException | IllegalStateException e) {
            return new Read(version, null, TraderEntry.Icon.USUAL, text("broken"));
        }
    }

    /** For players, who know nothing about files. */
    public static Component why(WantedException e) {
        return switch (e.key()) {
            case "missing_mod" -> text("missing_mod", e.missing());
            case "empty_tag" -> text("empty_group");
            case "with_unknown", "match_no_tag", "match_no_item" -> text("gone", String.valueOf(e.args()[0]));
            case "with_name" -> text("gone", String.valueOf(e.args()[1]));
            case "match_everything" -> text("everything");
            default -> text("broken");
        };
    }

    /** Null if it stands still. */
    @Nullable
    Wanted wanted() {
        Read now = read();
        return now.trouble == null ? now.wanted : null;
    }

    /** Why it stands still, null if it works. Nothing is ever bought without the condition that is not possible. */
    @Nullable
    Component trouble(StallFilters filters) {
        Read now = read();
        return now.trouble != null ? now.trouble : granted ? null : filters.tooHigh(now.wanted);
    }

    /** Whether a single piece is wanted. */
    Predicate<ItemStack> takes() {
        Wanted wanted = wanted();
        return stack -> wanted != null && wanted.isBought(stack);
    }

    /** Only one kind of item, so its pieces can lie in one place together. */
    boolean isOneItem() {
        Read now = read();
        return now.wanted != null && now.wanted.isOneItem();
    }

    /** For customers, null if nobody knows what it means. @param sample what the owner has put in */
    @Nullable
    WantedInfo info(ItemStack sample, int uses) {
        Read now = read();
        return now.wanted == null ? null : new WantedInfo(uses, now.wanted.group(), now.wanted.conditions(), now.wanted.icon(now.icon.item().isEmpty() ? sample : now.icon.item(), now.icon.style()));
    }

    // ---------------------------------------------------------------- from a player

    static boolean isForPlayers(String key, PropertySet set) {
        return set.all().get(key) instanceof Property property && StallFilters.isForPlayers(property);
    }

    /** Why this cannot be saved, null if it can. A pack has more ways to ask for something than a player at a stall: here only what has a name and a place in the window counts. */
    @Nullable
    Component refusal(StallFilters filters, Predicate<ItemStack> isPattern) {
        JsonObject json = PlayerJson.read(text, MOST_LETTERS);
        if (json == null || !(json.get("match") instanceof JsonPrimitive match) || !match.isString()) return text("broken");
        String group = match.getAsString();
        ResourceLocation tag = group.startsWith("#") ? ResourceLocation.tryParse(group.substring(1)) : null;
        if (group.startsWith("#") && (tag == null || !StallFilters.isGroup(tag))) return text("broken");
        PropertySet set = PropertyFiles.current();
        if (json.get("with") instanceof JsonObject with) for (String key : with.keySet()) if (!set.missing().containsKey(key) && !isForPlayers(key, set)) return text("gone", key);
        JsonElement icon = json.get("icon");
        ItemStack picture = read().icon.item();
        if (icon != null && read().icon.equals(TraderEntry.Icon.USUAL) || !picture.isEmpty() && (Boxes.isLocked(picture) || !isPattern.test(picture))) return text("broken");
        return trouble(filters);
    }

    /** Pieces and picture stay as they are if only something about the price has changed. */
    @Override
    public boolean equals(Object other) {
        return other instanceof Wish wish && wish.text.equals(text);
    }

    @Override
    public int hashCode() {
        return text.hashCode();
    }

    @Override
    public String toString() {
        return text;
    }
}

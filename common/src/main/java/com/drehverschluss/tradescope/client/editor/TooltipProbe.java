package com.drehverschluss.tradescope.client.editor;

import com.drehverschluss.tradescope.Constants;
import com.drehverschluss.tradescope.wanted.Property;
import com.mojang.serialization.DynamicOps;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.ByteTag;
import net.minecraft.nbt.CollectionTag;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.DoubleTag;
import net.minecraft.nbt.FloatTag;
import net.minecraft.nbt.IntTag;
import net.minecraft.nbt.LongTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.NumericTag;
import net.minecraft.nbt.ShortTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.CustomData;

/**
 * Finds out whether a player ever gets to see a value a mod stores on an item: a copy with another value has another tooltip. Mods keep cooldowns and counters on their items as
 * well, nobody wants to choose from those. What is found is only for showing, conditions are always about the value itself.
 *
 * <p>The code of other mods sees data here it has never met. Whatever goes wrong only means that the value is not seen. Everything happens to copies.
 */
public final class TooltipProbe {
    private static final int MOST_LETTERS = 28;
    /** Colors in old texts, and everything around a number that belongs to it. */
    private static final Pattern COLORS = Pattern.compile("§.");
    /** So many mistakes of mods are reported in the log for one item. */
    private static final int REPORTED = 3;

    /**
     * What a tooltip says about one value.
     *
     * @param seen does a line of the tooltip go away or change with the value? One that only appears with another value says nothing about this item
     * @param name what stands beside the value, null if that is not clear
     * @param line the line that has changed, for a trial
     */
    public record Look(boolean seen, @Nullable String name, String line) {
        static final Look HIDDEN = new Look(false, null, "");
    }

    private final ItemStack sample;
    private final DynamicOps<Tag> ops;
    private final List<String> usual;
    private int mistakes;

    /** Works the tooltip out once. */
    public TooltipProbe(ItemStack sample, net.minecraft.core.HolderLookup.Provider registries) {
        this.sample = sample.copy();
        ops = registries.createSerializationContext(NbtOps.INSTANCE);
        usual = tooltip(this.sample);
    }

    /** Mistakes of other mods so far. */
    public int mistakes() {
        return mistakes;
    }

    /**
     * @param path    the way to the value inside of the component, empty for all of it
     * @param meaning what the value is called, null if nobody knows
     */
    public Look look(DataComponentType<?> type, List<String> path, @Nullable String meaning) {
        if (usual == null) return Look.HIDDEN;
        try {
            boolean[] number = new boolean[1];
            ItemStack other = changed(type, path, number);
            List<String> now = other == null ? null : tooltip(other);
            // Some mods show the same for many numbers, then the tooltip without it has to do.
            if (number[0] && now != null && now.equals(usual)) now = tooltip(without(type, path));
            if (now == null || now.equals(usual)) return Look.HIDDEN;
            List<String> gone = new ArrayList<>(usual), added = new ArrayList<>(now);
            now.forEach(gone::remove);
            usual.forEach(added::remove);
            if (gone.isEmpty()) return Look.HIDDEN;
            String value = value(type, path);
            return new Look(true, gone.size() == 1 && value != null ? name(gone.getFirst(), added.size() == 1 ? added.getFirst() : null, value, meaning) : null, String.join(" | ", gone));
        } catch (Throwable e) {
            if (e instanceof VirtualMachineError serious && !(e instanceof StackOverflowError)) throw serious;
            mistake(e);
            return Look.HIDDEN;
        }
    }

    private void mistake(Throwable e) {
        if (mistakes++ < REPORTED) Constants.LOG.debug("The tooltip of {} with other data does not work: {}", sample.getItem(), e.toString());
    }

    /** Null if a mod cannot do it. */
    @Nullable
    private List<String> tooltip(ItemStack stack) {
        if (stack == null) return null;
        try {
            Minecraft minecraft = Minecraft.getInstance();
            return stack.getTooltipLines(Item.TooltipContext.of(minecraft.level), minecraft.player, TooltipFlag.NORMAL).stream().map(Component::getString).map(line -> COLORS.matcher(line).replaceAll("").strip()).filter(line -> !line.isEmpty()).toList();
        } catch (Throwable e) {
            if (e instanceof VirtualMachineError serious && !(e instanceof StackOverflowError)) throw serious;
            mistake(e);
            return null;
        }
    }

    // ---------------------------------------------------------------- another value

    @Nullable
    private <T> Tag read(DataComponentType<T> type) {
        T value = sample.get(type);
        if (value instanceof CustomData data) return data.copyTag();
        return value == null || type.codec() == null ? null : type.codec().encodeStart(ops, value).result().map(Tag::copy).orElse(null);
    }

    private <T> boolean write(ItemStack stack, DataComponentType<T> type, Tag tag) {
        if (type == DataComponents.CUSTOM_DATA) {
            stack.set(DataComponents.CUSTOM_DATA, CustomData.of((CompoundTag) tag));
            return true;
        }
        return type.codecOrThrow().parse(ops, tag).result().map(value -> { stack.set(type, value); return true; }).orElse(false);
    }

    /** One more, or without the value if it is no number. */
    @Nullable
    private ItemStack changed(DataComponentType<?> type, List<String> path, boolean[] number) {
        Tag tag = read(type);
        if (tag == null) return without(type, path);
        Tag other = path.isEmpty() ? more(tag) : change(tag, path, 0, number) ? tag : null;
        if (path.isEmpty()) number[0] = other != null;
        if (other == null) return without(type, path);
        ItemStack copy = sample.copy();
        return write(copy, type, other) ? copy : without(type, path);
    }

    @Nullable
    private ItemStack without(DataComponentType<?> type, List<String> path) {
        ItemStack copy = sample.copy();
        Tag tag = path.isEmpty() ? null : read(type);
        if (tag == null || !remove(tag, path, 0) || !write(copy, type, tag)) {
            if (!path.isEmpty()) return null; // the whole component would say nothing about this value
            copy.remove(type);
        }
        return copy;
    }

    /** True if there was a number that is another one now. */
    private static boolean change(Tag tag, List<String> path, int step, boolean[] number) {
        boolean done = false;
        if (tag instanceof CollectionTag<?> list) for (Tag one : list) done |= change(one, path, step, number);
        else if (tag instanceof CompoundTag data && data.get(path.get(step)) instanceof Tag next) {
            if (step < path.size() - 1) return change(next, path, step + 1, number);
            Tag more = more(next);
            if (more == null) return false;
            data.put(path.get(step), more);
            number[0] = done = true;
        }
        return done;
    }

    private static boolean remove(Tag tag, List<String> path, int step) {
        boolean done = false;
        if (tag instanceof CollectionTag<?> list) for (Tag one : list) done |= remove(one, path, step);
        else if (tag instanceof CompoundTag data && data.get(path.get(step)) instanceof Tag next) {
            if (step < path.size() - 1) return remove(next, path, step + 1);
            data.remove(path.get(step));
            done = true;
        }
        return done;
    }

    /** The next number of the same kind, yes instead of no. Null for everything else. */
    @Nullable
    private static Tag more(Tag tag) {
        return switch (tag) {
            case ByteTag one -> ByteTag.valueOf((byte) (one.getAsByte() == 0 ? 1 : one.getAsByte() == 1 ? 0 : one.getAsByte() + 1));
            case ShortTag one -> ShortTag.valueOf((short) (one.getAsShort() + 1));
            case IntTag one -> IntTag.valueOf(one.getAsInt() + 1);
            case LongTag one -> LongTag.valueOf(one.getAsLong() + 1);
            case FloatTag one -> FloatTag.valueOf(one.getAsFloat() + 1);
            case DoubleTag one -> DoubleTag.valueOf(one.getAsDouble() + 1);
            default -> null;
        };
    }

    /** The value as a text, null if it is more than one. */
    @Nullable
    private String value(DataComponentType<?> type, List<String> path) {
        Tag tag = read(type);
        for (String step : path) tag = tag instanceof CompoundTag data ? data.get(step) : null;
        return tag instanceof NumericTag number ? number.getAsNumber().toString() : tag == null || tag instanceof CompoundTag || tag instanceof CollectionTag<?> ? null : tag.getAsString();
    }

    // ---------------------------------------------------------------- the name

    /**
     * "Power Level: 5" says "Power Level". Rather no name than a wrong one: a number has to be the only one in the line and stand at one of its ends, a text has to stand
     * behind a colon.
     *
     * @param after   the same line with the other value, null if there is none
     * @param meaning what the value is called, null if nobody knows
     */
    @Nullable
    static String name(String line, @Nullable String after, String value, @Nullable String meaning) {
        String name;
        if (value.matches("-?[\\d.]+(E-?\\d+)?")) {
            Matcher numbers = Pattern.compile("[+\\-]?\\d+(?:[.,]\\d+)?").matcher(line);
            List<String> all = new ArrayList<>();
            while (numbers.find()) all.add(numbers.group());
            if (all.size() != 1) return null; // which one of them?
            if (after != null && !after.replaceAll("[+\\-]?\\d+(?:[.,]\\d+)?", "#").equals(line.replaceAll("[+\\-]?\\d+(?:[.,]\\d+)?", "#"))) return null; // more than the number has changed
            int from = line.indexOf(all.getFirst()), to = from + all.getFirst().length();
            if (hasWords(line.substring(0, from)) && hasWords(line.substring(to))) return null; // "Every 300 ticks" is no name
            name = line.substring(0, from) + " " + line.substring(to);
        } else {
            int colon = line.indexOf(':');
            if (colon < 2 || line.indexOf(':', colon + 1) >= 0) return null;
            String said = line.substring(colon + 1).toLowerCase(Locale.ROOT);
            if (!said.contains(Property.shortName(value).replace('_', ' ')) && (meaning == null || !said.contains(meaning.toLowerCase(Locale.ROOT)))) return null; // "Enchantments: 0/5" is not about the rarity
            name = line.substring(0, colon);
        }
        name = name.replaceAll("[\\[\\](){}<>%|•·*=\\p{So}\\p{Co}\\p{Cn}]", " ").replaceAll("\\s+", " ").strip().replaceAll("^[:,.;/\\-]+|[:,.;/\\-]+$", "").strip();
        return name.length() < 3 || name.length() > MOST_LETTERS || name.indexOf(':') >= 0 || !name.matches(".*\\p{L}{3}.*") ? null : name;
    }

    private static boolean hasWords(String text) {
        return text.matches(".*\\p{L}{2}.*");
    }
}

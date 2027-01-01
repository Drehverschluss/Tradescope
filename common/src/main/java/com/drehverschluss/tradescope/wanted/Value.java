package com.drehverschluss.tradescope.wanted;

import com.drehverschluss.tradescope.mystery.Mystery;
import com.mojang.serialization.DynamicOps;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import javax.annotation.Nullable;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.nbt.CollectionTag;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NumericTag;
import net.minecraft.nbt.Tag;
import net.minecraft.util.Unit;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;

/**
 * What an item says about one property, read from its data without knowing the mod. Only the kind of the value decides what can be asked about it. An item that says nothing
 * has no value at all (null).
 */
public sealed interface Value {
    /** A number of any kind: byte, int, long and float are all the same here. */
    record Num(double number) implements Value {}

    /** One or more names, like a rarity or enchantments. An empty list is the same as nothing. */
    record Names(List<Name> all) implements Value {}

    /** It is just there, like "unbreakable". */
    record Mark() implements Value {}

    /** Several values with names of their own. */
    record Group(Map<String, Value> parts) implements Value {}

    /** @param number the level of an enchantment for example, null if there is none */
    record Name(String text, @Nullable Double number) {}

    static boolean isNothing(@Nullable Value value) {
        return value == null || value instanceof Names names && names.all.isEmpty();
    }

    /** What stands under a name: the number that belongs to it, or a value of its own. */
    @Nullable
    default Value part(String name) {
        return switch (this) {
            case Group group -> group.parts.get(name);
            case Names names -> names.all.stream().filter(one -> isSame(name, one.text)).findFirst().map(one -> one.number == null ? new Mark() : (Value) new Num(one.number)).orElse(null);
            case Num number -> null;
            case Mark mark -> null;
        };
    }

    /** The game leaves out its own name as well. */
    static boolean isSame(String asked, String there) {
        return there.equals(asked) || asked.indexOf(':') < 0 && there.equals("minecraft:" + asked);
    }

    /** The same without the numbers. */
    default Value withoutNumbers() {
        return this instanceof Names names ? new Names(names.all.stream().map(one -> new Name(one.text, null)).toList()) : this;
    }

    // ---------------------------------------------------------------- reading

    /** What a data component of the item says, also one every item of its kind has. Null if it does not have it, or if its mod does not tell. */
    @Nullable
    static <T> Value of(ItemStack stack, DataComponentType<T> type, List<String> path, DynamicOps<Tag> ops) {
        T value = type == Mystery.LUCKY ? null : stack.get(type);
        if (value == null) return null;
        Tag tag;
        if (value instanceof CustomData data) {
            if (data.contains(Mystery.MARK)) { // a note of Tradescope, no property anybody can ask for
                data = data.update(all -> all.remove(Mystery.MARK));
                if (data.isEmpty()) return null;
            }
            tag = data.getUnsafe(); // only for reading: copying it every time would be slow
        } else if (type.codec() == null) return new Mark();
        else {
            try {
                tag = type.codec().encodeStart(ops, value).result().orElse(null);
            } catch (RuntimeException e) { // the data of other mods is written by their own code
                return null;
            }
        }
        if (tag == null) return null;
        // "Unbreakable" has no data, but it is there. Nothing in a list of enchantments means there are none.
        if (path.isEmpty() && tag instanceof CompoundTag empty && empty.isEmpty() && (value instanceof Unit || value instanceof net.minecraft.world.item.component.Unbreakable)) return new Mark();
        List<Tag> found = new ArrayList<>();
        follow(tag, path, 0, found);
        return merged(found.stream().map(Value::of).toList());
    }

    /** A list on the way means everything in it. */
    private static void follow(Tag tag, List<String> path, int step, List<Tag> found) {
        if (step == path.size()) found.add(tag);
        else if (tag instanceof CollectionTag<?> list) for (Tag one : list) follow(one, path, step, found);
        else if (tag instanceof CompoundTag data && data.get(path.get(step)) instanceof Tag next) follow(next, path, step + 1, found);
    }

    /** Several things that say something about the same property, like the enchantments on an item and those in a book. */
    @Nullable
    static Value merged(List<Value> values) {
        if (values.size() < 2) return values.isEmpty() ? null : values.getFirst();
        List<Name> names = new ArrayList<>();
        for (Value value : values) names.addAll(value.asNames());
        return new Names(names);
    }

    private List<Name> asNames() {
        return switch (this) {
            case Names names -> names.all;
            case Num number -> List.of(new Name(text(number.number), null));
            case Mark mark -> List.of(new Name("true", null));
            case Group group -> List.of(new Name(group.parts.keySet().toString(), null));
        };
    }

    static Value of(Tag tag) {
        return switch (tag) {
            case NumericTag number -> new Num(number(number));
            case CompoundTag data when data.getAllKeys().stream().allMatch(key -> data.get(key) instanceof NumericTag) ->
                new Names(data.getAllKeys().stream().sorted().map(key -> new Name(key, number((NumericTag) data.get(key)))).toList());
            case CompoundTag data -> {
                Map<String, Value> parts = new LinkedHashMap<>();
                data.getAllKeys().stream().sorted().forEach(key -> parts.put(key, of(data.get(key))));
                yield new Group(parts);
            }
            case CollectionTag<?> list -> new Names(list.stream().map(one -> new Name(one instanceof NumericTag number ? text(number(number)) : one.getAsString(), null)).toList());
            default -> new Names(List.of(new Name(tag.getAsString(), null)));
        };
    }

    /** A float of 0.35 is 0.35 and not 0.3499999940395355. */
    private static double number(NumericTag tag) {
        return Double.parseDouble(tag.getAsNumber().toString());
    }

    /** Without decimals if there are none. */
    static String text(double number) {
        return number == Math.rint(number) && Math.abs(number) < 1e15 ? Long.toString((long) number) : Double.toString(number);
    }
}

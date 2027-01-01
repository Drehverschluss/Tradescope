package com.drehverschluss.tradescope.trade;

import com.drehverschluss.tradescope.Constants;
import com.drehverschluss.tradescope.mystery.Mystery;
import com.drehverschluss.tradescope.platform.Services;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import javax.annotation.Nullable;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NumericTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.ItemAttributeModifiers;

/**
 * Some mods write data into every item of a kind as soon as somebody carries it. Such an item is as ordinary as a new one, so this data does not count when
 * Tradescope looks for something special. Only the comparison ignores it: whatever changes hands keeps all of its data.
 */
public final class UsualData {
    /** Data components that never make an item special. */
    private static final TagKey<DataComponentType<?>> USUAL = TagKey.create(Registries.DATA_COMPONENT_TYPE, ResourceLocation.fromNamespaceAndPath(Constants.MOD_ID, "usual_data"));

    /** All that is left of custom_data if nothing in there counts: the mark of mystery goods always does. */
    private static final CustomData ONLY_MARK = CustomData.EMPTY.update(tag -> tag.putBoolean(Mystery.MARK, true));

    /** A key in custom_data, with a value only that one does not count. */
    private record Entry(String key, @Nullable String value) {
        boolean matches(CompoundTag data) {
            Tag tag = data.get(key);
            if (tag == null || value == null) return tag != null;
            if (!(tag instanceof NumericTag number)) return tag.getAsString().equals(value);
            try {
                return Double.parseDouble(value) == number.getAsDouble();
            } catch (NumberFormatException e) {
                return false;
            }
        }
    }

    private record Entries(List<? extends String> from, List<Entry> entries) {}

    private static volatile Entries known = new Entries(List.of(), List.of());

    private UsualData() {}

    private static List<Entry> entries() {
        List<? extends String> from = Services.CONFIG.usualCustomData();
        Entries now = known;
        if (now.from != from) {
            List<Entry> entries = new ArrayList<>();
            for (String text : from) {
                int equals = text.indexOf('=');
                Entry entry = equals < 0 ? new Entry(text.trim(), null) : new Entry(text.substring(0, equals).trim(), text.substring(equals + 1).trim());
                if (!entry.key.equals(Mystery.MARK)) entries.add(entry); // whatever a pack writes, such an item is never an ordinary one
            }
            known = now = new Entries(from, List.copyOf(entries));
        }
        return now.entries;
    }

    /** Everything that makes an item different from a new one, without the data that does not count. */
    static Map<DataComponentType<?>, Optional<?>> special(Item item, DataComponentPatch patch) {
        if (patch.isEmpty()) return Map.of();
        Map<DataComponentType<?>, Optional<?>> special = new HashMap<>();
        for (Map.Entry<DataComponentType<?>, Optional<?>> entry : patch.entrySet()) {
            Object value = entry.getValue().orElse(null);
            if (BuiltInRegistries.DATA_COMPONENT_TYPE.wrapAsHolder(entry.getKey()).is(USUAL)) {
                if (value instanceof CustomData data && data.contains(Mystery.MARK)) special.put(entry.getKey(), Optional.of(ONLY_MARK));
                continue;
            }
            if (entry.getKey() == DataComponents.ATTRIBUTE_MODIFIERS && isUsual(item, value)) continue;
            if (value instanceof CustomData data) value = rest(data);
            if (value != null || entry.getValue().isEmpty()) special.put(entry.getKey(), Optional.ofNullable(value));
        }
        return special;
    }

    /** Armor has its values in the item, not in the data. Written down there, they are still the same as on every other one. */
    private static boolean isUsual(Item item, @Nullable Object modifiers) {
        return item.components().getOrDefault(DataComponents.ATTRIBUTE_MODIFIERS, ItemAttributeModifiers.EMPTY).modifiers().isEmpty() && item.getDefaultAttributeModifiers().equals(modifiers);
    }

    /** Null if nothing is left. */
    @Nullable
    private static CustomData rest(CustomData data) {
        CompoundTag tag = data.copyTag();
        for (Entry entry : entries()) if (entry.matches(tag)) tag.remove(entry.key);
        return tag.isEmpty() ? null : CustomData.of(tag);
    }

    /** The same item with the same data, apart from data that does not count. */
    public static boolean isSame(ItemStack a, ItemStack b) {
        return ItemStack.isSameItemSameComponents(a, b) || a.is(b.getItem()) && special(a.getItem(), a.getComponentsPatch()).equals(special(b.getItem(), b.getComponentsPatch()));
    }
}

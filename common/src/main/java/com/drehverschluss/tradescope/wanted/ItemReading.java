package com.drehverschluss.tradescope.wanted;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import javax.annotation.Nullable;
import net.minecraft.world.item.ItemStack;

/** One item while it is compared with many conditions: every property is only read once. Use it at once and throw it away, the item can change. */
public final class ItemReading {
    final ItemStack stack;
    private final Map<String, Optional<Value>> read = new HashMap<>();

    public ItemReading(ItemStack stack) {
        this.stack = stack;
    }

    @Nullable
    Value value(Property property, PropertySet set) {
        return read.computeIfAbsent(property.key(), key -> Optional.ofNullable(property.read(stack, set))).orElse(null);
    }
}

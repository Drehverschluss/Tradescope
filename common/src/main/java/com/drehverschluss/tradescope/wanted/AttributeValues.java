package com.drehverschluss.tradescope.wanted;

import com.drehverschluss.tradescope.wanted.Value.Name;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlotGroup;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.attributes.DefaultAttributes;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/**
 * The numbers of an item: attack damage, armor and whatever else it gives to whoever uses it, also what other mods add. They are the same as in the tooltip of the game: what a
 * player has anyway counts for the damage and the speed of a weapon. What stands there in percent has a name of its own with a % at the end.
 */
final class AttributeValues {
    private static final String PERCENT = "%";

    private AttributeValues() {}

    static Value of(ItemStack stack) {
        Map<String, Double> sums = new LinkedHashMap<>();
        Set<String> seen = new HashSet<>(); // one that counts in several places is still only one
        try {
            for (EquipmentSlotGroup group : EquipmentSlotGroup.values()) stack.forEachModifier(group, (attribute, modifier) -> {
                String name = attribute.getRegisteredName();
                if (!seen.add(name + " " + modifier.id() + " " + modifier.operation())) return;
                boolean percent = modifier.operation() != AttributeModifier.Operation.ADD_VALUE;
                sums.merge(percent ? name + PERCENT : name, amount(attribute, modifier, percent), Double::sum);
            });
        } catch (RuntimeException e) { // other mods add their own numbers here
            return new Value.Names(List.of());
        }
        List<Name> names = new ArrayList<>();
        sums.forEach((name, sum) -> names.add(new Name(name, Math.round(sum * 100) / 100.0)));
        return new Value.Names(names);
    }

    private static double amount(Holder<Attribute> attribute, AttributeModifier modifier, boolean percent) {
        if (percent) return modifier.amount() * 100;
        if (attribute.is(Attributes.KNOCKBACK_RESISTANCE)) return modifier.amount() * 10;
        boolean base = modifier.is(Item.BASE_ATTACK_DAMAGE_ID) || modifier.is(Item.BASE_ATTACK_SPEED_ID);
        return modifier.amount() + (base ? DefaultAttributes.getSupplier(EntityType.PLAYER).getBaseValue(attribute) : 0);
    }

    static boolean isPercent(String name) {
        return name.endsWith(PERCENT);
    }

    static String percent(String name) {
        return name + PERCENT;
    }

    /** Without the sign for percent. */
    static String attribute(String name) {
        return isPercent(name) ? name.substring(0, name.length() - 1) : name;
    }

    static Component name(String name) {
        ResourceLocation id = ResourceLocation.tryParse(attribute(name));
        Attribute attribute = id == null ? null : BuiltInRegistries.ATTRIBUTE.get(id);
        Component text = attribute == null ? Component.literal(name) : Component.translatable(attribute.getDescriptionId());
        return isPercent(name) ? Component.empty().append(text).append(" %") : text;
    }
}

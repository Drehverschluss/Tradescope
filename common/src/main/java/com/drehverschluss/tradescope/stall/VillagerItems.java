package com.drehverschluss.tradescope.stall;

import com.drehverschluss.tradescope.Constants;
import javax.annotation.Nullable;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.item.ItemStack;

/** A villager in the item of Easy Villagers. Only its ids and the data of the component are used, nothing of the mod itself, so it stays optional. */
public final class VillagerItems {
    private static final ResourceLocation ID = ResourceLocation.fromNamespaceAndPath("easy_villagers", "villager");

    private VillagerItems() {}

    public static boolean isVillager(ItemStack stack) {
        return !stack.isEmpty() && BuiltInRegistries.ITEM.getKey(stack.getItem()).equals(ID);
    }

    /**
     * The villager the item stands for, in no world yet. It always has a number of its own: an item can be copied in creative mode, and then two villagers would be the same one
     * for the check after a crash. Null if the data cannot be read. An item without data is a villager without a profession.
     */
    @Nullable
    static Villager read(ServerLevel level, ItemStack stack) {
        try {
            Villager villager = EntityType.VILLAGER.create(level);
            DataComponentType<?> type = BuiltInRegistries.DATA_COMPONENT_TYPE.get(ID);
            if (type != null && stack.has(type)) villager.readAdditionalSaveData(data(level, stack, type));
            villager.setCustomName(stack.get(DataComponents.CUSTOM_NAME));
            return villager;
        } catch (RuntimeException | LinkageError e) {
            Constants.LOG.warn("This villager item cannot be read, it is left as it is: {}", stack, e);
            return null;
        }
    }

    private static <T> CompoundTag data(ServerLevel level, ItemStack stack, DataComponentType<T> type) {
        return (CompoundTag) type.codecOrThrow().encodeStart(level.registryAccess().createSerializationContext(NbtOps.INSTANCE), stack.get(type)).getOrThrow();
    }
}

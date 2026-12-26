package com.drehverschluss.tradescope.value;

import com.drehverschluss.tradescope.Constants;
import com.drehverschluss.tradescope.platform.Services;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/** The level RarityCore gives an item, 1 to 7 (5: legendary, 6: mythical, 7: unique). Only by reflection, so it stays optional. */
final class Rarity {
    private static MethodHandle method;
    private static boolean broken;

    private Rarity() {}

    /** Always for a new item: with affixes on it the level would be the one of Apotheosis, and that is paid on top already. 0 without RarityCore. */
    static int of(Item item) {
        return level(new ItemStack(item));
    }

    /** The level of the item itself or the one it got from its affixes, whatever is higher. With affixes RarityCore only shows their rarity, but a unique weapon stays unique. */
    static int highest(ItemStack stack) {
        return Math.max(level(stack), of(stack.getItem()));
    }

    private static int level(ItemStack stack) {
        if (broken || !Services.PLATFORM.isModLoaded("raritycore")) return 0;
        try {
            if (method == null) method = MethodHandles.publicLookup().findStatic(Class.forName("org.yanbwe.raritycore.api.RarityCoreAPI"), "getRarity", MethodType.methodType(int.class, ItemStack.class));
            return (int) method.invokeExact(stack);
        } catch (Throwable e) {
            broken = true;
            Constants.LOG.warn("This version of RarityCore is not known, its levels do not count for the values of items: {}", e.toString());
            return 0;
        }
    }
}

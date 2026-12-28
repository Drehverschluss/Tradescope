package com.drehverschluss.tradescope.value;

import com.drehverschluss.tradescope.Constants;
import com.drehverschluss.tradescope.platform.Services;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/** The level RarityCore gives an item, 1 to 7 (5: legendary, 6: mythical, 7: unique). Only by reflection, so it stays optional. */
public final class Rarity {
    private static MethodHandle method, color;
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

    /** Exactly the level RarityCore shows for this very item: an item with a low rarity of Apotheosis has a low one. 0 without RarityCore. */
    public static int shown(ItemStack stack) {
        return level(stack);
    }

    /** Can RarityCore be asked at all? A version nobody knows counts as not there. */
    public static boolean isThere() {
        if (method == null) level(new ItemStack(net.minecraft.world.item.Items.STICK));
        return method != null && !broken;
    }

    /** The color of a level in RarityCore, white if nobody knows. */
    public static int color(int level) {
        if (broken || !Services.PLATFORM.isModLoaded("raritycore")) return 0xFFFFFF;
        try {
            if (color == null) color = MethodHandles.publicLookup().findStatic(Class.forName("org.yanbwe.raritycore.api.RarityCoreAPI"), "getRarityColor", MethodType.methodType(int.class, int.class));
            return (int) color.invokeExact(level) & 0xFFFFFF;
        } catch (Throwable e) {
            return 0xFFFFFF;
        }
    }

    private static int level(ItemStack stack) {
        if (broken || !Services.PLATFORM.isModLoaded("raritycore")) return 0;
        try {
            if (method == null) method = MethodHandles.publicLookup().findStatic(Class.forName("org.yanbwe.raritycore.api.RarityCoreAPI"), "getRarity", MethodType.methodType(int.class, ItemStack.class));
        } catch (ReflectiveOperationException | LinkageError e) {
            broken = true;
            Constants.LOG.warn("This version of RarityCore is not known, its levels do not count: {}", e.toString());
            return 0;
        }
        try {
            return (int) method.invokeExact(stack);
        } catch (Throwable e) { // only this item has none
            Constants.LOG.debug("RarityCore cannot say anything about {}: {}", stack, e.toString());
            return 0;
        }
    }
}

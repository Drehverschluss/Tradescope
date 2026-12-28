package com.drehverschluss.tradescope.compat.dungeondifficulty;

import com.drehverschluss.tradescope.Constants;
import com.drehverschluss.tradescope.platform.Services;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import javax.annotation.Nullable;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/**
 * Power levels of Dungeon Difficulty. With Dungeon Difficulty Addition its command does it, that one knows jewelry and relics too, otherwise Dungeon Difficulty itself. Only by reflection, so both stay
 * optional, and always on a copy: whatever goes wrong there, the item is still what it was.
 */
public final class PowerLevels {
    public static final String MOD = "dungeon_difficulty", ADDITION = "dungeon_difficulty_addition";
    private static final Set<Item> WARNED = ConcurrentHashMap.newKeySet();
    private static boolean missing;
    @Nullable
    private static Handles handles;

    private record Handles(Method isScaled, Method level, Method set) {}

    private PowerLevels() {}

    @Nullable
    private static Handles handles() {
        if (handles != null || missing) return handles;
        try {
            Class<?> scaling = Class.forName("net.dungeon_difficulty.logic.ItemScaling");
            Method set = Services.PLATFORM.isModLoaded(ADDITION) ? Class.forName("com.miki.dungeondifficultyaddition.scaling.AccessoryItemScaling").getMethod("applyCommandLevel", ItemStack.class, int.class)
                : scaling.getMethod("rescale", ItemStack.class, int.class);
            handles = new Handles(scaling.getMethod("isScaled", ItemStack.class), scaling.getMethod("getScaleFactor", ItemStack.class), set);
        } catch (ReflectiveOperationException | LinkageError e) {
            missing = true;
            Constants.LOG.warn("This version of Dungeon Difficulty is not known, mystery goods have no power level: {}", e.toString());
        }
        return handles;
    }

    /** False if this version is not known. */
    public static boolean isThere() {
        return handles() != null;
    }

    /** 0 if it has none. */
    public static int of(ItemStack stack) {
        Handles handles = handles();
        if (handles == null || stack.isEmpty()) return 0;
        try {
            return (boolean) handles.isScaled.invoke(null, stack) ? (int) handles.level.invoke(null, stack) : 0;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            warn(stack, e);
            return 0;
        }
    }

    /** The same stack if there is no level for it. */
    public static ItemStack with(ItemStack stack, int level) {
        Handles handles = handles();
        if (handles == null || stack.isEmpty() || level < 1) return stack;
        try {
            ItemStack made = stack.copy();
            handles.set.invoke(null, made, level);
            return made.is(stack.getItem()) && made.getCount() == stack.getCount() && of(made) > 0 ? made : stack;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            warn(stack, e);
            return stack;
        }
    }

    private static void warn(ItemStack stack, Throwable e) {
        if (WARNED.add(stack.getItem())) Constants.LOG.warn("Dungeon Difficulty has no power level for {} out of mystery goods, it stays as it is: {}", stack.getItem(), (e instanceof InvocationTargetException inside ? inside.getCause() : e).toString());
    }
}

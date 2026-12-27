package com.drehverschluss.tradescope.compat.apotheosis;

import com.drehverschluss.tradescope.Constants;
import java.lang.reflect.Method;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import javax.annotation.Nullable;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

/** Which affixes an item can have, asked of Apotheosis itself: its files say it in many different ways. Only by reflection, so it stays optional. */
public final class PossibleAffixes {
    public static final String MOD = "apotheosis", COMPONENT = "apotheosis:affixes";
    private static final String ROOT = "dev.shadowsoffire.apotheosis.";
    private static boolean broken;
    @Nullable
    private static Handles handles;

    private record Handles(Method applies, Method compatible, Method id, Method categoryOf, Method rarities, Object registry, Method affixes, Method affix) {}

    private PossibleAffixes() {}

    private static Handles handles() throws ReflectiveOperationException {
        if (handles != null) return handles;
        Class<?> affix = Class.forName(ROOT + "affix.Affix"), category = Class.forName(ROOT + "loot.LootCategory"), rarity = Class.forName(ROOT + "loot.LootRarity");
        Object registry = Class.forName(ROOT + "affix.AffixRegistry").getField("INSTANCE").get(null);
        return handles = new Handles(affix.getMethod("canApplyTo", ItemStack.class, category, rarity), affix.getMethod("isCompatibleWith", affix), affix.getMethod("id"), category.getMethod("forItem", ItemStack.class),
            Class.forName(ROOT + "loot.RarityRegistry").getMethod("getSortedRarities"), registry, registry.getClass().getMethod("getValues"), registry.getClass().getMethod("getValue", ResourceLocation.class));
    }

    private static void fail(Throwable e) {
        broken = true;
        Constants.LOG.warn("This version of Apotheosis is not known, lists show all affixes for every item: {}", e.toString());
    }

    /** The ids of all affixes this item can have in any rarity. Null if nobody can say it. */
    @Nullable
    public static Set<String> of(ItemStack item) {
        if (broken) return null;
        try {
            Handles handles = handles();
            Object category = handles.categoryOf.invoke(null, item);
            List<?> rarities = (List<?>) handles.rarities.invoke(null);
            Set<String> possible = new HashSet<>();
            for (Object affix : (Collection<?>) handles.affixes.invoke(handles.registry)) for (Object rarity : rarities) if ((boolean) handles.applies.invoke(affix, item, category, rarity)) {
                possible.add(handles.id.invoke(affix).toString());
                break;
            }
            return possible;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            fail(e);
            return null;
        }
    }

    /** Can both be on the same item? What nobody can say is possible. */
    public static boolean together(String one, String other) {
        if (broken) return true;
        try {
            Handles handles = handles();
            Object a = affix(handles, one), b = affix(handles, other);
            return a == null || b == null || a == b || (boolean) handles.compatible.invoke(a, b);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            fail(e);
            return true;
        }
    }

    @Nullable
    private static Object affix(Handles handles, String name) throws ReflectiveOperationException {
        ResourceLocation id = ResourceLocation.tryParse(name);
        return id == null ? null : handles.affix.invoke(handles.registry, id);
    }
}

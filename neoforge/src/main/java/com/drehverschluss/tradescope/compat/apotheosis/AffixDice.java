package com.drehverschluss.tradescope.compat.apotheosis;

import com.drehverschluss.tradescope.Constants;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/**
 * Gives an item affixes like any other loot: how rare they are depends on the world tier and the luck of the player, all of that is up to Apotheosis. Only by reflection, so it stays optional. Every number it
 * needs comes from the dice it is given, so the same dice always give the same affixes.
 */
public final class AffixDice {
    private static final String ROOT = "dev.shadowsoffire.apotheosis.";
    /** Items that Apotheosis could not work with. Each of them is told once, all others go on. */
    private static final Set<Item> WARNED = ConcurrentHashMap.newKeySet();
    /** Its methods are not there, so nothing can go. */
    private static boolean missing;
    @Nullable
    private static Handles handles;

    private record Handles(Method categoryOf, Method isNone, Method forPlayer, Method standalone, Object haven, Method rarity, Method color, Method create, Method hasAffixes, Method affixes, Method setName, Method id, Method get, Method name) {}

    private AffixDice() {}

    private static Handles handles() throws ReflectiveOperationException {
        if (handles != null) return handles;
        Class<?> category = Class.forName(ROOT + "loot.LootCategory"), rarity = Class.forName(ROOT + "loot.LootRarity"), context = Class.forName(ROOT + "tiers.GenContext"), tier = Class.forName(ROOT + "tiers.WorldTier"),
            helper = Class.forName(ROOT + "affix.AffixHelper"), holder = Class.forName("dev.shadowsoffire.placebo.reload.DynamicHolder");
        return handles = new Handles(category.getMethod("forItem", ItemStack.class), category.getMethod("isNone"), context.getMethod("forPlayer", RandomSource.class, Player.class),
            context.getMethod("standalone", RandomSource.class, tier, float.class, ServerLevel.class, BlockPos.class), tier.getField("HAVEN").get(null), rarity.getMethod("random", context), rarity.getMethod("color"),
            Class.forName(ROOT + "loot.LootController").getMethod("createLootItem", ItemStack.class, rarity, context), helper.getMethod("hasAffixes", ItemStack.class), helper.getMethod("getAffixes", ItemStack.class),
            helper.getMethod("setName", ItemStack.class, Component.class), holder.getMethod("getId"), holder.getMethod("get"), Class.forName(ROOT + "affix.Affix").getMethod("getName", boolean.class));
    }

    private static void warn(ItemStack stack, Throwable e) {
        if (WARNED.add(stack.getItem())) Constants.LOG.warn("Apotheosis has no affixes for {} out of mystery goods, it comes without: {}", stack.getItem(), (e instanceof InvocationTargetException inside ? inside.getCause() : e).toString());
    }

    /** False if this version is not known. */
    public static boolean isThere() {
        if (missing) return false;
        try {
            handles();
            return true;
        } catch (ReflectiveOperationException | LinkageError e) {
            missing = true;
            Constants.LOG.warn("This version of Apotheosis is not known, mystery goods have no affixes: {}", e.toString(), e);
            return false;
        }
    }

    public static boolean has(ItemStack stack) {
        try {
            return isThere() && (boolean) handles().hasAffixes.invoke(null, stack);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            return false;
        }
    }

    /** Null if there are no affixes for this item, or if something goes wrong with it. */
    @Nullable
    public static ItemStack roll(ItemStack stack, RandomSource random, ServerLevel level, @Nullable ServerPlayer player) {
        if (!isThere()) return null;
        try {
            Handles handles = handles();
            if ((boolean) handles.isNone.invoke(handles.categoryOf.invoke(null, stack))) return null;
            Object context = player != null ? handles.forPlayer.invoke(null, random, player) : handles.standalone.invoke(null, random, handles.haven, 0F, level, level.getSharedSpawnPos());
            Object rarity = handles.rarity.invoke(null, context);
            if (rarity == null) return null;
            ItemStack made = (ItemStack) handles.create.invoke(null, stack, rarity, context);
            if (made.isEmpty() || !(boolean) handles.hasAffixes.invoke(null, made)) return null;
            name(handles, made, random, (TextColor) handles.color.invoke(rarity));
            return made;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            warn(stack, e);
            return null;
        }
    }

    /**
     * Apotheosis names the item after two of its affixes, but in which order it goes through them is another one after every start of the server. So they are chosen once more here, from a list with a lasting order:
     * after a crash even the name is the same.
     */
    private static void name(Handles handles, ItemStack made, RandomSource random, TextColor color) throws ReflectiveOperationException {
        List<Object> affixes = new ArrayList<>(((java.util.Map<?, ?>) handles.affixes.invoke(null, made)).keySet());
        List<String> ids = new ArrayList<>();
        for (Object one : affixes) ids.add(handles.id.invoke(one).toString());
        List<Integer> order = new ArrayList<>(java.util.stream.IntStream.range(0, affixes.size()).boxed().sorted(Comparator.comparing(ids::get)).toList());
        if (order.isEmpty()) return;
        Object first = handles.get.invoke(affixes.get(order.remove(random.nextInt(order.size())))), second = order.isEmpty() ? null : handles.get.invoke(affixes.get(order.get(random.nextInt(order.size()))));
        Component text = Component.translatable("misc.apotheosis.affix_name." + (second == null ? "two" : "three"), handles.name.invoke(first, true), "", second == null ? "" : handles.name.invoke(second, false));
        handles.setName.invoke(null, made, text.copy().withStyle(Style.EMPTY.withColor(color).withItalic(false)));
    }
}

package com.drehverschluss.tradescope.wanted;

import com.drehverschluss.tradescope.Constants;
import com.drehverschluss.tradescope.platform.Services;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;
import javax.annotation.Nullable;
import net.minecraft.core.HolderLookup;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

/** FTB Filter System: its smart filters as a condition. Only by reflection and only what its interface for other mods offers, so it stays optional. */
public final class FtbFilter {
    public static final String MOD = "ftbfiltersystem";
    private static final String PACKAGE = "dev.ftb.mods.ftbfiltersystem.";

    /** A filter that can be used. @param lines what it says, one line for each part */
    record Read(Predicate<ItemStack> test, List<Component> lines) {}

    private FtbFilter() {}

    public static boolean isThere() {
        return Services.PLATFORM.isModLoaded(MOD);
    }

    private static Object call(Object target, String type, String name, Class<?>[] types, Object... args) throws ReflectiveOperationException {
        Method method = Class.forName(PACKAGE + type).getMethod(name, types);
        return method.invoke(target, args);
    }

    private static Object api() throws ReflectiveOperationException {
        return call(null, "api.FTBFilterSystemAPI", "api", new Class<?>[0]);
    }

    public static boolean isFilter(ItemStack stack) {
        if (stack.isEmpty() || !isThere()) return false;
        try {
            return (boolean) call(api(), "api.FTBFilterSystemAPI$API", "isFilterItem", new Class<?>[] {ItemStack.class}, stack);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            return false;
        }
    }

    /** What stands in a smart filter, empty if there is nothing. */
    public static String textOf(ItemStack filter) {
        try {
            return (String) call(null, "registry.item.SmartFilterItem", "getFilterString", new Class<?>[] {ItemStack.class}, filter);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            return "";
        }
    }

    /**
     * Reads the text of a filter once, it is used many times.
     *
     * @throws WantedException if it is broken, or empty: an empty one would fit everything there is
     */
    static Read read(String text, String key, HolderLookup.Provider registries) throws WantedException {
        try {
            Object filter = call(api(), "api.FTBFilterSystemAPI$API", "parseFilter", new Class<?>[] {String.class, HolderLookup.Provider.class}, text, registries);
            if (isEmpty(filter)) throw WantedException.wrong("with_filter_empty", "\"%s\": the filter is empty or has an empty part, so it would fit everything", key);
            List<Component> lines = new ArrayList<>();
            for (Object part : (List<?>) call(api(), "api.FTBFilterSystemAPI$API", "dump", new Class<?>[] {Class.forName(PACKAGE + "api.filter.SmartFilter")}, filter)) {
                int indent = (int) call(part, "api.filter.DumpedFilter", "indent", new Class<?>[0]);
                lines.add(Component.literal("  ".repeat(Math.max(0, indent))).append((Component) call(part, "api.filter.DumpedFilter", "display", new Class<?>[] {HolderLookup.Provider.class}, registries)));
            }
            @SuppressWarnings("unchecked") Predicate<ItemStack> test = (Predicate<ItemStack>) filter;
            return new Read(stack -> isFine(test, stack), List.copyOf(lines));
        } catch (InvocationTargetException e) { // the filter says itself what is wrong with it
            throw WantedException.wrong("with_filter", "\"%s\": the filter cannot be read: %s", key, String.valueOf(e.getCause() == null ? e : e.getCause().getMessage()));
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            Constants.LOG.warn("This version of FTB Filter System is not known, its filters cannot be used: {}", e.toString());
            throw WantedException.wrong("with_filter", "\"%s\": the filter cannot be read: %s", key, e.toString());
        }
    }

    /** All items the filter fits to, as they are when somebody has just made them. Every item of the game is asked once. @throws WantedException if the filter is broken or empty */
    public static List<net.minecraft.world.item.Item> itemsOf(String text, HolderLookup.Provider registries) throws WantedException {
        Read filter = read(text, "ftb_filter", registries);
        return net.minecraft.core.registries.BuiltInRegistries.ITEM.stream().filter(item -> item != net.minecraft.world.item.Items.AIR && filter.test.test(new ItemStack(item))).toList();
    }

    /** Something in it that has room for other parts and none in it. */
    private static boolean isEmpty(Object filter) throws ReflectiveOperationException {
        Class<?> compound = Class.forName(PACKAGE + "api.filter.SmartFilter$Compound");
        if (!compound.isInstance(filter)) return false;
        List<?> children = (List<?>) compound.getMethod("getChildren").invoke(filter);
        if (children.isEmpty()) return true;
        for (Object child : children) if (isEmpty(child)) return true;
        return false;
    }

    /** A filter with an expression or a script can fail for a single item: then it does not fit. */
    private static boolean isFine(Predicate<ItemStack> filter, ItemStack stack) {
        try {
            return filter.test(stack);
        } catch (RuntimeException | LinkageError e) {
            return false;
        }
    }

    @Nullable
    public static Component nameOf(ItemStack filter) {
        return filter.get(net.minecraft.core.component.DataComponents.CUSTOM_NAME);
    }
}

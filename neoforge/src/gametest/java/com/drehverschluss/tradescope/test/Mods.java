package com.drehverschluss.tradescope.test;

import java.lang.reflect.Constructor;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.fml.ModList;

/** Other mods, only by reflection: the tests compile and run without them. */
final class Mods {
    private Mods() {}

    static boolean loaded(String id) {
        return ModList.get().isLoaded(id);
    }

    static Item item(String id) {
        return BuiltInRegistries.ITEM.get(ResourceLocation.parse(id));
    }

    static Class<?> type(String name) {
        try {
            return Class.forName(name);
        } catch (ClassNotFoundException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Calls a method by its name; the target is a class for static methods. */
    static Object call(Object target, String name, Object... args) {
        for (Class<?> type = target instanceof Class<?> c ? c : target.getClass(); type != null; type = type.getSuperclass()) {
            for (Method method : type.getDeclaredMethods()) {
                if (method.getName().equals(name) && !method.isBridge() && fits(method.getParameterTypes(), args)) return run(() -> { method.setAccessible(true); return method.invoke(target, args); });
            }
            for (Class<?> part : type.getInterfaces()) for (Method method : part.getMethods()) {
                if (method.getName().equals(name) && fits(method.getParameterTypes(), args)) return run(() -> method.invoke(target, args));
            }
        }
        throw new IllegalStateException("no method " + name + " in " + target);
    }

    static Object create(String type, Object... args) {
        for (Constructor<?> constructor : type(type).getDeclaredConstructors()) {
            if (fits(constructor.getParameterTypes(), args)) return run(() -> { constructor.setAccessible(true); return constructor.newInstance(args); });
        }
        throw new IllegalStateException("no constructor for " + type);
    }

    /** The target is a class for static fields. */
    static Object get(Object target, String name) {
        return run(() -> {
            Class<?> type = target instanceof Class<?> c ? c : target.getClass();
            while (type.getSuperclass() != null && java.util.Arrays.stream(type.getDeclaredFields()).noneMatch(field -> field.getName().equals(name))) type = type.getSuperclass();
            var field = type.getDeclaredField(name);
            field.setAccessible(true);
            return field.get(target);
        });
    }

    static void set(Object target, Class<?> type, String name, Object value) {
        run(() -> {
            var field = type.getDeclaredField(name);
            field.setAccessible(true);
            field.set(target, value); // null for static fields
            return null;
        });
    }

    private interface Action {
        Object run() throws ReflectiveOperationException;
    }

    private static Object run(Action action) {
        try {
            return action.run();
        } catch (InvocationTargetException e) {
            throw e.getCause() instanceof RuntimeException cause ? cause : new IllegalStateException(e.getCause());
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    static boolean fits(Class<?>[] types, Object[] args) {
        if (types.length != args.length) return false;
        for (int i = 0; i < types.length; i++) {
            if (args[i] == null || types[i].isInstance(args[i])) continue;
            if (types[i] == int.class && args[i] instanceof Integer || types[i] == boolean.class && args[i] instanceof Boolean || types[i] == double.class && args[i] instanceof Double || types[i] == long.class && args[i] instanceof Long || types[i] == short.class && args[i] instanceof Short || types[i] == float.class && args[i] instanceof Float) continue;
            return false;
        }
        return true;
    }

    /** Tombstone rewards the first death of a player. */
    static void removeGifts(net.minecraft.world.entity.player.Player player) {
        var inventory = player.getInventory();
        for (int i = 0; i < 41; i++) if (BuiltInRegistries.ITEM.getKey(inventory.getItem(i).getItem()).getNamespace().equals("tombstone")) inventory.setItem(i, ItemStack.EMPTY);
        for (var entity : player.level().getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, player.getBoundingBox().inflate(4)))
            if (BuiltInRegistries.ITEM.getKey(entity.getItem().getItem()).getNamespace().equals("tombstone")) entity.discard();
    }

    // ---------------------------------------------------------------- Easy Villagers

    /** The block with a villager inside that sells the same as the given one. The villager itself disappears. */
    static BlockEntity traderBlock(Scene scene, BlockPos pos, Villager villager) {
        ItemStack item = new ItemStack(item("easy_villagers:villager"));
        call(type("de.maxhenkel.easyvillagers.datacomponents.VillagerData"), "applyToItem", item, villager);
        scene.merchants.remove(villager);
        villager.discard();
        scene.level.setBlock(pos, BuiltInRegistries.BLOCK.get(ResourceLocation.parse("easy_villagers:trader")).defaultBlockState(), 3);
        BlockEntity block = scene.level.getBlockEntity(pos);
        call(block, "setVillager", item);
        scene.merchants.add(inside(block));
        return block;
    }

    static Villager inside(BlockEntity traderBlock) {
        return (Villager) call(traderBlock, "getVillagerEntity");
    }

    static boolean open(BlockEntity traderBlock, Bot bot) {
        call(traderBlock, "openTradingGUI", bot.player());
        bot.read();
        return inside(traderBlock).getTradingPlayer() == bot.player();
    }

    // ---------------------------------------------------------------- sorting and deleting

    /** What a middle click with Inventory Sorter sends. */
    static void sort(Bot bot, int menuSlot) {
        Object action = type("cpw.mods.inventorysorter.Action").getEnumConstants()[0];
        bot.send((net.minecraft.network.protocol.common.custom.CustomPacketPayload) create("cpw.mods.inventorysorter.Network$ActionMessage", action, menuSlot));
    }

    /** What the delete key with Trash Slot sends. */
    static void delete(Bot bot, int menuSlot, boolean all) {
        bot.send((net.minecraft.network.protocol.common.custom.CustomPacketPayload) create("net.blay09.mods.trashslot.network.MessageDeleteFromSlot", menuSlot, all));
    }

    static ItemStack trash(Bot bot) {
        return (ItemStack) call(type("net.blay09.mods.trashslot.TrashHelper"), "getTrashItem", bot.player());
    }

    /** The words of a line in a hint. */
    static String text(Object line) {
        StringBuilder text = new StringBuilder();
        ((net.minecraft.util.FormattedCharSequence) get(line, "text")).accept((index, style, letter) -> { text.appendCodePoint(letter); return true; });
        return text.toString();
    }
}

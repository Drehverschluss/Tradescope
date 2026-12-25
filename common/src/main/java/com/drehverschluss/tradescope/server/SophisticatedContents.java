package com.drehverschluss.tradescope.server;

import com.drehverschluss.tradescope.Constants;
import com.drehverschluss.tradescope.platform.Services;
import java.util.HashSet;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;

/**
 * Sophisticated Backpacks and Sophisticated Storage keep what is in an item in the world, by a number that stands in the item. Looking it up is quick, and other than their
 * own way through the item it never makes a new number. Only by reflection, so both stay optional.
 */
final class SophisticatedContents {
    private static final String[][] STORAGES = {
        {"sophisticatedbackpacks", "net.p3pp3rf1y.sophisticatedbackpacks.backpack.BackpackStorage", "getBackpackContents"},
        {"sophisticatedstorage", "net.p3pp3rf1y.sophisticatedstorage.block.ItemContentsStorage", "getStorageContents"}};
    private static final Set<String> UNKNOWN = new HashSet<>();

    private SophisticatedContents() {}

    /** On the server thread. Items and upgrades both count. If a version of these mods is not known, every box that was ever used is full: better none is traded than a full one. */
    static boolean isFull(UUID content) {
        for (String[] storage : STORAGES) {
            if (!Services.PLATFORM.isModLoaded(storage[0])) continue;
            try {
                Object contents = Class.forName(storage[1]).getMethod("get").invoke(null);
                if (((Optional<?>) contents.getClass().getMethod(storage[2], UUID.class).invoke(contents, content)).filter(tag -> Boxes.hasItems((CompoundTag) tag)).isPresent()) return true;
            } catch (ReflectiveOperationException | LinkageError | RuntimeException e) {
                if (UNKNOWN.add(storage[0])) Constants.LOG.warn("This version of {} is not known, its used boxes cannot be traded between players: {}", storage[0], e.toString());
                return true;
            }
        }
        return false;
    }
}

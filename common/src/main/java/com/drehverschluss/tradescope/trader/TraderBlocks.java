package com.drehverschluss.tradescope.trader;

import com.drehverschluss.tradescope.Constants;
import com.drehverschluss.tradescope.platform.Services;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import javax.annotation.Nullable;
import net.minecraft.world.item.trading.Merchant;
import net.minecraft.world.level.block.entity.BlockEntity;

/** The trader block of Easy Villagers, a villager inside a block. Only by reflection, so the mod stays optional. */
public final class TraderBlocks {
    private static final String ID = "easy_villagers", ROOT = "de.maxhenkel.easyvillagers.";
    @Nullable
    private static MethodHandle villager;
    private static boolean broken;

    private TraderBlocks() {}

    /** The merchant inside this block, null if there is none. */
    @Nullable
    public static Merchant merchantIn(@Nullable BlockEntity block) {
        if (block == null || broken || !block.getClass().getName().startsWith(ROOT) || !Services.PLATFORM.isModLoaded(ID)) return null;
        try {
            Class<?> trader = Class.forName(ROOT + "blocks.tileentity.TraderTileentityBase");
            if (!trader.isInstance(block)) return null;
            // Not by listing the methods: some classes of the mod name client classes.
            if (villager == null) villager = MethodHandles.publicLookup().findVirtual(trader, "getVillagerEntity", MethodType.methodType(Class.forName(ROOT + "entity.EasyVillagerEntity")));
            return villager.invoke(block) instanceof Merchant merchant ? merchant : null;
        } catch (Throwable e) {
            broken = true;
            Constants.LOG.warn("This version of Easy Villagers is not known, nobody is told that its merchants are busy: {}", e.toString());
            return null;
        }
    }
}

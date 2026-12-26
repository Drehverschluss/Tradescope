package com.drehverschluss.tradescope.platform;

import com.drehverschluss.tradescope.Constants;
import com.drehverschluss.tradescope.platform.services.IPlatformHelper;
import com.drehverschluss.tradescope.stall.NeoForgeStalls;
import java.nio.file.Path;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.neoforged.fml.ModList;
import net.neoforged.fml.loading.FMLLoader;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.common.util.BlockSnapshot;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.EventHooks;
import net.neoforged.neoforge.items.IItemHandler;

public class NeoForgePlatformHelper implements IPlatformHelper {
    @Override
    public String getPlatformName() {
        return "NeoForge";
    }

    @Override
    public Path configFolder() {
        return FMLPaths.CONFIGDIR.get();
    }

    @Override
    public boolean isModLoaded(String modId) {
        return ModList.get().isLoaded(modId);
    }

    @Override
    public net.minecraft.nbt.CompoundTag persistentData(net.minecraft.world.entity.Entity entity) {
        return entity.getPersistentData();
    }

    @Override
    public boolean isMachine(Player player) {
        return player instanceof FakePlayer;
    }

    @Override
    public int mostStalls(MinecraftServer server, UUID player) {
        return NeoForgeStalls.mostStalls(server, player);
    }

    @Override
    public boolean mayBuild(ServerPlayer player, BlockPos pos) {
        Level level = player.level();
        return level.mayInteract(player, pos) && !EventHooks.onBlockPlace(player, BlockSnapshot.create(level.dimension(), level, pos), Direction.UP);
    }

    @Override
    public boolean isUndoing(Level level) {
        return level.restoringBlockSnapshots;
    }

    /** Of a copy: some mods write into the item as soon as somebody asks. If one fails, nobody knows what is in it. */
    @Override
    public boolean holdsItems(ItemStack stack) {
        try {
            IItemHandler inside = stack.copy().getCapability(Capabilities.ItemHandler.ITEM);
            if (inside != null) for (int i = 0; i < inside.getSlots(); i++) if (!inside.getStackInSlot(i).isEmpty()) return true;
            return false;
        } catch (RuntimeException | LinkageError e) {
            Constants.LOG.warn("Nobody can look into {}, so it is not traded between players: {}", stack.getItem(), e.toString());
            return true;
        }
    }

    @Override
    public boolean isDevelopmentEnvironment() {
        return !FMLLoader.isProduction();
    }

    @Override
    public boolean isLoaded(net.minecraft.server.MinecraftServer server, com.google.gson.JsonObject file) {
        if (!file.has(net.neoforged.neoforge.common.conditions.ConditionalOps.DEFAULT_CONDITIONS_KEY)) return true;
        try {
            var ops = new net.neoforged.neoforge.common.conditions.ConditionalOps<>(net.minecraft.resources.RegistryOps.create(com.mojang.serialization.JsonOps.INSTANCE, server.registryAccess()), server.getServerResources().managers().getConditionContext());
            return net.neoforged.neoforge.common.conditions.ICondition.conditionsMatched(ops, file);
        } catch (RuntimeException e) { // a kind of condition that belongs to a mod that is not there: the game leaves the file out as well
            return false;
        }
    }
}

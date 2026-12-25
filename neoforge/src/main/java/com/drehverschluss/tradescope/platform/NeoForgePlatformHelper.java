package com.drehverschluss.tradescope.platform;

import com.drehverschluss.tradescope.platform.services.IPlatformHelper;
import com.drehverschluss.tradescope.stall.NeoForgeStalls;
import java.nio.file.Path;
import java.util.UUID;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.neoforged.fml.ModList;
import net.neoforged.fml.loading.FMLLoader;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.common.util.FakePlayer;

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
    public boolean isMachine(Player player) {
        return player instanceof FakePlayer;
    }

    @Override
    public int mostStalls(MinecraftServer server, UUID player) {
        return NeoForgeStalls.mostStalls(server, player);
    }

    @Override
    public boolean isUndoing(Level level) {
        return level.restoringBlockSnapshots;
    }

    @Override
    public boolean isDevelopmentEnvironment() {
        return !FMLLoader.isProduction();
    }
}

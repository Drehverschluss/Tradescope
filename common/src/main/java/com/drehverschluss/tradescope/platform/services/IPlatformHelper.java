package com.drehverschluss.tradescope.platform.services;

import java.nio.file.Path;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

/** Facts about the loader and the installed mods. */
public interface IPlatformHelper {
    /** "NeoForge" or "Fabric". */
    String getPlatformName();

    /** Where mods keep their config files. */
    Path configFolder();

    /** Is a mod with this id installed (valid once mod loading has started). */
    boolean isModLoaded(String modId);

    /** Data of any entity that is saved with it. */
    net.minecraft.nbt.CompoundTag persistentData(net.minecraft.world.entity.Entity entity);

    /** A machine that only acts like a player. */
    boolean isMachine(Player player);

    /** At how many stalls this player can sell: the permission of the loader, or the setting of the server if there is none. Below 0 without a limit. The player may be offline. */
    int mostStalls(MinecraftServer server, UUID player);

    /** Server only: may this player build here? Asks every mod that protects land, as if a block was placed. */
    boolean mayBuild(ServerPlayer player, BlockPos pos);

    /** Another mod has forbidden to place something, and the loader puts the old blocks back right now. */
    boolean isUndoing(Level level);

    /** Server only: does this item offer other mods an inventory with something in it? The stack itself is not touched. */
    boolean holdsItems(ItemStack stack);

    /** Server only: does the game load this data pack file, or do the conditions in it say that it needs a mod or something else that is not there? */
    boolean isLoaded(MinecraftServer server, com.google.gson.JsonObject file);

    /** What this item can have in a component, by the names that stand in it: enchantments, or affixes of another mod. Null if nobody can say it. */
    @Nullable
    java.util.Set<String> possible(net.minecraft.resources.ResourceLocation component, ItemStack item, net.minecraft.core.HolderLookup.Provider registries);

    /** Whether two of these names can be on the same item. Null if nobody can say it. */
    @Nullable
    java.util.function.BiPredicate<String, String> together(net.minecraft.resources.ResourceLocation component, net.minecraft.core.HolderLookup.Provider registries);

    /** How far the time of day usually moves in a tick: 1 in the game, other mods can make days longer. */
    double dayTimePerTick(net.minecraft.server.level.ServerLevel level);

    /** Server only: does not return before all data of the world that was handed over for saving is really in its files. */
    void finishSaving();

    /** Running in a development environment (Gradle run). */
    boolean isDevelopmentEnvironment();

    /** "development" or "production". */
    default String getEnvironmentName() {
        return isDevelopmentEnvironment() ? "development" : "production";
    }
}

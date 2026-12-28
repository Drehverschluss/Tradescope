package com.drehverschluss.tradescope.platform;

import com.drehverschluss.tradescope.Constants;
import com.drehverschluss.tradescope.api.MysteryRevealEvent;
import com.drehverschluss.tradescope.compat.apotheosis.AffixDice;
import com.drehverschluss.tradescope.compat.apotheosis.PossibleAffixes;
import com.drehverschluss.tradescope.compat.apotheosis.WorldTiers;
import com.drehverschluss.tradescope.compat.dungeondifficulty.PowerLevels;
import com.drehverschluss.tradescope.mystery.Mystery;
import com.drehverschluss.tradescope.platform.services.IPlatformHelper;
import com.drehverschluss.tradescope.stall.NeoForgeStalls;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiPredicate;
import java.util.stream.Collectors;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.util.Unit;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.level.Level;
import net.neoforged.fml.ModList;
import net.neoforged.fml.loading.FMLLoader;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.BlockSnapshot;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.EventHooks;
import net.neoforged.neoforge.items.IItemHandler;

public class NeoForgePlatformHelper implements IPlatformHelper {
    private static final ResourceLocation ENCHANTMENTS = ResourceLocation.withDefaultNamespace("enchantments");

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

    /** The item is asked and not the enchantment: other mods change the answer there. */
    @Override
    public Set<String> possible(ResourceLocation component, ItemStack item, HolderLookup.Provider registries) {
        if (component.toString().equals(PossibleAffixes.COMPONENT)) return isModLoaded(PossibleAffixes.MOD) ? PossibleAffixes.of(item) : null;
        if (!component.equals(ENCHANTMENTS)) return null;
        try {
            return registries.lookupOrThrow(Registries.ENCHANTMENT).listElements().filter(item::supportsEnchantment).map(one -> one.key().location().toString()).collect(Collectors.toSet());
        } catch (RuntimeException | LinkageError e) {
            Constants.LOG.warn("Nobody can say which enchantments {} can have, lists show all of them: {}", item.getItem(), e.toString());
            return null;
        }
    }

    @Override
    public BiPredicate<String, String> together(ResourceLocation component, HolderLookup.Provider registries) {
        if (component.toString().equals(PossibleAffixes.COMPONENT)) return isModLoaded(PossibleAffixes.MOD) ? PossibleAffixes::together : null;
        if (!component.equals(ENCHANTMENTS)) return null;
        Map<String, Holder.Reference<Enchantment>> all = new HashMap<>();
        registries.lookupOrThrow(Registries.ENCHANTMENT).listElements().forEach(one -> all.put(one.key().location().toString(), one));
        return (one, other) -> !all.containsKey(one) || !all.containsKey(other) || Enchantment.areCompatible(all.get(one), all.get(other));
    }

    @Override
    public boolean givesAffixes() {
        return isModLoaded(PossibleAffixes.MOD) && AffixDice.isThere();
    }

    @Override
    public boolean hasAffixes(ItemStack stack) {
        return isModLoaded(PossibleAffixes.MOD) && AffixDice.has(stack);
    }

    @Override
    public ItemStack withAffixes(ItemStack stack, RandomSource random, ServerLevel level, @Nullable ServerPlayer player) {
        return isModLoaded(PossibleAffixes.MOD) ? AffixDice.roll(stack, random, level, player) : null;
    }

    @Override
    public boolean givesPowerLevels() {
        return isModLoaded(PowerLevels.MOD) && PowerLevels.isThere();
    }

    @Override
    public int powerLevel(ItemStack stack) {
        return isModLoaded(PowerLevels.MOD) ? PowerLevels.of(stack) : 0;
    }

    @Override
    public ItemStack withPowerLevel(ItemStack stack, int level) {
        return isModLoaded(PowerLevels.MOD) ? PowerLevels.with(stack, level) : stack;
    }

    @Override
    public int worldTier(ServerPlayer player) {
        return isModLoaded(PossibleAffixes.MOD) ? WorldTiers.of(player) : 1;
    }

    /** One item with the mark, whatever somebody has made out of it. Only a loot table can give several of the same, and never more than it gave. */
    @Override
    public ItemStack mysteryRevealed(ServerPlayer player, ItemStack found, String goods, int tier, boolean affixes) {
        ItemStack before = found.copy(), after;
        try {
            after = NeoForge.EVENT_BUS.post(new MysteryRevealEvent(player, found, goods, tier, affixes)).getItem();
        } catch (RuntimeException | LinkageError e) {
            Constants.LOG.error("Another mod or a script has failed with {} out of the mystery goods {}, it stays as it was", before, goods, e);
            return before;
        }
        if (after.isEmpty() || Mystery.isMystery(after)) {
            Constants.LOG.warn("Another mod or a script has left nothing usable of {} out of the mystery goods {}, it stays as it was", before, goods);
            return before;
        }
        if (after != found) after = after.copy(); // it may lie somewhere else as well
        after.setCount(Math.min(after.getCount(), Math.min(before.getCount(), after.getMaxStackSize())));
        after.set(Mystery.LUCKY, Unit.INSTANCE);
        return after;
    }

    @Override
    public double dayTimePerTick(net.minecraft.server.level.ServerLevel level) {
        float speed = level.getDayTimePerTick();
        return speed < 0 ? 1 : speed; // nobody has set one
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

    @Override
    public void finishSaving() {
        net.neoforged.neoforge.common.IOUtilities.waitUntilIOWorkerComplete();
    }
}

package com.drehverschluss.tradescope.stall;

import com.drehverschluss.tradescope.Constants;
import com.drehverschluss.tradescope.coin.Purses;
import com.drehverschluss.tradescope.inventory.InventoryDraft;
import com.drehverschluss.tradescope.market.Markets;
import com.drehverschluss.tradescope.mixin.ChunkMapAccessor;
import com.drehverschluss.tradescope.platform.Services;
import com.drehverschluss.tradescope.stall.KeptStalls.Bundle;
import com.drehverschluss.tradescope.stall.StallTrouble.Reason;
import com.drehverschluss.tradescope.swap.Swaps;
import com.drehverschluss.tradescope.trade.Currency;
import com.drehverschluss.tradescope.trade.Wallet;
import com.mojang.authlib.GameProfile;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.ChatFormatting;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.npc.AbstractVillager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ResolvableProfile;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;

/**
 * A stall is cleared away for its owner, who gets everything back later: the stall, goods, earnings and the villager. Each of both steps happens within one tick on the server
 * thread. The world, the players, the villagers and {@link KeptStalls} are in different files, and the server can die between any two of them:
 * <ul>
 * <li>Clearing: first the storage gets everything together with the number of the stall. If the stall is still in the world afterwards, it is not real ({@link #isStale}).
 * <li>Collecting items: the storage writes down what it has with and without them, then the player is saved with the items and a number. The number tells which is right.
 * <li>Collecting a villager: the storage keeps it until it is saved in the world. A villager in the world with a number that is still uncertain is not real ({@link #isStale}).
 * </ul>
 */
public final class Clearing {
    public static final String COLLECT = "collect";
    /** Stalls whose owner has been away for too long. They go at the end of the tick, not while the game goes through all blocks. */
    private static final Set<StallEntity> ABANDONED = new LinkedHashSet<>();

    /** Stalls that are gone, and their money is kept already. Before the server can die the world has to know that as well, or the goods beside them would be gone too. */
    private static final Set<StallEntity> GONE = new LinkedHashSet<>();

    private Clearing() {}

    private static Component text(String key, Object... args) {
        return Component.translatable("tradescope.shop.kept." + key, args);
    }

    // ---------------------------------------------------------------- away from the world

    /** Why it stays, null if everything lies ready for the owner now. */
    @Nullable
    public static Component clear(StallEntity stall) {
        if (stall.isRemoved() || stall.isStale() || !(stall.getLevel() instanceof ServerLevel level)) return new StallTrouble(Reason.GONE, stall.getBlockPos()).text();
        UUID owner = stall.owner();
        if (owner == null) return text("no_owner");
        if (StallStaff.isBusy(stall)) return new StallTrouble(Reason.BUSY, stall.getBlockPos()).text();
        MinecraftServer server = level.getServer();
        KeptStalls kept = KeptStalls.findOrCreate(server, owner);
        if (kept == null) return text("failed");
        String market = Markets.of(server).at(level.dimension(), stall.spot());
        List<CompoundTag> villagers = new ArrayList<>();
        StallWorker worker = stall.worker();
        if (worker != null) {
            if (worker.works()) worker.finish(level);
            villagers.add(worker.save().getCompound("villager"));
        }
        List<ItemStack> items = new ArrayList<>(List.of(Stalls.toItem(stall)));
        items.addAll(stall.shop().all());
        List<CompoundTag> saved = new ArrayList<>();
        for (ItemStack item : items) {
            CompoundTag tag = save(item, level.registryAccess());
            if (tag == null) return text("failed");
            saved.add(tag);
        }
        saved.addAll(stall.shop().lost()); // waits until its mod is back
        if (!kept.add(stall.id(), new Bundle(market == null ? "" : market, saved, villagers, stall.shop().money()))) return text("failed");

        // From here on it is in the storage, whatever happens to the stall.
        Stalls.vanish(stall);
        save(level, stall);
        Component name = stall.look().data().ownerName();
        Constants.LOG.info("The shop of {} at {} in {} was cleared away, everything lies ready for the owner", name.getString(), stall.getBlockPos().toShortString(), level.dimension().location());
        if (server.getPlayerList().getPlayer(owner) instanceof ServerPlayer player) tell(player);
        return null;
    }

    /** Its stall is gone, by a command or another mod, and the villager cannot be read right now: it waits for its owner. False if there is none. */
    static boolean keep(StallEntity stall) {
        UUID owner = stall.owner();
        if (owner == null || !(stall.getLevel() instanceof ServerLevel level)) return false;
        KeptStalls kept = KeptStalls.findOrCreate(level.getServer(), owner);
        if (kept == null || !kept.add(stall.id(), new Bundle("", List.of(), List.of(stall.worker().save().getCompound("villager")), 0))) return false;
        Constants.LOG.warn("The shop at {} is gone, and its villager cannot be read. It waits for {} until it can", stall.getBlockPos().toShortString(), stall.look().data().ownerName().getString());
        return true;
    }

    /** The same for items that cannot be read right now: nothing could fall down of them. @param lost see {@link StallShop#lost} */
    static void keep(StallEntity stall, List<CompoundTag> lost) {
        if (lost.isEmpty()) return;
        UUID owner = stall.owner();
        KeptStalls kept = owner == null || !(stall.getLevel() instanceof ServerLevel level) ? null : KeptStalls.findOrCreate(level.getServer(), owner);
        if (kept != null && kept.add(stall.id(), new Bundle("", lost, List.of(), 0))) Constants.LOG.warn("The shop at {} is gone. {} stacks in it cannot be read, they wait for {} until they can", stall.getBlockPos().toShortString(), lost.size(), stall.look().data().ownerName().getString());
        else Constants.LOG.error("The shop at {} is gone, and nobody can keep what cannot be read in it: {}", stall.getBlockPos().toShortString(), lost);
    }

    /**
     * The money in a stall that is gone by a command or another mod: it waits for its owner. Nobody else should pick it up, and it could be thousands of coins. Without an owner, or if
     * nobody can write it down, it falls down like the goods.
     */
    static void keep(StallEntity stall, long money) {
        if (money <= 0 || !(stall.getLevel() instanceof ServerLevel level)) return;
        UUID owner = stall.owner();
        KeptStalls kept = owner == null ? null : KeptStalls.findOrCreate(level.getServer(), owner);
        if (kept == null || !kept.add(stall.id(), new Bundle("", List.of(), List.of(), money))) {
            Constants.LOG.error("The shop at {} is gone, and nobody can keep the money in it: {}", stall.getBlockPos().toShortString(), money);
            if (Currency.current().hasPurse()) Stalls.drop(level, stall.getBlockPos(), Purses.asCoins(money));
            return;
        }
        Constants.LOG.info("The shop at {} is gone. The money in it waits for {}", stall.getBlockPos().toShortString(), stall.look().data().ownerName().getString());
        GONE.add(stall);
        if (level.getServer().getPlayerList().getPlayer(owner) instanceof ServerPlayer player) tell(player);
    }

    @Nullable
    private static CompoundTag save(ItemStack stack, HolderLookup.Provider registries) {
        try {
            return (CompoundTag) ItemStack.CODEC.encodeStart(registries.createSerializationContext(NbtOps.INSTANCE), stack).getOrThrow();
        } catch (RuntimeException e) { // a component of another mod
            Constants.LOG.error("An item in a shop cannot be saved, so the shop stays: {}", stack.getItem(), e);
            return null;
        }
    }

    /** All chunks it stood in, and the one its villager has come from: nothing of it should come back, even if it would be recognized. */
    private static void save(ServerLevel level, StallEntity stall) {
        Set<ChunkPos> chunks = new HashSet<>();
        for (int part = 0; part < StallSpace.WIDTH * StallSpace.DEPTH; part++) chunks.add(new ChunkPos(stall.getBlockPos().offset(StallSpace.offset(stall.facing(), part))));
        try {
            for (ChunkPos chunk : chunks) if (level.hasChunk(chunk.x, chunk.z)) ((ChunkMapAccessor) level.getChunkSource().chunkMap).tradescope$save(level.getChunk(chunk.x, chunk.z));
            if (stall.worker() != null && stall.worker().cameFrom() != null) StallStaff.saveEntities(level, stall.worker().cameFrom(), false);
        } catch (RuntimeException | LinkageError e) {
            Constants.LOG.warn("The place of the shop at {} is only saved later", stall.getBlockPos().toShortString(), e);
        }
    }

    /** It lies in the storage already, only a file of the world has not heard of it before the server has crashed. Nothing of it is real. */
    static boolean isStale(StallEntity stall) {
        UUID owner = stall.owner();
        return owner != null && stall.getLevel() instanceof ServerLevel level && KeptStalls.isGone(level.getServer(), owner, stall.id());
    }

    /** The same for a villager out of the files of the world. */
    public static boolean isStale(ServerLevel level, AbstractVillager villager) {
        return KeptStalls.holds(level.getServer(), villager.getUUID(), ((Handed) villager).tradescope$handed());
    }

    static void removeStale(StallEntity stall) {
        Constants.LOG.warn("The shop at {} was cleared away before the server has stopped, it is removed", stall.getBlockPos().toShortString());
        Stalls.vanish(stall);
    }

    // ---------------------------------------------------------------- nobody comes any more

    /** Only on marketplaces, and never what an operator has built: the merchants of a town have no owner who comes by. */
    static void look(StallEntity stall) {
        int days = Services.CONFIG.clearAfterDays();
        if (days <= 0 || !(stall.getLevel() instanceof ServerLevel level)) return;
        UUID owner = stall.owner();
        Markets markets = Markets.of(level.getServer());
        if (owner == null || markets.at(level.dimension(), stall.spot()) == null || level.getServer().getPlayerList().getPlayer(owner) != null || markets.daysAway(owner) < days) return;
        if (stall.worker() != null && stall.worker().isHired() || level.getServer().getPlayerList().isOp(new GameProfile(owner, stall.look().data().owner().flatMap(ResolvableProfile::name).orElse("")))) return;
        ABANDONED.add(stall);
    }

    /** At the end of every tick. */
    public static void tick() {
        for (StallEntity stall : ABANDONED) {
            Component problem = clear(stall);
            if (problem != null) Constants.LOG.debug("The abandoned shop at {} stays: {}", stall.getBlockPos().toShortString(), problem.getString());
        }
        ABANDONED.clear();
        for (StallEntity stall : GONE) if (stall.getLevel() instanceof ServerLevel level) {
            save(level, stall);
            StallStaff.saveEntities(level, new ChunkPos(stall.getBlockPos()), true);
        }
        GONE.clear();
    }

    public static void stopped() {
        ABANDONED.clear();
        GONE.clear();
        KeptStalls.clear();
    }

    // ---------------------------------------------------------------- back to the owner

    public static boolean hasSomething(@Nullable ServerPlayer player) {
        KeptStalls kept = player == null ? null : KeptStalls.find(player.server, player.getUUID());
        return kept != null && !kept.isEmpty();
    }

    public static void joined(ServerPlayer player) {
        KeptStalls kept = KeptStalls.find(player.server, player.getUUID());
        if (kept == null) return;
        kept.settle(((Handed) player).tradescope$handed());
        if (!kept.isEmpty()) tell(player);
    }

    private static void tell(ServerPlayer player) {
        List<Bundle> bundles = KeptStalls.find(player.server, player.getUUID()).bundles();
        String market = bundles.getLast().market();
        Component what = isOnlyMoney(player) ? text("cleared.money") : bundles.size() > 1 ? text("cleared.many", bundles.size()) : market.isEmpty() ? text("cleared") : text("cleared.market", market);
        player.sendSystemMessage(what.copy().withStyle(ChatFormatting.YELLOW).append(" ").append(button(player)));
    }

    /** Of shops that are gone by a command, their goods have fallen down there. */
    private static boolean isOnlyMoney(ServerPlayer player) {
        KeptStalls kept = KeptStalls.find(player.server, player.getUUID());
        return kept != null && !kept.isEmpty() && kept.bundles().stream().allMatch(bundle -> bundle.money() > 0 && bundle.items().isEmpty() && bundle.villagers().isEmpty());
    }

    private static Component button(ServerPlayer player) {
        return text("collect").copy().withStyle(style -> style.withColor(ChatFormatting.GREEN).withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/tradescope " + COLLECT))
            .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, text(isOnlyMoney(player) ? "collect.hint.money" : "collect.hint"))));
    }

    /** What has room, the rest goes on waiting. Tells the player how it went. Returns whether anything has moved. */
    public static boolean collect(ServerPlayer player) {
        KeptStalls kept = KeptStalls.find(player.server, player.getUUID());
        if (kept == null || kept.isEmpty()) return refuse(player, "nothing");
        if (!player.isAlive() || player.isSpectator() || Services.PLATFORM.isMachine(player) || player.containerMenu != player.inventoryMenu || Swaps.isTrading(player)) return refuse(player, "not_now");
        ServerLevel level = player.serverLevel();
        InventoryDraft draft = Moves.draft(player);
        List<Vec3> taken = new ArrayList<>();
        List<Bundle> withoutItems = new ArrayList<>();
        record Leaving(int bundle, CompoundTag saved, AbstractVillager villager, Vec3 place) {}
        List<Leaving> leaving = new ArrayList<>();
        boolean items = false, noPlace = false, noRoom = false, noCoins = false;
        Wallet wallet = Purses.wallet(player);
        for (Bundle bundle : kept.bundles()) {
            long money = bundle.money();
            if (money > 0 && !Currency.current().hasPurse()) noCoins = true;
            else if (money > 0) { // into the purse, and what has no room there as coins
                long stored = Math.min(money, wallet.room());
                wallet = wallet.with(wallet.money() + stored);
                money -= stored;
                for (ItemStack coins : Purses.asCoins(money)) money -= (coins.getCount() - draft.insertSome(coins, coins.getCount())) * Currency.current().coin(coins).value();
                items |= money < bundle.money();
                noRoom |= money > 0;
            }
            List<CompoundTag> left = new ArrayList<>();
            for (CompoundTag tag : bundle.items()) {
                // All of it or nothing: without the data of a mod that is not there it would be another item for ever.
                var read = ItemStack.CODEC.parse(level.registryAccess().createSerializationContext(NbtOps.INSTANCE), tag);
                read.ifError(error -> Constants.LOG.warn("A kept item cannot be read, it goes on waiting: {}", error.message()));
                ItemStack stack = read.result().orElse(ItemStack.EMPTY);
                int rest = stack.isEmpty() ? 0 : (int) draft.insertSome(stack, stack.getCount());
                CompoundTag saved = stack.isEmpty() || rest == stack.getCount() ? tag : rest == 0 ? null : save(stack.copyWithCount(rest), level.registryAccess());
                if (saved != tag) items = true;
                noRoom |= rest > 0;
                if (saved != null) left.add(saved);
            }
            for (CompoundTag tag : bundle.villagers()) {
                AbstractVillager villager = read(level, tag);
                Vec3 place = villager == null ? null : StallStaff.placeBeside(player, villager, taken);
                noPlace |= villager != null && place == null;
                if (place == null) continue;
                taken.add(place);
                leaving.add(new Leaving(withoutItems.size(), tag, villager, place));
            }
            withoutItems.add(new Bundle(bundle.market(), left, bundle.villagers(), money));
        }
        if (!items && leaving.isEmpty()) return refuse(player, noPlace ? "no_place" : noRoom ? "inventory_full" : noCoins ? "no_coins" : "missing");

        UUID number = UUID.randomUUID();
        Set<UUID> numbers = new HashSet<>();
        for (Leaving one : leaving) {
            Handed.Mark mark = new Handed.Mark(player.getUUID(), UUID.randomUUID());
            ((Handed) one.villager).tradescope$handed(mark);
            numbers.add(mark.number());
        }
        if (!kept.begin(number, withoutItems, numbers)) return refuse(player, "failed");
        if (items) {
            if (!Moves.write(player, draft)) {
                kept.cancel(numbers);
                return refuse(player, "failed");
            }
            Purses.traded(player, wallet);
            ((Handed) player).tradescope$handed(new Handed.Mark(player.getUUID(), number));
            StallStaff.save(player);
        }
        List<Bundle> left = new ArrayList<>(withoutItems);
        Set<Long> chunks = new HashSet<>();
        List<AbstractVillager> out = new ArrayList<>();
        for (Leaving one : leaving) {
            if (!StallStaff.letOut(level, one.villager, one.place, player.getYRot() + 180)) continue;
            out.add(one.villager);
            chunks.add(ChunkPos.asLong(one.villager.blockPosition()));
            Bundle bundle = left.get(one.bundle);
            left.set(one.bundle, new Bundle(bundle.market(), bundle.items(), bundle.villagers().stream().filter(tag -> tag != one.saved).toList(), bundle.money()));
        }
        for (long chunk : chunks) StallStaff.saveEntities(level, new ChunkPos(chunk), true); // on the disk before they leave the storage
        kept.finish(left, numbers);
        for (AbstractVillager villager : out) ((Handed) villager).tradescope$handed(null);
        if (kept.isEmpty()) player.sendSystemMessage(text("done").copy().withStyle(ChatFormatting.YELLOW));
        else player.sendSystemMessage(text(noPlace ? "rest.no_place" : noRoom ? "rest" : noCoins ? "no_coins" : "missing").copy().withStyle(ChatFormatting.YELLOW).append(" ").append(button(player)));
        return true;
    }

    private static boolean refuse(ServerPlayer player, String key) {
        Component text = text(key).copy().withStyle(ChatFormatting.YELLOW);
        player.sendSystemMessage(hasSomething(player) ? text.copy().append(" ").append(button(player)) : text);
        return false;
    }

    /** Null if it cannot be read right now. */
    @Nullable
    private static AbstractVillager read(ServerLevel level, CompoundTag tag) {
        if (StallWorker.missingProfession(tag) != null) return null;
        try {
            return StallWorker.make(level, tag);
        } catch (RuntimeException | LinkageError e) {
            Constants.LOG.error("A kept villager cannot be read, it goes on waiting", e);
            return null;
        }
    }
}

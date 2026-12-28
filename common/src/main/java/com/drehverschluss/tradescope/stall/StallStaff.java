package com.drehverschluss.tradescope.stall;

import com.drehverschluss.tradescope.Constants;
import com.drehverschluss.tradescope.gambler.Gambler;
import com.drehverschluss.tradescope.gambler.OwnTraders;
import com.drehverschluss.tradescope.market.Markets;
import com.drehverschluss.tradescope.mixin.ChunkMapAccessor;
import com.drehverschluss.tradescope.mixin.EntityManagerAccessor;
import com.drehverschluss.tradescope.mixin.ServerLevelAccessor;
import com.drehverschluss.tradescope.platform.Services;
import com.drehverschluss.tradescope.server.BusyMerchants;
import com.drehverschluss.tradescope.server.Reroll;
import com.drehverschluss.tradescope.stall.StallTrouble.Reason;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.stream.Stream;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.stats.Stats;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.npc.AbstractVillager;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.npc.VillagerData;
import net.minecraft.world.entity.npc.VillagerProfession;
import net.minecraft.world.entity.npc.VillagerType;
import net.minecraft.world.entity.vehicle.DismountHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.pathfinder.PathType;
import net.minecraft.world.level.pathfinder.WalkNodeEvaluator;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * How villagers get behind the counter of a stall, trade there, and get out again. They move and are never copied: everything happens within one tick on the server thread, and
 * the old place is only given up once the new one has the whole villager. The gambler moves in the same way, but only into a shop of his own. Server only.
 */
public final class StallStaff {
    /** Blocks around the stall. */
    private static final double NEAR = 3;
    private static final int MOST = 30;
    private static final List<MemoryModuleType<net.minecraft.core.GlobalPos>> GIVEN_UP = List.of(MemoryModuleType.HOME, MemoryModuleType.JOB_SITE, MemoryModuleType.POTENTIAL_JOB_SITE);
    /** Somebody has built over their stall in this tick. Whatever comes to stand there now, they do not suffocate in it. */
    private static final List<AbstractVillager> FREED = new ArrayList<>();

    private StallStaff() {}

    static Component text(String key) {
        return Component.translatable("tradescope.shop.answer." + key);
    }

    // ---------------------------------------------------------------- who is there

    /** Somebody beside an empty stall. @param entity its number in the world, @param refusal why it cannot come in: the last part of a translation key,
     * @param minutes until the gambler moves on, 0 for villagers */
    public record Nearby(int entity, StallWorker.Shown shown, Optional<String> refusal, int minutes) {}

    static boolean takesVillagers(StallEntity stall) {
        return !takesGambler(stall) && !StallForm.get(stall.getLevel().registryAccess(), stall.look().data().form()).hasFigure();
    }

    /** Only the gambler gets into his shop. */
    static boolean takesGambler(StallEntity stall) {
        return stall.look().data().form().equals(Gambler.ID);
    }

    /** Everybody but the gambler works where villagers do. */
    private static boolean takes(StallEntity stall, Gambler own) {
        return own.look().isGambler() ? takesGambler(stall) : takesVillagers(stall);
    }

    /** Marketplaces are for players who sell themselves. Only operators in creative mode bring merchants there, for a town. Whoever stands at such a stall already stays. */
    static boolean isForOwners(ServerPlayer player, StallEntity stall) {
        return !mayHire(player) && Markets.of(player.server).at(player.level().dimension(), stall.spot()) != null;
    }

    /** Everybody the player can see there. @param land what is known about the places where they stand: asking again and again would make other mods talk every time */
    static List<Nearby> nearby(ServerPlayer player, StallEntity stall, Map<BlockPos, Boolean> land) {
        boolean villagers = takesVillagers(stall), gambler = takesGambler(stall);
        if (stall.look().data().keeper() != StallData.Keeper.NOBODY || !villagers && !gambler || isForOwners(player, stall)) return List.of();
        List<? extends AbstractVillager> near = villagers ? player.serverLevel().getEntities(EntityType.VILLAGER, area(stall), villager -> villager.isAlive() && sees(player, villager)) : List.of();
        return Stream.concat(near.stream(), player.serverLevel().getEntities(Gambler.type, area(stall), one -> one.isAlive() && (villagers || one.look().isGambler()) && sees(player, one)).stream())
            .sorted(Comparator.comparingInt(Entity::getId)).limit(MOST)
            .map(villager -> new Nearby(villager.getId(), shown(villager), Optional.ofNullable(refusal(stall, villager, () -> land.computeIfAbsent(villager.blockPosition().immutable(), pos -> Services.PLATFORM.mayBuild(player, pos)))),
                villager instanceof Gambler one ? one.minutesLeft() : 0)).toList();
    }

    /** A child never wears the clothes of a profession, whatever its data say. */
    private static StallWorker.Shown shown(AbstractVillager villager) {
        StallWorker.Shown shown = StallWorker.Shown.of(villager);
        return villager.isBaby() ? new StallWorker.Shown(shown.id(), shown.data().setProfession(VillagerProfession.NONE), shown.name()) : shown;
    }

    private static AABB area(StallEntity stall) {
        return StallSpace.room(stall.getBlockPos(), stall.facing()).inflate(NEAR);
    }

    @Nullable
    private static String refusal(StallEntity stall, AbstractVillager merchant, java.util.function.BooleanSupplier mayBuild) {
        if (merchant instanceof Villager villager) {
            VillagerProfession profession = villager.getVillagerData().getProfession();
            if (villager.isBaby()) return "child";
            if (profession == VillagerProfession.NITWIT) return "nitwit";
            if (profession == VillagerProfession.NONE) return "no_profession";
        } else if (((Gambler) merchant).file() == null) return "no_file";
        else if (!takes(stall, (Gambler) merchant)) return "own_shop";
        if (merchant.isTrading()) return "trading";
        return mayBuild.getAsBoolean() ? null : "land";
    }

    /** No wall in between, and glass is one too: otherwise somebody could stand outside of a hall and take the merchants through its windows. The stall itself never is in the way. */
    private static boolean sees(ServerPlayer player, Entity entity) {
        Vec3 eye = player.getEyePosition(), feet = entity.position();
        for (double height : new double[] {entity.getEyeHeight(), entity.getBbHeight() / 2, 0.2}) if (isFree(player.level(), eye, feet.add(0, height, 0))) return true;
        return false;
    }

    private static boolean isFree(Level level, Vec3 from, Vec3 to) {
        return BlockGetter.traverseBlocks(from, to, level, (world, pos) -> {
            BlockState state = world.getBlockState(pos);
            return state.is(Stalls.block) || state.getCollisionShape(world, pos).clip(from, to, pos) == null ? null : false;
        }, world -> true);
    }

    // ---------------------------------------------------------------- coming in

    /** Why it was refused, null if the villager stands behind the counter now. */
    @Nullable
    static Component takeIn(ServerPlayer player, StallEntity stall, int entity) {
        if (stall.look().data().keeper() != StallData.Keeper.NOBODY || !stall.isEmpty()) return text("not_empty");
        ServerLevel level = player.serverLevel();
        Entity who = level.getEntity(entity);
        boolean own = who instanceof Gambler || who == null && takesGambler(stall); // he may have moved on in this moment
        if (!takesVillagers(stall) && !(own && takesGambler(stall) && (who == null || takes(stall, (Gambler) who)))) return text("own_figure");
        if (isForOwners(player, stall)) return text("on_market");
        if (stall.isPausing()) return text("wait");
        if (!(who instanceof AbstractVillager villager) || villager.getType() != (own ? Gambler.type : EntityType.VILLAGER) || !villager.isAlive() || !villager.getBoundingBox().intersects(area(stall))) return text("villager_gone");
        if (!sees(player, villager)) return text("villager_hidden");
        String refusal = refusal(stall, villager, () -> Services.PLATFORM.mayBuild(player, villager.blockPosition()));
        if (refusal != null) return Component.translatable("tradescope.shop.villager.hint." + refusal);

        if (villager.isSleeping()) villager.stopSleeping(); // its bed is free then
        StallWorker worker;
        try {
            CompoundTag saved = StallWorker.data(villager);
            saved.remove("Passengers"); // whoever sits on it stays in the world
            saved.remove("leash");
            worker = new StallWorker(stall, saved, stall.look().data().form(), false);
            AbstractVillager same = worker.merchant();
            VillagerData before = StallWorker.Shown.of(villager).data(), after = StallWorker.Shown.of(same).data();
            if (same.getType() != villager.getType() || before.getProfession() != after.getProfession() || before.getLevel() != after.getLevel() || same.getOffers().size() != villager.getOffers().size()) throw new IllegalStateException("not the same villager");
        } catch (RuntimeException | LinkageError e) { // another mod: it stays where it is
            Constants.LOG.error("{} cannot come to the shop at {}", villager, stall.getBlockPos().toShortString(), e);
            return text("failed");
        }
        if (villager instanceof Villager worked) for (MemoryModuleType<net.minecraft.core.GlobalPos> place : GIVEN_UP) {
            worked.releasePoi(place);
            worker.villager().getBrain().eraseMemory(place);
        }
        if (worker.merchant() instanceof Gambler stays) stays.worksHere(true); // no time as long as he stands here
        if (villager.isLeashed()) villager.dropLeash(true, true);
        worker.cameFrom(villager.chunkPosition());
        stall.employ(worker);
        villager.discard(); // a boat or a cart stays where it is
        arrived(level, stall);
        return null;
    }

    /** Saved now, before the game writes the place it has come from: if the server dies in between, it must not be missing in both files. */
    private static void arrived(ServerLevel level, StallEntity stall) {
        level.playSound(null, stall.getBlockPos(), SoundEvents.VILLAGER_YES, SoundSource.NEUTRAL, 1, 1);
        saveChunk(level, stall);
        StallList.save(level.getServer());
    }

    private static void saveChunk(ServerLevel level, StallEntity stall) {
        try {
            ((ChunkMapAccessor) level.getChunkSource().chunkMap).tradescope$save(level.getChunkAt(stall.getBlockPos()));
        } catch (RuntimeException | LinkageError e) {
            Constants.LOG.warn("The shop at {} is only saved later", stall.getBlockPos().toShortString(), e);
        }
    }

    /**
     * A villager out of an item goes straight behind the counter. Whoever looks after the empty stall holds it in the hand. The item is used up in every game mode, otherwise the
     * villager would be there twice.
     */
    @Nullable
    static Component takeIn(ServerPlayer player, StallEntity stall, ItemStack item) {
        if (stall.look().data().keeper() != StallData.Keeper.NOBODY || !stall.isEmpty()) return text("not_empty");
        if (!takesVillagers(stall)) return text("own_figure");
        if (isForOwners(player, stall)) return text("on_market");
        if (stall.isPausing()) return text("wait");
        ServerLevel level = player.serverLevel();
        Villager villager = VillagerItems.read(level, item);
        if (villager == null) return text("failed");
        String refusal = refusal(stall, villager, () -> true);
        if (refusal != null) return Component.translatable("tradescope.shop.villager.hint." + refusal);
        try {
            StallWorker worker = new StallWorker(stall, villager.saveWithoutId(new CompoundTag()), stall.look().data().form(), false);
            worker.villager();
            stall.employ(worker);
        } catch (RuntimeException | LinkageError e) {
            Constants.LOG.error("{} cannot come out of its item to the shop at {}", villager, stall.getBlockPos().toShortString(), e);
            return text("failed");
        }
        item.shrink(1);
        save(player);
        arrived(level, stall);
        return null;
    }

    /**
     * The item is gone, and the file of the player has to know it before the stall is saved. Otherwise it would be back after a crash, while its villager stands at the stall with a
     * number of its own, and nobody could tell that they are the same.
     */
    static void save(ServerPlayer player) {
        PlayerFile.save(player);
    }

    // ---------------------------------------------------------------- hired by an operator

    /** Only operators in creative mode make merchants out of nothing. */
    static boolean mayHire(ServerPlayer player) {
        return Stalls.isOperator(player) && player.isCreative();
    }

    static boolean canBeHired(StallEntity stall) {
        return takesGambler(stall) || takesVillagers(stall) && !StallForm.professions(stall.getLevel().registryAccess(), stall.look().data().form()).isEmpty();
    }

    @Nullable
    static Component hire(ServerPlayer player, StallEntity stall) {
        if (!mayHire(player)) return text("operators_only");
        if (stall.look().data().keeper() != StallData.Keeper.NOBODY || !stall.isEmpty()) return text("not_empty");
        if (stall.isPausing()) return text("wait");
        return hire(stall, stall.look().data().form(), stall.look().data().tier(), null) ? null : text("nobody_to_hire");
    }

    /** Nobody has traded with it, so nobody misses it. Never somebody a player has brought. */
    static boolean canBeReplaced(StallEntity stall) {
        StallWorker worker = stall.worker();
        if (worker == null || !worker.isHired() || !worker.works() || isBusy(stall) || !(worker.merchant() instanceof Villager villager)) return false;
        return villager.getVillagerXp() <= VillagerData.getMinXpPerLevel(stall.progress().tier()) && villager.getVillagerData().getLevel() == stall.progress().tier() && villager.getOffers().stream().allMatch(offer -> offer.getUses() == 0);
    }

    /** The one behind the counter disappears, a completely new one comes: for the form the stall had at the beginning. */
    @Nullable
    static Component replace(ServerPlayer player, StallEntity stall) {
        if (!mayHire(player)) return text("operators_only");
        if (!canBeReplaced(stall)) return isBusy(stall) ? new StallTrouble(Reason.BUSY, stall.getBlockPos()).text() : text("not_replaceable");
        if (stall.isPausing()) return text("wait");
        return hire(stall, stall.worker().form(), stall.progress().tier(), stall.worker().villager().getVillagerData().getProfession()) ? null : text("nobody_to_hire");
    }

    /** Like a villager that has come this far: the offers of all levels up to this one and the experience it begins with. @param not who was there before, somebody else comes if there is a choice */
    private static boolean hire(StallEntity stall, ResourceLocation form, int tier, @Nullable VillagerProfession not) {
        ServerLevel level = (ServerLevel) stall.getLevel();
        if (form.equals(Gambler.ID)) {
            Gambler gambler = Gambler.of(level, OwnTraders.get(Gambler.ID), tier);
            gambler.setPos(Vec3.atBottomCenterOf(stall.getBlockPos()));
            stall.employ(new StallWorker(stall, StallWorker.data(gambler), form, true));
            arrived(level, stall);
            return true;
        }
        if (StallForm.get(level.registryAccess(), form).hasFigure()) return false;
        List<VillagerProfession> professions = new ArrayList<>(StallForm.professions(level.registryAccess(), form));
        if (professions.size() > 1) professions.remove(not);
        while (!professions.isEmpty()) {
            Villager villager = EntityType.VILLAGER.create(level);
            villager.setVillagerData(new VillagerData(VillagerType.byBiome(level.getBiome(stall.getBlockPos())), professions.remove(level.random.nextInt(professions.size())), tier));
            villager.setVillagerXp(VillagerData.getMinXpPerLevel(tier));
            villager.setPos(Vec3.atBottomCenterOf(stall.getBlockPos())); // maps show the way from here
            Reroll.roll(villager);
            if (villager.getOffers().isEmpty()) continue;
            stall.employ(new StallWorker(stall, villager.saveWithoutId(new CompoundTag()), form, true));
            arrived(level, stall);
            return true;
        }
        return false;
    }

    /** Another kind of stall, or another level: it changes in the world at once. @param form steps through the list of all forms, @param tier 0 for the same one */
    @Nullable
    static Component rebuild(ServerPlayer player, StallEntity stall, int form, int tier) {
        if (!mayHire(player)) return text("operators_only");
        StallData data = stall.look().data();
        if (data.keeper() != StallData.Keeper.NOBODY || !stall.isEmpty()) return text("not_empty");
        if (tier < 0 || tier > StallData.TIERS) return text("bad_pattern");
        if (form != 0) {
            List<ResourceLocation> all = StallForm.all(stall.getLevel().registryAccess());
            int now = all.indexOf(StallForm.known(stall.getLevel().registryAccess(), data.form()));
            data = data.withForm(all.get(Math.floorMod(now + form, all.size())));
        }
        stall.setData(tier == 0 ? data : data.withTier(tier));
        return null;
    }

    // ---------------------------------------------------------------- trading

    /** A right click on the stall: the same as on a villager in the world. */
    static void trade(ServerPlayer player, StallEntity stall) {
        StallWorker worker = stall.worker();
        if (worker.missing() != null) {
            if (Stalls.mayKeep(player, stall)) Stalls.openOwn(player, stall); // the window says why
            else Stalls.nobodyHere(player);
            return;
        }
        if (!worker.works()) {
            player.sendSystemMessage(text("villager_broken"));
            return;
        }
        AbstractVillager villager = worker.merchant();
        if (villager instanceof Gambler gambler && gambler.file() == null) {
            if (Stalls.mayKeep(player, stall)) Stalls.openOwn(player, stall);
            else Stalls.nobodyHere(player);
            return;
        }
        if (villager.isTrading()) {
            BusyMerchants.clicked(player, villager);
            return;
        }
        player.awardStat(Stats.TALKED_TO_VILLAGER);
        if (villager.getOffers().isEmpty()) {
            if (Stalls.mayKeep(player, stall)) Stalls.openOwn(player, stall);
            else player.level().playSound(null, stall.getBlockPos(), SoundEvents.VILLAGER_NO, SoundSource.NEUTRAL, 1, 1);
            return;
        }
        if (villager instanceof Villager one) one.updateSpecialPrices(player);
        villager.setTradingPlayer(player);
        villager.setPos(player.position()); // experience and gifts of other mods appear in front of the counter, not behind it
        OptionalInt menu = player.openMenu(new SimpleMenuProvider((id, inventory, who) -> new StallWorkerMenu(id, inventory, stall, villager), villager.getDisplayName()));
        if (menu.isEmpty()) {
            villager.setTradingPlayer(null);
            worker.goToCounter();
            return;
        }
        player.sendMerchantOffers(menu.getAsInt(), villager.getOffers(), StallWorker.Shown.of(villager).data().getLevel(), villager.getVillagerXp(), villager.showProgressBar(), villager.canRestock());
    }

    /** Somebody is trading at this stall right now, so it stays as it is. */
    static boolean isBusy(StallEntity stall) {
        return stall.worker() != null && stall.worker().customer() != null;
    }

    // ---------------------------------------------------------------- going out

    /** Why the villager cannot go out right now, null if it can. */
    @Nullable
    static StallTrouble dismissalRefused(ServerPlayer player, StallEntity stall) {
        if (stall.worker().missing() != null) return isMissing(stall);
        Reason reason = !stall.worker().works() ? Reason.BROKEN : isBusy(stall) ? Reason.BUSY : stall.isPausing() ? Reason.WAIT : places(stall, player).isEmpty() ? Reason.NO_PLACE : null;
        return reason == null ? null : new StallTrouble(reason, stall.getBlockPos());
    }

    static StallTrouble isMissing(StallEntity stall) {
        return new StallTrouble(Reason.MISSING, stall.getBlockPos(), Component.literal(stall.worker().missing().getNamespace()));
    }

    @Nullable
    static Component dismiss(ServerPlayer player, StallEntity stall) {
        if (stall.worker() == null) return text("no_villager");
        StallTrouble refusal = dismissalRefused(player, stall);
        if (refusal != null) return refusal.text();
        // Where the owner can take it in again. If there is no such place, any one will do.
        List<Vec3> places = places(stall, player);
        Vec3 place = places.stream().limit(8).filter(at -> Services.PLATFORM.mayBuild(player, BlockPos.containing(at))).findFirst().orElse(places.getFirst());
        return goOut(stall, place) ? null : text("failed");
    }

    /** Without a player, for {@link StallRelease}: only if the villager works and nobody trades with it. False if there is no room anywhere near, or the world does not take it. */
    static boolean release(StallEntity stall) {
        ServerLevel level = (ServerLevel) stall.getLevel();
        if (stall.worker().isNew()) stall.worker().tick(level); // its stall was only just loaded: does it stand in the world as well?
        List<Vec3> places = places(stall, null);
        Vec3 place = places.isEmpty() ? freeNear(level, stall.worker().merchant(), stall.getBlockPos()) : places.getFirst();
        if (place == null) return false;
        AbstractVillager villager = stall.worker().merchant();
        if (!goOut(stall, place)) return false;
        // Both files at once, the villager first: nobody may come here for a long time, and then nobody would notice that it is there twice.
        saveEntities(level, villager.chunkPosition(), true);
        saveChunk(level, stall);
        return true;
    }

    /** False if the world does not take it, for example because another mod is against it. Then it stays behind the counter. */
    private static boolean goOut(StallEntity stall, Vec3 place) {
        ServerLevel level = (ServerLevel) stall.getLevel();
        StallWorker worker = stall.worker();
        worker.finish(level);
        AbstractVillager villager = worker.merchant();
        if (!letOut(level, villager, place, stall.facing().toYRot())) {
            worker.goToCounter();
            return false;
        }
        stall.workerLeft();
        // At once and not only in some minutes: the stall is saved without it soon, and then it must not be missing in both files.
        saveEntities(level, villager.chunkPosition(), false);
        return true;
    }

    /** False if the world does not take it. The time of the gambler begins again here, whoever lets him out. */
    static boolean letOut(ServerLevel level, AbstractVillager merchant, Vec3 place, float turned) {
        if (!(merchant instanceof Villager villager)) {
            Gambler gambler = (Gambler) merchant;
            gambler.worksHere(false);
            stand(merchant, place, turned);
            if (join(level, merchant)) return true;
            gambler.worksHere(true); // he stays where he was
            return false;
        }
        KeepsProfession mark = (KeepsProfession) villager;
        boolean keeps = mark.tradescope$keepsProfession();
        if (villager.getVillagerXp() == 0 && villager.getVillagerData().getLevel() <= VillagerData.MIN_VILLAGER_LEVEL) mark.tradescope$keepsProfession(true);
        stand(villager, place, turned);
        if (join(level, villager)) return true;
        mark.tradescope$keepsProfession(keeps);
        return false;
    }

    private static void stand(AbstractVillager merchant, Vec3 place, float turned) {
        merchant.moveTo(place.x, place.y, place.z, turned, 0);
        merchant.setYHeadRot(merchant.getYRot());
        merchant.setYBodyRot(merchant.getYRot());
        merchant.setDeltaMovement(Vec3.ZERO);
        merchant.resetFallDistance();
    }

    /** With another number if its own is taken: somebody in creative mode has copied it. */
    private static boolean join(ServerLevel level, AbstractVillager villager) {
        if (level.addFreshEntity(villager)) return true;
        UUID own = villager.getUUID();
        villager.setUUID(UUID.randomUUID());
        if (level.addFreshEntity(villager)) return true;
        villager.setUUID(own);
        return false;
    }

    /** Everybody in this chunk. @param wait until it is really on the disk */
    static void saveEntities(ServerLevel level, ChunkPos chunk, boolean wait) {
        try {
            EntityManagerAccessor entities = (EntityManagerAccessor) ((ServerLevelAccessor) level).tradescope$entities();
            if (!level.areEntitiesLoaded(chunk.toLong())) return; // saved when it was unloaded
            entities.tradescope$save(chunk.toLong(), entity -> {});
            if (wait) entities.tradescope$storage().flush(true);
        } catch (RuntimeException | LinkageError e) {
            Constants.LOG.warn("The villagers in chunk {} are only saved later", chunk, e);
        }
    }

    /** Closes the window of whoever trades there, before the stall goes away under it. */
    static void sendCustomerAway(StallEntity stall) {
        if (stall.worker() != null && stall.worker().customer() instanceof ServerPlayer player && player.containerMenu instanceof StallWorkerMenu menu && menu.stall() == stall) player.closeContainer();
    }

    /** The stall is gone, by a command or another mod: its villager stands in the world, whatever happens. Call when all parts are away. */
    static void setFree(StallEntity stall) {
        if (stall.worker() == null) return;
        stall.collapsed();
        if (!stall.worker().works()) {
            if (Clearing.keep(stall)) return;
            Constants.LOG.error("The shop at {} is gone, and its villager cannot be read. Its data: {}", stall.getBlockPos().toShortString(), stall.worker().save());
            return;
        }
        List<Vec3> places = places(stall, null);
        stall.worker().goToCounter();
        AbstractVillager villager = stall.worker().merchant();
        if (!goOut(stall, places.isEmpty() ? villager.position() : places.getFirst())) {
            Constants.LOG.error("The shop at {} is gone, and another mod does not let its villager into the world. Its data: {}", stall.getBlockPos().toShortString(), stall.worker().save());
            return;
        }
        FREED.add(villager);
    }

    /** At the end of every tick. */
    public static void tick() {
        for (AbstractVillager villager : FREED) {
            if (villager.isRemoved() || villager.level().noCollision(villager) && villager.level().getFluidState(villager.blockPosition()).isEmpty()) continue;
            Level level = villager.level();
            BlockPos here = villager.blockPosition();
            Vec3 free = freeNear(level, villager, here);
            if (free == null) free = Vec3.atBottomCenterOf(level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING, here));
            villager.teleportTo(free.x, free.y, free.z);
        }
        FREED.clear();
    }

    /** The nearest place somebody can stand at, null if there is none. */
    @Nullable
    private static Vec3 freeNear(Level level, AbstractVillager villager, BlockPos here) {
        for (int away = 1; away <= 8; away++) for (BlockPos pos : BlockPos.betweenClosed(here.offset(-away, -2, -away), here.offset(away, 2, away))) {
            Vec3 free = isGood(level, villager, pos) ? DismountHelper.findSafeDismountLocation(EntityType.VILLAGER, level, pos, true) : null;
            if (free != null) return free;
        }
        return null;
    }

    // ---------------------------------------------------------------- places beside the stall

    /** On firm ground beside the stall and near enough to be taken in again, the best one first. @param player who should see it there, null: nobody in particular */
    private static List<Vec3> places(StallEntity stall, @Nullable ServerPlayer player) {
        Level level = stall.getLevel();
        AbstractVillager villager = stall.worker().merchant();
        AABB room = StallSpace.room(stall.getBlockPos(), stall.facing());
        BlockPos main = stall.getBlockPos();
        Vec3 counter = room.getCenter().with(net.minecraft.core.Direction.Axis.Y, main.getY());
        List<Vec3> places = new ArrayList<>();
        for (int x = (int) room.minX - 2; x < room.maxX + 2; x++) for (int z = (int) room.minZ - 2; z < room.maxZ + 2; z++) {
            for (int y : new int[] {0, 1, -1, 2, -2}) {
                BlockPos pos = new BlockPos(x, main.getY() + y, z);
                if (!level.isLoaded(pos)) break;
                if (!isGood(level, villager, pos)) continue;
                Vec3 place = DismountHelper.findSafeDismountLocation(EntityType.VILLAGER, level, pos, true);
                AABB body = place == null ? null : EntityType.VILLAGER.getDimensions().makeBoundingBox(place);
                if (body == null || body.intersects(room) || player != null && body.intersects(player.getBoundingBox()) || !level.noCollision(villager, body)) continue;
                places.add(place);
                break;
            }
        }
        Predicate<Vec3> seen = place -> player == null || isFree(level, player.getEyePosition(), place.add(0, 1.6, 0));
        places.sort(Comparator.comparing((Vec3 place) -> !seen.test(place)).thenComparing(place -> WalkNodeEvaluator.getPathTypeStatic(villager, BlockPos.containing(place)) != PathType.WALKABLE)
            .thenComparingDouble(counter::distanceToSqr));
        return places;
    }

    /** For a villager out of the storage: near the player and in sight, null if there is no such place. @param taken by others who come at the same time */
    @Nullable
    static Vec3 placeBeside(ServerPlayer player, AbstractVillager villager, List<Vec3> taken) {
        Level level = player.level();
        BlockPos here = player.blockPosition();
        List<Vec3> places = new ArrayList<>();
        for (int x = -3; x <= 3; x++) for (int z = -3; z <= 3; z++) for (int y : new int[] {0, 1, -1, 2, -2}) {
            BlockPos pos = here.offset(x, y, z);
            if (!level.isLoaded(pos) || !player.serverLevel().areEntitiesLoaded(ChunkPos.asLong(pos))) break;
            if (!isGood(level, villager, pos)) continue;
            Vec3 place = DismountHelper.findSafeDismountLocation(EntityType.VILLAGER, level, pos, true);
            AABB body = place == null ? null : EntityType.VILLAGER.getDimensions().makeBoundingBox(place);
            if (body == null || body.intersects(player.getBoundingBox()) || !level.noCollision(villager, body) || taken.stream().anyMatch(other -> other.distanceToSqr(place) < 0.8)) continue;
            if (!isFree(level, player.getEyePosition(), place.add(0, 1.6, 0))) continue;
            places.add(place);
            break;
        }
        return places.stream().min(Comparator.comparingDouble(player.position()::distanceToSqr)).orElse(null);
    }

    /** Not in water or lava, and not on the counter of another stall. */
    private static boolean isGood(Level level, AbstractVillager villager, BlockPos pos) {
        return level.getFluidState(pos).isEmpty() && level.getFluidState(pos.above()).isEmpty() && level.getFluidState(pos.below()).isEmpty() && !level.getBlockState(pos).is(Stalls.block) && !level.getBlockState(pos.below()).is(Stalls.block);
    }
}

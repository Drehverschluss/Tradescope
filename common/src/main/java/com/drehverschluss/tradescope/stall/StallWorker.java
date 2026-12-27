package com.drehverschluss.tradescope.stall;

import com.drehverschluss.tradescope.Constants;
import com.drehverschluss.tradescope.limit.Villages;
import com.drehverschluss.tradescope.mixin.VillagerAccessor;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import javax.annotation.Nullable;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.village.ReputationEventType;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.npc.VillagerData;
import net.minecraft.world.entity.npc.VillagerProfession;
import net.minecraft.world.entity.npc.VillagerType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.schedule.Activity;
import net.minecraft.world.entity.schedule.Schedule;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;

/**
 * The villager behind the counter. Server only. It is a whole villager with everything that is saved of it, only that it is not in the world: so it does not walk away, sleep
 * or die, and nobody pushes it. What the game does for a villager every tick and a merchant needs, happens in {@link #tick}. Nothing else about it ever changes here.
 */
public final class StallWorker {
    /** All that everybody nearby gets to know, the same as of every villager in the world: profession, level, biome, name and number. Resource packs choose its skin by the number. */
    public record Shown(UUID id, VillagerData data, Optional<Component> name) {
        public static final Codec<Shown> CODEC = RecordCodecBuilder.create(shown -> shown.group(
            UUIDUtil.CODEC.fieldOf("id").forGetter(Shown::id),
            VillagerData.CODEC.fieldOf("data").forGetter(Shown::data), ComponentSerialization.CODEC.lenientOptionalFieldOf("name").forGetter(Shown::name)).apply(shown, Shown::new));

        /** Stands for one whose data cannot be read. */
        static final Shown NOBODY = new Shown(new UUID(0, 0), new VillagerData(VillagerType.PLAINS, VillagerProfession.NONE, 1), Optional.empty());

        public static Shown of(Villager villager) {
            return new Shown(villager.getUUID(), villager.getVillagerData(), Optional.ofNullable(villager.getCustomName()));
        }

        /** Its own name or its profession, like the game writes it. */
        public Component title() {
            ResourceLocation profession = BuiltInRegistries.VILLAGER_PROFESSION.getKey(data.getProfession());
            String mod = profession.getNamespace().equals(ResourceLocation.DEFAULT_NAMESPACE) ? "" : profession.getNamespace() + ".";
            return name.orElseGet(() -> Component.translatable(EntityType.VILLAGER.getDescriptionId() + "." + mod + profession.getPath()));
        }
    }

    /** At a workstation the game looks this often whether there is something to refill, and only in the working hours. How often it really happens in a day is up to the villager. */
    private static final int WORK_TICKS = 300;
    /** Every stall with a villager that is loaded right now, so nobody has to search the world for one. Server thread only. */
    private static final Map<StallEntity, UUID> HERE = new WeakHashMap<>();

    private final StallEntity stall;
    /** The form the stall had before, it comes back when the villager leaves. */
    private final ResourceLocation form;
    /** An operator has made it here, nobody has brought it. */
    private final boolean hired;
    /** As it was saved the last time. It stays exactly like this until somebody needs the villager. */
    private CompoundTag saved;
    @Nullable
    private Villager villager;
    private boolean settledIn, broken;
    /** Its profession if the mod it belongs to is not there. The game would make a villager without a profession of it, and nothing could bring that back. */
    @Nullable
    private final ResourceLocation missing;
    /** Where it stood before, only until the server stops: this file may still have it. */
    @Nullable
    private ChunkPos cameFrom;

    StallWorker(StallEntity stall, CompoundTag saved, ResourceLocation form, boolean hired) {
        this.stall = stall;
        this.saved = saved;
        this.form = form;
        this.hired = hired;
        missing = missingProfession(saved);
        if (saved.hasUUID(Entity.UUID_TAG)) HERE.put(stall, saved.getUUID(Entity.UUID_TAG));
    }

    /** The same villager at a stall that was built again somewhere else. */
    StallWorker(StallEntity stall, StallWorker old) {
        this(stall, old.saved, old.form, old.hired);
        villager = old.villager;
        settledIn = old.settledIn;
        cameFrom = old.cameFrom;
        if (villager != null) goToCounter();
    }

    static StallWorker load(StallEntity stall, CompoundTag tag) {
        ResourceLocation form = ResourceLocation.tryParse(tag.getString("form"));
        return new StallWorker(stall, tag.getCompound("villager"), form == null ? StallData.MARKET : form, tag.getBoolean("hired"));
    }

    /** The profession in the data of a villager if there is none with this name right now, otherwise null. */
    @Nullable
    static ResourceLocation missingProfession(CompoundTag villager) {
        ResourceLocation profession = ResourceLocation.tryParse(villager.getCompound("VillagerData").getString("profession"));
        return profession == null || profession.getPath().isEmpty() || BuiltInRegistries.VILLAGER_PROFESSION.containsKey(profession) ? null : profession;
    }

    /** As long as the mod of its profession is not there, its data stay untouched and nobody stands at the stall. */
    @Nullable
    public ResourceLocation missing() {
        return missing;
    }

    CompoundTag save() {
        if (villager != null) {
            try {
                saved = villager.saveWithoutId(new CompoundTag());
            } catch (RuntimeException | LinkageError e) { // another mod: without this the whole chunk would not be saved
                Constants.LOG.error("The villager of the stall at {} cannot be saved, it is kept as it was the last time", stall.getBlockPos().toShortString(), e);
            }
        }
        CompoundTag tag = new CompoundTag();
        tag.put("villager", saved.copy());
        tag.putString("form", form.toString());
        if (hired) tag.putBoolean("hired", true);
        return tag;
    }

    @Nullable
    ChunkPos cameFrom() {
        return cameFrom;
    }

    void cameFrom(ChunkPos chunk) {
        cameFrom = chunk;
    }

    ResourceLocation form() {
        return form;
    }

    public boolean isHired() {
        return hired;
    }

    /** The villager itself. It is made when somebody needs it for the first time, the stall has to be in a world then. Only while it {@link #works}. */
    public Villager villager() {
        if (missing != null) throw new IllegalStateException("There is no profession " + missing);
        if (villager == null) {
            Villager made = EntityType.VILLAGER.create(stall.getLevel());
            made.load(saved);
            villager = made;
            HERE.put(stall, made.getUUID());
            goToCounter();
        }
        return villager;
    }

    /** False if its data cannot be read right now, for example after an update of another mod or without it. Then they stay as they are, and nothing can be done with it. */
    public boolean works() {
        if (broken || missing != null) return false;
        try {
            villager();
            return true;
        } catch (RuntimeException | LinkageError e) {
            broken = true;
            Constants.LOG.error("The villager of the stall at {} cannot be read, it is kept as it is", stall.getBlockPos().toShortString(), e);
            return false;
        }
    }

    /** Between two customers it stands where everybody sees it. */
    void goToCounter() {
        Vec3 place = stall.tier().keeper().map(at -> StallSpace.toWorld(stall.facing(), at.x, at.y, at.z)).orElse(new Vec3(0.5, 0, 0.5)).add(Vec3.atLowerCornerOf(stall.getBlockPos()));
        villager.moveTo(place.x, place.y, place.z, stall.facing().toYRot(), 0);
    }

    /** Nothing has happened to it since its stall was loaded. */
    boolean isNew() {
        return !settledIn;
    }

    /** Is somebody trading with it? */
    @Nullable
    public Player customer() {
        return villager == null ? null : villager.getTradingPlayer();
    }

    // ---------------------------------------------------------------- what the game does for a villager in the world

    void tick(ServerLevel level) {
        if (!works()) return;
        VillagerAccessor access = (VillagerAccessor) villager;
        if (!settledIn) {
            settledIn = true;
            removeDouble(level);
            stall.workerSettledIn();
        }
        remember(level);
        Villages.look(villager);
        if (villager.isTrading()) stall.setChanged(); // stock and experience can change with every click
        else if (access.tradescope$levelTimer() > 0) {
            access.tradescope$levelTimer(access.tradescope$levelTimer() - 1);
            if (access.tradescope$levelTimer() == 0) learn();
        }
        access.tradescope$decayGossip();
        if ((level.getGameTime() + stall.getBlockPos().asLong()) % WORK_TICKS == 0 && Schedule.VILLAGER_DEFAULT.getActivityAt((int) (level.getDayTime() % 24000)) == Activity.WORK && villager.shouldRestock()) {
            villager.restock();
            stall.setChanged();
        }
    }

    /** Trading makes its opinion of the customer better. */
    private void remember(ServerLevel level) {
        VillagerAccessor access = (VillagerAccessor) villager;
        Player customer = access.tradescope$customer();
        if (customer == null) return;
        access.tradescope$customer(null);
        level.onReputationEvent(ReputationEventType.TRADE, customer, villager);
        Vec3 middle = StallSpace.room(stall.getBlockPos(), stall.facing()).getCenter();
        level.sendParticles(ParticleTypes.HAPPY_VILLAGER, middle.x, stall.getBlockPos().getY() + 1.8, middle.z, 8, 0.6, 0.4, 0.6, 0);
        stall.setChanged();
    }

    /** The next level with its new offers, if it has enough experience. */
    private void learn() {
        VillagerAccessor access = (VillagerAccessor) villager;
        if (!access.tradescope$levelsUp()) return;
        access.tradescope$levelsUp(false);
        access.tradescope$levelUp();
        stall.workerLearned();
    }

    /** Everything that would have happened a moment later: it leaves now. */
    void finish(ServerLevel level) {
        VillagerAccessor access = (VillagerAccessor) villager();
        remember(level);
        if (access.tradescope$levelTimer() > 0) {
            access.tradescope$levelTimer(0);
            learn();
        }
    }

    // ---------------------------------------------------------------- never twice

    /**
     * Blocks and entities are saved in different files. If the server dies in between, the same villager can stand at the stall and in the world, and then only the one
     * at the stall is real. Here for one that was loaded before the stall, {@link #isAtStall} for one that comes later.
     */
    private void removeDouble(ServerLevel level) {
        if (!(level.getEntity(villager.getUUID()) instanceof Villager other) || other == villager) return;
        Constants.LOG.warn("{} stands at the stall at {} as well, the one outside is removed", other, stall.getBlockPos().toShortString());
        other.discard();
    }

    /** Every villager that stands at a loaded stall right now. */
    public static void forEach(Consumer<Villager> what) {
        for (StallEntity stall : List.copyOf(HERE.keySet())) {
            if (stall.isRemoved() || !(stall.getLevel() instanceof ServerLevel) || stall.worker() == null || !stall.worker().works()) continue;
            what.accept(stall.worker().villager());
            stall.setChanged();
        }
    }

    /** The same around a place, only to look at them: nothing about them changes. */
    public static void forEachNear(ServerLevel level, Vec3 middle, double distance, BiConsumer<StallEntity, Villager> what) {
        for (StallEntity stall : List.copyOf(HERE.keySet())) {
            if (stall.isRemoved() || stall.getLevel() != level || stall.worker() == null || !Vec3.atCenterOf(stall.getBlockPos()).closerThan(middle, distance) || !stall.worker().works()) continue;
            what.accept(stall, stall.worker().villager());
        }
    }

    /** Asked for every villager that is loaded from the files of the world. */
    public static boolean isAtStall(ServerLevel level, UUID villager) {
        for (Map.Entry<StallEntity, UUID> here : HERE.entrySet())
            if (here.getValue().equals(villager) && !here.getKey().isRemoved() && here.getKey().getLevel() == level && here.getKey().worker() != null) return true;
        return false;
    }
}

package com.drehverschluss.tradescope.gambler;

import com.drehverschluss.tradescope.Constants;
import com.drehverschluss.tradescope.gambler.OwnTrader.Look;
import com.drehverschluss.tradescope.platform.Services;
import com.drehverschluss.tradescope.stall.Handed;
import com.drehverschluss.tradescope.trader.Leveled;
import com.drehverschluss.tradescope.trader.TraderFiles;
import com.drehverschluss.tradescope.trader.TraderOffers;
import java.util.Optional;
import java.util.function.Consumer;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.stats.Stats;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.AgeableMob;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.InteractGoal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.LookAtTradingPlayerGoal;
import net.minecraft.world.entity.ai.goal.MoveTowardsRestrictionGoal;
import net.minecraft.world.entity.ai.goal.PanicGoal;
import net.minecraft.world.entity.ai.goal.TradeWithPlayerGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.npc.AbstractVillager;
import net.minecraft.world.entity.npc.VillagerData;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.SpawnEggItem;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.item.trading.MerchantOffers;
import net.minecraft.world.level.Level;

/**
 * He walks around on his own until his time is over. In a shop he stays, learns and restocks like a villager. Never a {@code Villager}: other mods pick those up, and he would end up in
 * their blocks. Who he is stands in an {@link OwnTrader}: the gambler, or somebody a pack has made up. What he offers is in the trader file of the same name.
 */
public class Gambler extends AbstractVillager implements Handed, Leveled {
    public static final ResourceLocation ID = ResourceLocation.fromNamespaceAndPath(Constants.MOD_ID, "gambler");
    /** Set by the loader while it registers him. */
    public static EntityType<Gambler> type;
    /** Client only: every tick of one that is in the world. */
    public static Consumer<Gambler> onClientTick = gambler -> {};
    /** His time has not begun: he is not in the world yet, or he stands in a shop. */
    private static final int NOT_BEGUN = -1;
    /** So often he says where he is, see {@link GamblerSpawner}. */
    private static final int TELLS = 100;
    /** Like a villager: so long after the last trade he learns, and so often he looks whether there is something to refill. */
    private static final int LEARNS = 40, RESTOCKS_A_DAY = 2, BETWEEN_RESTOCKS = 2400, HALF_A_DAY = 12_000, DAY = 24_000;
    /** What clients need to know about anybody but the gambler, empty for him. */
    private static final EntityDataAccessor<CompoundTag> LOOK = SynchedEntityData.defineId(Gambler.class, EntityDataSerializers.COMPOUND_TAG);

    private int level = VillagerData.MIN_VILLAGER_LEVEL, experience;
    /** Ticks until he moves on. */
    private int left = NOT_BEGUN;
    /** Ticks he has been sitting at the same place, and where that is. Whoever is on a journey can take as long as he likes, but a boat is no place to keep him for ever. */
    private int sat;
    @Nullable
    private BlockPos satAt;
    /** Blocks. Farther away the journey goes on. */
    private static final int SAME_PLACE = 64;
    @Nullable
    private Mark handed;
    private Look look = Look.GAMBLER;
    /** He stands in a shop: only there he learns something, and only there he gets new stock. */
    private boolean worksHere;
    private int learns;
    private boolean traded;
    private long restocked, restockLooked;
    private int restocks;
    /** The trader files his offers were compared with the last time. */
    private int revision;

    public Gambler(EntityType<? extends Gambler> type, Level level) {
        super(type, level);
    }

    @Override
    protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
        goalSelector.addGoal(1, new TradeWithPlayerGoal(this));
        goalSelector.addGoal(1, new PanicGoal(this, 0.5));
        goalSelector.addGoal(1, new LookAtTradingPlayerGoal(this));
        goalSelector.addGoal(4, new MoveTowardsRestrictionGoal(this, 0.35));
        goalSelector.addGoal(8, new WaterAvoidingRandomStrollGoal(this, 0.35));
        goalSelector.addGoal(9, new InteractGoal(this, Player.class, 3, 1));
        goalSelector.addGoal(10, new LookAtPlayerGoal(this, Player.class, 8));
    }

    // ---------------------------------------------------------------- who he is

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(LOOK, new CompoundTag());
    }

    @Override
    public void onSyncedDataUpdated(EntityDataAccessor<?> data) {
        super.onSyncedDataUpdated(data);
        if (data.equals(LOOK) && level().isClientSide) look = entityData.get(LOOK).isEmpty() ? Look.GAMBLER : Look.CODEC.parse(NbtOps.INSTANCE, entityData.get(LOOK)).result().orElse(Look.GAMBLER);
    }

    public Look look() {
        return look;
    }

    /** Also for a figure that is only drawn. */
    public void look(Look now) {
        if (now.equals(look)) return;
        look = now;
        entityData.set(LOOK, now.equals(Look.GAMBLER) ? new CompoundTag() : (CompoundTag) Look.CODEC.encodeStart(NbtOps.INSTANCE, now).getOrThrow());
    }

    /** The name of his trader file as well. */
    public ResourceLocation kind() {
        return look.kind();
    }

    /** Somebody else, with other offers. */
    void become(OwnTrader trader) {
        if (!trader.look().kind().equals(kind())) offers = null;
        look(trader.look());
    }

    /** A new one who is nowhere yet, with everything a villager of this level has. */
    public static Gambler of(ServerLevel world, OwnTrader trader, int level) {
        Gambler gambler = type.create(world);
        gambler.become(trader);
        gambler.startAt(level);
        gambler.rollAgain();
        return gambler;
    }

    /** New offers for every level he has reached. */
    public void rollAgain() {
        int reached = level;
        offers = new MerchantOffers();
        for (level = VillagerData.MIN_VILLAGER_LEVEL; level < reached; level++) updateTrades();
        updateTrades();
    }

    /** Null if his file is gone. He keeps everything until it is back, he only does not trade. */
    @Nullable
    public OwnTrader file() {
        return OwnTraders.get(kind());
    }

    @Override
    protected Component getTypeName() {
        return look.title();
    }

    // ---------------------------------------------------------------- how long he stays

    /** Ticks until he moves on. Time while somebody trades with him does not count, and neither does a journey in a boat, a cart or on any other seat. */
    public int ticksLeft() {
        return left == NOT_BEGUN ? stays() : left;
    }

    private int stays() {
        OwnTrader file = file();
        return file == null ? Services.CONFIG.gamblerStayTicks() : file.stayTicks();
    }

    /** Does his time stand still because he sits in something? Not any more if that has been at the same place for too long. As soon as the journey goes on, it stands still again and all of that begins anew. */
    private boolean isTravelling() {
        if (!isPassenger()) return false;
        int most = Services.CONFIG.gamblerSeatTicks();
        if (satAt == null || !satAt.closerThan(blockPosition(), SAME_PLACE)) {
            satAt = blockPosition();
            sat = 0;
        }
        if (most <= 0) return true;
        if (sat >= most) return false;
        sat++;
        return true;
    }

    /** What everybody has to know before he leaves a shop. */
    public int minutesOutside() {
        return Mth.positiveCeilDiv(stays(), 1200);
    }

    /** Whole minutes, rounded up, so it is never 0 while he is still there. */
    public int minutesLeft() {
        return Mth.positiveCeilDiv(ticksLeft(), 1200);
    }

    @Override
    public void tick() {
        super.tick();
        if (level().isClientSide) {
            onClientTick.accept(this);
            return;
        }
        if (isRemoved() || !isAlive()) return;
        if (tickCount % TELLS == 1) GamblerSpawner.seen(this);
        OwnTrader file = file();
        if (file == null) return; // whoever is waiting for his file does not go away
        if (tickCount % TELLS == 1) look(file.look()); // it may have changed
        if (left == NOT_BEGUN) left = stays();
        if (isTrading() || isTravelling() || --left > 0) return;
        ServerLevel world = (ServerLevel) level();
        world.sendParticles(ParticleTypes.POOF, getX(), getY() + getBbHeight() / 2, getZ(), 20, 0.25, 0.5, 0.25, 0.02);
        world.playSound(null, blockPosition(), SoundEvents.WANDERING_TRADER_DISAPPEARED, getSoundSource(), 1, 1);
        discard();
    }

    /** Called by the loader: he is in a world now, or his chunk has just been loaded. */
    public void joined() {
        GamblerSpawner.seen(this);
    }

    /** He is not in this world any more, or his chunk is unloaded. Then the last place counts until he is back. */
    public void parted() {
        if (!(level() instanceof ServerLevel world)) return;
        RemovalReason reason = getRemovalReason();
        if (reason == null || reason == RemovalReason.UNLOADED_TO_CHUNK) GamblerSpawner.seen(this);
        else GamblerSpawner.gone(world.getServer(), getUUID());
    }

    /** Nothing but his own time takes him away, whatever the game or another mod does with creatures nobody needs. */
    @Override
    public void checkDespawn() {
        noActionTime = 0;
    }

    @Override
    public boolean removeWhenFarAway(double distance) {
        return false;
    }

    @Override
    public boolean requiresCustomPersistence() {
        return true;
    }

    // ---------------------------------------------------------------- what others do to him

    /** Monsters do not care about him. Everything else can hurt him as usual. */
    @Override
    public boolean canBeSeenAsEnemy() {
        return false;
    }

    /** He drops nothing. */
    @Override
    protected boolean shouldDropLoot() {
        return false;
    }

    @Nullable
    @Override
    public AgeableMob getBreedOffspring(ServerLevel level, AgeableMob other) {
        return null;
    }

    // ---------------------------------------------------------------- trading

    @Override
    public int traderLevel() {
        return level;
    }

    @Override
    public int getVillagerXp() {
        return experience;
    }

    /** On his way he learns nothing, so there is nothing to show either. */
    @Override
    public boolean showProgressBar() {
        return worksHere;
    }

    @Override
    public boolean canRestock() {
        return worksHere;
    }

    /** His file decides everything, so he always has what stands in it now. Never while somebody trades with him: then the window has to hear about it, see TraderFiles. */
    @Override
    public MerchantOffers getOffers() {
        if (offers != null && !isTrading()) refreshOffers();
        return super.getOffers();
    }

    /** Returns whether he has other offers now. */
    public boolean refreshOffers() {
        if (level().isClientSide || offers == null || revision == TraderFiles.revision()) return false;
        revision = TraderFiles.revision();
        MerchantOffers now = TraderOffers.asInFile(this, offers);
        if (now == null) return false;
        offers = now;
        return true;
    }

    // ---------------------------------------------------------------- in his shop

    /** Outside he only has what he brought along, also where every player has an own amount for each day. */
    public boolean hasStock() {
        return !worksHere;
    }

    /** He comes behind the counter, or leaves it. */
    public void worksHere(boolean works) {
        worksHere = works;
        left = NOT_BEGUN;
        sat = 0;
        satAt = null;
        if (!works) learns = 0;
    }

    /** Like a villager that has come this far. */
    public void startAt(int level) {
        this.level = Mth.clamp(level, VillagerData.MIN_VILLAGER_LEVEL, VillagerData.MAX_VILLAGER_LEVEL);
        experience = VillagerData.getMinXpPerLevel(this.level);
        offers = null;
    }

    /** Has anybody traded since the last time? */
    public boolean takeTraded() {
        boolean was = traded;
        traded = false;
        return was;
    }

    /** Every tick in his shop, not while somebody trades. True if he has just reached the next level. */
    public boolean learn() {
        return learns > 0 && --learns == 0 && nextLevel();
    }

    /** He leaves now: what would have happened a moment later. */
    public boolean learnNow() {
        boolean soon = learns > 0;
        learns = 0;
        return soon && nextLevel();
    }

    private boolean nextLevel() {
        if (!isReady()) return false;
        getOffers(); // of the levels before
        level++;
        TraderOffers.roll(this, () -> {});
        return true;
    }

    private boolean isReady() {
        return VillagerData.canLevelUp(level) && experience >= VillagerData.getMaxXpPerLevel(level);
    }

    /** The same rule as for every villager: at most twice a day, and only if something is used up. */
    public boolean restock() {
        long now = level().getGameTime(), day = level().getDayTime();
        boolean newDay = now > restocked + HALF_A_DAY || restockLooked > 0 && day / DAY > restockLooked / DAY;
        restockLooked = day;
        if (newDay) {
            restocked = now;
            restocks = 0;
            // What he has missed while nobody was near, like a villager
            if (getOffers().stream().anyMatch(MerchantOffer::needsRestock)) getOffers().forEach(MerchantOffer::resetUses);
        }
        if (restocks > 0 && (restocks >= RESTOCKS_A_DAY || now <= restocked + BETWEEN_RESTOCKS) || getOffers().stream().noneMatch(MerchantOffer::needsRestock)) return newDay;
        getOffers().forEach(MerchantOffer::resetUses);
        restocked = now;
        restocks++;
        return true;
    }

    @Override
    public InteractionResult mobInteract(Player player, InteractionHand hand) {
        if (player.getItemInHand(hand).getItem() instanceof SpawnEggItem || !isAlive() || isTrading()) return super.mobInteract(player, hand);
        if (hand == InteractionHand.MAIN_HAND) player.awardStat(Stats.TALKED_TO_VILLAGER);
        if (!level().isClientSide) {
            if (file() == null || getOffers().isEmpty()) {
                if (hand == InteractionHand.MAIN_HAND) makeSound(getTradeUpdatedSound(false));
                return InteractionResult.CONSUME;
            }
            setTradingPlayer(player);
            openTradingScreen(player, getDisplayName(), level);
        }
        return InteractionResult.sidedSuccess(level().isClientSide);
    }

    /** All offers are in the trader file. */
    @Override
    protected void updateTrades() {
        revision = TraderFiles.revision();
        TraderOffers.roll(this, () -> {});
    }

    @Override
    protected void rewardTradeXp(MerchantOffer offer) {
        int orbs = 3 + random.nextInt(4);
        if (worksHere) {
            traded = true;
            experience += offer.getXp();
            if (isReady()) {
                learns = LEARNS;
                orbs += 5;
            }
        }
        if (offer.shouldRewardExp()) level().addFreshEntity(new ExperienceOrb(level(), getX(), getY() + 0.5, getZ(), orbs));
    }

    // ---------------------------------------------------------------- sounds, all of them those of the game; the dice are on the client

    @Override
    protected SoundEvent getHurtSound(DamageSource source) {
        return SoundEvents.WANDERING_TRADER_HURT;
    }

    @Override
    protected SoundEvent getDeathSound() {
        return SoundEvents.WANDERING_TRADER_DEATH;
    }

    @Override
    protected SoundEvent getTradeUpdatedSound(boolean yes) {
        return yes ? SoundEvents.WANDERING_TRADER_YES : SoundEvents.WANDERING_TRADER_NO;
    }

    @Override
    public SoundEvent getNotifyTradeSound() {
        return SoundEvents.WANDERING_TRADER_YES;
    }

    // ---------------------------------------------------------------- saving

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        Look.CODEC.encodeStart(NbtOps.INSTANCE, look).result().ifPresent(saved -> tag.put("Look", saved));
        tag.putString("Kind", kind().toString());
        tag.putString("OffersOf", kind().toString());
        tag.putLong("LastRestock", restocked);
        tag.putInt("RestocksToday", restocks);
        tag.putInt("Level", level);
        tag.putInt("Xp", experience);
        if (left != NOT_BEGUN) tag.putInt("TicksLeft", left);
        if (satAt != null) {
            tag.putInt("TicksSat", sat);
            tag.putLong("SatAt", satAt.asLong());
        }
        Mark.save(handed, tag);
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        level = tag.contains("Level") ? Mth.clamp(tag.getInt("Level"), VillagerData.MIN_VILLAGER_LEVEL, VillagerData.MAX_VILLAGER_LEVEL) : VillagerData.MIN_VILLAGER_LEVEL;
        experience = Math.max(0, tag.getInt("Xp"));
        left = tag.contains("TicksLeft") ? Math.max(1, tag.getInt("TicksLeft")) : NOT_BEGUN;
        sat = Math.max(0, tag.getInt("TicksSat"));
        satAt = tag.contains("SatAt") ? BlockPos.of(tag.getLong("SatAt")) : null;
        handed = Mark.load(tag);
        restocked = tag.getLong("LastRestock");
        restocks = tag.getInt("RestocksToday");
        super.readAdditionalSaveData(tag);
        // An egg or a command only says who he is, and what the game has added to that before belongs to somebody else
        ResourceLocation kind = tag.contains("Kind") ? ResourceLocation.tryParse(tag.getString("Kind")) : Gambler.ID;
        OwnTrader file = kind == null ? null : OwnTraders.get(kind);
        Look saved = tag.contains("Look") ? Look.CODEC.parse(NbtOps.INSTANCE, tag.get("Look")).result().orElse(null) : null;
        if (kind != null) look(file != null ? file.look() : saved != null && saved.kind().equals(kind) ? saved : new Look(kind, kind.getPath(), Optional.empty(), Look.NONE));
        if (tag.contains("OffersOf") && !tag.getString("OffersOf").equals(kind().toString())) offers = null;
        if (experience >= 0 && isReady()) learns = LEARNS;
        setAge(Math.max(0, getAge())); // never a child
    }

    @Nullable
    @Override
    public Mark tradescope$handed() {
        return handed;
    }

    @Override
    public void tradescope$handed(@Nullable Mark mark) {
        handed = mark;
    }
}

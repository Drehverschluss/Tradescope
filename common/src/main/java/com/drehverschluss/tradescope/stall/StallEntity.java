package com.drehverschluss.tradescope.stall;

import com.drehverschluss.tradescope.Constants;
import com.drehverschluss.tradescope.gambler.Gambler;
import com.drehverschluss.tradescope.gambler.OwnTrader;
import com.drehverschluss.tradescope.gambler.OwnTraders;
import com.drehverschluss.tradescope.skin.SkinUnlocks;
import com.drehverschluss.tradescope.skin.Skins;
import com.drehverschluss.tradescope.platform.Services;
import com.drehverschluss.tradescope.wanted.StallFilters;
import com.drehverschluss.tradescope.server.FtbTeams;
import com.mojang.authlib.GameProfile;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.item.component.ResolvableProfile;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/** The main part of a stall: it keeps all data, the other parts only know where it is. */
public class StallEntity extends BlockEntity {
    /** What there is to see. Never changed, only replaced, so other threads can read it. @param worker only with a villager behind the counter */
    public record Look(StallData data, boolean candles, Optional<StallWorker.Shown> worker) {
        public Look(StallData data, boolean candles) {
            this(data, candles, Optional.empty());
        }

        public Shine shine() {
            return Shine.of(data.light(), candles);
        }

        public boolean burns(StallForm.Lamp lamp) {
            return shine().lights(lamp.switches());
        }
    }

    private Look look = new Look(StallData.NEW, false);
    /** The last {@link #version} its owner was told about. */
    private int told = -1;
    /** Server only, and never sent to everybody nearby: what lies in it, and what the owner has reached by selling. */
    private StallShop shop = new StallShop(this::contentChanged);
    /** Null: the start of the level it shows. */
    @Nullable
    private StallProgress progress;
    /** Server only, like the shop: the villager behind the counter. */
    @Nullable
    private StallWorker worker;
    /** Game time of the last time somebody came in or went out: each of them writes to the disk at once, so nobody can do it again and again with quick clicks. */
    private long movedAt = Long.MIN_VALUE / 2;
    /** Stays the same as long as it stands, wherever it is turned or moved to. Null: it was built before there were numbers, see {@link #id}. */
    @Nullable
    private UUID id;
    /** Server only: what it has sold, null as long as it is nothing. */
    @Nullable
    private StallTally tally;
    /** Sold since the chunk was saved. */
    private boolean soldMore;
    /** Looked up once: a stall that was cleared away does not stand in the world any more. */
    @Nullable
    private Boolean stale;
    /** An operator has given it a skin that its owner has not unlocked. */
    private boolean skinGranted;
    /** {@link Skins#version} this stall was shown with the last time, 0 before that. */
    private int skins;
    /** The parts somebody can click. */
    private final ControlLog controls = new ControlLog();
    /** All parts are away, only the villager is still to be set free. */
    private boolean collapsed;
    /** Counts every change, so open windows know when to look again. */
    private int version;

    public StallEntity(BlockPos pos, BlockState state) {
        super(Stalls.entityType, pos, state);
    }

    public Look look() {
        return look;
    }

    /**
     * Only at the main part. If a stall turns or another one takes its place, a client hears about all of it at once, and where the main part was is another part then. The
     * game asks here whether it can go on with the old one, otherwise a second owner and flames without a stall would stay.
     */
    @Override
    public boolean isValidBlockState(BlockState state) {
        return super.isValidBlockState(state) && state.getValue(StallBlock.PART) == StallSpace.MAIN;
    }

    public Direction facing() {
        return getBlockState().getValue(StallBlock.FACING);
    }

    /** Nothing in it that would be lost: no goods, nothing paid in, no earnings. */
    public boolean isEmpty() {
        return shop.isEmpty();
    }

    public StallShop shop() {
        return shop;
    }

    @Nullable
    public StallWorker worker() {
        return worker;
    }

    public ControlLog controls() {
        return controls;
    }

    public StallProgress progress() {
        return progress == null ? StallProgress.start(look.data.tier()) : progress;
    }

    public int version() {
        return version;
    }

    private void contentChanged() {
        version++;
        setChanged();
    }

    @Nullable
    public UUID owner() {
        return look.data.owner().flatMap(ResolvableProfile::id).orElse(null);
    }

    public Stalls.Spot spot() {
        return new Stalls.Spot(worldPosition, facing());
    }

    /** Only while it is in a world. An old stall gets one by its place, so it is the same again if the server dies before it is saved. */
    UUID id() {
        if (id == null) id = UUID.nameUUIDFromBytes((level.dimension().location() + " " + worldPosition.asLong()).getBytes(StandardCharsets.UTF_8));
        return id;
    }

    void isNew() {
        id = UUID.randomUUID();
    }

    /** Was it cleared away already, and only an old file of the world still has it? */
    boolean isStale() {
        if (stale == null) stale = Clearing.isStale(this);
        return stale;
    }

    /** The player who sells here, null if nobody does. */
    @Nullable
    public UUID seller() {
        return look.data.keeper() == StallData.Keeper.OWNER ? look.data.owner().flatMap(ResolvableProfile::id).orElse(null) : null;
    }

    /** Rows of the list this stall may have. */
    public int places() {
        return places(progress().tier());
    }

    /** What the stall can ask for when it buys something. @param free an operator in creative mode can do everything */
    public StallFilters filters(boolean free) {
        return new StallFilters(!free && Services.CONFIG.stallFilterLevels(), progress().tier(), Services.CONFIG.stallGroupLevel(), Services.CONFIG.stallEverythingLevel());
    }

    /** Templates the owner can have in front of this stall. */
    int templates() {
        List<? extends Integer> templates = Services.CONFIG.stallTemplates();
        return templates.isEmpty() ? 0 : templates.get(Math.min(progress().tier(), templates.size()) - 1);
    }

    public static int places(int tier) {
        List<? extends Integer> places = Services.CONFIG.stallPlaces();
        return places.isEmpty() ? 0 : places.get(Math.min(tier, places.size()) - 1);
    }

    /** Takes over everything of a stall that was built again somewhere else. The old one has nothing any more. */
    void moveFrom(StallEntity old) {
        id = old.id();
        progress = old.progress;
        skinGranted = old.skinGranted;
        tally = old.tally;
        soldMore = old.soldMore;
        controls.moveFrom(old.controls);
        shop.adopt(old.shop);
        movedAt = old.movedAt;
        if (old.worker == null) return;
        worker = new StallWorker(this, old.worker);
        old.worker = null;
        if (worker.works()) showWorker();
    }

    // ---------------------------------------------------------------- a villager behind the counter

    /** A second has to pass between two of them. */
    boolean isPausing() {
        long passed = level.getGameTime() - movedAt;
        return passed >= 0 && passed < 20;
    }

    /** The villager comes in. What the owner has reached here waits until it has gone again. */
    void employ(StallWorker worker) {
        progress = progress();
        movedAt = level.getGameTime();
        this.worker = worker;
        showWorker();
    }

    /** It is in the world now, or nowhere. The stall is as empty as before, in its old form and with the level of the owner. */
    void workerLeft() {
        StallData data = withoutWorker();
        worker = null;
        movedAt = level.getGameTime();
        if (!collapsed) show(data, Optional.empty());
    }

    void collapsed() {
        collapsed = true;
    }

    /** What this stall is without its villager. */
    StallData withoutWorker() {
        return worker == null ? look.data : look.data.withForm(worker.form()).withTier(progress().tier());
    }

    /** The stall is the one of its profession, and as far as the villager is. */
    private void showWorker() {
        if (collapsed) return;
        StallWorker.Shown shown = StallWorker.Shown.of(worker.merchant());
        show(ofWorker(look.data, shown), Optional.of(shown));
    }

    private StallData ofWorker(StallData data, StallWorker.Shown shown) {
        ResourceLocation form = shown.own().isPresent() ? shopOf(shown.own().get()) : StallForm.of(level.registryAccess(), shown.data().getProfession());
        return data.withForm(form).withTier(Math.min(shown.data().getLevel(), StallData.TIERS)).withKeeper(StallData.Keeper.VILLAGER);
    }

    /** Without his file he keeps the shop he is in. */
    private ResourceLocation shopOf(OwnTrader.Look own) {
        OwnTrader trader = OwnTraders.get(own.kind());
        return trader == null ? look.data.form() : StallForm.known(level.registryAccess(), trader.shop());
    }

    void workerLearned() {
        if (collapsed) return;
        showWorker();
        celebrate();
    }

    /** After loading: what everybody sees could not be read. */
    void workerSettledIn() {
        if (look.worker.isEmpty() || look.data.keeper() != StallData.Keeper.VILLAGER) showWorker();
    }

    void setProgress(@Nullable StallProgress progress) {
        this.progress = progress;
        contentChanged();
    }

    /** Somebody has traded here. The owner and the own party never bring experience, and one customer only some of it each day. */
    @Nullable
    StallTally tally() {
        return tally;
    }

    /** For the statistics of the owner. */
    void countSale(UUID owner, int bundles, long emeralds, long coins) {
        if (tally == null || !tally.owner().equals(owner)) tally = new StallTally(UUID.randomUUID(), owner, 0, 0, 0);
        tally = tally.with(bundles, emeralds, coins);
        soldMore = true;
        setChanged();
    }

    void traded(ServerPlayer customer) {
        UUID seller = seller();
        if (seller == null || seller.equals(customer.getUUID()) || !Services.CONFIG.partiesBringExperience() && FtbTeams.areTogether(seller, customer.getUUID())) return;
        StallProgress before = progress(), now = before.after(customer.getUUID(), level.getGameTime());
        if (now.equals(before)) return;
        setProgress(now);
        if (now.tier() == before.tier()) return;
        setData(look.data.withTier(now.tier())); // it looks like its new level at once, and all open windows get the new places
        celebrate();
    }

    private void celebrate() {
        Vec3 middle = StallSpace.room(worldPosition, facing()).getCenter();
        ServerLevel world = (ServerLevel) level;
        world.playSound(null, worldPosition, SoundEvents.PLAYER_LEVELUP, SoundSource.BLOCKS, 0.6F, 1.2F);
        world.sendParticles(ParticleTypes.HAPPY_VILLAGER, middle.x, worldPosition.getY() + 1.8, middle.z, 40, 1.2, 1, 1.2, 0);
    }

    // ---------------------------------------------------------------- how it looks

    /** Everything else stays as it is, also what lies in it. @param granted by an operator, for an owner who has not unlocked it */
    void chooseSkin(Optional<ResourceLocation> look, boolean granted) {
        skinGranted = granted;
        StallData data = look().data().withSkin(look);
        if (!data.equals(look().data())) setData(data);
        else setChanged();
    }

    /** Its owner does not have this skin any more, or somebody else owns it now: a market stall. A skin whose files are missing is kept, it may come back. */
    public void checkSkin() {
        UUID owner = owner();
        ResourceLocation id = look.data.skin().orElse(null);
        if (id != null && owner != null && !skinGranted && Skins.isThere(id) && !SkinUnlocks.has(level.getServer(), owner, id)) chooseSkin(Optional.empty(), false);
    }

    /** The files of the skins were read again, or this stall was not loaded while they changed. */
    private void refreshSkin() {
        boolean known = skins != 0;
        skins = Skins.version();
        if (!known) findOwnForm();
        if (look.data.skin().isEmpty() && !known) return;
        shine();
        level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
        if (look.data.skin().isPresent()) StallSpace.free(this);
    }

    /** After loading: a merchant at a market stall whose profession has a stall of its own by now gets it. Never the other way round, so nothing is lost while a mod is missing. */
    private void findOwnForm() {
        if (worker == null || !look.data.form().equals(StallData.MARKET) || !worker.works()) return;
        if (worker.merchant() instanceof Villager villager && !StallForm.of(level.registryAccess(), villager.getVillagerData().getProfession()).equals(StallData.MARKET)) showWorker();
    }

    /** Can somebody be seen behind the counter? Not if there is nobody, or if what is known about the merchant cannot be read, or if this skin has no place for one. */
    public boolean isSomebodyThere() {
        return switch (look.data.keeper()) {
            case NOBODY -> false;
            case OWNER -> look.data.owner().isPresent() && tier().keeper().isPresent();
            case VILLAGER -> look.worker.isPresent() && tier().keeper().isPresent();
            case MERCHANT -> tier().hasFigure();
        };
    }

    /**
     * Does a click at this point of the world want something from the stall? Only one on whoever stands behind the counter, otherwise it would open while somebody only builds or
     * walks around there. Without anybody all of it counts. The same answer on both sides.
     */
    public boolean isMeantAt(Vec3 point) {
        return !isSomebodyThere() || tier().isAtKeeper(look.data, facing(), point.subtract(Vec3.atLowerCornerOf(worldPosition)));
    }

    /** The part at this point of the world that somebody can click, null if there is none. The same answer on both sides. */
    @Nullable
    public String controlAt(Vec3 point) {
        return tier().controlAt(facing(), point.subtract(Vec3.atLowerCornerOf(worldPosition)));
    }

    /** Only while it is in a world. */
    public StallForm.Tier tier() {
        return StallForm.tier(level.registryAccess(), look.data);
    }

    /** Server only: new data, everybody nearby sees it. */
    public void setData(StallData data) {
        // Nothing but light, text and owner can change.
        if (worker != null && !worker.works()) data = data.withForm(look.data.form()).withTier(look.data.tier()).withKeeper(look.data.keeper());
        else if (worker != null) data = ofWorker(data, look.worker.orElseGet(() -> StallWorker.Shown.of(worker.merchant())));
        else if (data.keeper() != StallData.Keeper.MERCHANT && data.keeper() != StallData.Keeper.VILLAGER) {
            // The merchant has left: the stall shows again what the owner has reached. Otherwise somebody has set another level.
            if (look.data.keeper() == StallData.Keeper.MERCHANT && data.tier() == look.data.tier()) data = data.withTier(progress().tier());
            else if (data.tier() != progress().tier()) progress = null;
        }
        show(data, worker == null ? Optional.empty() : look.worker);
    }

    private void show(StallData data, Optional<StallWorker.Shown> worker) {
        VoxelShape before = tier().whole(look.data, facing());
        if (!looksLike(data)) controls.keepOnly(StallForm.tier(level.registryAccess(), data).controls());
        look = new Look(data, candlesWanted(level), worker);
        changed();
        StallList.note(this);
        if (tier().whole(data, facing()) != before) StallSpace.free(this); // every shape exists only once
    }

    /** The same form on the same level. */
    private boolean looksLike(StallData data) {
        return data.tier() == look.data.tier() && data.visible().form().equals(look.data.visible().form());
    }

    private void changed() {
        contentChanged();
        shine();
        level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
    }

    static void tick(Level level, BlockPos pos, BlockState state, StallEntity stall) {
        if (stall.isStale()) {
            Clearing.removeStale(stall);
            return;
        }
        long time = level.getGameTime() + pos.asLong();
        if (stall.told != stall.version || time % 100 == 0) {
            stall.told = stall.version;
            StallNews.look(stall);
        }
        if (stall.skins != Skins.version() && stall.isWhole()) stall.refreshSkin();
        if (stall.worker != null) stall.worker.tick((ServerLevel) level);
        if (time % 20 == 0 && candlesWanted(level) != stall.look.candles && stall.isWhole()) {
            stall.look = new Look(stall.look.data, candlesWanted(level), stall.look.worker);
            stall.changed();
        }
        if (time % 100 != 0) return;
        stall.recognizeOwner();
        stall.checkSkin();
        StallList.note(stall);
        if (stall.tally != null) StallTotals.of(level.getServer()).note(level.getServer(), stall);
        Clearing.look(stall);
    }

    /** The owner is here: maybe with another name or skin than last time. */
    private void recognizeOwner() {
        ServerPlayer player = look.data.owner().flatMap(ResolvableProfile::id).map(level.getServer().getPlayerList()::getPlayer).orElse(null);
        if (player == null) return;
        GameProfile now = player.getGameProfile(), known = look.data.owner().get().gameProfile();
        if (now.getName().equals(known.getName()) && now.getProperties().equals(known.getProperties())) return;
        setData(look.data.withOwner(now));
    }

    // ---------------------------------------------------------------- light

    /** By the sky, not by the clock. Where the sky never changes (Nether, End) candles always burn. */
    private static boolean candlesWanted(Level level) {
        return !level.isDay() || level.isRaining();
    }

    /** The light every part gives. */
    static int[] light(Level level, StallData data) {
        int[] light = new int[StallSpace.PARTS];
        StallForm.Tier tier = StallForm.tier(level.registryAccess(), data);
        Shine shine = Shine.of(data.light(), candlesWanted(level));
        for (StallForm.Light one : tier.lights()) if (shine.lights(one.night())) light[one.part()] = Math.max(light[one.part()], one.level());
        for (StallForm.Lamp lamp : tier.lamps())
            if (shine.lights(lamp.switches())) light[lamp.part()] = Math.max(light[lamp.part()], lamp.shown(true).getLightEmission());
        return light;
    }

    private void shine() {
        int[] light = light(level, look.data);
        for (int part = 0; part < StallSpace.PARTS; part++) {
            BlockPos pos = worldPosition.offset(StallSpace.offset(facing(), part));
            if (!level.isLoaded(pos)) continue;
            BlockState state = level.getBlockState(pos);
            if (state.is(Stalls.block) && state.getValue(StallBlock.LIGHT) != light[part]) level.setBlock(pos, state.setValue(StallBlock.LIGHT, light[part]), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
        }
    }

    /** A stall can stand across the border of a chunk that is not there right now. */
    private boolean isWhole() {
        for (int part = 0; part < StallSpace.PARTS; part++) if (!level.isLoaded(worldPosition.offset(StallSpace.offset(facing(), part)))) return false;
        return true;
    }

    // ---------------------------------------------------------------- saving, sending

    /**
     * Only the world itself gets to know what a stall keeps, see {@link #saveForWorld}. Everybody else who asks for its data makes a copy: builders, schematics, structure
     * blocks, /clone. A copy is a new stall, empty, on the first level and without an owner, otherwise goods and levels could be made out of nothing. So this adds nothing.
     */
    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
    }

    /** Everything. Only for the chunk this stall is saved with, and for /clone ... move, which takes the old one away. */
    public void saveForWorld(CompoundTag tag, HolderLookup.Provider registries) {
        saveLook(tag, registries);
        StallProgress.CODEC.encodeStart(NbtOps.INSTANCE, progress()).resultOrPartial(Constants.LOG::error).ifPresent(saved -> tag.put("progress", saved));
        tag.put("shop", shop.save(registries));
        if (id != null) tag.putUUID("number", id); // "id" is the kind of block for the game
        if (worker != null) tag.put("worker", worker.save());
        if (skinGranted) tag.putBoolean("look_granted", true);
        if (tally != null) StallTally.CODEC.encodeStart(NbtOps.INSTANCE, tally).resultOrPartial(Constants.LOG::error).ifPresent(saved -> tag.put("tally", saved));
        if (soldMore) StallTotals.stallSaved();
        soldMore = false;
    }

    /** All that somebody without an open window ever gets to know. */
    private void saveLook(CompoundTag tag, HolderLookup.Provider registries) {
        saveLook(tag, look.data, registries);
        tag.putBoolean("candles", look.candles);
        controls.save(tag);
        look.worker.flatMap(shown -> StallWorker.Shown.CODEC.encodeStart(registries.createSerializationContext(NbtOps.INSTANCE), shown).resultOrPartial(Constants.LOG::error)).ifPresent(saved -> tag.put("shown", saved));
    }

    private void saveLook(CompoundTag tag, StallData data, HolderLookup.Provider registries) {
        StallData.CODEC.encodeStart(registries.createSerializationContext(NbtOps.INSTANCE), data)
            .resultOrPartial(error -> Constants.LOG.error("Shop at {} could not be saved: {}", worldPosition, error)).ifPresent(saved -> tag.put("stall", saved));
    }

    /**
     * A chunk loads its stalls before they are in a world, and clients get what {@link #getUpdateTag} says. Whoever hands data to a stall that stands in the world already is
     * a builder or a command with a copy, maybe one that a player has made up. The stall takes nothing of it.
     */
    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        if (level == null || level.isClientSide) load(tag, registries);
    }

    private void load(CompoundTag tag, HolderLookup.Provider registries) {
        StallData data = !tag.contains("stall") ? StallData.NEW : StallData.CODEC.parse(registries.createSerializationContext(NbtOps.INSTANCE), tag.getCompound("stall"))
            .resultOrPartial(error -> Constants.LOG.error("Shop at {} could not be read: {}", worldPosition, error)).orElse(StallData.NEW);
        worker = tag.contains("worker") ? StallWorker.load(this, tag.getCompound("worker")) : null;
        // Without a villager nobody is there, whatever the data say. A client has none, it only knows what is shown.
        controls.load(tag, looksLike(data));
        boolean away = worker != null && worker.missing() != null; // what was shown of it could not be read right, it is shown again when it is back
        boolean gone = data.keeper() == StallData.Keeper.VILLAGER && worker == null && (level == null || !level.isClientSide);
        look = new Look(gone ? data.withKeeper(StallData.Keeper.NOBODY) : data, tag.getBoolean("candles"),
            tag.contains("shown") && !away ? StallWorker.Shown.CODEC.parse(registries.createSerializationContext(NbtOps.INSTANCE), tag.get("shown")).resultOrPartial(Constants.LOG::error) : Optional.empty());
        progress = tag.contains("progress") ? StallProgress.CODEC.parse(NbtOps.INSTANCE, tag.get("progress")).resultOrPartial(Constants.LOG::error).orElse(null) : null;
        shop.load(tag.getCompound("shop"), registries);
        id = tag.hasUUID("number") ? tag.getUUID("number") : null;
        skinGranted = tag.getBoolean("look_granted");
        tally = tag.contains("tally") ? StallTally.CODEC.parse(NbtOps.INSTANCE, tag.get("tally")).resultOrPartial(Constants.LOG::error).orElse(null) : null;
        version++;
        if (level != null && level.isClientSide) Stalls.onShown.accept(this);
    }

    /** What /clone takes along. With "move" it is this very stall, otherwise a new one that looks the same: only operators can do that. */
    public CompoundTag saveForClone(boolean moves, HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        if (moves) saveForWorld(tag, registries);
        else saveLook(tag, StallData.NEW.withForm(look.data.form()).withTier(look.data.tier()).withLight(look.data.light()).withSkin(look.data.skin()), registries);
        return tag;
    }

    public void loadFromClone(CompoundTag tag, HolderLookup.Provider registries) {
        load(tag, registries);
        StallList.note(this); // it counts from the beginning
    }

    /** Also when its chunk is unloaded. */
    @Override
    public void setRemoved() {
        super.setRemoved();
        if (level != null && level.isClientSide) Stalls.onGone.accept(this);
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        saveLook(tag, registries);
        return tag;
    }

    @Override
    public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override
    protected void applyImplicitComponents(DataComponentInput input) {
        super.applyImplicitComponents(input);
        look = new Look(input.getOrDefault(StallData.COMPONENT, StallData.NEW).withKeeper(StallData.Keeper.NOBODY), look.candles);
    }

    @Override
    protected void collectImplicitComponents(DataComponentMap.Builder builder) {
        super.collectImplicitComponents(builder);
        builder.set(StallData.COMPONENT, look.data.withKeeper(StallData.Keeper.NOBODY)); // nobody ever stands in an item
    }
}

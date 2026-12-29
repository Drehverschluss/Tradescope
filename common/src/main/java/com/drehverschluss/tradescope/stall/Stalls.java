package com.drehverschluss.tradescope.stall;

import com.drehverschluss.tradescope.Constants;
import com.drehverschluss.tradescope.skin.SkinUnlocks;
import com.drehverschluss.tradescope.market.Area;
import com.drehverschluss.tradescope.market.MarketRules;
import com.drehverschluss.tradescope.platform.Services;
import com.drehverschluss.tradescope.server.ChatNotes;
import com.drehverschluss.tradescope.server.Land;
import com.drehverschluss.tradescope.server.MerchantSession;
import com.drehverschluss.tradescope.stall.StallTrouble.Reason;
import com.drehverschluss.tradescope.trade.TradeReason;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiFunction;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.function.Supplier;
import javax.annotation.Nullable;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.stats.Stats;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/** The block, its item, and how a stall gets into the world, turns and leaves it again. A stall always is exactly one: 30 parts or one item. */
public final class Stalls {
    public static final String NAME = "shop";
    /** Plants and snow that make room, besides everything that always does. */
    public static final TagKey<Block> MAKES_ROOM = TagKey.create(Registries.BLOCK, ResourceLocation.fromNamespaceAndPath(Constants.MOD_ID, "makes_room_for_shops"));
    /** Set by the loader while it registers them. */
    public static StallBlock block;
    public static Item item;
    public static BlockEntityType<StallEntity> entityType;
    /** Client only: whoever builds chunks hears about new, changed and gone stalls here. */
    public static Consumer<StallEntity> onShown = stall -> {}, onGone = stall -> {};
    /** Client only, main thread: a chunk is loaded right now, with all stalls in it. None of them was placed or changed in this moment. */
    public static boolean chunkArrives;
    /** Client only: is the stall with this main part just being built? It has no flames then. */
    public static Predicate<BlockPos> isBeingBuilt = main -> false;
    /** Client only: the lamp that burns in this part, or the part itself. For shaders, which know lamps by their block. */
    public static BiFunction<BlockPos, BlockState, BlockState> burningLamp = (pos, state) -> state;
    /** Parts come and go on purpose right now, so a missing part does not take the others with it. */
    private static boolean working;
    /** What /clone ... move is taking away right now: it has copied everything already. */
    @Nullable
    private static Collection<BlockPos> moving;
    /** How many quarter turns a player has chosen for the stall in the hand. */
    private static final Map<UUID, Integer> TURNS = new ConcurrentHashMap<>();

    private Stalls() {}

    // ---------------------------------------------------------------- finding

    /** The main part behind any part, null if it is gone or its chunk is not there. Never loads a chunk. */
    @Nullable
    public static StallEntity find(BlockGetter level, BlockPos pos, BlockState state) {
        BlockPos main = StallSpace.mainOf(pos, state.getValue(StallBlock.FACING), state.getValue(StallBlock.PART));
        if (level instanceof Level world && !world.isLoaded(main)) return null;
        return level.getBlockEntity(main) instanceof StallEntity stall && stall.facing() == state.getValue(StallBlock.FACING) ? stall : null;
    }

    /** Its main part is gone, so it is nobody's stall any more and everybody can clear it away. Not while the chunk of the main part is just not there. */
    public static boolean isLeftover(BlockGetter level, BlockPos pos, BlockState state) {
        BlockPos main = StallSpace.mainOf(pos, state.getValue(StallBlock.FACING), state.getValue(StallBlock.PART));
        return (!(level instanceof Level world) || world.isLoaded(main)) && find(level, pos, state) == null;
    }

    /** The owner and operators, never a machine, not even one that uses the name of the owner. */
    public static boolean mayChange(Player player, StallEntity stall) {
        return !Services.PLATFORM.isMachine(player) && (player.hasPermissions(2) || stall.look().data().isOwner(player.getUUID()));
    }

    /** Somebody with the rights of an operator, never a machine. */
    public static boolean isOperator(Player player) {
        return !Services.PLATFORM.isMachine(player) && player.hasPermissions(2);
    }

    /** Whoever looks after the stall in its window: the owner, and operators in creative mode. */
    public static boolean mayKeep(Player player, StallEntity stall) {
        return !player.isSpectator() && mayChange(player, stall) && (player.isCreative() || stall.look().data().isOwner(player.getUUID()));
    }

    /** Can this player do anything with the stall right now? OK, PLAYER_UNABLE, TRADER_GONE or TOO_FAR. */
    public static TradeReason reason(Player player, StallEntity stall) {
        if (!player.isAlive() || player.isSpectator() || Services.PLATFORM.isMachine(player)) return TradeReason.PLAYER_UNABLE;
        // Turned, taken down, replaced or unloaded: the object of this window is not the stall any more.
        if (stall.isRemoved() || stall.isStale() || stall.getLevel() != player.level() || stall.getLevel().getBlockEntity(stall.getBlockPos()) != stall) return TradeReason.TRADER_GONE;
        return StallSpace.room(stall.getBlockPos(), stall.facing()).distanceToSqr(player.position()) < MerchantSession.MAX_DISTANCE * MerchantSession.MAX_DISTANCE ? TradeReason.OK : TradeReason.TOO_FAR;
    }

    // ---------------------------------------------------------------- opening

    /**
     * Is this click meant for a stall, whose land it may ever stand on? Buying works everywhere, and the owner always gets at it: so no mod that protects land is asked first.
     * Sneaking with something in the hand goes the usual way, that places blocks.
     */
    public static boolean takesClick(Player player, Level level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        if (!state.is(block) || player.isSpectator() || Services.PLATFORM.isMachine(player)) return false;
        return !(player.isSecondaryUseActive() && !(player.getMainHandItem().isEmpty() && player.getOffhandItem().isEmpty())) && find(level, pos, state) != null;
    }

    /**
     * Does this click place a stall where the marketplace decides and nobody else? Then no mod that protects land is asked, and the click does nothing but that. The same for
     * operators in creative mode. On a chunk of somebody else it is the other way round: it does nothing there, but the player reads what to do instead and not only that it is
     * forbidden. A chest or a furnace still opens.
     */
    public static boolean takesPlacing(Player player, Level level, InteractionHand hand, BlockHitResult hit) {
        if (!(player.getItemInHand(hand).getItem() instanceof StallItem) || player.isSpectator() || Services.PLATFORM.isMachine(player) || level.getBlockState(hit.getBlockPos()).is(block)) return false;
        if (!player.isSecondaryUseActive() && level.getBlockState(hit.getBlockPos()).getMenuProvider(level, hit.getBlockPos()) != null) return false;
        if (player instanceof ServerPlayer operator && Land.isFree(operator)) return true;
        List<Area> areas = MarketRules.known(level).areas();
        Spot spot = spot(new BlockPlaceContext(player, hand, player.getItemInHand(hand), hit), turns(player));
        return !areas.isEmpty() && MarketRules.touches(areas, spot) || player instanceof ServerPlayer visitor && Land.isClaimedByOthers(visitor, spot);
    }

    /** Server only, for a click {@link #takesPlacing} has said yes to. Straight to the item: on the usual way other mods could take the blocks away again. */
    public static InteractionResult placeDirectly(ServerPlayer player, InteractionHand hand, BlockHitResult hit) {
        ItemStack stack = player.getItemInHand(hand);
        InteractionResult result = ((StallItem) stack.getItem()).place(new BlockPlaceContext(player, hand, stack, hit));
        if (result.consumesAction()) player.awardStat(Stats.ITEM_USED.get(item));
        return result;
    }

    /** Clicks the protection of the spawn does not stop, because they can only do something at a stall. */
    public static boolean worksAtSpawn(Player player, Level level, InteractionHand hand, BlockHitResult hit) {
        return takesClick(player, level, hit.getBlockPos()) || takesPlacing(player, level, hand, hit);
    }

    /**
     * On both sides, for a click {@link #takesClick} has said yes to. The point is the one the game has checked against the reach of the player. Working it out again from where
     * the player looks would be wrong after a quick turn: the server hears about that only after the click. Beside the merchant the click does nothing, but it is used up, so
     * nobody places a block at the counter by accident.
     */
    public static InteractionResult clicked(Player player, InteractionHand hand, BlockHitResult hit) {
        StallEntity stall = find(player.level(), hit.getBlockPos(), player.level().getBlockState(hit.getBlockPos()));
        if (stall == null) return InteractionResult.CONSUME;
        String control = stall.controlAt(hit.getLocation()); // a lever comes before whoever stands behind it
        if (control != null) {
            if (!StallControls.mayUse(player, stall)) return InteractionResult.CONSUME;
            if (player instanceof ServerPlayer visitor && hand == InteractionHand.MAIN_HAND) StallControls.click(visitor, stall, control);
            return InteractionResult.sidedSuccess(player.level().isClientSide);
        }
        if (!stall.isMeantAt(hit.getLocation())) return InteractionResult.CONSUME;
        if (player instanceof ServerPlayer visitor && hand == InteractionHand.MAIN_HAND) click(visitor, stall);
        return InteractionResult.sidedSuccess(player.level().isClientSide);
    }

    /** A right click on whoever stands there, or on any part if there is nobody. Whoever looks after the stall gets its window, everybody else buys there. */
    static void click(ServerPlayer player, StallEntity stall) {
        if (reason(player, stall) != TradeReason.OK) return;
        if (stall.worker() != null) {
            StallStaff.trade(player, stall); // everybody, the owner too: there is a button for the stall in the window
            return;
        }
        StallData data = stall.look().data();
        if (VillagerItems.isVillager(player.getMainHandItem()) && data.keeper() == StallData.Keeper.NOBODY && mayKeep(player, stall)) {
            Component problem = StallStaff.takeIn(player, stall, player.getMainHandItem());
            if (problem == null) return;
            ChatNotes.tell(player, "shop villager " + problem.getString(), problem.copy().withStyle(ChatFormatting.YELLOW));
            player.level().playSound(null, stall.getBlockPos(), SoundEvents.VILLAGER_NO, SoundSource.NEUTRAL, 1, 1);
            return;
        }
        // An operator goes through the trade window, like for the editor of merchants. Only a stall without anybody has none.
        if (data.isOwner(player.getUUID()) || stall.seller() == null && mayKeep(player, stall)) openOwn(player, stall);
        else if (stall.seller() == null) nobodyHere(player);
        else open(player, new SimpleMenuProvider((id, inventory, who) -> new StallMenu(id, inventory, stall), Component.translatable("tradescope.shop.name", data.ownerName())));
    }

    static void nobodyHere(ServerPlayer player) {
        ChatNotes.tell(player, "shop nobody", Component.translatable("tradescope.shop.nobody_here").withStyle(ChatFormatting.YELLOW));
    }

    static void openOwn(ServerPlayer player, StallEntity stall) {
        SkinUnlocks.showProgress(player);
        open(player, new SimpleMenuProvider((id, inventory, who) -> new OwnStallMenu(id, inventory, stall), Component.translatable("block.tradescope.shop")));
    }

    /** The goods follow at once and not with the next tick, so the window never shows an empty stall. */
    private static void open(ServerPlayer player, SimpleMenuProvider menu) {
        if (player.openMenu(menu).isPresent()) player.containerMenu.broadcastChanges();
    }

    // ---------------------------------------------------------------- placing

    /**
     * The main part for a click: the row next to the player lies on the clicked place, the rest behind it. Without a turn the front looks at the player. On a plot of a
     * marketplace it moves to where it fits.
     * @param turns quarter turns to the right
     */
    public static Spot spot(BlockPlaceContext context, int turns) {
        Direction away = context.getHorizontalDirection(), facing = away.getOpposite();
        for (int i = 0; i < Math.floorMod(turns, 4); i++) facing = facing.getClockWise();
        Spot spot = new Spot(facing == away.getOpposite() ? context.getClickedPos() : context.getClickedPos().relative(away), facing);
        return MarketRules.snap(MarketRules.known(context.getLevel()).areas(), spot, context.getClickedPos());
    }

    public record Spot(BlockPos main, Direction facing) {}

    public static void setTurns(UUID player, int turns) {
        if (Math.floorMod(turns, 4) == 0) TURNS.remove(player);
        else TURNS.put(player, Math.floorMod(turns, 4));
    }

    public static int turns(Player player) {
        return TURNS.getOrDefault(player.getUUID(), 0);
    }

    public static void forget(UUID player) {
        TURNS.remove(player);
    }

    /** Is there room, and do the ways of a marketplace stay free? The same answer on both sides, null if it fits. Parts of {@code old} count as free. */
    @Nullable
    public static StallTrouble check(Level level, Spot spot, StallData data, @Nullable Player player, @Nullable StallEntity old) {
        StallTrouble trouble = checkRoom(level, spot, data, player, old);
        return trouble != null ? trouble : MarketRules.check(level, spot, old);
    }

    @Nullable
    private static StallTrouble checkRoom(Level level, Spot spot, StallData data, @Nullable Player player, @Nullable StallEntity old) {
        List<Area> areas = MarketRules.known(level).areas();
        boolean market = !areas.isEmpty() && MarketRules.touches(areas, spot);
        for (int part = 0; part < StallSpace.PARTS; part++) {
            BlockPos pos = spot.main.offset(StallSpace.offset(spot.facing, part));
            if (level.isOutsideBuildHeight(pos)) return new StallTrouble(Reason.HEIGHT, pos);
            if (!level.getWorldBorder().isWithinBounds(pos)) return new StallTrouble(Reason.BORDER, pos);
            if (!level.isLoaded(pos)) return new StallTrouble(Reason.UNLOADED, pos);
            BlockState state = level.getBlockState(pos);
            if (old != null && state.is(block) && find(level, pos, state) == old) continue;
            if (!state.getFluidState().isEmpty()) return new StallTrouble(Reason.FLUID, pos, state.getFluidState().createLegacyBlock().getBlock().getName());
            // The land of a marketplace can belong to somebody else: nothing is ever replaced there, not even grass.
            if (market ? !state.isAir() : !state.canBeReplaced() && !state.is(MAKES_ROOM)) return new StallTrouble(Reason.BLOCK, pos, state.getBlock().getName());
        }
        for (int part = 0; part < StallSpace.WIDTH * StallSpace.DEPTH; part++) {
            BlockPos below = spot.main.offset(StallSpace.offset(spot.facing, part)).below();
            if (!level.getBlockState(below).isFaceSturdy(level, below, Direction.UP)) return new StallTrouble(Reason.GROUND, below);
        }
        VoxelShape shape = StallForm.tier(level.registryAccess(), data).whole(data, spot.facing).move(spot.main.getX(), spot.main.getY(), spot.main.getZ());
        for (Entity entity : level.getEntities((Entity) null, shape.bounds(), found -> found.blocksBuilding && !found.isRemoved() && !found.isSpectator())) {
            AABB body = entity.getBoundingBox();
            if (Shapes.joinIsNotEmpty(shape, Shapes.create(body), BooleanOp.AND)) return new StallTrouble(entity == player ? Reason.YOU : Reason.ENTITY, entity.blockPosition(), entity.getDisplayName());
        }
        return null;
    }

    public static StallEntity place(Level level, BlockPos main, Direction facing, StallData data) {
        return place(level, main, facing, data, null);
    }

    /** Server only. The caller has checked the room. @param progress what the owner has reached with it, null for the start of its level */
    public static StallEntity place(Level level, BlockPos main, Direction facing, StallData data, @Nullable StallProgress progress) {
        int[] light = StallEntity.light(level, data);
        BlockState state = block.defaultBlockState().setValue(StallBlock.FACING, facing);
        boolean before = working;
        working = true;
        try {
            level.setBlock(main, state.setValue(StallBlock.PART, StallSpace.MAIN).setValue(StallBlock.LIGHT, light[StallSpace.MAIN]), Block.UPDATE_ALL);
            for (int part = 0; part < StallSpace.PARTS; part++)
                if (part != StallSpace.MAIN) level.setBlock(main.offset(StallSpace.offset(facing, part)), state.setValue(StallBlock.PART, part).setValue(StallBlock.LIGHT, light[part]), Block.UPDATE_ALL);
        } finally {
            working = before;
        }
        StallEntity stall = (StallEntity) level.getBlockEntity(main);
        stall.isNew();
        if (progress != null) stall.setProgress(progress);
        stall.setData(data);
        return stall;
    }

    // ---------------------------------------------------------------- turning

    /** Server only: turns a standing stall. Everything it keeps comes along, and if there is no room it stays as it is. */
    @Nullable
    public static StallTrouble turn(StallEntity stall, Direction facing) {
        return turn(stall, facing, null, turned -> {});
    }

    /**
     * @param by   only turns it where this player could place it, null: everywhere
     * @param then gets the new main part: the old one is gone, and so are all windows that look at it
     */
    @Nullable
    public static StallTrouble turn(StallEntity stall, Direction facing, @Nullable ServerPlayer by, Consumer<StallEntity> then) {
        if (stall.isRemoved() || stall.isStale()) return new StallTrouble(Reason.GONE, stall.getBlockPos());
        Direction old = stall.facing();
        if (facing == old) return null;
        if (StallStaff.isBusy(stall)) return new StallTrouble(Reason.BUSY, stall.getBlockPos());
        Level level = stall.getLevel();
        BlockPos front = stall.getBlockPos(), back = front.relative(old.getOpposite());
        StallTrouble trouble = null;
        // Around the middle of the back first: turned halfway it needs no other place at all then.
        for (BlockPos main : List.of(back, front)) {
            Spot spot = new Spot(main, facing);
            StallTrouble found = check(level, spot, stall.look().data(), null, stall);
            if (found == null && by != null) found = Land.refusal(by, spot, stall);
            if (found != null) {
                if (trouble == null) trouble = found;
                continue;
            }
            StallData data = stall.look().data();
            working = true;
            try {
                for (int part = 0; part < StallSpace.PARTS; part++) level.removeBlock(front.offset(StallSpace.offset(old, part)), false);
                StallList.forget(stall);
                StallEntity turned = place(level, main, facing, data, stall.progress());
                turned.moveFrom(stall);
                then.accept(turned);
            } catch (RuntimeException e) { // another mod that listens: whatever happens to the blocks, nothing real gets lost
                Clearing.keep(stall, stall.shop().lost());
                Clearing.keep(stall, stall.shop().money());
                drop(level, front, stall.shop().takeAll());
                StallStaff.setFree(stall);
                throw e;
            } finally {
                working = false;
            }
            return null;
        }
        return trouble;
    }

    // ---------------------------------------------------------------- leaving the world

    /** Nobody stands in an item, and never anything of what lies in the stall. */
    public static ItemStack toItem(StallData data) {
        ItemStack stack = new ItemStack(item);
        stack.set(StallData.COMPONENT, data.withKeeper(StallData.Keeper.NOBODY));
        return stack;
    }

    /** With everything the owner has reached. */
    static ItemStack toItem(StallEntity stall) {
        ItemStack stack = toItem(stall.withoutWorker().withTier(stall.progress().tier()));
        if (!stall.progress().equals(StallProgress.start(stall.progress().tier()))) stack.set(StallProgress.COMPONENT, stall.progress());
        return stack;
    }

    /**
     * The only way a player takes down a stall, never by hitting it. Server only. It stays as it is if something speaks against it, otherwise all of it is gone and exactly
     * one item lies in the inventory, not in the hotbar if there is another place.
     */
    @Nullable
    public static StallTrouble takeDown(ServerPlayer player, StallEntity stall) {
        BlockPos main = stall.getBlockPos();
        if (stall.isRemoved() || stall.isStale()) return new StallTrouble(Reason.GONE, main);
        if (!mayChange(player, stall)) return new StallTrouble(Reason.NOT_YOURS, main, stall.look().data().ownerName());
        if (stall.worker() != null) return stall.worker().missing() != null ? StallStaff.isMissing(stall) : new StallTrouble(Reason.DISMISS_FIRST, main);
        if (!stall.isEmpty()) return new StallTrouble(Reason.NOT_EMPTY, main);
        int slot = freeSlot(player.getInventory());
        if (slot < 0) return new StallTrouble(Reason.INVENTORY_FULL, main);
        Level level = stall.getLevel();
        ItemStack item = toItem(stall);
        vanish(stall);
        player.getInventory().setItem(slot, item);
        level.playSound(null, main, SoundType.WOOD.getBreakSound(), SoundSource.BLOCKS, 1, 0.8F);
        level.gameEvent(player, GameEvent.BLOCK_DESTROY, main);
        return null;
    }

    /** Every part is away, and nothing of it lies anywhere. Whoever calls this has put everything in a safe place before. Server only. */
    static void vanish(StallEntity stall) {
        Level level = stall.getLevel();
        BlockPos main = stall.getBlockPos();
        Direction facing = stall.facing();
        StallList.forget(stall);
        boolean before = working;
        working = true;
        try {
            for (int part = 0; part < StallSpace.PARTS; part++) {
                BlockPos pos = main.offset(StallSpace.offset(facing, part));
                BlockState there = level.getBlockState(pos);
                if (there.is(block) && there.getValue(StallBlock.FACING) == facing && there.getValue(StallBlock.PART) == part) level.removeBlock(pos, false);
            }
        } finally {
            working = before;
        }
        stall.shop().takeAll();
    }

    private static int freeSlot(Inventory inventory) {
        int size = inventory.items.size(), hotbar = Inventory.getSelectionSize();
        for (int i = 0; i < size; i++) {
            int slot = (i + hotbar) % size;
            if (inventory.items.get(slot).isEmpty()) return slot;
        }
        return -1;
    }

    /**
     * One part is gone, by whatever way (commands, other mods): all others go too, and exactly one item lies on the ground. Called before the block entity of this part is removed.
     * The main part may lie in a chunk that is not loaded right now, then it is loaded: without it there would be no item, or later a second one.
     */
    static void collapse(Level level, BlockPos pos, BlockState state) {
        if (working || Services.PLATFORM.isUndoing(level)) return;
        working = true;
        try {
            Direction facing = state.getValue(StallBlock.FACING);
            BlockPos main = StallSpace.mainOf(pos, facing, state.getValue(StallBlock.PART));
            StallEntity stall = level.getBlockEntity(main) instanceof StallEntity found && found.facing() == facing && !found.isStale() ? found : null;
            ItemStack left = stall == null ? ItemStack.EMPTY : toItem(stall);
            List<CompoundTag> lost = stall == null ? List.of() : stall.shop().lost();
            long money = stall == null ? 0 : stall.shop().money();
            List<ItemStack> content = stall == null ? List.of() : stall.shop().takeAll();
            if (stall != null) StallList.forget(stall);
            if (stall != null) StallStaff.sendCustomerAway(stall);
            for (int part = 0; part < StallSpace.PARTS; part++) {
                BlockPos other = main.offset(StallSpace.offset(facing, part));
                BlockState there = level.getBlockState(other);
                if (!other.equals(pos) && there.is(block) && there.getValue(StallBlock.FACING) == facing && there.getValue(StallBlock.PART) == part) level.removeBlock(other, false);
            }
            if (moving != null && moving.contains(main)) return; // the stall stands at its new place with everything in it
            drop(level, pos, List.of(left));
            drop(level, pos, content); // never into the item
            if (stall != null) Clearing.keep(stall, lost);
            if (stall != null) Clearing.keep(stall, money);
            if (stall != null) StallStaff.setFree(stall);
        } finally {
            working = false;
        }
    }

    /** Around every block /clone ... move takes away. A stall whose main part comes along leaves nothing behind, every other one falls down like always. */
    public static <T> T whileMoving(Collection<BlockPos> blocks, Supplier<T> action) {
        Collection<BlockPos> before = moving;
        moving = blocks;
        try {
            return action.get();
        } finally {
            moving = before;
        }
    }

    /** Not like the drop of a block: a server without such drops would swallow everything. */
    static void drop(Level level, BlockPos pos, List<ItemStack> stacks) {
        for (ItemStack stack : stacks) {
            if (stack.isEmpty()) continue;
            ItemEntity dropped = new ItemEntity(level, pos.getX() + 0.5, pos.getY() + 0.25, pos.getZ() + 0.5, stack);
            dropped.setDefaultPickUpDelay();
            level.addFreshEntity(dropped);
        }
    }

    /** Hitting a stall does nothing. Whoever may take it down reads how, the others read whose it is. */
    public static void tellHitter(ServerPlayer player, StallEntity stall) {
        Component text = Component.translatable("tradescope.shop.trouble.not_yours", stall.look().data().ownerName());
        if (mayKeep(player, stall)) text = Component.translatable("tradescope.shop.how_to_take_down");
        else if (mayChange(player, stall)) text = Component.translatable("tradescope.shop.how_to_take_down.operator", Component.literal("/" + StallCommand.REMOVE)
            .withStyle(style -> style.withColor(ChatFormatting.GREEN).withClickEvent(new ClickEvent(ClickEvent.Action.SUGGEST_COMMAND, "/" + StallCommand.REMOVE))));
        ChatNotes.tell(player, "shop " + stall.look().data().ownerName().getString(), text);
    }
}

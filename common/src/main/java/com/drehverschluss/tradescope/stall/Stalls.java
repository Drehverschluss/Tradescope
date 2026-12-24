package com.drehverschluss.tradescope.stall;

import com.drehverschluss.tradescope.Constants;
import com.drehverschluss.tradescope.platform.Services;
import com.drehverschluss.tradescope.server.ChatNotes;
import com.drehverschluss.tradescope.stall.StallTrouble.Reason;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiFunction;
import java.util.function.Consumer;
import javax.annotation.Nullable;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.TagKey;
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
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/** The block, its item, and how a stall gets into the world, turns and leaves it again. A stall always is exactly one: 30 parts or one item. */
public final class Stalls {
    public static final String NAME = "market_stall";
    /** Plants and snow that make room, besides everything that always does. */
    public static final TagKey<Block> MAKES_ROOM = TagKey.create(Registries.BLOCK, ResourceLocation.fromNamespaceAndPath(Constants.MOD_ID, "makes_room_for_stalls"));
    /** Set by the loader while it registers them. */
    public static StallBlock block;
    public static Item item;
    public static BlockEntityType<StallEntity> entityType;
    /** Client only: whoever builds chunks hears about new, changed and gone stalls here. */
    public static Consumer<StallEntity> onShown = stall -> {}, onGone = stall -> {};
    /** Client only: the lamp that burns in this part, or the part itself. For shaders, which know lamps by their block. */
    public static BiFunction<BlockPos, BlockState, BlockState> burningLamp = (pos, state) -> state;
    /** Parts come and go on purpose right now, so a missing part does not take the others with it. */
    private static boolean working;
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

    // ---------------------------------------------------------------- placing

    /**
     * The main part for a click: the row next to the player lies on the clicked place, the rest behind it. Without a turn the front looks at the player.
     * @param turns quarter turns to the right
     */
    public static Spot spot(BlockPlaceContext context, int turns) {
        Direction away = context.getHorizontalDirection(), facing = away.getOpposite();
        for (int i = 0; i < Math.floorMod(turns, 4); i++) facing = facing.getClockWise();
        return new Spot(facing == away.getOpposite() ? context.getClickedPos() : context.getClickedPos().relative(away), facing);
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

    /** Is there room? The same answer on both sides, null if it fits. Parts of {@code old} count as free. */
    @Nullable
    public static StallTrouble check(Level level, Spot spot, StallData data, @Nullable Player player, @Nullable StallEntity old) {
        for (int part = 0; part < StallSpace.PARTS; part++) {
            BlockPos pos = spot.main.offset(StallSpace.offset(spot.facing, part));
            if (level.isOutsideBuildHeight(pos)) return new StallTrouble(Reason.HEIGHT, pos);
            if (!level.getWorldBorder().isWithinBounds(pos)) return new StallTrouble(Reason.BORDER, pos);
            if (!level.isLoaded(pos)) return new StallTrouble(Reason.UNLOADED, pos);
            BlockState state = level.getBlockState(pos);
            if (old != null && state.is(block) && find(level, pos, state) == old) continue;
            if (!state.getFluidState().isEmpty()) return new StallTrouble(Reason.FLUID, pos, state.getFluidState().createLegacyBlock().getBlock().getName());
            if (!state.canBeReplaced() && !state.is(MAKES_ROOM)) return new StallTrouble(Reason.BLOCK, pos, state.getBlock().getName());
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

    /** Server only. The caller has checked the room. */
    public static StallEntity place(Level level, BlockPos main, Direction facing, StallData data) {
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
        stall.setData(data);
        return stall;
    }

    // ---------------------------------------------------------------- turning

    /** Server only: turns a standing stall. Everything it keeps comes along, and if there is no room it stays as it is. */
    @Nullable
    public static StallTrouble turn(StallEntity stall, Direction facing) {
        Direction old = stall.facing();
        if (facing == old) return null;
        Level level = stall.getLevel();
        BlockPos front = stall.getBlockPos(), back = front.relative(old.getOpposite());
        StallTrouble trouble = null;
        // Around the middle of the back first: turned halfway it needs no other place at all then.
        for (BlockPos main : List.of(back, front)) {
            StallTrouble found = check(level, new Spot(main, facing), stall.look().data(), null, stall);
            if (found != null) {
                if (trouble == null) trouble = found;
                continue;
            }
            CompoundTag kept = stall.saveCustomOnly(level.registryAccess());
            StallData data = stall.look().data();
            working = true;
            try {
                for (int part = 0; part < StallSpace.PARTS; part++) level.removeBlock(front.offset(StallSpace.offset(old, part)), false);
                StallEntity turned = place(level, main, facing, data);
                turned.loadCustomOnly(kept, level.registryAccess());
                turned.setData(data);
            } finally {
                working = false;
            }
            return null;
        }
        return trouble;
    }

    // ---------------------------------------------------------------- leaving the world

    public static ItemStack toItem(StallData data) {
        ItemStack stack = new ItemStack(item);
        stack.set(StallData.COMPONENT, data);
        return stack;
    }

    /**
     * The only way a player takes down a stall, never by hitting it. Server only. It stays as it is if something speaks against it, otherwise all of it is gone and exactly
     * one item lies in the inventory, not in the hotbar if there is another place.
     */
    @Nullable
    public static StallTrouble takeDown(ServerPlayer player, StallEntity stall) {
        BlockPos main = stall.getBlockPos();
        if (stall.isRemoved()) return new StallTrouble(Reason.GONE, main);
        if (!mayChange(player, stall)) return new StallTrouble(Reason.NOT_YOURS, main, stall.look().data().ownerName());
        if (!stall.isEmpty()) return new StallTrouble(Reason.NOT_EMPTY, main);
        int slot = freeSlot(player.getInventory());
        if (slot < 0) return new StallTrouble(Reason.INVENTORY_FULL, main);
        Level level = stall.getLevel();
        Direction facing = stall.facing();
        ItemStack item = toItem(stall.look().data());
        working = true;
        try {
            for (int part = 0; part < StallSpace.PARTS; part++) level.removeBlock(main.offset(StallSpace.offset(facing, part)), false);
        } finally {
            working = false;
        }
        player.getInventory().setItem(slot, item);
        level.playSound(null, main, SoundType.WOOD.getBreakSound(), SoundSource.BLOCKS, 1, 0.8F);
        level.gameEvent(player, GameEvent.BLOCK_DESTROY, main);
        return null;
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
            StallEntity stall = level.getBlockEntity(main) instanceof StallEntity found && found.facing() == facing ? found : null;
            ItemStack left = stall == null ? ItemStack.EMPTY : toItem(stall.look().data());
            for (int part = 0; part < StallSpace.PARTS; part++) {
                BlockPos other = main.offset(StallSpace.offset(facing, part));
                BlockState there = level.getBlockState(other);
                if (!other.equals(pos) && there.is(block) && there.getValue(StallBlock.FACING) == facing && there.getValue(StallBlock.PART) == part) level.removeBlock(other, false);
            }
            if (left.isEmpty()) return;
            // Not like the drop of a block: a server without such drops would swallow the whole stall.
            ItemEntity dropped = new ItemEntity(level, pos.getX() + 0.5, pos.getY() + 0.25, pos.getZ() + 0.5, left);
            dropped.setDefaultPickUpDelay();
            level.addFreshEntity(dropped);
        } finally {
            working = false;
        }
    }

    /** Hitting a stall does nothing. Whoever may take it down reads how, the others read whose it is. */
    public static void tellHitter(ServerPlayer player, StallEntity stall) {
        Component text = Component.translatable("tradescope.stall.trouble.not_yours", stall.look().data().ownerName());
        if (mayChange(player, stall)) text = Component.translatable("tradescope.stall.how_to_take_down", Component.literal("/" + StallCommand.REMOVE)
            .withStyle(style -> style.withColor(ChatFormatting.GREEN).withClickEvent(new ClickEvent(ClickEvent.Action.SUGGEST_COMMAND, "/" + StallCommand.REMOVE))));
        ChatNotes.tell(player, "stall " + stall.look().data().ownerName().getString(), text);
    }
}

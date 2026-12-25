package com.drehverschluss.tradescope.stall;

import com.drehverschluss.tradescope.mixin.AbstractCandleBlockAccessor;
import com.drehverschluss.tradescope.platform.Services;
import com.mojang.serialization.MapCodec;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.AbstractCandleBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.pathfinder.PathComputationType;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/** One of the 30 parts of a stall. What it shows is up to the {@link StallEntity} of the main part, so new stalls need no new block. */
public class StallBlock extends Block implements EntityBlock {
    public static final MapCodec<StallBlock> CODEC = simpleCodec(StallBlock::new);
    /** Where the front looks. */
    public static final DirectionProperty FACING = HorizontalDirectionalBlock.FACING;
    public static final IntegerProperty PART = IntegerProperty.create("part", 0, StallSpace.PARTS - 1);
    public static final IntegerProperty LIGHT = IntegerProperty.create("light", 0, 15);
    private static final float LEFTOVER_HARDNESS = 2.5F;

    public StallBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(PART, StallSpace.MAIN).setValue(LIGHT, 0));
    }

    @Override
    protected MapCodec<? extends Block> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, PART, LIGHT);
    }

    /** Only {@link StallItem} places a stall, always as a whole. Building wands of other mods ask here for a single block and get none. */
    @Nullable
    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return null;
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return state.getValue(PART) == StallSpace.MAIN ? new StallEntity(pos, state) : null;
    }

    @Nullable
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return level.isClientSide || type != Stalls.entityType ? null : (world, pos, part, entity) -> StallEntity.tick(world, pos, part, (StallEntity) entity);
    }

    // ---------------------------------------------------------------- shape

    /** As the stall looks. A part that has lost its main part is a full block, so somebody can see and break it. */
    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        StallEntity stall = Stalls.find(level, pos, state);
        return stall == null || stall.getLevel() == null ? Shapes.block() : stall.tier().shape(stall.look().data(), state.getValue(FACING), state.getValue(PART), true);
    }

    /** Flags, garlands and small things on the counter stop nobody. */
    @Override
    protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        StallEntity stall = Stalls.find(level, pos, state);
        return stall == null || stall.getLevel() == null ? Shapes.block() : stall.tier().shape(stall.look().data(), state.getValue(FACING), state.getValue(PART), false);
    }

    /** Nothing the figure behind the counter hides behind. */
    @Override
    protected VoxelShape getVisualShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return Shapes.empty();
    }

    /** Asked while chunks are built on other threads, where no block entity may be touched. */
    @Override
    protected boolean isCollisionShapeFullBlock(BlockState state, BlockGetter level, BlockPos pos) {
        return false;
    }

    @Override
    protected float getShadeBrightness(BlockState state, BlockGetter level, BlockPos pos) {
        return 1;
    }

    @Override
    protected boolean propagatesSkylightDown(BlockState state, BlockGetter level, BlockPos pos) {
        return true;
    }

    /** Mobs walk around it instead of into the counter. */
    @Override
    protected boolean isPathfindable(BlockState state, PathComputationType type) {
        return false;
    }

    // ---------------------------------------------------------------- using

    /** Mostly the loader has taken the click before, see {@link Stalls#takesClick}. */
    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        StallEntity stall = Stalls.find(level, pos, state);
        if (stall == null || Services.PLATFORM.isMachine(player)) return InteractionResult.PASS;
        return Stalls.clicked(player, InteractionHand.MAIN_HAND, hit);
    }

    // ---------------------------------------------------------------- breaking

    /**
     * Its hardness is -1 like bedrock, for everybody: not the owner, not an operator and no machine of another mod breaks it by hitting, see {@link Stalls#takeDown}. Only a
     * part that has lost its main part breaks like wood, otherwise nobody would ever get rid of it.
     */
    @Override
    protected float getDestroyProgress(BlockState state, Player player, BlockGetter level, BlockPos pos) {
        return Stalls.isLeftover(level, pos, state) ? player.getDestroySpeed(state) / LEFTOVER_HARDNESS / 30 : 0;
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean moved) {
        boolean same = newState.is(this) && newState.getValue(FACING) == state.getValue(FACING) && newState.getValue(PART).equals(state.getValue(PART));
        if (!same && !level.isClientSide) Stalls.collapse(level, pos, state);
        super.onRemove(state, level, pos, newState, moved);
    }

    @Override
    public ItemStack getCloneItemStack(LevelReader level, BlockPos pos, BlockState state) {
        StallEntity stall = Stalls.find(level, pos, state);
        return stall == null ? super.getCloneItemStack(level, pos, state) : Stalls.toItem(stall.look().data());
    }

    // ---------------------------------------------------------------- light

    /** The flames of the candles, the same particles as at the real ones. */
    @Override
    public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
        if (state.getValue(LIGHT) == 0) return;
        StallEntity stall = Stalls.find(level, pos, state);
        if (stall == null || Stalls.isBeingBuilt.test(stall.getBlockPos())) return;
        for (StallForm.Lamp lamp : stall.tier().lamps()) {
            if (lamp.part() != state.getValue(PART) || !lamp.switches() || !stall.look().burns(lamp) || !(lamp.block().getBlock() instanceof AbstractCandleBlock candle)) continue;
            for (Vec3 flame : ((AbstractCandleBlockAccessor) candle).tradescope$getParticleOffsets(lamp.shown(true))) {
                Vec3 at = StallSpace.toWorld(state.getValue(FACING), lamp.at().x + flame.x * 16, lamp.at().y + flame.y * 16, lamp.at().z + flame.z * 16).add(Vec3.atLowerCornerOf(stall.getBlockPos()));
                float chance = random.nextFloat();
                if (chance < 0.3F) level.addParticle(ParticleTypes.SMOKE, at.x, at.y, at.z, 0, 0, 0);
                if (chance < 0.17F) level.playLocalSound(at.x, at.y, at.z, SoundEvents.CANDLE_AMBIENT, SoundSource.BLOCKS, 1 + random.nextFloat(), random.nextFloat() * 0.7F + 0.3F, false);
                level.addParticle(ParticleTypes.SMALL_FLAME, at.x, at.y, at.z, 0, 0, 0);
            }
        }
    }
}

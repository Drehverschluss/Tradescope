package com.drehverschluss.tradescope.stall;

import com.drehverschluss.tradescope.Constants;
import com.mojang.authlib.GameProfile;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.component.ResolvableProfile;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/** The main part of a stall: it keeps all data, the other parts only know where it is. */
public class StallEntity extends BlockEntity {
    /** What there is to see. Never changed, only replaced, so other threads can read it. */
    public record Look(StallData data, boolean candles) {
        public boolean burns(StallForm.Lamp lamp) {
            return StallEntity.burns(data.light(), candles, lamp);
        }
    }

    private Look look = new Look(StallData.NEW, false);

    public StallEntity(BlockPos pos, BlockState state) {
        super(Stalls.entityType, pos, state);
    }

    public Look look() {
        return look;
    }

    public Direction facing() {
        return getBlockState().getValue(StallBlock.FACING);
    }

    /** Nothing in it that would be lost. Goods and money come with the window of the stall, then this looks after them. */
    public boolean isEmpty() {
        return true;
    }

    /** Only while it is in a world. */
    public StallForm.Tier tier() {
        return StallForm.tier(level.registryAccess(), look.data);
    }

    /** Server only: new data, everybody nearby sees it. */
    public void setData(StallData data) {
        look = new Look(data, candlesWanted(level));
        changed();
    }

    private void changed() {
        setChanged();
        shine();
        level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
    }

    static void tick(Level level, BlockPos pos, BlockState state, StallEntity stall) {
        long time = level.getGameTime() + pos.asLong();
        if (time % 20 == 0 && candlesWanted(level) != stall.look.candles && stall.isWhole()) {
            stall.look = new Look(stall.look.data, candlesWanted(level));
            stall.changed();
        }
        if (time % 100 == 0) stall.recognizeOwner();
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

    private static boolean burns(StallData.Light light, boolean candles, StallForm.Lamp lamp) {
        return switch (light) {
            case OFF -> false;
            case ON -> true;
            case AUTO -> candles || !lamp.switches();
        };
    }

    /** The light every part gives. */
    static int[] light(Level level, StallData data) {
        int[] light = new int[StallSpace.PARTS];
        for (StallForm.Lamp lamp : StallForm.tier(level.registryAccess(), data).lamps())
            if (burns(data.light(), candlesWanted(level), lamp)) light[lamp.part()] = Math.max(light[lamp.part()], lamp.shown(true).getLightEmission());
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

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        StallData.CODEC.encodeStart(registries.createSerializationContext(NbtOps.INSTANCE), look.data)
            .resultOrPartial(error -> Constants.LOG.error("Stall at {} could not be saved: {}", worldPosition, error)).ifPresent(data -> tag.put("stall", data));
        tag.putBoolean("candles", look.candles);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        StallData data = StallData.CODEC.parse(registries.createSerializationContext(NbtOps.INSTANCE), tag.getCompound("stall"))
            .resultOrPartial(error -> Constants.LOG.error("Stall at {} could not be read: {}", worldPosition, error)).orElse(StallData.NEW);
        look = new Look(data, tag.getBoolean("candles"));
        if (level != null && level.isClientSide) Stalls.onShown.accept(this);
    }

    /** Also when its chunk is unloaded. */
    @Override
    public void setRemoved() {
        super.setRemoved();
        if (level != null && level.isClientSide) Stalls.onGone.accept(this);
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        return saveCustomOnly(registries);
    }

    @Override
    public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override
    protected void applyImplicitComponents(DataComponentInput input) {
        super.applyImplicitComponents(input);
        look = new Look(input.getOrDefault(StallData.COMPONENT, StallData.NEW), look.candles);
    }

    @Override
    protected void collectImplicitComponents(DataComponentMap.Builder builder) {
        super.collectImplicitComponents(builder);
        builder.set(StallData.COMPONENT, look.data);
    }
}

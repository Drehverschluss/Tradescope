package com.drehverschluss.tradescope.mixin;

import com.drehverschluss.tradescope.stall.StallEntity;
import com.drehverschluss.tradescope.stall.Stalls;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.protocol.game.ClientboundLevelChunkPacketData;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * The game asks here, and only here, for what it writes into the chunk of a block entity. Everybody else who asks a stall for its data makes a copy and gets nothing, see
 * {@link StallEntity#saveForWorld}. Without this mixin every stall would be empty after loading, so the game does not start if it cannot be applied.
 */
@Mixin(LevelChunk.class)
abstract class LevelChunkMixin {
    /** A stall whose data were never unpacked goes back as it is. */
    @ModifyReturnValue(method = "getBlockEntityNbtForSaving", at = @At("RETURN"))
    private CompoundTag tradescope$saveStall(CompoundTag tag, BlockPos pos, HolderLookup.Provider registries) {
        if (tag != null && !tag.getBoolean("keepPacked") && ((LevelChunk) (Object) this).getBlockEntities().get(pos) instanceof StallEntity stall) stall.saveForWorld(tag, registries);
        return tag;
    }

    /** Client only: the whole chunk comes from the server, so nothing in it is new. */
    @WrapMethod(method = "replaceWithPacketData")
    private void tradescope$load(FriendlyByteBuf buffer, CompoundTag tag, Consumer<ClientboundLevelChunkPacketData.BlockEntityTagOutput> output, Operation<Void> original) {
        Stalls.chunkArrives = true;
        try {
            original.call(buffer, tag, output);
        } finally {
            Stalls.chunkArrives = false;
        }
    }
}

package com.drehverschluss.tradescope.network;

import com.drehverschluss.tradescope.Constants;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * Server to client: which merchants nearby have anything on sale for this player. Only that, neither what it is nor how much. Always all of them, it is only sent when something changes.
 *
 * @param merchants numbers of the entities
 * @param stalls    main parts of the stalls with a merchant like that
 * @param blocks    blocks of other mods with one inside
 */
public record SaleSigns(List<Integer> merchants, List<BlockPos> stalls, List<BlockPos> blocks) implements CustomPacketPayload {
    public static final Type<SaleSigns> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Constants.MOD_ID, "sale_signs"));
    public static final StreamCodec<RegistryFriendlyByteBuf, SaleSigns> STREAM_CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT.apply(ByteBufCodecs.list()), SaleSigns::merchants,
        BlockPos.STREAM_CODEC.apply(ByteBufCodecs.list()), SaleSigns::stalls, BlockPos.STREAM_CODEC.apply(ByteBufCodecs.list()), SaleSigns::blocks, SaleSigns::new);

    @Override
    public Type<SaleSigns> type() {
        return TYPE;
    }
}

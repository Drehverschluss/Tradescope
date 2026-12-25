package com.drehverschluss.tradescope.network.stall;

import com.drehverschluss.tradescope.Constants;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Server to everybody near a stall: somebody has clicked a part of it. @param main where its main part is, @param on false: it was switched off */
public record ControlMoved(BlockPos main, String control, boolean on) implements CustomPacketPayload {
    public static final Type<ControlMoved> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Constants.MOD_ID, "control_moved"));
    public static final StreamCodec<ByteBuf, ControlMoved> STREAM_CODEC = StreamCodec.composite(BlockPos.STREAM_CODEC, ControlMoved::main, ByteBufCodecs.STRING_UTF8, ControlMoved::control, ByteBufCodecs.BOOL, ControlMoved::on, ControlMoved::new);

    @Override
    public Type<ControlMoved> type() {
        return TYPE;
    }
}

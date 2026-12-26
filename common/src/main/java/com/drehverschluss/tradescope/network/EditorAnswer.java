package com.drehverschluss.tradescope.network;

import com.drehverschluss.tradescope.Constants;
import com.drehverschluss.tradescope.trader.EditorFile;
import com.drehverschluss.tradescope.trader.EditorFiles;
import com.drehverschluss.tradescope.trader.EditorFiles.Kind;
import com.drehverschluss.tradescope.trader.EditorFiles.Result;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Server to client: what became of an {@link EditorRequest} or a whole {@link EditorDraft}. */
public record EditorAnswer(int containerId, Result result) implements CustomPacketPayload {
    public static final Type<EditorAnswer> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Constants.MOD_ID, "editor_answer"));
    private static final StreamCodec<RegistryFriendlyByteBuf, Result> RESULT = StreamCodec.composite(
        ByteBufCodecs.idMapper(i -> Kind.values()[Math.floorMod(i, Kind.values().length)], Kind::ordinal), EditorFiles.Result::kind,
        ComponentSerialization.OPTIONAL_STREAM_CODEC, EditorFiles.Result::message, ByteBufCodecs.optional(EditorFile.STREAM_CODEC), EditorFiles.Result::file,
        ByteBufCodecs.BOOL, EditorFiles.Result::rollNeeded, ByteBufCodecs.optional(ByteBufCodecs.STRING_UTF8.apply(ByteBufCodecs.list())), EditorFiles.Result::others, Result::new);
    public static final StreamCodec<RegistryFriendlyByteBuf, EditorAnswer> STREAM_CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, EditorAnswer::containerId, RESULT, EditorAnswer::result, EditorAnswer::new);

    @Override
    public Type<EditorAnswer> type() {
        return TYPE;
    }
}

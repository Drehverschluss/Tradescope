package com.drehverschluss.tradescope.network;

import com.drehverschluss.tradescope.Constants;
import com.drehverschluss.tradescope.trader.EditorFile;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * Client to server: the new file for the merchant of the open menu, in parts because packets to the server have to be small.
 *
 * @param part      number of this part, from 0
 * @param parts     how many there are
 * @param base      the state of the files the draft was made from
 * @param confirmed the player knows that something unreadable is replaced
 * @param content   a piece of the JSON text
 */
public record EditorDraft(int containerId, int part, int parts, String base, boolean confirmed, byte[] content) implements CustomPacketPayload {
    public static final int PART_SIZE = 30_000, MAX_PARTS = Math.ceilDiv(EditorFile.MAX_SIZE, PART_SIZE);

    public static final Type<EditorDraft> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Constants.MOD_ID, "editor_draft"));
    public static final StreamCodec<RegistryFriendlyByteBuf, EditorDraft> STREAM_CODEC = StreamCodec.composite(
        ByteBufCodecs.VAR_INT, EditorDraft::containerId, ByteBufCodecs.VAR_INT, EditorDraft::part, ByteBufCodecs.VAR_INT, EditorDraft::parts,
        ByteBufCodecs.stringUtf8(EditorRequest.MAX_BASE), EditorDraft::base, ByteBufCodecs.BOOL, EditorDraft::confirmed, ByteBufCodecs.byteArray(PART_SIZE), EditorDraft::content, EditorDraft::new);

    /** The packets for a whole file, empty if it is too large. */
    public static List<EditorDraft> of(int containerId, String base, boolean confirmed, String json) {
        byte[] all = json.getBytes(StandardCharsets.UTF_8);
        List<EditorDraft> parts = new ArrayList<>();
        if (all.length > EditorFile.MAX_SIZE) return parts;
        int count = Math.max(1, Math.ceilDiv(all.length, PART_SIZE));
        for (int i = 0; i < count; i++) parts.add(new EditorDraft(containerId, i, count, base, confirmed, Arrays.copyOfRange(all, i * PART_SIZE, Math.min(all.length, (i + 1) * PART_SIZE))));
        return parts;
    }

    @Override
    public Type<EditorDraft> type() {
        return TYPE;
    }
}

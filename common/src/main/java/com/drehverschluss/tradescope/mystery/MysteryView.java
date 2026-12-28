package com.drehverschluss.tradescope.mystery;

import java.util.List;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/**
 * Everything the window for mystery goods needs, for one player who may change them.
 *
 * @param id     what they are called in files, empty for new ones
 * @param json   what stands in the file, "{}" for new ones
 * @param origin where they come from
 * @param odds   the file with the odds for everybody
 * @param usual  and what a mod or a data pack says about them, "{}" if none does
 * @param base   what the two files looked like: whoever saves says it, so nobody writes over the changes of somebody else
 * @param sold   traders whose file has them
 */
public record MysteryView(String id, String json, Origin origin, String odds, String usual, String base, List<String> sold, MysteryTables tables) {
    public enum Origin {
        NEW,
        /** Made by somebody on this server. Only these can be deleted. */
        OWN,
        /** As a mod or a data pack brings it along. */
        SHIPPED,
        /** The same, but changed on this server. It can go back to what it was. */
        CHANGED
    }

    /** No packet may be larger, and nobody needs that much. */
    public static final int MOST_LETTERS = 24_000, MOST_ODDS = 2000, MOST_ID = 256;
    public static final StreamCodec<RegistryFriendlyByteBuf, MysteryView> STREAM_CODEC = StreamCodec.of((buffer, view) -> {
        buffer.writeUtf(view.id);
        buffer.writeUtf(view.json);
        buffer.writeEnum(view.origin);
        buffer.writeUtf(view.odds);
        buffer.writeUtf(view.usual);
        buffer.writeUtf(view.base);
        ByteBufCodecs.STRING_UTF8.apply(ByteBufCodecs.list()).encode(buffer, view.sold);
        MysteryTables.STREAM_CODEC.encode(buffer, view.tables);
    }, buffer -> new MysteryView(buffer.readUtf(), buffer.readUtf(), buffer.readEnum(Origin.class), buffer.readUtf(), buffer.readUtf(), buffer.readUtf(), ByteBufCodecs.STRING_UTF8.apply(ByteBufCodecs.list()).decode(buffer), MysteryTables.STREAM_CODEC.decode(buffer)));
}

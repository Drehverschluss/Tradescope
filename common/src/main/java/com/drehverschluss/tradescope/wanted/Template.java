package com.drehverschluss.tradescope.wanted;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;

/**
 * Conditions under a name, to be used again. They are copied out of it, nothing ever depends on it.
 *
 * @param id   where it is kept, never seen
 * @param with written like in a trader file
 */
public record Template(String id, String name, JsonObject with) {
    /** Letters. More than anybody writes, and small enough for one packet. */
    public static final int MOST_LETTERS = 20_000;

    public static final StreamCodec<FriendlyByteBuf, Template> STREAM_CODEC = StreamCodec.of((buffer, one) -> buffer.writeUtf(one.id).writeUtf(one.name).writeUtf(one.with.toString(), 4 * MOST_LETTERS),
        buffer -> new Template(buffer.readUtf(), buffer.readUtf(), JsonParser.parseString(buffer.readUtf(4 * MOST_LETTERS)).getAsJsonObject()));
}

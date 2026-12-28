package com.drehverschluss.tradescope.trader;

import com.drehverschluss.tradescope.Constants;
import com.drehverschluss.tradescope.limit.Limits;
import io.netty.buffer.ByteBuf;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

/**
 * Everything the editor needs to know about one trader.
 *
 * @param source    where the file in use is, empty if there is none
 * @param dataPack  that file is in a data pack, saving makes a copy in the config folder
 * @param base      stands for the content of the files as they are now; saving is refused if it is another one by then
 * @param json      the file as it is written, empty if there is none or if it is no valid JSON
 * @param normal    what the trader offers without a file, written like a start file; only the levels that are not in the file
 * @param originals examples for everything random that is mentioned in one of the two, by key
 * @param broken    the file cannot be read or parts of it are wrong, with the first reason
 * @param daily     how much a player can trade in a day if an entry says nothing, empty if nothing is limited
 * @param funds     the usual money of the trader for each player and day: by level, or a single number. Empty if there is no end to it
 * @param warning   something the trader offers now is not in here, and is gone after saving
 */
public record EditorFile(ResourceLocation trader, String source, boolean dataPack, String base, String json, String normal, Map<String, Sample> originals, Optional<Component> broken, Optional<Component> warning, Optional<Daily> daily, List<Integer> funds) {
    /** Largest trader file the editor opens and saves, in bytes. */
    public static final int MAX_SIZE = 1 << 19;
    public static final String FOLDER = Constants.MOD_ID + "/backup";

    /**
     * How the usual number of trades a day comes about.
     *
     * @param buy     so many times the stock when players buy, @param sell the same when the merchant pays
     * @param visitor the merchant leaves again, so this is for its whole stay
     */
    public record Daily(double buy, double sell, boolean visitor) {
        static final StreamCodec<ByteBuf, Daily> STREAM_CODEC = StreamCodec.composite(ByteBufCodecs.DOUBLE, Daily::buy, ByteBufCodecs.DOUBLE, Daily::sell, ByteBufCodecs.BOOL, Daily::visitor, Daily::new);

        /** @param wanted the merchant pays for it */
        public int of(int stock, boolean wanted) {
            return visitor ? stock : Limits.perDay(stock, wanted ? sell : buy);
        }
    }

    /**
     * An example of an offer that is random.
     *
     * @param item     what is sold or wanted
     * @param extra    what has to be given besides the emeralds
     * @param minPrice lowest price that was seen, 0 if it is not known
     * @param limit    usual stock, 0 if it is not known
     */
    public record Sample(ItemStack item, ItemStack extra, int minPrice, int maxPrice, int limit) {
        static final StreamCodec<RegistryFriendlyByteBuf, Sample> STREAM_CODEC = StreamCodec.composite(ItemStack.OPTIONAL_STREAM_CODEC, Sample::item, ItemStack.OPTIONAL_STREAM_CODEC, Sample::extra,
            ByteBufCodecs.VAR_INT, Sample::minPrice, ByteBufCodecs.VAR_INT, Sample::maxPrice, ByteBufCodecs.VAR_INT, Sample::limit, Sample::new);
    }

    private static final StreamCodec<RegistryFriendlyByteBuf, Map<String, Sample>> ORIGINALS = ByteBufCodecs.map(HashMap::new, ByteBufCodecs.STRING_UTF8, Sample.STREAM_CODEC);
    private static final StreamCodec<RegistryFriendlyByteBuf, Optional<Component>> TEXT = ComponentSerialization.OPTIONAL_STREAM_CODEC;
    private static final StreamCodec<ByteBuf, Optional<Daily>> DAILY = ByteBufCodecs.optional(Daily.STREAM_CODEC);
    private static final StreamCodec<ByteBuf, List<Integer>> FUNDS = ByteBufCodecs.VAR_INT.apply(ByteBufCodecs.list());
    public static final StreamCodec<RegistryFriendlyByteBuf, EditorFile> STREAM_CODEC = StreamCodec.of((buffer, file) -> {
        buffer.writeResourceLocation(file.trader).writeUtf(file.source).writeBoolean(file.dataPack);
        buffer.writeUtf(file.base).writeUtf(file.json, MAX_SIZE).writeUtf(file.normal, MAX_SIZE);
        ORIGINALS.encode(buffer, file.originals);
        TEXT.encode(buffer, file.broken);
        TEXT.encode(buffer, file.warning);
        DAILY.encode(buffer, file.daily);
        FUNDS.encode(buffer, file.funds);
    }, buffer -> new EditorFile(buffer.readResourceLocation(), buffer.readUtf(), buffer.readBoolean(), buffer.readUtf(), buffer.readUtf(MAX_SIZE), buffer.readUtf(MAX_SIZE), ORIGINALS.decode(buffer), TEXT.decode(buffer), TEXT.decode(buffer), DAILY.decode(buffer), FUNDS.decode(buffer)));
}

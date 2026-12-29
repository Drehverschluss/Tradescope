package com.drehverschluss.tradescope.network;

import com.drehverschluss.tradescope.Constants;
import com.drehverschluss.tradescope.trade.Currency.Coin;
import com.drehverschluss.tradescope.trade.Currency;
import io.netty.buffer.ByteBuf;
import java.util.ArrayList;
import java.util.List;
import java.util.function.IntFunction;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.ByIdMap;
import net.minecraft.world.item.Item;

/**
 * Client to server: takes coins out of the purse or puts them in.
 *
 * @param slot  of the inventory, for putting in one stack
 * @param coins to take out. Named by their item, the currency may be another one by now
 */
public record PurseRequest(Action action, int slot, List<Chosen> coins) implements CustomPacketPayload {
    /** So many of one coin at once. */
    public static final int MOST = 999;
    private static final int MOST_KINDS = 3;

    public enum Action { TAKE, STORE, STORE_ALL }

    public record Chosen(Item item, int count) {
        public static final StreamCodec<RegistryFriendlyByteBuf, Chosen> STREAM_CODEC = StreamCodec.composite(ByteBufCodecs.registry(Registries.ITEM), Chosen::item, ByteBufCodecs.VAR_INT, Chosen::count, Chosen::new);

        /** Everything somebody can write in the small window. */
        public static final StreamCodec<RegistryFriendlyByteBuf, List<Chosen>> AMOUNT = STREAM_CODEC.apply(ByteBufCodecs.list(MOST_KINDS));

        public static Chosen of(Coin coin, int count) {
            return new Chosen(coin.item(), count);
        }

        /** An amount in the coins of this currency, empty for 0. */
        public static List<Chosen> of(Currency currency, long units) {
            long[] counts = currency.split(units);
            List<Chosen> all = new ArrayList<>();
            for (int i = 0; i < counts.length; i++) if (counts[i] > 0) all.add(of(currency.coins().get(i), (int) Math.min(counts[i], Integer.MAX_VALUE)));
            return all;
        }
    }

    public static final Type<PurseRequest> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Constants.MOD_ID, "purse_request"));
    private static final IntFunction<Action> ACTIONS = ByIdMap.continuous(Action::ordinal, Action.values(), ByIdMap.OutOfBoundsStrategy.ZERO);
    private static final StreamCodec<ByteBuf, Action> ACTION = ByteBufCodecs.idMapper(ACTIONS, Action::ordinal);
    public static final StreamCodec<RegistryFriendlyByteBuf, PurseRequest> STREAM_CODEC = StreamCodec.composite(ACTION, PurseRequest::action, ByteBufCodecs.VAR_INT, PurseRequest::slot,
        Chosen.STREAM_CODEC.apply(ByteBufCodecs.list(MOST_KINDS)), PurseRequest::coins, PurseRequest::new);

    public static PurseRequest take(List<Chosen> coins) {
        return new PurseRequest(Action.TAKE, -1, coins);
    }

    public static PurseRequest store(int slot) {
        return new PurseRequest(Action.STORE, slot, List.of());
    }

    public static PurseRequest storeAll() {
        return new PurseRequest(Action.STORE_ALL, -1, List.of());
    }

    @Override
    public Type<PurseRequest> type() {
        return TYPE;
    }
}

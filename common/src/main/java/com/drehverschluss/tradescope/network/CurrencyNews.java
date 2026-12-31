package com.drehverschluss.tradescope.network;

import com.drehverschluss.tradescope.Constants;
import com.drehverschluss.tradescope.trade.Currency;
import com.drehverschluss.tradescope.trade.Currency.Coin;
import java.util.List;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * Server to client: what players pay with, once after joining. Only sent if there are coins.
 *
 * @param emerald worth of an emerald in the unit of the coins
 * @param coins   empty: emeralds, like in the game
 */
public record CurrencyNews(long emerald, List<Coin> coins) implements CustomPacketPayload {
    public static final Type<CurrencyNews> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Constants.MOD_ID, "currency"));
    private static final StreamCodec<RegistryFriendlyByteBuf, Coin> COIN = StreamCodec.composite(ByteBufCodecs.registry(Registries.ITEM), Coin::item, ByteBufCodecs.VAR_LONG, Coin::value,
        ByteBufCodecs.STRING_UTF8, Coin::name, (item, value, name) -> new Coin(item, value, true, name));
    public static final StreamCodec<RegistryFriendlyByteBuf, CurrencyNews> STREAM_CODEC = StreamCodec.composite(ByteBufCodecs.VAR_LONG, CurrencyNews::emerald, COIN.apply(ByteBufCodecs.list()), CurrencyNews::coins, CurrencyNews::new);

    public static CurrencyNews of(Currency currency) {
        return currency.hasPurse() ? new CurrencyNews(currency.emeraldValue(), currency.coins()) : new CurrencyNews(1, List.of());
    }

    public Currency currency() {
        return coins.isEmpty() ? Currency.EMERALDS : Currency.ofCoins(emerald, coins);
    }

    @Override
    public Type<CurrencyNews> type() {
        return TYPE;
    }
}

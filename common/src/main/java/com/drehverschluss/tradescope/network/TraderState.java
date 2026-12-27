package com.drehverschluss.tradescope.network;

import com.drehverschluss.tradescope.Constants;
import com.drehverschluss.tradescope.limit.Funds;
import com.drehverschluss.tradescope.limit.Limit;
import com.drehverschluss.tradescope.limit.Limits;
import com.drehverschluss.tradescope.limit.MerchantFunds;
import com.drehverschluss.tradescope.limit.Refill;
import com.drehverschluss.tradescope.sale.SaleState;
import com.drehverschluss.tradescope.sale.Sales;
import com.drehverschluss.tradescope.server.MerchantSession;
import com.drehverschluss.tradescope.server.Reroll;
import com.drehverschluss.tradescope.server.TraderEditing;
import com.drehverschluss.tradescope.stall.StallMenu;
import com.drehverschluss.tradescope.stall.StallWorkerMenu;
import com.drehverschluss.tradescope.trade.OfferInfo;
import com.drehverschluss.tradescope.trade.PriceReason;
import com.drehverschluss.tradescope.trade.TradeReason;
import com.drehverschluss.tradescope.trader.OfferLocks;
import com.drehverschluss.tradescope.trader.Traders;
import io.netty.buffer.ByteBuf;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.inventory.MerchantMenu;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.item.trading.MerchantOffers;

/**
 * Server to client: the answer to a request and the merchant as it is now. The whole list is sent and not only the stock,
 * because a trade can add offers or change their order. So the client is right again after every answer, also after a refusal.
 *
 * @param revision   to be sent with the next request
 * @param reason     answer to the request
 * @param offers     current offers with stock and prices; empty if the menu is closed
 * @param experience experience of the merchant
 * @param level      level of a villager, 0 if the merchant is something else (keep what vanilla sent)
 * @param reroll     may the offers be rolled again, or why not
 * @param prices     why the special prices differ from the normal ones
 * @param infos      what a trader file says about single offers, by position
 * @param editor     may the player use the editor for this merchant, once in creative mode
 * @param stall      the merchant stands at a market stall this player may look after
 * @param refill     when the player can trade more of what is limited, empty if nothing is
 * @param funds       the money the merchant has for the player, empty if there is no end to it
 * @param trader     the kind of merchant, for villagers their profession; empty if it has none
 * @param sales      everything about sales that does not belong to a single offer, empty if there never are any
 * @param update     not the answer to a request, that one may still come
 */
public record TraderState(int containerId, int revision, TradeReason reason, MerchantOffers offers, int experience, int level, TradeReason reroll,
                          Set<PriceReason> prices, Map<Integer, OfferInfo> infos, boolean editor, StallAccess stall, Optional<Refill> refill, Optional<Funds> funds, String trader, Optional<SaleState> sales, boolean update)
    implements CustomPacketPayload {
    public static final Type<TraderState> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Constants.MOD_ID, "trader_state"));
    public static final StreamCodec<RegistryFriendlyByteBuf, TraderState> STREAM_CODEC = StreamCodec.ofMember(TraderState::write, TraderState::read);

    private static final StreamCodec<RegistryFriendlyByteBuf, Map<Integer, OfferInfo>> INFOS = ByteBufCodecs.map(HashMap::new, ByteBufCodecs.VAR_INT, OfferInfo.STREAM_CODEC);

    private static final StreamCodec<ByteBuf, Optional<Refill>> REFILL = ByteBufCodecs.optional(Refill.STREAM_CODEC);
    private static final StreamCodec<ByteBuf, Optional<SaleState>> SALES = ByteBufCodecs.optional(SaleState.STREAM_CODEC);
    private static final StreamCodec<ByteBuf, Optional<Funds>> FUNDS = ByteBufCodecs.optional(Funds.STREAM_CODEC);

    /** Without limits, for the stalls of players. */
    public TraderState(int containerId, int revision, TradeReason reason, MerchantOffers offers, int experience, int level, TradeReason reroll, Set<PriceReason> prices, Map<Integer, OfferInfo> infos,
                       boolean editor, StallAccess stall, boolean update) {
        this(containerId, revision, reason, offers, experience, level, reroll, prices, infos, editor, stall, Optional.empty(), Optional.empty(), "", Optional.empty(), update);
    }

    private static TraderState read(RegistryFriendlyByteBuf buffer) {
        return new TraderState(buffer.readVarInt(), buffer.readVarInt(), TradeReason.STREAM_CODEC.decode(buffer), MerchantOffers.STREAM_CODEC.decode(buffer),
            buffer.readVarInt(), buffer.readVarInt(), TradeReason.STREAM_CODEC.decode(buffer),
            buffer.readEnumSet(PriceReason.class), INFOS.decode(buffer), buffer.readBoolean(), StallAccess.STREAM_CODEC.decode(buffer), REFILL.decode(buffer), FUNDS.decode(buffer), buffer.readUtf(), SALES.decode(buffer), buffer.readBoolean());
    }

    private void write(RegistryFriendlyByteBuf buffer) {
        buffer.writeVarInt(containerId).writeVarInt(revision);
        TradeReason.STREAM_CODEC.encode(buffer, reason);
        MerchantOffers.STREAM_CODEC.encode(buffer, offers);
        buffer.writeVarInt(experience).writeVarInt(level);
        TradeReason.STREAM_CODEC.encode(buffer, reroll);
        buffer.writeEnumSet(prices.isEmpty() ? EnumSet.noneOf(PriceReason.class) : EnumSet.copyOf(prices), PriceReason.class);
        INFOS.encode(buffer, infos);
        buffer.writeBoolean(editor);
        StallAccess.STREAM_CODEC.encode(buffer, stall);
        REFILL.encode(buffer, refill);
        FUNDS.encode(buffer, funds);
        buffer.writeUtf(trader);
        SALES.encode(buffer, sales);
        buffer.writeBoolean(update);
    }

    static TraderState of(ServerPlayer player, int containerId, TradeReason reason, boolean update) {
        if (!(player.containerMenu instanceof MerchantMenu menu) || menu.containerId != containerId || menu instanceof StallMenu) {
            return new TraderState(containerId, 0, reason, new MerchantOffers(), 0, 0, TradeReason.MENU_CLOSED, Set.of(), Map.of(), false, StallAccess.NONE, update);
        }
        // Copies: in singleplayer the client gets this very object.
        Sales.apply(player, menu.trader);
        MerchantOffers offers = new MerchantOffers();
        Map<Integer, Limit> limits = Limits.of(player, menu.trader, menu.trader.getOffers());
        for (MerchantOffer offer : Limits.shown(menu.trader.getOffers(), limits)) {
            MerchantOffer copy = offer.copy();
            if (offer.isOutOfStock()) copy.setToOutOfStock(); // some mods block an offer before its stock is used up
            offers.add(copy);
        }
        int level = menu.trader instanceof Villager villager ? villager.getVillagerData().getLevel() : 0;
        MerchantSession session = MerchantSession.of(player, menu);
        Funds funds = MerchantFunds.of(player, menu.trader);
        session.fundsShown(funds);
        SaleState sales = Sales.state(player, menu.trader);
        session.salesShown(sales);
        return new TraderState(containerId, session.revision(), reason, offers, menu.trader.getVillagerXp(), level, Reroll.check(menu.trader), session.priceReasons(),
            OfferLocks.infos(player, menu.trader, menu.trader.getOffers(), limits), TraderEditing.refusal(player, menu.trader) == null,
            menu instanceof StallWorkerMenu stall ? StallAccess.of(player, stall.stall()) : StallAccess.NONE,
            Optional.ofNullable(Limits.refill(player.server, menu.trader)), Optional.ofNullable(funds), Traders.idOf(menu.trader) == null ? "" : Traders.idOf(menu.trader).toString(), Optional.ofNullable(sales), update);
    }

    @Override
    public Type<TraderState> type() {
        return TYPE;
    }
}

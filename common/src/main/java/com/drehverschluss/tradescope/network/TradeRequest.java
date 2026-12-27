package com.drehverschluss.tradescope.network;

import com.drehverschluss.tradescope.Constants;
import com.drehverschluss.tradescope.limit.Funds;
import com.drehverschluss.tradescope.trade.SlotUse;
import com.drehverschluss.tradescope.trade.TradeLine;
import com.drehverschluss.tradescope.trade.TradePlan;
import io.netty.buffer.ByteBuf;
import java.util.List;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Inventory;

/**
 * Client to server: the whole table, to be settled in one trade.
 *
 * @param revision the last {@link TraderState#revision} the client got for this menu, 0 before the first one
 * @param agreed   the funds of the merchant are short, and the player takes this amount all the same, in {@link Funds#UNITS}; 0 if nobody was asked
 * @param found    found items, only which ones: what they are worth is the business of the server
 * @param worth    what the client has shown for all found items together, in thousandths of an emerald, below 0 if it does not say. The server never pays that, it only refuses if it is
 *                 something else by now
 */
public record TradeRequest(int containerId, int revision, List<TradeLine> lines, List<SlotUse> found, long agreed, long worth) implements CustomPacketPayload {
    /** Different offers in one trade. */
    public static final int MAX_LINES = 64;

    private record Amounts(long agreed, long worth) {}

    private static final StreamCodec<ByteBuf, Amounts> AMOUNTS = StreamCodec.composite(ByteBufCodecs.VAR_LONG, Amounts::agreed, ByteBufCodecs.VAR_LONG, Amounts::worth, Amounts::new);
    public static final Type<TradeRequest> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Constants.MOD_ID, "trade"));
    public static final StreamCodec<RegistryFriendlyByteBuf, TradeRequest> STREAM_CODEC = StreamCodec.composite(
        ByteBufCodecs.VAR_INT, TradeRequest::containerId, ByteBufCodecs.VAR_INT, TradeRequest::revision,
        TradeLine.STREAM_CODEC.apply(ByteBufCodecs.list(MAX_LINES)), TradeRequest::lines, SlotUse.STREAM_CODEC.apply(ByteBufCodecs.list(Inventory.INVENTORY_SIZE)), TradeRequest::found, TradeRequest.AMOUNTS, request -> new Amounts(request.agreed, request.worth),
        (menu, revision, lines, found, amounts) -> new TradeRequest(menu, revision, lines, found, amounts.agreed, amounts.worth));

    /** Without found items. */
    public TradeRequest(int containerId, int revision, List<TradeLine> lines) {
        this(containerId, revision, lines, List.of());
    }

    public TradeRequest(int containerId, int revision, List<TradeLine> lines, List<SlotUse> found) {
        this(containerId, revision, lines, found, 0);
    }

    public TradeRequest(int containerId, int revision, List<TradeLine> lines, List<SlotUse> found, long agreed) {
        this(containerId, revision, lines, found, agreed, -1);
    }

    /** Are the found items still worth what the player has seen? */
    public boolean knowsWorth(List<TradePlan.Found> now) {
        return worth < 0 || worth == worth(now);
    }

    /** Values have at most three decimals, so nothing is lost here. More than anybody can count is another amount in any case. */
    public static long worth(List<TradePlan.Found> found) {
        try {
            long all = 0;
            for (TradePlan.Found one : found) all = Math.addExact(all, one.value().times(1000).times(one.use().count()).floor());
            return all;
        } catch (ArithmeticException e) {
            return Long.MAX_VALUE;
        }
    }

    /** Has the player agreed to exactly this? Without that the merchant never pays less than everything is worth, and not another amount than the player has seen either. */
    public boolean agreesTo(TradePlan plan) {
        return agreed == (plan.isShort() ? Funds.units(plan.balance()) : 0);
    }

    @Override
    public Type<TradeRequest> type() {
        return TYPE;
    }
}

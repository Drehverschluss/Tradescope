package com.drehverschluss.tradescope.network;

import com.drehverschluss.tradescope.Constants;
import com.drehverschluss.tradescope.server.MerchantSession;
import com.drehverschluss.tradescope.server.Reroll;
import com.drehverschluss.tradescope.trade.TradeReason;
import net.minecraft.network.RegistryFriendlyByteBuf;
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
 */
public record TraderState(int containerId, int revision, TradeReason reason, MerchantOffers offers, int experience, int level, TradeReason reroll)
    implements CustomPacketPayload {
    public static final Type<TraderState> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Constants.MOD_ID, "trader_state"));
    public static final StreamCodec<RegistryFriendlyByteBuf, TraderState> STREAM_CODEC = StreamCodec.ofMember(TraderState::write, TraderState::read);

    private static TraderState read(RegistryFriendlyByteBuf buffer) {
        return new TraderState(buffer.readVarInt(), buffer.readVarInt(), TradeReason.STREAM_CODEC.decode(buffer), MerchantOffers.STREAM_CODEC.decode(buffer),
            buffer.readVarInt(), buffer.readVarInt(), TradeReason.STREAM_CODEC.decode(buffer));
    }

    private void write(RegistryFriendlyByteBuf buffer) {
        buffer.writeVarInt(containerId).writeVarInt(revision);
        TradeReason.STREAM_CODEC.encode(buffer, reason);
        MerchantOffers.STREAM_CODEC.encode(buffer, offers);
        buffer.writeVarInt(experience).writeVarInt(level);
        TradeReason.STREAM_CODEC.encode(buffer, reroll);
    }

    static TraderState of(ServerPlayer player, int containerId, TradeReason reason) {
        if (!(player.containerMenu instanceof MerchantMenu menu) || menu.containerId != containerId) {
            return new TraderState(containerId, 0, reason, new MerchantOffers(), 0, 0, TradeReason.MENU_CLOSED);
        }
        // Copies: in singleplayer the client gets this very object.
        MerchantOffers offers = new MerchantOffers();
        for (MerchantOffer offer : menu.trader.getOffers()) {
            MerchantOffer copy = offer.copy();
            if (offer.isOutOfStock()) copy.setToOutOfStock(); // some mods block an offer before its stock is used up
            offers.add(copy);
        }
        int level = menu.trader instanceof Villager villager ? villager.getVillagerData().getLevel() : 0;
        return new TraderState(containerId, MerchantSession.of(player, menu).revision(), reason, offers, menu.trader.getVillagerXp(), level, Reroll.check(menu.trader));
    }

    @Override
    public Type<TraderState> type() {
        return TYPE;
    }
}

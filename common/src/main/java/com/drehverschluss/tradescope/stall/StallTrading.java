package com.drehverschluss.tradescope.stall;

import com.drehverschluss.tradescope.Constants;
import com.drehverschluss.tradescope.coin.Coins;
import com.drehverschluss.tradescope.coin.Purses;
import com.drehverschluss.tradescope.network.stall.StallGoods;
import com.drehverschluss.tradescope.network.stall.StallTrade;
import com.drehverschluss.tradescope.platform.Services;
import com.drehverschluss.tradescope.server.Boxes;
import com.drehverschluss.tradescope.server.WantedWatch;
import com.drehverschluss.tradescope.stall.StallShop.Row;
import com.drehverschluss.tradescope.stall.StallShop.Sale;
import com.drehverschluss.tradescope.trade.Currency;
import com.drehverschluss.tradescope.trade.ExactOffer;
import com.drehverschluss.tradescope.trade.SlotUse;
import com.drehverschluss.tradescope.trade.TradeLine;
import com.drehverschluss.tradescope.trade.TradePlan;
import com.drehverschluss.tradescope.trade.TradeReason;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.trading.MerchantOffers;

/** Trades at the stall of another player: everything or nothing, always checked against what really lies in the stall at this moment. */
public final class StallTrading {
    /** More than anybody can carry. */
    private static final int MOST_BUNDLES = Inventory.INVENTORY_SIZE * 99;

    private StallTrading() {}

    /** The rows a customer sees: with a price, and in a place the stall has. */
    public static List<Row> shown(StallEntity stall) {
        return stall.shop().rows().stream().limit(stall.places()).filter(Row::hasPrice).toList();
    }

    public static StallGoods goods(ServerPlayer player, StallMenu menu, TradeReason reason, boolean update) {
        StallShop shop = menu.stall().shop();
        StallData data = menu.stall().look().data();
        List<StallGoods.Shown> rows = new ArrayList<>();
        for (Row row : shown(menu.stall())) {
            boolean halted = isHalted(menu.stall(), row);
            int uses = halted || isLocked(row) ? 0 : uses(shop, row);
            TradeReason closed = halted ? TradeReason.STALL_HALTED : isLocked(row) ? TradeReason.STALL_BOX_LOCKED : uses == 0 && row.uses() > 0 ? TradeReason.STALL_FULL : TradeReason.OK;
            rows.add(new StallGoods.Shown(row.mark(), row.buys(), row.amount(), row.price().stream().map(ItemStack::copy).toList(), uses, closed, row.wish() == null ? Optional.empty() : Optional.ofNullable(row.wish().info(row.item(), uses)), row.cost()));
        }
        return new StallGoods(menu.containerId, menu.revision(), reason, rows, Stalls.isOperator(player), update, data.showsSkin() ? data.skin() : Optional.empty());
    }

    /** It asks for something that is not there or not allowed at the moment. Nobody sells anything here until that is over. */
    static boolean isHalted(StallEntity stall, Row row) {
        return row.trouble(stall.filters(false)) != null;
    }

    /** Somebody could trade, but the stall has no place for what it gets. */
    static boolean isFull(StallEntity stall) {
        return shown(stall).stream().anyMatch(row -> row.uses() > 0 && !isHalted(stall, row) && !isLocked(row) && stall.shop().after(List.of(new Sale(row, 1, null))) == null);
    }

    /** What the client has to know about its own items. */
    static List<WantedWatch.Row> wanted(StallEntity stall) {
        if (stall.shop().rows().stream().allMatch(row -> row.wish() == null)) return List.of();
        return shown(stall).stream().filter(row -> row.wish() != null && !isHalted(stall, row)).map(row -> new WantedWatch.Row(row.mark(), row.wish().wanted())).toList();
    }

    /** Something in this row does not change hands as it is now. Only the owner can take it out. */
    static boolean isLocked(Row row) {
        return Boxes.isLocked(row.item()) || row.held().stream().anyMatch(Boxes::isLocked);
    }

    /** As often as there are goods and room for what the stall gets. */
    private static int uses(StallShop shop, Row row) {
        int fits = 0, tooMany = row.uses() + 1;
        while (tooMany - fits > 1) {
            int middle = (fits + tooMany) / 2;
            if (shop.after(List.of(new Sale(row, middle, null))) != null) fits = middle;
            else tooMany = middle;
        }
        return fits;
    }

    /** May this player trade here right now, and does the client know about everything done in this window? */
    private static TradeReason check(ServerPlayer player, StallTrade request) {
        if (!(player.containerMenu instanceof StallMenu menu) || menu.containerId != request.containerId()) return TradeReason.MENU_CLOSED;
        TradeReason reason = Stalls.reason(player, menu.stall());
        if (reason != TradeReason.OK) return reason;
        if (menu.stall().seller() == null || !menu.stillValid(player)) return TradeReason.TRADER_GONE;
        return menu.revision() == request.revision() && menu.knowsCurrency() ? TradeReason.OK : TradeReason.OUTDATED;
    }

    public static TradeReason execute(ServerPlayer player, StallTrade request) {
        TradeReason reason = check(player, request);
        if (!reason.ok()) return reason;
        StallMenu menu = (StallMenu) player.containerMenu;
        if (!menu.getCarried().isEmpty()) return TradeReason.ITEM_AT_MOUSE;
        StallShop shop = menu.stall().shop();
        Map<Long, Row> open = shown(menu.stall()).stream().collect(Collectors.toMap(Row::mark, Function.identity()));
        List<Row> rows = new ArrayList<>();
        for (StallTrade.Line line : request.lines()) {
            Row row = open.get(line.mark());
            if (row == null) return TradeReason.OFFERS_CHANGED; // another item, amount or price than the player has seen
            if (rows.contains(row)) return TradeReason.INVALID_REQUEST;
            if (line.bundles() < 1) return TradeReason.BAD_AMOUNT;
            if (line.bundles() > MOST_BUNDLES) return TradeReason.AMOUNT_TOO_LARGE;
            if (isHalted(menu.stall(), row)) return TradeReason.STALL_HALTED;
            if (isLocked(row)) return TradeReason.STALL_BOX_LOCKED;
            rows.add(row);
        }

        Inventory inventory = player.getInventory();
        for (StallTrade.Line line : request.lines()) for (StallTrade.Use use : line.slots()) {
            if (use.slot() >= 0 && use.slot() < inventory.items.size() && Boxes.isLocked(inventory.items.get(use.slot()))) return TradeReason.BOX_LOCKED;
        }
        MerchantOffers offers = new MerchantOffers();
        List<TradeLine> lines = new ArrayList<>();
        for (int i = 0; i < rows.size(); i++) {
            Row row = rows.get(i);
            StallTrade.Line line = request.lines().get(i);
            ExactOffer offer = row.offer(row.uses());
            offers.add(line.bundles() <= row.uses() ? offer.handing(StallShop.goods(row, line.bundles())) : offer); // too many: the plan refuses it
            List<SlotUse> uses = line.slots().stream().map(use -> new SlotUse(use.slot(), use.count(), ItemStack.EMPTY)).toList();
            lines.add(TradeLine.of(i, offers.get(i), line.bundles() * row.amount(), uses));
        }
        TradePlan plan = TradePlan.create(Currency.atStall(), offers, Set.of(), Map.of(), null, inventory.items, Purses.wallet(player), lines, List.of());
        if (!plan.reason().ok()) return plan.reason();
        List<Sale> sales = new ArrayList<>();
        for (int i = 0; i < rows.size(); i++) {
            // The plan has checked every slot, together they are exactly what the row asks for.
            List<ItemStack> handed = request.lines().get(i).slots().stream().map(use -> inventory.items.get(use.slot()).copyWithCount(use.count())).toList();
            sales.add(new Sale(rows.get(i), request.lines().get(i).bundles(), handed));
        }
        StallShop.After after = shop.after(sales);
        if (after == null) return TradeReason.STALL_FULL;

        // From here on nothing can be refused any more. If another mod fails while the inventory changes, neither side has traded.
        if (!Moves.write(player, plan.slots())) return TradeReason.STALL_FAILED;
        Purses.traded(player, plan.wallet());
        shop.settle(after);
        StallStatistics.traded(menu.stall(), player, sales);
        menu.stall().traded(player);
        menu.advance();
        menu.slotsChanged(inventory);
        menu.broadcastChanges();
        if (Services.CONFIG.logsStalls()) Constants.LOG.info("{} has traded at the shop of {} at {}: {}", player.getScoreboardName(), menu.stall().look().data().ownerName().getString(), menu.stall().getBlockPos().toShortString(), text(sales));
        StallNews.traded(menu.stall(), player, sales);
        StallControls.sold(menu.stall());
        return TradeReason.OK;
    }

    private static String text(List<Sale> sales) {
        return sales.stream().map(sale -> {
            Row row = sale.row();
            String item = row.wish() != null ? sale.handed().stream().map(stack -> stack.getCount() + " " + stack.getItem()).collect(Collectors.joining(" + ")) : (long) row.amount() * sale.bundles() + " " + row.item().getItem(), price = row.price().stream().map(pay -> (long) pay.getCount() * sale.bundles() + " " + pay.getItem()).collect(Collectors.joining(" + "));
            if (row.money() > 0) price = Coins.log(row.cost() * sale.bundles());
            return (row.buys() ? "sold " : "bought ") + item + " for " + price;
        }).collect(Collectors.joining(", "));
    }
}

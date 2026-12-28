package com.drehverschluss.tradescope.trader;

import com.drehverschluss.tradescope.trade.ExactPrice;
import com.drehverschluss.tradescope.limit.Limit;
import com.drehverschluss.tradescope.limit.PriceRules;
import com.drehverschluss.tradescope.mystery.Mystery;
import com.drehverschluss.tradescope.mystery.MysteryFiles;
import com.drehverschluss.tradescope.sale.SaleInfo;
import com.drehverschluss.tradescope.sale.Sales;
import com.drehverschluss.tradescope.trade.Currency;
import com.drehverschluss.tradescope.trade.Fraction;
import com.drehverschluss.tradescope.trade.Started;
import com.drehverschluss.tradescope.trade.OfferInfo;
import com.drehverschluss.tradescope.trade.WantedInfo;
import com.drehverschluss.tradescope.wanted.Wanted;
import com.drehverschluss.tradescope.wanted.WantedOffers;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.ChatFormatting;
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.advancements.DisplayInfo;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.inventory.MerchantMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.trading.Merchant;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.item.trading.MerchantOffers;

/** Offers a player only gets with an advancement. The server decides, both trade windows only show it. */
public final class OfferLocks {
    /** Players whose advancements have changed during this tick. */
    private static final Set<UUID> CHANGED = new HashSet<>();

    private OfferLocks() {}

    static void clear() {
        CHANGED.clear();
    }

    /** Is this offer locked for the player who is trading with the merchant? */
    public static boolean isLocked(Merchant merchant, MerchantOffer offer) {
        if (isEmpty(offer)) return true;
        return OfferMark.of(offer) != null && merchant.getTradingPlayer() instanceof ServerPlayer player && lock(player, merchant, offer) != null;
    }

    /** Can an offer only be used by a player? For blocks that trade without one: nobody is there who could have the advancement, or who chooses the items. */
    public static boolean needsPlayer(MerchantOffer offer) {
        OfferMark mark = OfferMark.of(offer);
        return mark != null && mark.gated() || WantedOffers.data(offer) != null || isEmpty(offer);
    }

    /** Mystery goods with nothing left in them. The merchant keeps the offer, maybe the mod comes back, but nobody can buy it. */
    private static boolean isEmpty(MerchantOffer offer) {
        return Mystery.isSoldBy(offer) && MysteryFiles.isEmpty(offer.getResult());
    }

    /** The reason, or null if the offer is open. */
    @Nullable
    private static Component lock(ServerPlayer player, Merchant merchant, MerchantOffer offer) {
        OfferMark mark = OfferMark.of(offer);
        if (mark == null) return null;
        TraderEntry entry = TraderFiles.entry(merchant, mark);
        // Neither a mistake in the file nor a file that is gone may open what was locked. Only without the entry in it there is no lock.
        if (entry == null) return !mark.gated() || !TraderFiles.isUnknown(merchant) ? null : TraderFiles.isGone(merchant) ? TraderFiles.message("lock.no_file", "Locked until this trader gets new offers.") : hidden();
        if (entry.requires() == null) return null;
        AdvancementHolder advancement = player.server.getAdvancements().get(entry.requires());
        if (advancement != null && player.getAdvancements().getOrStartProgress(advancement).isDone()) return null;
        if (entry.requiresText() != null) return Component.translatable(entry.requiresText()); // a text that is no key stays as it is
        Optional<DisplayInfo> display = advancement == null ? Optional.empty() : advancement.value().display();
        return display.filter(info -> !info.isHidden()).<Component>map(info -> TraderFiles.message("lock.advancement", "Needs the advancement \"%s\".", info.getTitle())).orElseGet(OfferLocks::hidden);
    }

    private static Component hidden() {
        return TraderFiles.message("lock.hidden", "Not unlocked yet.");
    }

    /**
     * Everything the files say about the offers of the open menu, by position, and what is left of them for this player.
     *
     * @param limits empty if nothing is limited
     */
    public static Map<Integer, OfferInfo> infos(ServerPlayer player, Merchant merchant, MerchantOffers offers, Map<Integer, Limit> limits) {
        PriceRules rules = PriceRules.current();
        Map<Integer, OfferInfo> infos = new TreeMap<>();
        for (int i = 0; i < offers.size(); i++) {
            Fraction started = Currency.current().hasPurse() ? Started.of(offers.get(i)) : Fraction.ZERO;
            ExactPrice exact = ExactPrice.of(offers.get(i));
            OfferMark mark = OfferMark.of(offers.get(i));
            Optional<Limit> limit = Optional.ofNullable(limits.get(i));
            int stopped = rules == null ? 0 : rules.stoppedAt(offers.get(i));
            Optional<SaleInfo> sale = Optional.ofNullable(Sales.info(offers.get(i)));
            if (isEmpty(offers.get(i))) {
                infos.put(i, OfferInfo.gone(TraderFiles.message("lock.mystery", "There is nothing left of it.")));
                continue;
            }
            if (mark == null) {
                if (limit.isPresent() || stopped > 0 || sale.isPresent() || started.signum() > 0 || exact != null) infos.put(i, new OfferInfo(Optional.empty(), List.of(), Optional.empty(), limit, stopped, sale).with(started, exact));
                continue;
            }
            TraderEntry entry = TraderFiles.entry(merchant, mark);
            Component lock = lock(player, merchant, offers.get(i));
            WantedOffers.Data data = WantedOffers.data(offers.get(i));
            Wanted wanted = data == null ? null : WantedOffers.wanted(data);
            if (data != null && wanted == null && lock == null) lock = TraderFiles.message("lock.unreadable", "Cannot be used at the moment, a mod or a setting is missing.");
            OfferInfo info = new OfferInfo(Optional.ofNullable(lock), entry == null ? List.of() : lines(entry), wanted == null ? Optional.empty() : Optional.of(new WantedInfo(limit.isPresent() ? limit.get().left() : Math.max(0, data.limit() - offers.get(i).getUses()), wanted.group(), wanted.conditions(), wanted.icon(entry == null ? ItemStack.EMPTY : entry.icon().item(), entry == null ? null : entry.icon().style()), data.plain())), limit, wanted == null ? stopped : 0, sale).with(started, exact);
            if (!info.equals(OfferInfo.NONE)) infos.put(i, info);
        }
        return infos;
    }

    /** A text that is no translation key stays as it is. */
    private static List<Component> lines(TraderEntry entry) {
        List<Component> lines = new ArrayList<>();
        if (entry.goods() instanceof TraderEntry.Goods.Hidden) return lines; // they stand on the item itself
        if (entry.name() != null) lines.add(Component.translatable(entry.name()));
        for (String line : entry.tooltip()) lines.add(Component.translatable(line).withStyle(ChatFormatting.GRAY));
        return lines;
    }

    // ---------------------------------------------------------------- changes while a window is open

    /** An advancement has made progress or was taken away. That can happen in the middle of a trade, so it is only noted here. */
    public static void advancementChanged(ServerPlayer player) {
        if (player.containerMenu instanceof MerchantMenu) CHANGED.add(player.getUUID());
    }

    /** At the end of every tick. */
    public static void tick(MinecraftServer server) {
        if (CHANGED.isEmpty()) return;
        for (UUID id : CHANGED) {
            ServerPlayer player = server.getPlayerList().getPlayer(id);
            if (player != null && player.containerMenu instanceof MerchantMenu menu
                && menu.trader.getOffers().stream().map(OfferMark::of).anyMatch(mark -> mark != null && mark.gated())) refresh(player, menu);
        }
        CHANGED.clear();
    }

    public static void refreshOpenMenus(MinecraftServer server) {
        for (ServerPlayer player : server.getPlayerList().getPlayers()) if (player.containerMenu instanceof MerchantMenu menu) refresh(player, menu);
    }

    /** The vanilla menu forgets what it has calculated, and the window gets the offers as they are now. */
    public static void refresh(ServerPlayer player, MerchantMenu menu) {
        Sales.apply(player, menu.trader);
        menu.slotsChanged(player.getInventory());
        menu.broadcastChanges();
        send(player, menu);
    }

    /** Only the offers. */
    public static void send(ServerPlayer player, MerchantMenu menu) {
        MerchantOffers offers = menu.trader.getOffers();
        if (offers.isEmpty()) return;
        int level = Traders.levelOf(menu.trader) > 0 ? Traders.levelOf(menu.trader) : 1;
        player.sendMerchantOffers(menu.containerId, offers, level, menu.trader.getVillagerXp(), menu.trader.showProgressBar(), menu.trader.canRestock());
    }
}

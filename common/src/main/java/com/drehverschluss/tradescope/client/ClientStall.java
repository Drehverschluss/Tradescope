package com.drehverschluss.tradescope.client;

import com.drehverschluss.tradescope.client.editor.TemplateStore;
import com.drehverschluss.tradescope.client.screen.StallScreen;
import com.drehverschluss.tradescope.network.PurseRequest.Chosen;
import com.drehverschluss.tradescope.network.StallAccess;
import com.drehverschluss.tradescope.network.TraderState;
import com.drehverschluss.tradescope.network.stall.SkinChoice;
import com.drehverschluss.tradescope.network.stall.StallGoods;
import com.drehverschluss.tradescope.network.stall.StallItem;
import com.drehverschluss.tradescope.network.stall.StallRequest;
import com.drehverschluss.tradescope.network.stall.StallRequest.Action;
import com.drehverschluss.tradescope.network.stall.StallSave;
import com.drehverschluss.tradescope.network.stall.StallTemplate;
import com.drehverschluss.tradescope.network.stall.StallTrade;
import com.drehverschluss.tradescope.network.stall.StallView;
import com.drehverschluss.tradescope.network.stall.StallWriting;
import com.drehverschluss.tradescope.network.swap.OfferedItem;
import com.drehverschluss.tradescope.platform.Services;
import com.drehverschluss.tradescope.stall.OwnStallMenu;
import com.drehverschluss.tradescope.stall.StallMenu;
import com.drehverschluss.tradescope.stall.StallText;
import com.drehverschluss.tradescope.trade.Currency;
import com.drehverschluss.tradescope.trade.ExactOffer;
import com.drehverschluss.tradescope.trade.OfferInfo;
import com.drehverschluss.tradescope.trade.SlotUse;
import com.drehverschluss.tradescope.trade.TradeLine;
import com.drehverschluss.tradescope.trade.TradeReason;
import com.drehverschluss.tradescope.wanted.ClientProperties;
import com.drehverschluss.tradescope.wanted.Template;
import com.google.gson.JsonObject;
import java.lang.ref.WeakReference;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.MerchantMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.trading.MerchantOffers;

/** The client side of the market stalls: what the open window shows, and what it asks the server for. */
public final class ClientStall {
    private static WeakReference<OwnStallMenu> menu = new WeakReference<>(null);
    private static StallView view;
    private static WeakReference<StallMenu> boughtAt = new WeakReference<>(null);
    private static Optional<ResourceLocation> skin = Optional.empty();
    /** Number of the last request of this window. */
    private static int asked;
    /** Recipes may be in front of it when an answer comes. */
    private static WeakReference<StallScreen> window = new WeakReference<>(null);

    private ClientStall() {}

    @Nullable
    private static AbstractContainerMenu open(int containerId) {
        var player = Minecraft.getInstance().player;
        return player == null || player.containerMenu.containerId != containerId ? null : player.containerMenu;
    }

    public static void receive(StallItem packet) {
        switch (open(packet.containerId())) {
            case StallMenu stall -> stall.known.put(packet.mark(), packet.item());
            case OwnStallMenu own -> own.known.put(packet.mark(), packet.item());
            case null, default -> {}
        }
    }

    // ---------------------------------------------------------------- the stall of somebody else

    /** For the trade window it is a merchant like every other one. */
    public static void receive(StallGoods goods) {
        if (!(open(goods.containerId()) instanceof StallMenu stall)) return;
        MerchantOffers offers = new MerchantOffers();
        Map<Integer, OfferInfo> infos = new HashMap<>();
        Set<Long> marks = new HashSet<>();
        for (StallGoods.Shown row : goods.rows()) {
            ItemStack item = stall.known.get(row.mark()).copyWithCount(row.amount());
            marks.add(row.mark());
            if (!row.closed().ok() || row.wanted().isPresent()) infos.put(offers.size(), new OfferInfo(row.closed().ok() ? Optional.empty() : Optional.of(row.closed().message()), List.of(), row.wanted()));
            offers.add(row.buys() ? ExactOffer.wants(row.mark(), item, row.price(), row.money(), row.uses()) : ExactOffer.sells(row.mark(), item, row.price(), row.money(), row.uses()));
        }
        stall.known.keySet().retainAll(marks);
        boughtAt = new WeakReference<>(stall);
        skin = goods.skin();
        ClientTrading.receive(new TraderState(goods.containerId(), goods.revision(), goods.reason(), offers, 0, 0, TradeReason.REROLL_NOT_VILLAGER, Set.of(), infos, false, goods.mayKeep() ? StallAccess.IN_CREATIVE : StallAccess.NONE, goods.update()));
    }

    /** The skin its owner has chosen, for the window of a customer. */
    public static Optional<ResourceLocation> skin(MerchantMenu of) {
        return boughtAt.get() == of ? skin : Optional.empty();
    }

    static StallTrade trade(MerchantMenu with, int revision, List<TradeLine> lines) {
        return new StallTrade(with.containerId, revision, lines.stream().map(line -> {
            ExactOffer offer = (ExactOffer) with.getOffers().get(line.offer());
            int bundle = offer.isWanted() ? line.costA().getCount() : line.result().getCount();
            return new StallTrade.Line(offer.mark(), line.pieces() / bundle, line.slots().stream().map(use -> new StallTrade.Use(use.slot(), use.count())).toList());
        }).toList());
    }

    /** The owner, or an operator in creative mode, looks after the stall. */
    public static void keep(MerchantMenu with) {
        Services.NETWORK.sendToServer(new StallRequest(with.containerId, 0, Action.KEEP, 0, Optional.empty()));
    }

    // ---------------------------------------------------------------- the own stall

    public static void shown(StallScreen screen) {
        window = new WeakReference<>(screen);
    }

    public static void receive(StallView now) {
        if (!(open(now.containerId()) instanceof OwnStallMenu own)) return;
        if (menu.get() != own) {
            menu = new WeakReference<>(own);
            asked = 0;
        }
        view = now;
        StallScreen screen = window.get();
        if (screen != null && screen.getMenu() == own) screen.receive(now);
    }

    public static void propertiesChanged() {
        if (window.get() instanceof StallScreen screen) screen.propertiesChanged();
    }

    /** Null until the server has sent something for this window. */
    @Nullable
    public static StallView view(OwnStallMenu of) {
        return menu.get() == of ? view : null;
    }

    /** The server has not dealt with everything yet. */
    public static boolean isWaiting(OwnStallMenu of) {
        return menu.get() != of || view.answered() < asked;
    }

    /** What the window calls the last request that was sent. */
    public static int asked() {
        return asked;
    }

    public static void ask(OwnStallMenu with, Action action, int row) {
        Services.NETWORK.sendToServer(new StallRequest(with.containerId, ++asked, action, row, Optional.empty()));
    }

    /** With real items out of a slot of the inventory, or with those at the mouse ({@link StallRequest#MOUSE}). */
    public static void ask(OwnStallMenu with, Action action, int row, int slot, int count) {
        ItemStack stack = slot == StallRequest.MOUSE ? with.getCarried() : Minecraft.getInstance().player.getInventory().getItem(slot);
        ask(with, action, row, new SlotUse(slot, count, stack.copyWithCount(1)));
    }

    /** About one item of the earnings. */
    public static void ask(OwnStallMenu with, Action action, ItemStack earned) {
        ask(with, action, 0, new SlotUse(StallRequest.MOUSE, 1, earned.copyWithCount(1)));
    }

    private static void ask(OwnStallMenu with, Action action, int row, SlotUse use) {
        var player = Minecraft.getInstance().player;
        Services.NETWORK.sendToServer(new StallRequest(with.containerId, ++asked, action, row, Optional.of(OfferedItem.of(List.of(use), player.registryAccess()).getFirst())));
    }

    /** Amount, price and wanted item of one row. Returns the number of the request. */
    public static int save(OwnStallMenu with, int row, long mark, ItemStack item, int amount, List<ItemStack> price, Optional<String> wish, long money, boolean sameMoney) {
        Services.NETWORK.sendToServer(new StallSave(with.containerId, ++asked, row, mark, item, amount, price, wish, money == 0 || sameMoney ? List.of() : Chosen.of(Currency.current(), money), sameMoney));
        return asked;
    }

    /** Money into a row or out of it. @param amount in the smallest coin, 0 for as much as possible */
    public static void pay(OwnStallMenu with, boolean in, int row, long amount) {
        Services.NETWORK.sendToServer(new StallRequest(with.containerId, ++asked, in ? Action.PAY_IN : Action.PAY_OUT, row, Optional.empty(), amount == 0 ? List.of() : Chosen.of(Currency.current(), amount)));
    }

    /** The own templates, the server keeps them. */
    public static TemplateStore templates(OwnStallMenu with) {
        return new TemplateStore() {
            @Override
            public List<Template> all() {
                return ClientProperties.templates();
            }

            @Override
            public int most() {
                return view == null ? 0 : view.templates();
            }

            private void ask(StallTemplate.Action action, String name, String conditions) {
                Services.NETWORK.sendToServer(new StallTemplate(with.containerId, ++asked, action, name, conditions));
            }

            @Override
            public void save(String name, JsonObject conditions, boolean overwrite) {
                ask(overwrite ? StallTemplate.Action.OVERWRITE : StallTemplate.Action.SAVE, name, conditions.toString());
            }

            @Override
            public void delete(Template template) {
                ask(StallTemplate.Action.DELETE, template.id(), "");
            }
        };
    }

    public static void chooseSkin(OwnStallMenu with, ResourceLocation skin) {
        Services.NETWORK.sendToServer(new SkinChoice(with.containerId, ++asked, skin));
    }

    public static int write(OwnStallMenu with, StallText text) {
        Services.NETWORK.sendToServer(new StallWriting(with.containerId, ++asked, text));
        return asked;
    }
}

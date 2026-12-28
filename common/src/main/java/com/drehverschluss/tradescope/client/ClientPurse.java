package com.drehverschluss.tradescope.client;

import com.drehverschluss.tradescope.client.items.ItemLists;
import com.drehverschluss.tradescope.client.screen.ItemWindow;
import com.drehverschluss.tradescope.coin.Coins;
import com.drehverschluss.tradescope.network.CurrencyNews;
import com.drehverschluss.tradescope.network.PurseNews;
import com.drehverschluss.tradescope.network.PurseRequest;
import com.drehverschluss.tradescope.platform.Services;
import com.drehverschluss.tradescope.trade.Currency;
import com.drehverschluss.tradescope.trade.Wallet;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.world.item.ItemStack;

/** The own purse and what the server says players pay with. */
public final class ClientPurse {
    private static Wallet wallet = Wallet.NONE;

    private ClientPurse() {}

    public static Wallet wallet() {
        return Currency.current().hasPurse() ? wallet : Wallet.NONE;
    }

    /** In singleplayer the server has set it already, for both sides. If it was changed again since then, this news is old, and nobody would ever correct it. */
    static void receive(CurrencyNews news) {
        if (!Minecraft.getInstance().hasSingleplayerServer()) Currency.use(news.currency());
        shownChanged(Coins.listed());
    }

    /** The creative inventory and lists of items show the coins only as long as there are any. */
    private static void shownChanged(List<ItemStack> before) {
        List<ItemStack> now = Coins.shown();
        if (before.size() == now.size() && java.util.stream.IntStream.range(0, now.size()).allMatch(i -> ItemStack.matches(before.get(i), now.get(i)))) return;
        ClientMysteries.rebuildTabs();
        ItemLists.changed(before, now);
        Coins.listed(now);
    }

    static void receive(PurseNews news) {
        wallet = new Wallet(news.money(), news.most());
        Minecraft minecraft = Minecraft.getInstance();
        news.problem().ifPresent(problem -> {
            if (minecraft.screen instanceof ItemWindow<?> window) window.showNotice(problem);
            else if (minecraft.player != null) minecraft.player.sendSystemMessage(problem.copy().withStyle(ChatFormatting.RED));
        });
    }

    /** Another server may have no coins and never says so. In singleplayer both sides share this, and the server is still saving. */
    public static void clear() {
        wallet = Wallet.NONE;
        if (!Minecraft.getInstance().hasSingleplayerServer()) Currency.use(Currency.EMERALDS);
    }

    /** Is there a purse on this server that the player can open? */
    public static boolean isThere() {
        ClientPacketListener connection = Minecraft.getInstance().getConnection();
        return connection != null && Currency.current().hasPurse() && wallet.most() > 0;
    }

    public static void send(PurseRequest request) {
        Services.NETWORK.sendToServer(request);
    }
}

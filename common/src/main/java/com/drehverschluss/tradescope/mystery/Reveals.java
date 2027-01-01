package com.drehverschluss.tradescope.mystery;

import com.drehverschluss.tradescope.trade.Currency;
import com.drehverschluss.tradescope.coin.Purses;
import com.drehverschluss.tradescope.Constants;
import com.drehverschluss.tradescope.inventory.InventoryDraft;
import com.drehverschluss.tradescope.network.MysteryNews;
import com.drehverschluss.tradescope.network.MysteryRevealed;
import com.drehverschluss.tradescope.network.MysteryRevealed.Shown;
import com.drehverschluss.tradescope.platform.Services;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;

/**
 * Opens mystery goods as soon as they lie in the inventory of a player: in the same slot, on the server, in one step. Nobody has decided before what it will be. In chests, backpacks, machines and at the
 * mouse pointer they stay closed, and in creative mode as well, so they can be put into quests and chests. Server thread only.
 */
public final class Reveals {
    /** Ticks until something is tried again that could not be opened. */
    private static final int PAUSE = 40;
    /** When mystery goods were read again because of RarityCore. If it still says something else right after that, it changes its mind all the time, and nobody waits for that. */
    private static int renewed = -PAUSE;

    /** @param version of the files, with others it is tried at once */
    private record Stuck(int version, int until) {}

    /** What could not be opened, by player and goods. */
    private static final Map<UUID, Map<String, Stuck>> STUCK = new HashMap<>();

    private Reveals() {}

    public static void clear() {
        STUCK.clear();
        renewed = -PAUSE;
    }

    public static void left(ServerPlayer player) {
        STUCK.remove(player.getUUID());
    }

    /** At the end of every tick. */
    public static void tick(MinecraftServer server) {
        for (ServerPlayer player : server.getPlayerList().getPlayers()) tick(player);
    }

    public static void tick(ServerPlayer player) {
        Inventory inventory = player.getInventory();
        for (int i = 0; i < inventory.getContainerSize(); i++) Mystery.renew(inventory.getItem(i));
        List<Shown> shown = null;
        // The slots for armor are left out: only a command puts anything in there that is no armor.
        for (int i = 0; i <= inventory.items.size(); i++) {
            int slot = i < inventory.items.size() ? i : Inventory.SLOT_OFFHAND;
            ItemStack stack = inventory.getItem(slot);
            if (!Mystery.isMystery(stack)) continue;
            if (!canOpen(player)) return;
            Shown one = open(player, slot, stack);
            if (one == null) continue;
            if (shown == null) shown = new ArrayList<>();
            shown.add(one);
        }
        if (shown == null) return;
        player.containerMenu.broadcastChanges(); // the slots belong to what the client has in them when this arrives
        Services.NETWORK.sendToPlayer(player, new MysteryRevealed(shown));
    }

    private static boolean canOpen(ServerPlayer player) {
        return player.isAlive() && !player.isCreative() && !player.isSpectator() && !Services.PLATFORM.isMachine(player);
    }

    /** Null if it is still closed. */
    @Nullable
    private static Shown open(ServerPlayer player, int slot, ItemStack closed) {
        Inventory inventory = player.getInventory();
        MysteryData data = closed.get(Mystery.DATA);
        String id = data == null ? "" : data.goods();
        Map<String, Stuck> stuck = STUCK.getOrDefault(player.getUUID(), Map.of());
        Stuck before = stuck.get(id);
        if (before != null && before.version == MysteryFiles.version() && player.tickCount < before.until && player.tickCount >= before.until - PAUSE) return null;
        // Only a command makes several in one slot. Then each of them needs a free one.
        int into = closed.getCount() == 1 ? slot : inventory.getFreeSlot();
        if (into < 0) return null;

        MysteryGoods goods = MysteryFiles.find(id);
        // Otherwise a restart could give something else than before: the same dice, but other items on this tier.
        if (goods != null && !MysteryFiles.isCurrent(goods) && Math.abs(player.server.getTickCount() - renewed) >= PAUSE) {
            renewed = player.server.getTickCount();
            MysteryFiles.noticed();
            return null;
        }
        Find find = null;
        try {
            if (goods != null) find = MysteryDice.open(goods, MysteryDice.of(MysterySecret.of(player.server), player.getUUID(), id, Opened.of(player).count(id)), player.serverLevel(), player);
        } catch (RuntimeException | LinkageError e) { // something of another mod: it stays closed, nothing is lost
            Constants.LOG.error("Mystery goods {} could not be opened for {}", id, player.getScoreboardName(), e);
            stuck(player, id);
            return null;
        }
        if (find == null) {
            giveBack(player, slot, closed, data, id);
            return null;
        }
        ItemStack found = Services.PLATFORM.mysteryRevealed(player, find.stack(), id, find.tier(), find.affixes() || Services.PLATFORM.hasAffixes(find.stack()));
        if (inventory.getItem(slot) != closed || closed.isEmpty()) return null; // somebody who was told about it has taken it away
        if (closed.getCount() > 1 && (into = inventory.getFreeSlot()) < 0) return null;
        // From here on nothing can go wrong: the item, its place and the number change together.
        Opened.of(player).add(id);
        if (into == slot) inventory.setItem(slot, found);
        else {
            closed.shrink(1);
            inventory.setItem(into, found);
        }
        STUCK.remove(player.getUUID());
        if (find.isNews()) tellEverybody(player, find, found);
        return new Shown(into, find.grade());
    }

    /** True if the player has not been told about it yet. */
    private static boolean stuck(ServerPlayer player, String id) {
        Stuck before = STUCK.computeIfAbsent(player.getUUID(), one -> new HashMap<>()).put(id, new Stuck(MysteryFiles.version(), player.tickCount + PAUSE));
        return before == null || before.version != MysteryFiles.version();
    }

    /** There is nothing left that could come out of it: whoever has paid gets that back, once and all of it. Otherwise it stays as it is. */
    private static void giveBack(ServerPlayer player, int slot, ItemStack closed, @Nullable MysteryData data, String id) {
        List<ItemStack> price = data == null ? List.of() : data.price().stream().map(Thing::stack).filter(stack -> !stack.isEmpty()).toList();
        Component name = closed.getHoverName();
        if (price.isEmpty()) {
            if (stuck(player, id)) player.sendSystemMessage(Component.translatable("tradescope.mystery.empty", name));
            return;
        }
        Inventory inventory = player.getInventory();
        boolean own = slot < inventory.items.size();
        InventoryDraft draft = new InventoryDraft(inventory.items, Inventory.getSelectionSize());
        boolean fits = !own || draft.take(slot, 1);
        Currency currency = Currency.current();
        long money = 0; // with coins the price was one of them, never emeralds
        for (ItemStack stack : price) {
            if (currency.hasPurse() && currency.isMoney(stack)) money += currency.units(currency.worth(stack));
            else fits = fits && draft.insert(stack, stack.getCount());
        }
        fits = fits && money <= Purses.wallet(player).room();
        if (!fits) {
            if (stuck(player, id)) player.sendSystemMessage(Component.translatable("tradescope.mystery.empty.no_room", name));
            return;
        }
        if (!own) closed.shrink(1);
        draft.writeTo(inventory);
        if (money > 0) Purses.give(player, money);
        Constants.LOG.info("Nothing is left in the mystery goods {}, {} got the price back", id, player.getScoreboardName());
        player.sendSystemMessage(Component.translatable("tradescope.mystery.empty.back", name));
    }

    /** One line in the chat for everybody, never how unlikely it was. Every player can turn it off, see ClientMystery. */
    private static void tellEverybody(ServerPlayer player, Find find, ItemStack found) {
        List<ServerPlayer> all = player.server.getPlayerList().getPlayers();
        if (!Services.CONFIG.tellsAboutFinds() || all.size() < 2) return;
        MysteryNews news = new MysteryNews(player.getDisplayName(), found.copy(), find.book() == Find.BookLuck.PERFECT);
        for (ServerPlayer one : all) Services.NETWORK.sendToPlayer(one, news);
        Constants.LOG.info("{} has found something very rare in mystery goods: {}", player.getScoreboardName(), found);
    }
}

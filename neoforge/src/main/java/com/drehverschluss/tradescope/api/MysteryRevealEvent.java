package com.drehverschluss.tradescope.api;

import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;

/**
 * Mystery goods are about to turn into a real item in the inventory of a player. Fired on the server only, on {@link net.neoforged.neoforge.common.NeoForge#EVENT_BUS}, right before the item lies there. Change the
 * item, or put another one in its place. Afterwards Tradescope makes sure that it is exactly one item with the mark that no trader buys it. If nothing usable is left, the player gets what it was before.
 *
 * <p>Not fired when somebody only tries mystery goods out, nothing of that is real.
 */
public class MysteryRevealEvent extends PlayerEvent {
    private final String goods;
    private final int tier;
    private final boolean affixes;
    private ItemStack item;

    public MysteryRevealEvent(Player player, ItemStack item, String goods, int tier, boolean affixes) {
        super(player);
        this.item = item;
        this.goods = goods;
        this.tier = tier;
        this.affixes = affixes;
    }

    /** What the player gets. */
    public ItemStack getItem() {
        return item;
    }

    public void setItem(ItemStack item) {
        this.item = item == null ? ItemStack.EMPTY : item;
    }

    /** Which goods, like "tradescope:one_handed". Goods that stand only in a trader file are called "trader entry". */
    public String getGoods() {
        return goods;
    }

    /** How good the item is, from 1 to 7: with RarityCore its level before there were affixes on it. 0 for books. */
    public int getTier() {
        return tier;
    }

    /** Does it have affixes of Apotheosis? */
    public boolean hasAffixes() {
        return affixes;
    }
}

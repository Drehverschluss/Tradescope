package com.drehverschluss.tradescope.platform.services;

import net.minecraft.client.gui.screens.Screen;

/** The client config. Client only. */
public interface IClientHelper {
    /** Replace the vanilla trade window? */
    boolean screenEnabled();

    /** Saves it as well. */
    void setScreenEnabled(boolean enabled);

    /** Show the hotbar below the inventory in the trade window and the editor? */
    boolean hotbarShown();

    /** Saves it as well. */
    void setHotbarShown(boolean shown);

    /** May other players ask for a trade? */
    boolean tradeRequests();

    /** Saves it as well. */
    void setTradeRequests(boolean allowed);

    /** Does the other player see the own inventory during a trade? */
    boolean showsInventory();

    /** Saves it as well. */
    void setShowsInventory(boolean shown);

    /** Show where a stall in the hand would stand? */
    boolean stallPreview();

    /** Show the areas of marketplaces while somebody holds a stall? */
    boolean marketAreas();

    /** Blocks from which the name of a stall can be read, 0 never. */
    int stallNameDistance();

    /** Blocks from which the owner behind the counter is drawn, 0 never. */
    int stallFigureDistance();

    /** Do the villagers behind the counters turn their heads to whoever comes near? */
    boolean stallVillagersLook();

    /** Do they make their usual sounds now and then? */
    boolean stallVillagersTalk();

    /** The screen of the loader with every client and server setting. */
    Screen allSettings(Screen parent);

    /** Id of the chosen style. */
    String style();

    /** Saves it as well. */
    void setStyle(String id);
}

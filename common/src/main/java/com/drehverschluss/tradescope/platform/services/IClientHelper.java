package com.drehverschluss.tradescope.platform.services;

import com.drehverschluss.tradescope.stall.StallData;
import com.drehverschluss.tradescope.stall.StallForm;
import java.util.List;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.core.Direction;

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

    /** Show the purse in the inventory of the game? */
    boolean purseButton();

    /** May other players ask for a trade? */
    boolean tradeRequests();

    /** Saves it as well. */
    void setTradeRequests(boolean allowed);

    /** Is the own tick for showing the inventories there from the beginning of every trade? */
    boolean agreesAtOnce();

    /** Saves it as well. */
    void setAgreesAtOnce(boolean agrees);

    /** Show where a stall in the hand would stand? */
    boolean stallPreview();

    /** Show the areas of marketplaces while somebody holds a stall? */
    boolean marketAreas();

    /** Blocks from which the name of a stall can be read, 0 never. */
    int stallNameDistance();

    /** Blocks from which the owner or the merchant behind the counter is drawn, never less than 8: trading only works by clicking them. */
    int stallFigureDistance();

    /** Blocks from which the sign of a merchant with a sale is there, 0 never. */
    int saleSignDistance();

    /** Saves it as well. */
    void setSaleSignDistance(int blocks);

    /** Do the villagers behind the counters turn their heads to whoever comes near? */
    boolean stallVillagersLook();

    /** Do they make their usual sounds now and then? */
    boolean stallVillagersTalk();

    /** Blocks from which dragons, crystals and heads of a stall move. Further away they stand where they are, at 0 always as in the model. */
    int stallMotionDistance();

    /** Every face of a whole stall with its lamps, by part and seen from the corner of that part. For drawing it outside of a chunk. @param moving also what could move, standing still */
    List<List<BakedQuad>> stallQuads(StallData data, Direction facing, boolean moving);

    /** The faces of one real lamp in a stall, seen from the corner of its part. */
    List<BakedQuad> lampQuads(StallForm.Lamp lamp, boolean burns, Direction facing);

    /** Does a stall that gets another skin build itself up from the bottom to the top? */
    boolean stallBuildAnimation();

    /** Which messages about the own stalls somebody wants to read. */
    com.drehverschluss.tradescope.client.screen.StallToasts.Mode stallMessages();

    /** Saves it as well. */
    void setStallMessages(com.drehverschluss.tradescope.client.screen.StallToasts.Mode mode);

    boolean stallMessageSound();

    /** Saves it as well. */
    void setStallMessageSound(boolean on);

    /** Do mystery goods make a sound when they are bought and opened? */
    boolean mysterySound();

    /** Does the player want to read what others have found in mystery goods? */
    boolean mysteryNews();

    /** Where they slide in at the edge of the screen, from 0 at the top to 100 at the bottom. */
    int stallMessageHeight();

    /** The same for the small box. */
    int stallBoxHeight();

    /** For what moves at the stalls in the world: looks like the chunk, and everything in it is drawn at once. @param cutout for pictures with clear pixels */
    RenderType movingLayer(boolean cutout);

    /** The screen of the loader with every client and server setting. */
    Screen allSettings(Screen parent);

    /** Id of the chosen style. */
    String style();

    /** Saves it as well. */
    void setStyle(String id);
}

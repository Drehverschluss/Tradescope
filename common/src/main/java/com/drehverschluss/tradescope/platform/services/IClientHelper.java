package com.drehverschluss.tradescope.platform.services;

import com.drehverschluss.tradescope.stall.StallData;
import com.drehverschluss.tradescope.stall.StallForm;
import java.util.List;
import javax.annotation.Nullable;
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

    /** Blocks from which the owner or the merchant behind the counter is drawn, never less than 8: trading only works by clicking them. */
    int stallFigureDistance();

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

    /** Does a stall that gets another look build itself up from the bottom to the top? */
    boolean stallBuildAnimation();

    /** For what moves at the stalls in the world: looks like the chunk, and everything in it is drawn at once. @param cutout for pictures with clear pixels */
    RenderType movingLayer(boolean cutout);

    /** The screen of the loader with every client and server setting. */
    Screen allSettings(Screen parent);

    /** Id of the chosen style. */
    String style();

    /** Saves it as well. */
    void setStyle(String id);

    /** Id of the style chosen in Gearscope, null without that mod. */
    @Nullable
    String gearscopeStyle();
}

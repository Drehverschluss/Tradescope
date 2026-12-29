package com.drehverschluss.tradescope.client.items;

import java.util.List;
import net.minecraft.world.item.ItemStack;

/**
 * A window with places for patterns of items. Mods with a list of all items only know this interface, never a certain window, so a
 * new window just implements it, stands in {@link ItemLists#WINDOWS} and can be used with all of them.
 */
public interface ItemTargetScreen {
    /** Every place that takes an item right now, empty while nothing can be put in. */
    List<ItemTarget> itemTargets();

    /** Is a pattern at the mouse pointer? */
    boolean isHolding();

    /** Is a real item of the player at the mouse pointer? */
    default boolean hasItemInHand() {
        return false;
    }

    /**
     * A pattern from a list goes to the mouse pointer, as if a slot had been clicked there. It exists in the window only.
     *
     * @param stack empty puts back what is there
     */
    void hold(ItemStack stack, double mouseX, double mouseY, int button);

    /** Another window is in front, for example recipes, and this one comes back afterwards. */
    boolean isBehind();
}

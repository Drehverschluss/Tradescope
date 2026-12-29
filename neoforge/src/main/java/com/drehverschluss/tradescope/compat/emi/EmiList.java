package com.drehverschluss.tradescope.compat.emi;

import com.drehverschluss.tradescope.Constants;
import com.drehverschluss.tradescope.client.items.ItemLists;
import com.drehverschluss.tradescope.mystery.Mystery;
import dev.emi.emi.api.EmiApi;
import dev.emi.emi.api.stack.EmiIngredient;
import dev.emi.emi.config.EmiConfig;
import dev.emi.emi.runtime.EmiReloadManager;
import dev.emi.emi.screen.EmiScreenManager;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import javax.annotation.Nullable;
import net.minecraft.world.item.ItemStack;

/**
 * The list of EMI. Its cheat mode is on in creative mode without any setting. Which buttons make an item and what is
 * being dragged is not in its API, so that is read from inside; if another version has changed there, every click counts as one that
 * makes an item.
 */
final class EmiList implements ItemLists.ItemList {
    private static boolean unknown;

    static ItemStack item(EmiIngredient ingredient) {
        return ingredient.isEmpty() ? ItemStack.EMPTY : ingredient.getEmiStacks().getFirst().getItemStack().copyWithCount((int) Math.clamp(ingredient.getAmount(), 1, Integer.MAX_VALUE));
    }

    @Override
    public String name() {
        return "EMI";
    }

    @Override
    public boolean isShown() {
        return EmiConfig.enabled;
    }

    /** Only the lists: what is in the window itself cannot be clicked in EMI, so it does not come here. */
    @Nullable
    @Override
    public ItemStack at(double mouseX, double mouseY) {
        EmiIngredient found = EmiApi.getHoveredStack((int) mouseX, (int) mouseY, false).getStack();
        return found.isEmpty() ? null : item(found);
    }

    @Override
    public int gives(int button) {
        if (!EmiApi.isCheatMode()) return 0;
        if (!unknown) try {
            if (EmiConfig.cheatStackToInventory.matchesMouse(button) || EmiConfig.cheatStackToCursor.matchesMouse(button)) return Integer.MAX_VALUE;
            return EmiConfig.cheatOneToInventory.matchesMouse(button) || EmiConfig.cheatOneToCursor.matchesMouse(button) ? 1 : 0;
        } catch (LinkageError e) {
            unknown(e);
        }
        return 1;
    }

    @Override
    public boolean isCheating() {
        return EmiApi.isCheatMode();
    }

    /** EMI has no such keys. */
    @Override
    public boolean givesWithKeys() {
        return false;
    }

    @Override
    public boolean isTyping() {
        return EmiApi.isSearchFocused();
    }

    @Override
    public boolean isDragging() {
        if (!unknown) try {
            EmiIngredient dragged = EmiScreenManager.draggedStack;
            return TradescopeEmiPlugin.isFromList(dragged) && !item(dragged).isEmpty();
        } catch (LinkageError e) {
            unknown(e);
        }
        return false;
    }

    private static void unknown(LinkageError e) {
        unknown = true;
        Constants.LOG.warn("This version of EMI is not known. In its cheat mode the list only works with the recipe keys in the editor: {}", e.toString());
    }

    /** There is no way to add a single item, so all of it is made again, beside the game. Another look alone is not worth that. If EMI is still loading (1), it starts again by itself, otherwise it would never hear about it. */
    @Override
    public void changed(List<ItemStack> gone, List<ItemStack> added) {
        if ((EmiReloadManager.isLoaded() || EmiReloadManager.getStatus() == 1) && !goods(gone).equals(goods(added))) EmiReloadManager.reload();
    }

    private static Set<String> goods(List<ItemStack> stacks) {
        return stacks.stream().map(stack -> stack.get(Mystery.DATA)).map(data -> data == null ? "" : data.goods()).collect(Collectors.toSet());
    }
}

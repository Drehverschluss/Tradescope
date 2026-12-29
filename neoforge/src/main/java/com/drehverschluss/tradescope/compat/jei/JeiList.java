package com.drehverschluss.tradescope.compat.jei;

import com.drehverschluss.tradescope.Constants;
import com.drehverschluss.tradescope.client.items.ItemLists;
import com.mojang.blaze3d.platform.InputConstants;
import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;
import java.util.stream.Stream;
import javax.annotation.Nullable;
import mezz.jei.api.constants.VanillaTypes;
import mezz.jei.api.ingredients.ITypedIngredient;
import mezz.jei.api.runtime.IJeiRuntime;
import mezz.jei.common.Internal;
import mezz.jei.gui.input.IClickableIngredientInternal;
import mezz.jei.gui.input.IRecipeFocusSource;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.world.item.ItemStack;

/**
 * The list of JEI. Its API does not tell whether the cheat mode is on, so that is read from inside. If another version has changed
 * there, every click on the list counts as one that would make an item: the recipe keys still work, and no item ever appears.
 */
final class JeiList implements ItemLists.ItemList {
    static boolean dragging;
    private static boolean unknown;

    private final IJeiRuntime runtime;

    JeiList(IJeiRuntime runtime) {
        this.runtime = runtime;
        dragging = false;
    }

    private static <T> T inside(Supplier<T> question, Supplier<T> otherwise) {
        if (!unknown) try {
            return question.get();
        } catch (RuntimeException | LinkageError e) {
            unknown = true;
            Constants.LOG.warn("This version of JEI is not known, its list only works with dragging and the recipe keys in the editor: {}", e.toString());
        }
        return otherwise.get();
    }

    @Override
    public String name() {
        return "JEI";
    }

    @Override
    public boolean isShown() {
        return runtime.getIngredientListOverlay().isListDisplayed();
    }

    @Nullable
    @Override
    public ItemStack at(double mouseX, double mouseY) {
        var gui = runtime.getGuiRuntime();
        // The history below the list is only found from inside.
        Optional<ITypedIngredient<?>> found = inside(() -> Stream.of(gui.getIngredientListOverlay(), gui.getBookmarkOverlay(), gui.getRecipesGui())
            .filter(IRecipeFocusSource.class::isInstance).flatMap(part -> ((IRecipeFocusSource) part).getIngredientUnderMouse(mouseX, mouseY)).findFirst().map(IClickableIngredientInternal::getTypedIngredient),
            () -> gui.getIngredientListOverlay().getIngredientUnderMouse().or(() -> gui.getBookmarkOverlay().getIngredientUnderMouse()));
        return found.map(one -> one.getIngredient(VanillaTypes.ITEM_STACK).orElse(ItemStack.EMPTY)).orElse(null);
    }

    @Override
    public int gives(int button) {
        return inside(() -> {
            if (!Internal.getClientToggleState().isCheatItemsEnabled()) return 0;
            var keys = Internal.getKeyMappings();
            var key = InputConstants.Type.MOUSE.getOrCreate(button);
            boolean container = Minecraft.getInstance().screen instanceof AbstractContainerScreen; // elsewhere only the two for the inventory work
            if (keys.getCheatItemStackToInventory().isActiveAndMatches(key) || container && keys.getCheatItemStack().isActiveAndMatches(key)) return Integer.MAX_VALUE;
            return keys.getCheatOneItemToInventory().isActiveAndMatches(key) || container && keys.getCheatOneItem().isActiveAndMatches(key) ? 1 : 0;
        }, () -> 1);
    }

    @Override
    public boolean isCheating() {
        return inside(() -> Internal.getClientToggleState().isCheatItemsEnabled(), () -> true);
    }

    @Override
    public boolean givesWithKeys() {
        return isCheating();
    }

    @Override
    public boolean isTyping() {
        return runtime.getGuiRuntime().getIngredientListOverlay().hasKeyboardFocus();
    }

    @Override
    public boolean isDragging() {
        return dragging;
    }

    @Override
    public void changed(List<ItemStack> gone, List<ItemStack> added) {
        if (!gone.isEmpty()) runtime.getIngredientManager().removeIngredientsAtRuntime(VanillaTypes.ITEM_STACK, gone);
        if (!added.isEmpty()) runtime.getIngredientManager().addIngredientsAtRuntime(VanillaTypes.ITEM_STACK, added);
    }
}

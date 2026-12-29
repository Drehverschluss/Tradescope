package com.drehverschluss.tradescope.compat.rei;

import com.drehverschluss.tradescope.client.items.ItemLists;
import java.util.List;
import javax.annotation.Nullable;
import me.shedaniel.rei.api.client.ClientHelper;
import me.shedaniel.rei.api.client.REIRuntime;
import me.shedaniel.rei.api.client.config.ConfigObject;
import me.shedaniel.rei.api.client.gui.config.ItemCheatingMode;
import me.shedaniel.rei.api.client.gui.drag.DraggingContext;
import me.shedaniel.rei.api.client.overlay.OverlayListWidget;
import me.shedaniel.rei.api.client.overlay.ScreenOverlay;
import me.shedaniel.rei.api.client.registry.entry.EntryRegistry;
import me.shedaniel.rei.api.common.entry.EntryStack;
import me.shedaniel.rei.api.common.entry.type.VanillaEntryTypes;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.world.item.ItemStack;

/** The list of REI, everything about it is in its API. */
final class ReiList implements ItemLists.ItemList {
    static ItemStack item(EntryStack<?> entry) {
        return entry.getValue() instanceof ItemStack stack ? stack.copy() : ItemStack.EMPTY;
    }

    @Override
    public String name() {
        return "REI";
    }

    @Override
    public boolean isShown() {
        return REIRuntime.getInstance().isOverlayVisible();
    }

    @Nullable
    @Override
    public ItemStack at(double mouseX, double mouseY) {
        ScreenOverlay overlay = REIRuntime.getInstance().isOverlayVisible() ? REIRuntime.getInstance().getOverlay().orElse(null) : null;
        if (overlay == null) return null;
        EntryStack<?> found = overlay.getEntryList().getFocusedStack();
        if (found == null || found.isEmpty()) found = overlay.getFavoritesList().<EntryStack<?>>map(OverlayListWidget::getFocusedStack).orElse(null);
        return found == null || found.isEmpty() ? null : item(found);
    }

    /** With Ctrl and next to recipes a click shows recipes, also in the cheat mode. */
    private static boolean gives() {
        return ClientHelper.getInstance().isCheating() && Minecraft.getInstance().screen instanceof AbstractContainerScreen;
    }

    @Override
    public int gives(int button) {
        if (!gives() || Screen.hasControlDown()) return 0;
        boolean first = ConfigObject.getInstance().getItemCheatingMode() == ItemCheatingMode.REI_LIKE;
        return Screen.hasShiftDown() || (button == 1) == first ? Integer.MAX_VALUE : 1;
    }

    @Override
    public boolean isCheating() {
        return gives();
    }

    @Override
    public boolean givesWithKeys() {
        return gives();
    }

    @Override
    public boolean isTyping() {
        var search = REIRuntime.getInstance().getSearchTextField();
        return search != null && search.isFocused();
    }

    /** REI would let the window have the key, and it would close. */
    @Override
    public boolean leaveSearch() {
        REIRuntime.getInstance().getSearchTextField().setFocused(false);
        return true;
    }

    @Override
    public boolean isDragging() {
        if (REIRuntime.getInstance().getOverlay().isEmpty()) return false;
        var dragged = DraggingContext.getInstance().getCurrentStack();
        return dragged != null && !item(dragged.getStack()).isEmpty();
    }

    @Override
    public void changed(List<ItemStack> gone, List<ItemStack> added) {
        EntryRegistry registry = EntryRegistry.getInstance();
        if (registry.isReloading()) return; // it looks into the creative inventory itself then
        gone.forEach(stack -> registry.removeEntry(EntryStack.of(VanillaEntryTypes.ITEM, stack)));
        registry.addEntries(added.stream().map(stack -> EntryStack.of(VanillaEntryTypes.ITEM, stack)).toList());
        registry.refilter();
    }
}
